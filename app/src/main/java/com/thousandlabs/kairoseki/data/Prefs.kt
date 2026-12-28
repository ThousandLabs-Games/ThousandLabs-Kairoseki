package com.thousandlabs.kairoseki.data

import android.content.Context
import android.content.SharedPreferences

/** Résolveurs chiffrés (DNS over HTTPS) vers lesquels partent les requêtes autorisées. */
enum class Upstream(val id: String, val label: String, val detail: String, val dohUrl: String, val fallbackIp: String) {
    QUAD9("quad9", "Quad9", "Suisse, sans historique, bloque aussi les sites dangereux.", "https://dns.quad9.net/dns-query", "9.9.9.9"),
    CLOUDFLARE("cloudflare", "Cloudflare", "Le plus rapide en général, historique effacé sous 24 h.", "https://cloudflare-dns.com/dns-query", "1.1.1.1"),
    MULLVAD("mullvad", "Mullvad", "Suède, aucun historique.", "https://dns.mullvad.net/dns-query", "9.9.9.9"),
    GOOGLE("google", "Google", "Très fiable, mais Google garde des journaux.", "https://dns.google/dns-query", "8.8.8.8"),
    PERSO("perso", "Personnel", "Votre propre service, par exemple Cloudflare Zero Trust : double filtrage.", "", "1.1.1.1");

    companion object {
        fun from(id: String?): Upstream = entries.firstOrNull { it.id == id } ?: QUAD9
    }
}

/** Tous les réglages de Kairoseki, stockés uniquement sur le téléphone. */
object Prefs {
    private lateinit var prefs: SharedPreferences

    fun init(context: Context) {
        if (!::prefs.isInitialized) {
            prefs = context.applicationContext.getSharedPreferences("kairoseki", Context.MODE_PRIVATE)
        }
    }

    /** Protection voulue par l'utilisateur (sert au redémarrage du téléphone). */
    var wanted: Boolean
        get() = prefs.getBoolean("wanted", false)
        set(v) = prefs.edit().putBoolean("wanted", v).apply()

    var upstream: Upstream
        get() = Upstream.from(prefs.getString("upstream", null))
        set(v) = prefs.edit().putString("upstream", v.id).apply()

    /** Adresse DoH du service personnel (vide tant qu'elle n'est pas renseignée). */
    var customDoh: String
        get() = prefs.getString("custom_doh", "") ?: ""
        set(v) = prefs.edit().putString("custom_doh", v).apply()

    /** Adresse DoH réellement utilisée par le service choisi. */
    fun dohFor(u: Upstream): String = if (u == Upstream.PERSO) customDoh.ifEmpty { Upstream.QUAD9.dohUrl } else u.dohUrl

    var logEnabled: Boolean
        get() = prefs.getBoolean("log_enabled", true)
        set(v) = prefs.edit().putBoolean("log_enabled", v).apply()

    var autoUpdateLists: Boolean
        get() = prefs.getBoolean("lists_auto", true)
        set(v) = prefs.edit().putBoolean("lists_auto", v).apply()

    fun listEnabled(id: String, default: Boolean): Boolean = prefs.getBoolean("list_on_$id", default)
    fun setListEnabled(id: String, on: Boolean) = prefs.edit().putBoolean("list_on_$id", on).apply()

    fun listCount(id: String): Int = prefs.getInt("list_count_$id", 0)
    fun listUpdated(id: String): Long = prefs.getLong("list_time_$id", 0L)
    fun setListMeta(id: String, count: Int, time: Long) =
        prefs.edit().putInt("list_count_$id", count).putLong("list_time_$id", time).apply()

    /** Domaines bloqués ou autorisés à la main (priorité sur les listes). */
    var userBlocked: Set<String>
        get() = prefs.getStringSet("user_block", emptySet())?.toSet() ?: emptySet()
        set(v) = prefs.edit().putStringSet("user_block", v.toSet()).apply()

    var userAllowed: Set<String>
        get() = prefs.getStringSet("user_allow", emptySet())?.toSet() ?: emptySet()
        set(v) = prefs.edit().putStringSet("user_allow", v.toSet()).apply()

