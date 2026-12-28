package com.thousandlabs.kairoseki.vpn

/**
 * Lecture et fabrication des paquets IPv4/UDP qui transportent le DNS
 * à l'intérieur du « VPN » local.
 */
class DnsQuery(
    val srcIp: ByteArray,
    val dstIp: ByteArray,
    val srcPort: Int,
    val dstPort: Int,
    /** Le message DNS brut (sans les en-têtes IP et UDP). */
    val payload: ByteArray,
    val name: String,
    val qtype: Int,
    /** Fin de la section « question » dans le message DNS. */
    val questionEnd: Int,
)

object DnsPacket {

    const val TYPE_A = 1
    const val TYPE_AAAA = 28

    /** Renvoie la requête DNS contenue dans le paquet, ou null si ce n'en est pas une. */
    fun parse(packet: ByteArray, length: Int): DnsQuery? {
        if (length < 20) return null
        val version = (packet[0].toInt() ushr 4) and 0xF
        if (version != 4) return null
        val ihl = (packet[0].toInt() and 0xF) * 4
        if (ihl < 20 || length < ihl + 8) return null
        if ((packet[9].toInt() and 0xFF) != 17) return null // UDP seulement
        val srcIp = packet.copyOfRange(12, 16)
        val dstIp = packet.copyOfRange(16, 20)
        val srcPort = u16(packet, ihl)
        val dstPort = u16(packet, ihl + 2)
        if (dstPort != 53) return null
        val udpLen = u16(packet, ihl + 4)
        val end = minOf(length, ihl + udpLen)
        val start = ihl + 8
        if (end - start < 12) return null
        val payload = packet.copyOfRange(start, end)
        if (u16(payload, 4) < 1) return null // aucune question
        val (name, pos) = readName(payload, 12) ?: return null
        if (pos + 4 > payload.size) return null
        val qtype = u16(payload, pos)
        return DnsQuery(srcIp, dstIp, srcPort, dstPort, payload, name, qtype, pos + 4)
    }

    /** Nom de la question (sans pointeur de compression, interdit à cet endroit). */
    private fun readName(msg: ByteArray, startPos: Int): Pair<String, Int>? {
        val sb = StringBuilder()
        var pos = startPos
        while (true) {
            if (pos >= msg.size) return null
            val len = msg[pos].toInt() and 0xFF
            if (len == 0) { pos++; break }
            if (len and 0xC0 != 0) return null
            if (pos + 1 + len > msg.size || sb.length > 253) return null
            if (sb.isNotEmpty()) sb.append('.')
            for (i in 1..len) sb.append((msg[pos + i].toInt() and 0xFF).toChar())
            pos += 1 + len
        }
        return sb.toString().lowercase() to pos
    }

    /**
     * Réponse pour un domaine bloqué : 0.0.0.0 (ou ::) pour les adresses,
     * réponse vide pour les autres types. L'appli croit que le site n'existe pas et passe à la suite.
     */
    fun blockedAnswer(q: DnsQuery): ByteArray {
        val question = q.payload.copyOfRange(12, q.questionEnd)
        val withAddress = q.qtype == TYPE_A || q.qtype == TYPE_AAAA
        val rdLen = if (q.qtype == TYPE_A) 4 else 16
        val answerLen = if (withAddress) 12 + rdLen else 0
        val out = ByteArray(12 + question.size + answerLen)
        out[0] = q.payload[0]; out[1] = q.payload[1] // même identifiant
        val rd = q.payload[2].toInt() and 0x01
        out[2] = (0x80 or rd).toByte() // réponse, récursion demandée recopiée
        out[3] = 0x80.toByte() // récursion disponible, aucun code d'erreur
        out[5] = 1 // une question
        out[7] = (if (withAddress) 1 else 0).toByte()
        System.arraycopy(question, 0, out, 12, question.size)
        if (withAddress) {
            var p = 12 + question.size
            out[p++] = 0xC0.toByte(); out[p++] = 0x0C // pointeur vers le nom de la question
            out[p++] = 0; out[p++] = q.qtype.toByte()
            out[p++] = 0; out[p++] = 1 // classe IN
            out[p++] = 0; out[p++] = 0; out[p++] = 0; out[p++] = 60 // durée de vie 60 s
            out[p++] = 0; out[p] = rdLen.toByte() // l'adresse reste à zéro
        }
        return out
    }

    /** Réponse d'échec (SERVFAIL) quand aucun résolveur ne répond. */
    fun failure(q: DnsQuery): ByteArray {
        val out = q.payload.copyOfRange(0, q.questionEnd)
        out[2] = (0x80 or (q.payload[2].toInt() and 0x01)).toByte()
        out[3] = 0x82.toByte()
        out[4] = 0; out[5] = 1
        for (i in 6 until 12) out[i] = 0
        return out
    }

