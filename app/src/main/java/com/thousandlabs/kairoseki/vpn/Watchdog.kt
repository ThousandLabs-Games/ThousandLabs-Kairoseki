package com.thousandlabs.kairoseki.vpn

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.SystemClock
import com.thousandlabs.kairoseki.R
import com.thousandlabs.kairoseki.data.Prefs
import com.thousandlabs.kairoseki.ui.MainActivity

/**
 * Surveille que la protection reste allumée.
 * Si elle s'arrête sans que vous l'ayez coupée (téléphone qui ferme l'appli, autre VPN, mise à jour…),
 * Kairoseki tente de la relancer et vous prévient par une notification.
 */
object Watchdog {
    private const val CHANNEL = "kairoseki_alert"
    private const val NOTIF_ID = 42
    const val EXTRA_RESTART = "kairoseki_restart"
    private const val INTERVAL = 15 * 60 * 1000L

    /** Vérification toutes les 15 minutes environ (économe en batterie). */
    fun schedule(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(
            context, 7, Intent(context, WatchdogReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        am.setInexactRepeating(AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + INTERVAL, INTERVAL, pi)
    }

    /** À appeler quand la protection s'est arrêtée alors qu'elle devait rester active. */
    fun check(context: Context) {
        Prefs.init(context)
        if (!Prefs.wanted || FilterVpnService.running.value) return
        if (VpnService.prepare(context) == null) FilterVpnService.start(context)
        alert(context)
    }

    fun alert(context: Context) {
        if (!Prefs.alertEnabled) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Protection coupée", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Prévient quand Kairoseki ne bloque plus les publicités."
            },
        )
        val open = Intent(context, MainActivity::class.java)
            .putExtra(EXTRA_RESTART, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pi = PendingIntent.getActivity(context, 3, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = android.app.Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle("Kairoseki est coupé")
            .setContentText("Les publicités ne sont plus bloquées. Touchez pour relancer la protection.")
            .setContentIntent(pi)
            .addAction(android.app.Notification.Action.Builder(null, "Relancer", pi).build())
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(NOTIF_ID, n) }
    }

    fun clearAlert(context: Context) {
        context.getSystemService(NotificationManager::class.java)?.cancel(NOTIF_ID)
    }
}

class WatchdogReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // laisse un instant au service relancé par Android avant de conclure qu'il est coupé
        val pending = goAsync()
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            runCatching { Watchdog.check(context) }
            pending.finish()
        }, 3000)
    }
}
