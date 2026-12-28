package com.thousandlabs.kairoseki.vpn

import com.thousandlabs.kairoseki.data.Prefs
import com.thousandlabs.kairoseki.data.Upstream
import java.io.ByteArrayOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL

/**
 * Envoie les requêtes autorisées au résolveur chiffré choisi (DNS over HTTPS).
 * Si le résolveur chiffré ne répond pas, on tente le même service en clair
 * pour que le téléphone ne se retrouve jamais « sans Internet ».
 * Un petit cache évite de redemander sans cesse les mêmes adresses.
 */
object Resolver {

    private class Cached(val data: ByteArray, val expires: Long)

    private const val CACHE_MAX = 2000
    private val cache = object : LinkedHashMap<String, Cached>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Cached>?): Boolean = size > CACHE_MAX
    }

    /** Nombre de réponses obtenues sans chiffrement depuis le démarrage (réseau qui bloque les services chiffrés). */
    @Volatile var plainUses = 0
        private set

    fun clearCache() = synchronized(cache) { cache.clear() }

    /** Renvoie la réponse DNS (avec l'identifiant de la question), ou null si tout a échoué. */
    fun resolve(q: DnsQuery): ByteArray? {
        val key = q.name + "|" + q.qtype
        val now = System.currentTimeMillis()
        synchronized(cache) {
            val hit = cache[key]
            if (hit != null && hit.expires > now) return withId(hit.data, q.payload)
        }
        val up = Prefs.upstream
        // d'abord le service choisi, puis un second service chiffré, et le DNS en clair seulement en dernier recours
        val second = if (up == Upstream.CLOUDFLARE) Upstream.QUAD9 else Upstream.CLOUDFLARE
        val answer = runCatching { doh(Prefs.dohFor(up), q.payload) }.getOrNull()
            ?: runCatching { doh(second.dohUrl, q.payload) }.getOrNull()
            ?: (if (Prefs.plainFallback) runCatching { udp(up.fallbackIp, q.payload) }.getOrNull()?.also { plainUses++ } else null)
            ?: return null
        val rcode = DnsPacket.rcode(answer)
        if (rcode == 0 || rcode == 3) { // réponse normale ou « domaine inexistant »
            val ttl = DnsPacket.minTtl(answer)
            synchronized(cache) { cache[key] = Cached(answer, now + ttl * 1000L) }
        }
        return withId(answer, q.payload)
    }

    private fun withId(answer: ByteArray, query: ByteArray): ByteArray {
        val out = answer.copyOf()
        out[0] = query[0]
        out[1] = query[1]
        return out
    }

    private fun doh(url: String, query: ByteArray): ByteArray {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 3500
            readTimeout = 3500
            requestMethod = "POST"
            doOutput = true
            useCaches = false
            setRequestProperty("Content-Type", "application/dns-message")
            setRequestProperty("Accept", "application/dns-message")
        }
        try {
            conn.outputStream.use { it.write(query) }
            if (conn.responseCode != 200) error("HTTP ${conn.responseCode}")
            val out = ByteArrayOutputStream(512)
            conn.inputStream.use { it.copyTo(out) }
            val bytes = out.toByteArray()
            if (bytes.size < 12) error("Réponse trop courte")
            return bytes
        } catch (e: Exception) {
            conn.disconnect() // connexion abîmée : on ne la réutilise pas
            throw e
        }
    }

    private fun udp(ip: String, query: ByteArray): ByteArray {
        DatagramSocket().use { socket ->
            socket.soTimeout = 2500
            val target = InetAddress.getByName(ip)
            socket.send(DatagramPacket(query, query.size, target, 53))
            val buf = ByteArray(4096)
            val packet = DatagramPacket(buf, buf.size)
            socket.receive(packet)
            if (packet.length < 12) error("Réponse trop courte")
            return buf.copyOf(packet.length)
        }
    }
}
