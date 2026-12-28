package com.thousandlabs.kairoseki.vpn

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.VpnService
import android.os.ParcelFileDescriptor
import android.system.OsConstants
import com.thousandlabs.kairoseki.data.Blocklists
import com.thousandlabs.kairoseki.data.Filter
import com.thousandlabs.kairoseki.data.LogEntry
import com.thousandlabs.kairoseki.data.Prefs
import com.thousandlabs.kairoseki.data.QueryLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * Le « VPN » local de Kairoseki. Il ne transporte que le DNS :
 * Android envoie toutes les questions « quelle est l'adresse de tel site ? » à une adresse
 * fictive (10.111.222.2) qui aboutit ici. Les domaines bloqués reçoivent 0.0.0.0,
 * les autres partent, chiffrés, vers le résolveur choisi. Le reste du trafic ne passe pas par ici.
 */
class FilterVpnService : VpnService() {

    companion object {
        const val ACTION_START = "com.thousandlabs.kairoseki.START"
        const val ACTION_STOP = "com.thousandlabs.kairoseki.STOP"
        const val ACTION_RELOAD = "com.thousandlabs.kairoseki.RELOAD"

        private const val ADDRESS = "10.111.222.1"
        private const val DNS = "10.111.222.2"

        private val _running = MutableStateFlow(false)
        val running: StateFlow<Boolean> = _running.asStateFlow()

        fun start(context: Context) {
            val i = Intent(context, FilterVpnService::class.java).setAction(ACTION_START)
            runCatching { context.startService(i) }
        }

        fun stop(context: Context) {
            val i = Intent(context, FilterVpnService::class.java).setAction(ACTION_STOP)
            runCatching { context.startService(i) }
        }

        /** Applique un changement de réglage (résolveur, applis exclues) sans couper longtemps. */
        fun reload(context: Context) {
            if (!_running.value) return
            val i = Intent(context, FilterVpnService::class.java).setAction(ACTION_RELOAD)
            runCatching { context.startService(i) }
        }
    }

    @Volatile private var tun: ParcelFileDescriptor? = null
    @Volatile private var reader: Thread? = null
    private var workers: ExecutorService? = null
    private val appNames = ConcurrentHashMap<Int, String>()
    /** Vrai quand c'est vous qui coupez la protection : pas d'alerte dans ce cas. */
    @Volatile private var stopping = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Prefs.init(this)
        when (intent?.action) {
            ACTION_STOP -> {
                stopping = true
                Prefs.wanted = false
                shutdown()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_RELOAD -> {
                Resolver.clearCache()
                Filter.reloadUserRules()
                restartTunnel()
            }
            // ACTION_START, ou démarrage par Android (« VPN permanent », redémarrage du téléphone)
            else -> {
                Prefs.wanted = true
                if (tun == null) startTunnel()
            }
        }
        return START_STICKY
    }

    private fun startTunnel() {
        QueryLog.loadStats()
        Filter.reload(this)
        Watchdog.clearAlert(this)
        Watchdog.schedule(this)
        Thread {
            if (Prefs.autoUpdateLists && Blocklists.needsRefresh(this)) {
                runCatching { Blocklists.updateAll(this, onlyStale = true) }
            }
        }.start()
        if (!openTunnel()) {
            stopSelf()
            return
        }
        workers = ThreadPoolExecutor(2, 8, 30, TimeUnit.SECONDS, LinkedBlockingQueue(512), ThreadPoolExecutor.DiscardOldestPolicy())
        startReader()
        _running.value = true
    }

    private fun restartTunnel() {
        val old = tun
        if (!openTunnel()) return
        runCatching { old?.close() } // fait sortir l'ancien lecteur de sa boucle
        reader?.join(1000)
        startReader()
        _running.value = true
    }

