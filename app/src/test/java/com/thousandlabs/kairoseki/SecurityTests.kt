package com.thousandlabs.kairoseki

import com.thousandlabs.kairoseki.data.Blocklists
import com.thousandlabs.kairoseki.data.DomainHash
import com.thousandlabs.kairoseki.data.Filter
import com.thousandlabs.kairoseki.data.LongList
import com.thousandlabs.kairoseki.data.normalizeDomain
import com.thousandlabs.kairoseki.vpn.DnsPacket
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Attaques rejouées à chaque compilation : paquets piégés, contournements du filtre, listes trompeuses. */
class SecurityTests {

    private fun query(name: String, qtype: Int = 1, srcPort: Int = 40000): ByteArray {
        val qname = name.split('.').flatMap { listOf(it.length.toByte()) + it.toByteArray().toList() } + listOf(0.toByte())
        val dns = byteArrayOf(0x12, 0x34, 0x01, 0x00, 0, 1, 0, 0, 0, 0, 0, 0) + qname.toByteArray() +
            byteArrayOf(0, qtype.toByte(), 0, 1)
        val total = 28 + dns.size
        val p = ByteArray(total)
        p[0] = 0x45; p[2] = (total shr 8).toByte(); p[3] = total.toByte(); p[8] = 64; p[9] = 17
        byteArrayOf(10, 111, 222.toByte(), 1).copyInto(p, 12)
        byteArrayOf(10, 111, 222.toByte(), 2).copyInto(p, 16)
        p[20] = (srcPort shr 8).toByte(); p[21] = srcPort.toByte(); p[23] = 53
        p[24] = ((8 + dns.size) shr 8).toByte(); p[25] = (8 + dns.size).toByte()
        dns.copyInto(p, 28)
        return p
    }

    @Test fun requeteNormaleLueCorrectement() {
        val p = query("pub.exemple.com")
        val q = assertNotNull(DnsPacket.parse(p, p.size)).let { DnsPacket.parse(p, p.size)!! }
        assertEquals("pub.exemple.com", q.name)
        val answer = DnsPacket.blockedAnswer(q)
        val wrapped = DnsPacket.wrapResponse(q, answer)
        assertEquals(28 + answer.size, wrapped.size)
        assertEquals(1, answer[7].toInt()) // une réponse 0.0.0.0
    }

    /** Une appli du téléphone envoie des milliers de paquets aléatoires ou abîmés : rien ne doit planter. */
    @Test fun paquetsPiegesNeFontPasPlanter() {
        val rnd = Random(42)
        val base = query("traceur.exemple.net")
        repeat(300_000) { i ->
            val p = if (i % 3 == 0) ByteArray(rnd.nextInt(0, 600)).also { rnd.nextBytes(it) } else base.copyOf().also {
                repeat(rnd.nextInt(1, 8)) { _ -> it[rnd.nextInt(it.size)] = rnd.nextInt(256).toByte() }
            }
            val q = DnsPacket.parse(p, rnd.nextInt(0, p.size + 1))
            if (q != null) {
                DnsPacket.blockedAnswer(q)
                DnsPacket.failure(q)
                DnsPacket.wrapResponse(q, q.payload)
            }
            // réponses du résolveur abîmées : lues sans planter
            DnsPacket.minTtl(p)
            DnsPacket.cnameTargets(p)
        }
    }

    /** Une réponse avec une boucle de pointeurs de compression ne doit pas bloquer le filtre. */
    @Test fun boucleDeCompressionSansBlocage() {
        val msg = byteArrayOf(0, 0, 0x81.toByte(), 0x80.toByte(), 0, 0, 0, 1, 0, 0, 0, 0,
            0xC0.toByte(), 12, 0, 5, 0, 1, 0, 0, 0, 60, 0, 2, 0xC0.toByte(), 24)
        DnsPacket.cnameTargets(msg)
        DnsPacket.minTtl(msg)
    }

    @Test fun sousDomainesBloquesEtReglesPrioritaires() {
        val block = LongList(16).apply { add(DomainHash.of("ads.net")) }.sortedUnique()
        val allow = LongList(16).apply { add(DomainHash.of("ok.ads.net")) }.sortedUnique()
        Filter.setForTest(listOf(block), listOf(allow), setOf("perso.com"), setOf("ami.ads.net"))
        assertTrue(Filter.isBlocked("x.y.ads.net"))
        assertTrue(Filter.isBlocked("ADS.NET."))
        assertFalse(Filter.isBlocked("ok.ads.net"))
        assertFalse(Filter.isBlocked("ami.ads.net"))
        assertTrue(Filter.isBlocked("www.perso.com"))
        assertFalse(Filter.isBlocked("notads.net")) // un nom qui ressemble ne doit pas être bloqué
        assertFalse(Filter.isBlocked("exemple.com"))
        Filter.setForTest(listOf(block), emptyList(), emptySet(), emptySet(), pause = System.currentTimeMillis() + 60_000)
        assertFalse(Filter.isBlocked("ads.net")) // pause active
        Filter.setForTest(emptyList(), emptyList(), emptySet(), emptySet())
    }

    /** Une liste ne doit pas réussir à glisser des règles qui ne concernent pas le DNS. */
    @Test fun listeTrompeuse() {
        val b = LongList(16); val a = LongList(16)
        listOf("||pub.com^", "||x.com^\$third-party", "||y.com/chemin", "@@||bon.com^", "0.0.0.0 tracker.io", "! commentaire",
            "<script>alert(1)</script>", "../../etc", "evil..com", "  ", "#x", "a b c").forEach { Blocklists.parseLine(it, b, a) }
        val blocked = b.sortedUnique().toSet()
        assertTrue(DomainHash.of("pub.com") in blocked)
        assertTrue(DomainHash.of("tracker.io") in blocked)
        assertFalse(DomainHash.of("x.com") in blocked)
        assertFalse(DomainHash.of("y.com") in blocked)
        assertTrue(DomainHash.of("bon.com") in a.sortedUnique().toSet())
        assertEquals(2, blocked.size)
    }

    @Test fun listeGeanteRefusee() {
        val l = LongList(16)
        var refused = false
        try { repeat(LongList.MAX + 1) { l.add(it.toLong()) } } catch (e: IllegalStateException) { refused = true }
        assertTrue(refused)
    }

    @Test fun saisieDeDomaineNettoyee() {
        assertEquals("exemple.com", normalizeDomain(" https://Exemple.com/page?x=1 "))
        assertNull(normalizeDomain("<img src=x onerror=1>"))
        assertNull(normalizeDomain("a..b"))
        assertNull(normalizeDomain(""))
    }

    @Test fun dohAddressNormalization() {
        assertEquals("https://abc.cloudflare-gateway.com/dns-query", com.thousandlabs.kairoseki.data.normalizeDoh(" abc.cloudflare-gateway.com "))
        assertEquals("https://dns.example.org/q", com.thousandlabs.kairoseki.data.normalizeDoh("https://DNS.example.org/q"))
        listOf("", "http://a.com", "ftp://a.com", "https://user@a.com", "https://a.com:99/x", "a b.com", "localhost", "https://-a.com", "<x>.com")
            .forEach { assertEquals(it, null, com.thousandlabs.kairoseki.data.normalizeDoh(it)) }
    }
}