    /** Durée de vie la plus courte parmi les réponses, pour le cache (entre 30 s et 1 h). */
    fun minTtl(msg: ByteArray): Int {
        return runCatching {
            val qd = u16(msg, 4)
            val an = u16(msg, 6)
            if (an == 0) return 60
            var pos = 12
            repeat(qd) { pos = skipName(msg, pos) + 4 }
            var min = Int.MAX_VALUE
            repeat(an) {
                pos = skipName(msg, pos)
                val ttl = ((msg[pos + 4].toInt() and 0xFF) shl 24) or ((msg[pos + 5].toInt() and 0xFF) shl 16) or
                    ((msg[pos + 6].toInt() and 0xFF) shl 8) or (msg[pos + 7].toInt() and 0xFF)
                if (ttl in 0 until min) min = ttl
                pos += 10 + u16(msg, pos + 8)
            }
            min.coerceIn(30, 3600)
        }.getOrDefault(60)
    }

    /** Noms vers lesquels pointent les alias (CNAME) de la réponse. */
    fun cnameTargets(msg: ByteArray): List<String> = runCatching {
        val qd = u16(msg, 4)
        val an = u16(msg, 6)
        var pos = 12
        repeat(qd) { pos = skipName(msg, pos) + 4 }
        val out = mutableListOf<String>()
        repeat(an) {
            pos = skipName(msg, pos)
            val type = u16(msg, pos)
            val rdLen = u16(msg, pos + 8)
            if (type == 5) out += readCompressed(msg, pos + 10)
            pos += 10 + rdLen
        }
        out
    }.getOrDefault(emptyList())

    /** Lit un nom qui peut utiliser la compression (pointeurs vers un nom déjà écrit). */
    private fun readCompressed(msg: ByteArray, start: Int): String {
        val sb = StringBuilder()
        var pos = start
        var jumps = 0
        while (jumps < 20) {
            val len = msg[pos].toInt() and 0xFF
            if (len == 0) break
            if (len and 0xC0 == 0xC0) {
                pos = ((len and 0x3F) shl 8) or (msg[pos + 1].toInt() and 0xFF)
                jumps++
                continue
            }
            if (sb.isNotEmpty()) sb.append('.')
            for (i in 1..len) sb.append((msg[pos + i].toInt() and 0xFF).toChar())
            pos += 1 + len
        }
        return sb.toString().lowercase()
    }

    fun rcode(msg: ByteArray): Int = if (msg.size > 3) msg[3].toInt() and 0x0F else 2

    private fun skipName(msg: ByteArray, start: Int): Int {
        var pos = start
        while (true) {
            val len = msg[pos].toInt() and 0xFF
            if (len == 0) return pos + 1
            if (len and 0xC0 == 0xC0) return pos + 2
            pos += 1 + len
        }
    }

    /** Emballe une réponse DNS dans un paquet IPv4/UDP qui repart vers l'appli. */
    fun wrapResponse(q: DnsQuery, dns: ByteArray): ByteArray {
        val total = 20 + 8 + dns.size
        val p = ByteArray(total)
        p[0] = 0x45
        p[2] = (total ushr 8).toByte(); p[3] = total.toByte()
        p[6] = 0x40 // ne pas fragmenter
        p[8] = 64 // durée de vie IP
        p[9] = 17 // UDP
        System.arraycopy(q.dstIp, 0, p, 12, 4) // l'adresse du faux serveur DNS
        System.arraycopy(q.srcIp, 0, p, 16, 4) // vers l'appli qui a demandé
        val sum = checksum(p, 0, 20)
        p[10] = (sum ushr 8).toByte(); p[11] = sum.toByte()
        p[20] = (q.dstPort ushr 8).toByte(); p[21] = q.dstPort.toByte()
        p[22] = (q.srcPort ushr 8).toByte(); p[23] = q.srcPort.toByte()
        val udpLen = 8 + dns.size
        p[24] = (udpLen ushr 8).toByte(); p[25] = udpLen.toByte()
        // somme de contrôle UDP à 0 : autorisée en IPv4
        System.arraycopy(dns, 0, p, 28, dns.size)
        return p
    }

    private fun checksum(buf: ByteArray, off: Int, len: Int): Int {
        var sum = 0L
        var i = off
        while (i < off + len - 1) {
            sum += ((buf[i].toInt() and 0xFF) shl 8) or (buf[i + 1].toInt() and 0xFF)
            i += 2
        }
        if (len % 2 == 1) sum += (buf[off + len - 1].toInt() and 0xFF) shl 8
        while (sum ushr 16 != 0L) sum = (sum and 0xFFFF) + (sum ushr 16)
        return sum.inv().toInt() and 0xFFFF
    }

    private fun u16(b: ByteArray, off: Int): Int = ((b[off].toInt() and 0xFF) shl 8) or (b[off + 1].toInt() and 0xFF)

    fun typeName(t: Int): String = when (t) {
        1 -> "A"; 28 -> "AAAA"; 5 -> "CNAME"; 65 -> "HTTPS"; 64 -> "SVCB"; 15 -> "MX"; 16 -> "TXT"; 12 -> "PTR"; 33 -> "SRV"
        else -> t.toString()
    }
}