    private fun openTunnel(): Boolean {
        val builder = Builder()
            .setSession("Kairoseki")
            .setMtu(1500)
            .addAddress(ADDRESS, 32)
            .addRoute(DNS, 32) // seul le faux serveur DNS est routé ici
            .addDnsServer(DNS)
            .setBlocking(true)
        // Kairoseki lui-même passe à côté (il doit joindre le résolveur et télécharger les listes)
        runCatching { builder.addDisallowedApplication(packageName) }
        for (pkg in Prefs.excludedApps) {
            runCatching { builder.addDisallowedApplication(pkg) }
        }
        builder.setMetered(false)
        val fd = runCatching { builder.establish() }.getOrNull() ?: return false
        tun = fd
        return true
    }

    private fun startReader() {
        val fd = tun ?: return
        val t = Thread({ readLoop(fd) }, "kairoseki-dns")
        reader = t
        t.start()
    }

    private fun readLoop(fd: ParcelFileDescriptor) {
        val input = FileInputStream(fd.fileDescriptor)
        val output = FileOutputStream(fd.fileDescriptor)
        val buf = ByteArray(32767)
        while (!Thread.currentThread().isInterrupted) {
            val n = try { input.read(buf) } catch (_: Exception) { break }
            if (n < 0) break
            if (n == 0) continue
            val q = DnsPacket.parse(buf, n) ?: continue
            val pool = workers ?: break
            runCatching { pool.execute { handle(q, output) } }
        }
    }

    private fun handle(q: DnsQuery, output: FileOutputStream) {
        var blocked = Filter.isBlocked(q.name)
        var answer = if (blocked) DnsPacket.blockedAnswer(q) else Resolver.resolve(q) ?: DnsPacket.failure(q)
        var hidden: String? = null
        if (!blocked && Prefs.cnameCheck) {
            // un traceur peut se cacher derrière un alias : stats.site.com -> traceur.net
            hidden = DnsPacket.cnameTargets(answer).firstOrNull { Filter.isBlocked(it) }
            if (hidden != null) {
                blocked = true
                answer = DnsPacket.blockedAnswer(q)
            }
        }
        val packet = DnsPacket.wrapResponse(q, answer)
        synchronized(output) {
            runCatching { output.write(packet) }
        }
        QueryLog.record(LogEntry(System.currentTimeMillis(), q.name, DnsPacket.typeName(q.qtype), blocked, appFor(q), hidden))
    }

    /** Nom de l'appli à l'origine de la requête (Android 10 et plus). */
    private fun appFor(q: DnsQuery): String? {
        if (!Prefs.logEnabled) return null
        return runCatching {
            val cm = getSystemService(ConnectivityManager::class.java) ?: return null
            val uid = cm.getConnectionOwnerUid(
                OsConstants.IPPROTO_UDP,
                InetSocketAddress(InetAddress.getByAddress(q.srcIp), q.srcPort),
                InetSocketAddress(InetAddress.getByAddress(q.dstIp), q.dstPort),
            )
            if (uid < 0) return null
            appNames.getOrPut(uid) { labelFor(uid) }
        }.getOrNull()
    }

    private fun labelFor(uid: Int): String {
        val pm = packageManager
        val pkg = pm.getPackagesForUid(uid)?.firstOrNull() ?: return if (uid == 1000) "Android" else "Système"
        return runCatching {
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, PackageManager.GET_META_DATA)).toString()
        }.getOrDefault(pkg)
    }

    private fun shutdown() {
        _running.value = false
        runCatching { tun?.close() }
        tun = null
        reader?.interrupt()
        reader = null
        workers?.shutdownNow()
        workers = null
        QueryLog.flush()
    }

    /** L'utilisateur a activé un autre VPN, ou a coupé Kairoseki dans les réglages d'Android. */
    override fun onRevoke() {
        shutdown()
        stopSelf()
        // la protection est toujours voulue : on prévient (et la surveillance retentera plus tard)
        if (Prefs.wanted) Watchdog.alert(this)
    }

    override fun onDestroy() {
        val unexpected = !stopping && Prefs.wanted && _running.value
        shutdown()
        if (unexpected) Watchdog.alert(this)
        super.onDestroy()
    }
}

/** Relance la protection après un redémarrage du téléphone si elle était active. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Prefs.init(context)
        if (Prefs.wanted && VpnService.prepare(context) == null) FilterVpnService.start(context)
    }
}
