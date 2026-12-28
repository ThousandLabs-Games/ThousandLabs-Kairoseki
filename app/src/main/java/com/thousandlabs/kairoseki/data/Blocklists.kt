package com.thousandlabs.kairoseki.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Une liste de blocage publique, téléchargée directement depuis sa source. */
data class ListSource(
    val id: String,
    val name: String,
    val description: String,
    val url: String,
    val defaultOn: Boolean = true,
)

object Blocklists {

    val sources = listOf(
        ListSource(
            "adguard", "Filtre DNS AdGuard",
            "La liste utilisée par AdGuard DNS : publicités et pistage.",
            "https://adguardteam.github.io/AdGuardSDNSFilter/Filters/filter.txt",
        ),
        ListSource(
            "hagezi_pro", "HaGeZi Pro",
            "Publicités, pistage, télémétrie des applis et des téléphones.",
            "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/wildcard/pro-onlydomains.txt",
        ),
        ListSource(
            "hagezi_popup", "HaGeZi Pop-ups",
            "Pop-ups publicitaires et redirections forcées vers d'autres sites.",
            "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/wildcard/popupads-onlydomains.txt",
        ),
        ListSource(
            "hagezi_doh", "HaGeZi Contournements",
            "Empêche les applis et navigateurs d'utiliser leur propre DNS chiffré pour échapper au filtre.",
            "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/wildcard/doh-onlydomains.txt",
        ),
        ListSource(
            "hagezi_tif", "HaGeZi Menaces",
            "Arnaques, hameçonnage, faux sites et logiciels malveillants.",
            "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/wildcard/tif.mini-onlydomains.txt",
        ),
    )

    sealed interface UpdateState {
        data object Idle : UpdateState
        data class Running(val current: String, val done: Int, val total: Int) : UpdateState
        data class Finished(val ok: Int, val failed: List<String>) : UpdateState
    }

    private val _update = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val update: StateFlow<UpdateState> = _update.asStateFlow()

    private const val WEEK_MS = 7L * 24 * 3600 * 1000

    private fun dir(context: Context) = File(context.filesDir, "lists").apply { mkdirs() }
    private fun blockFile(context: Context, id: String) = File(dir(context), "$id.block")
    private fun allowFile(context: Context, id: String) = File(dir(context), "$id.allow")

    fun isEnabled(src: ListSource) = Prefs.listEnabled(src.id, src.defaultOn)

    fun hasAnyList(context: Context): Boolean =
        sources.any { isEnabled(it) && blockFile(context, it.id).exists() }

    fun needsRefresh(context: Context): Boolean {
        val now = System.currentTimeMillis()
        return sources.any { isEnabled(it) && (!blockFile(context, it.id).exists() || now - Prefs.listUpdated(it.id) > WEEK_MS) }
    }

    /**
     * Télécharge et compile toutes les listes activées (à appeler hors du fil principal).
     * Une liste qui échoue garde sa version précédente : la protection ne s'arrête jamais.
     */
    @Synchronized
    fun updateAll(context: Context, onlyStale: Boolean = false) {
        val app = context.applicationContext
        val now = System.currentTimeMillis()
        val todo = sources.filter { isEnabled(it) }
            .filter { !onlyStale || !blockFile(app, it.id).exists() || now - Prefs.listUpdated(it.id) > WEEK_MS }
        if (todo.isEmpty()) {
            _update.value = UpdateState.Finished(0, emptyList())
            return
        }
        val failed = mutableListOf<String>()
        var ok = 0
        todo.forEachIndexed { i, src ->
            _update.value = UpdateState.Running(src.name, i, todo.size)
            runCatching { download(app, src) }
                .onSuccess { ok++ }
                .onFailure { failed += src.name }
        }
        Filter.reload(app)
        _update.value = UpdateState.Finished(ok, failed)
    }

