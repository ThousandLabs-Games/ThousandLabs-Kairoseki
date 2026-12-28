package com.thousandlabs.kairoseki.data

import org.json.JSONArray
import org.json.JSONObject

/** Sauvegarde de vos règles et réglages dans un petit fichier, pour les retrouver après une réinstallation. */
object Backup {
    fun export(): String = JSONObject().apply {
        put("app", "Kairoseki")
        put("version", 1)
        put("blocked", JSONArray(Prefs.userBlocked.sorted()))
        put("allowed", JSONArray(Prefs.userAllowed.sorted()))
        put("excluded_apps", JSONArray(Prefs.excludedApps.sorted()))
        put("upstream", Prefs.upstream.id)
        put("custom_doh", Prefs.customDoh)
        put("log", Prefs.logEnabled)
        put("alert", Prefs.alertEnabled)
        put("cname", Prefs.cnameCheck)
        put("lists", JSONObject().apply { Blocklists.sources.forEach { put(it.id, Blocklists.isEnabled(it)) } })
    }.toString(2)

    /** Renvoie le nombre de règles importées, ou lève une erreur si le fichier n'est pas une sauvegarde Kairoseki. */
    fun import(text: String): Int {
        require(text.length <= 1_000_000) { "Fichier trop gros pour une sauvegarde Kairoseki." }
        val o = JSONObject(text)
        require(o.optString("app") == "Kairoseki") { "Ce fichier n'est pas une sauvegarde Kairoseki." }
        fun set(key: String): Set<String> {
            val a = o.optJSONArray(key) ?: return emptySet()
            return (0 until a.length()).mapNotNull { normalizeDomain(a.optString(it)) ?: a.optString(it).takeIf { s -> s.isNotBlank() && key == "excluded_apps" } }.toSet()
        }
        val blocked = set("blocked")
        val allowed = set("allowed")
        Prefs.userBlocked = Prefs.userBlocked + blocked
        Prefs.userAllowed = Prefs.userAllowed + allowed
        Prefs.excludedApps = Prefs.excludedApps + set("excluded_apps")
        if (o.has("custom_doh")) Prefs.customDoh = normalizeDoh(o.optString("custom_doh")) ?: ""
        if (o.has("upstream")) Prefs.upstream = Upstream.from(o.optString("upstream"))
        if (o.has("log")) Prefs.logEnabled = o.optBoolean("log", true)
        if (o.has("alert")) Prefs.alertEnabled = o.optBoolean("alert", true)
        if (o.has("cname")) Prefs.cnameCheck = o.optBoolean("cname", true)
        o.optJSONObject("lists")?.let { l -> Blocklists.sources.forEach { if (l.has(it.id)) Prefs.setListEnabled(it.id, l.optBoolean(it.id)) } }
        return blocked.size + allowed.size
    }
}