    /** Notification quand la protection s'arrête sans que vous l'ayez coupée. */
    var alertEnabled: Boolean
        get() = prefs.getBoolean("alert_enabled", true)
        set(v) = prefs.edit().putBoolean("alert_enabled", v).apply()

    /** Vérifie aussi les alias (CNAME) : un traceur caché derrière un domaine autorisé est bloqué. */
    var cnameCheck: Boolean
        get() = prefs.getBoolean("cname_check", true)
        set(v) = prefs.edit().putBoolean("cname_check", v).apply()

    /** Si aucun résolveur chiffré ne répond, utiliser le DNS en clair plutôt que de rester sans Internet. */
    var plainFallback: Boolean
        get() = prefs.getBoolean("plain_fallback", true)
        set(v) = prefs.edit().putBoolean("plain_fallback", v).apply()

    /** Pause du filtrage jusqu'à cette heure (0 = pas de pause). */
    var pauseUntil: Long
        get() = prefs.getLong("pause_until", 0L)
        set(v) = prefs.edit().putLong("pause_until", v).apply()

    /** Applis qui ne passent pas par le filtre (banque, appli qui refuse de fonctionner…). */
    var excludedApps: Set<String>
        get() = prefs.getStringSet("excluded_apps", emptySet())?.toSet() ?: emptySet()
        set(v) = prefs.edit().putStringSet("excluded_apps", v.toSet()).apply()

    // ---- statistiques (jour en cours + total) ----
    fun todayKey(): Int = (System.currentTimeMillis() / 86_400_000L).toInt()

    fun saveStats(day: Int, total: Long, blocked: Long, allTimeBlocked: Long) = prefs.edit()
        .putInt("stats_day", day).putLong("stats_total", total).putLong("stats_blocked", blocked)
        .putLong("stats_all_blocked", allTimeBlocked).apply()

    fun statsDay(): Int = prefs.getInt("stats_day", -1)
    fun statsTotal(): Long = prefs.getLong("stats_total", 0L)
    fun statsBlocked(): Long = prefs.getLong("stats_blocked", 0L)
    fun statsAllBlocked(): Long = prefs.getLong("stats_all_blocked", 0L)

    fun getBool(key: String, default: Boolean) = prefs.getBoolean(key, default)
    fun putBool(key: String, v: Boolean) = prefs.edit().putBoolean(key, v).apply()
    fun getInt(key: String, default: Int) = prefs.getInt(key, default)
    fun putInt(key: String, v: Int) = prefs.edit().putInt(key, v).apply()
}

/** Nettoie un domaine saisi ou collé (adresse complète, majuscules, point final…). */
fun normalizeDomain(raw: String): String? {
    var d = raw.trim().lowercase()
    d = d.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore(':')
    d = d.removePrefix("*.").removePrefix(".").removeSuffix(".")
    if (d.isEmpty() || d.length > 253) return null
    if (!d.all { it.isLetterOrDigit() || it == '.' || it == '-' || it == '_' }) return null
    if (d.contains("..")) return null
    return d
}

/**
 * Accepte une adresse DoH complète (https://hote/chemin) ou un simple nom d'hôte,
 * comme celui que donne Cloudflare pour le « DNS privé » d'Android. Renvoie null si invalide.
 */
fun normalizeDoh(raw: String): String? {
    val t = raw.trim()
    if (t.isEmpty() || t.length > 300 || t.any { it.isWhitespace() || it == '"' || it == '<' || it == '>' }) return null
    val withScheme = when {
        t.startsWith("https://", ignoreCase = true) -> t
        t.contains("://") -> return null
        else -> "https://$t"
    }
    val rest = withScheme.substring(8)
    val host = rest.substringBefore('/').lowercase()
    if (host.contains('@') || host.contains(':')) return null
    val hostOk = host.length in 4..253 && host.contains('.') &&
        host.split('.').all { it.isNotEmpty() && it.length <= 63 && it.all { c -> c.isLetterOrDigit() || c == '-' } && !it.startsWith('-') && !it.endsWith('-') }
    if (!hostOk) return null
    val path = if (rest.contains('/')) "/" + rest.substringAfter('/') else ""
    return "https://" + host + (if (path.isEmpty() || path == "/") "/dns-query" else path)
}