    private fun download(context: Context, src: ListSource) {
        val conn = (URL(src.url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000
            readTimeout = 30000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Kairoseki")
        }
        val block = LongList(1 shl 16)
        val allow = LongList(256)
        try {
            if (conn.responseCode !in 200..299) error("HTTP ${conn.responseCode}")
            conn.inputStream.bufferedReader().useLines { lines ->
                lines.forEach { line -> parseLine(line, block, allow) }
            }
        } finally {
            conn.disconnect()
        }
        if (block.size < 100) error("Liste vide ou illisible")
        val blockArr = block.sortedUnique()
        val allowArr = allow.sortedUnique()
        writeArray(blockFile(context, src.id), blockArr)
        writeArray(allowFile(context, src.id), allowArr)
        Prefs.setListMeta(src.id, blockArr.size, System.currentTimeMillis())
    }

    /** Comprend les formats courants : « ||domaine^ », « @@||domaine^ », « 0.0.0.0 domaine », « domaine ». */
    internal fun parseLine(raw: String, block: LongList, allow: LongList) {
        val line = raw.trim()
        if (line.isEmpty() || line[0] == '!' || line[0] == '#' || line[0] == '[') return
        if (line.startsWith("@@||")) {
            val d = adblockDomain(line.substring(4)) ?: return
            allow.add(DomainHash.of(d))
            return
        }
        if (line.startsWith("||")) {
            val d = adblockDomain(line.substring(2)) ?: return
            block.add(DomainHash.of(d))
            return
        }
        val token = line.split(' ', '\t').filter { it.isNotEmpty() }.let { parts ->
            when {
                parts.size >= 2 && (parts[0] == "0.0.0.0" || parts[0] == "127.0.0.1" || parts[0] == "::") -> parts[1]
                parts.size == 1 -> parts[0]
                else -> return
            }
        }
        val d = cleanDomain(token) ?: return
        if (d == "localhost" || d == "0.0.0.0") return
        block.add(DomainHash.of(d))
    }

    /** « domaine^ » sans option ni joker, sinon la règle ne concerne pas le DNS. */
    private fun adblockDomain(rest: String): String? {
        if (rest.contains('$') || rest.contains('/') || rest.contains('*')) return null
        val end = rest.indexOf('^')
        if (end <= 0 || rest.length > end + 2) return null
        return cleanDomain(rest.substring(0, end))
    }

    private fun cleanDomain(s: String): String? {
        val d = s.lowercase().trimEnd('.')
        if (d.isEmpty() || d.length > 253 || d.contains("..") || d[0] == '.' || d[0] == '-') return null
        for (c in d) if (!(c in 'a'..'z' || c in '0'..'9' || c == '.' || c == '-' || c == '_')) return null
        return d
    }

    private fun writeArray(target: File, arr: LongArray) {
        val tmp = File(target.parentFile, target.name + ".tmp")
        DataOutputStream(tmp.outputStream().buffered(1 shl 16)).use { out ->
            out.writeInt(arr.size)
            for (v in arr) out.writeLong(v)
        }
        if (!tmp.renameTo(target)) {
            target.delete()
            tmp.renameTo(target)
        }
    }

    internal fun readArray(file: File): LongArray {
        if (!file.exists()) return LongArray(0)
        return runCatching {
            DataInputStream(file.inputStream().buffered(1 shl 16)).use { input ->
                val n = input.readInt()
                LongArray(n) { input.readLong() }
            }
        }.getOrDefault(LongArray(0))
    }

    internal fun loadEnabled(context: Context): Pair<List<LongArray>, List<LongArray>> {
        val blocks = mutableListOf<LongArray>()
        val allows = mutableListOf<LongArray>()
        for (src in sources) {
            if (!isEnabled(src)) continue
            blocks += readArray(blockFile(context, src.id))
            allows += readArray(allowFile(context, src.id))
        }
        return blocks to allows
    }
}

/** Empreinte 64 bits d'un nom de domaine : 8 octets par domaine au lieu d'une chaîne entière. */
object DomainHash {
    fun of(domain: String): Long = of(domain, 0, domain.length)

    fun of(s: String, start: Int, end: Int): Long {
        var h = -0x340d631b7bdddcdbL // FNV-1a 64 bits
        for (i in start until end) {
            var c = s[i]
            if (c in 'A'..'Z') c += 32
            h = h xor c.code.toLong()
            h *= 0x100000001b3L
        }
        return h
    }
}

/** Tableau de Long extensible, sans emballer chaque valeur. */
class LongList(initial: Int) {
    companion object { const val MAX = 3_000_000 }
    private var data = LongArray(maxOf(initial, 16))
    var size = 0
        private set

    fun add(v: Long) {
        if (size >= MAX) error("Liste trop grande")
        if (size == data.size) data = data.copyOf(data.size * 2)
        data[size++] = v
    }

    fun sortedUnique(): LongArray {
        val arr = data.copyOf(size)
        arr.sort()
        if (arr.isEmpty()) return arr
        var w = 1
        for (i in 1 until arr.size) if (arr[i] != arr[w - 1]) arr[w++] = arr[i]
        return arr.copyOf(w)
    }
}

/** Décide si un domaine est bloqué. Vos règles passent avant les listes. */
object Filter {
    @Volatile private var blocks: List<LongArray> = emptyList()
    @Volatile private var allows: List<LongArray> = emptyList()
    @Volatile private var userBlock: Set<String> = emptySet()
    @Volatile private var userAllow: Set<String> = emptySet()

    @Volatile var domainCount: Int = 0
        private set

    /** Pour les tests automatiques uniquement. */
    internal fun setForTest(b: List<LongArray>, a: List<LongArray>, ub: Set<String>, ua: Set<String>, pause: Long = 0L) {
        blocks = b; allows = a; userBlock = ub; userAllow = ua; pauseUntil = pause
    }

    fun reload(context: Context) {
        val (b, a) = Blocklists.loadEnabled(context)
        blocks = b
        allows = a
        domainCount = b.sumOf { it.size }
        reloadUserRules()
    }

    fun reloadUserRules() {
        pauseUntil = Prefs.pauseUntil
        userBlock = Prefs.userBlocked
        userAllow = Prefs.userAllowed
    }

    /** Vérifie le domaine et chacun de ses domaines parents (pub.exemple.com, exemple.com, com). */
    @Volatile var pauseUntil: Long = 0L

    fun isPaused(): Boolean = System.currentTimeMillis() < pauseUntil

    fun isBlocked(domain: String): Boolean {
        if (isPaused()) return false
        val d = domain.lowercase().trimEnd('.')
        if (d.isEmpty()) return false
        val ub = userBlock
        val ua = userAllow
        if (ua.isNotEmpty() && suffixes(d).any { it in ua }) return false
        if (ub.isNotEmpty() && suffixes(d).any { it in ub }) return true
        val bl = blocks
        if (bl.isEmpty()) return false
        val al = allows
        var start = 0
        var listed = false
        while (true) {
            val h = DomainHash.of(d, start, d.length)
            if (al.any { it.isNotEmpty() && java.util.Arrays.binarySearch(it, h) >= 0 }) return false
            if (!listed && bl.any { java.util.Arrays.binarySearch(it, h) >= 0 }) listed = true
            val dot = d.indexOf('.', start)
            if (dot < 0) break
            start = dot + 1
        }
        return listed
    }

    private fun suffixes(d: String): Sequence<String> = sequence {
        var start = 0
        while (true) {
            yield(d.substring(start))
            val dot = d.indexOf('.', start)
            if (dot < 0) break
            start = dot + 1
        }
    }
}
