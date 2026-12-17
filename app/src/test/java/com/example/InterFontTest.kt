package com.example

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer

/**
 * Gömülü Inter alt kümelerinin (res/font) Türkçe ve para birimi glifleri ile "tnum/kern/calt"
 * özelliklerini koruduğunu doğrular. Saf JVM: sfnt/cmap/GSUB/GPOS ikili ayrıştırması (fontTools gerekmez).
 */
class InterFontTest {
    private val files = listOf("inter_regular.ttf", "inter_semibold.ttf", "inter_bold.ttf")
    private fun load(name: String): ByteBuffer =
        ByteBuffer.wrap(File("src/main/res/font/$name").readBytes())

    private fun table(b: ByteBuffer, tag: String): Int {
        val n = b.getShort(4).toInt() and 0xFFFF
        for (i in 0 until n) {
            val rec = 12 + i * 16
            val t = String(ByteArray(4) { b.get(rec + it) }, Charsets.US_ASCII)
            if (t == tag) return b.getInt(rec + 8)
        }
        error("tablo yok: $tag")
    }

    private fun u16(b: ByteBuffer, o: Int) = b.getShort(o).toInt() and 0xFFFF

    /** cmap format 4 (BMP) ile kod noktasının glifi var mı (gid != 0). */
    private fun hasGlyph(b: ByteBuffer, cp: Int): Boolean {
        val cmap = table(b, "cmap")
        val n = u16(b, cmap + 2)
        var sub = -1
        for (i in 0 until n) {
            val rec = cmap + 4 + i * 8
            if (u16(b, rec) == 3 && u16(b, rec + 2) == 1) sub = cmap + b.getInt(rec + 4)
        }
        check(sub >= 0 && u16(b, sub) == 4) { "format 4 (3,1) cmap bulunamadı" }
        val segX2 = u16(b, sub + 6)
        val endO = sub + 14
        val startO = endO + segX2 + 2
        val deltaO = startO + segX2
        val rangeO = deltaO + segX2
        for (s in 0 until segX2 / 2) {
            if (cp <= u16(b, endO + 2 * s)) {
                val start = u16(b, startO + 2 * s)
                if (cp < start) return false
                val delta = u16(b, deltaO + 2 * s)
                val ro = u16(b, rangeO + 2 * s)
                if (ro == 0) return ((cp + delta) and 0xFFFF) != 0
                val g = u16(b, rangeO + 2 * s + ro + 2 * (cp - start))
                return g != 0 && ((g + delta) and 0xFFFF) != 0
            }
        }
        return false
    }

    private fun features(b: ByteBuffer, tab: String): Set<String> {
        val t = table(b, tab)
        val fl = t + u16(b, t + 6)
        val count = u16(b, fl)
        return (0 until count).map { i ->
            String(ByteArray(4) { b.get(fl + 2 + i * 6 + it) }, Charsets.US_ASCII)
        }.toSet()
    }

    @Test fun turkceHarflerParaBirimleriVeRakamlarVar() {
        val sample = "ABCÇDEFGĞHIİJKLMNOÖPRSŞTUÜVYZ" + "abcçdefgğhıijklmnoöprsştuüvyz" + "QWXqwx" +
            "₺€$" + "0123456789" + "–—•→·" + " .,:;!?()/%+-"
        for (f in files) {
            val b = load(f)
            val missing = sample.filter { !hasGlyph(b, it.code) }
            assertTrue("$f eksik glifler: '$missing'", missing.isEmpty())
        }
    }

    @Test fun uiSembolleriVar() {
        // ✓ (U+2713) ve ✗ (U+2717) Inter kaynağında var; ✕ (U+2715) yok -> Icon ile çiziliyor.
        val sample = "✓✗•—–…"
        for (f in files) {
            val b = load(f)
            val missing = sample.filter { !hasGlyph(b, it.code) }
            assertTrue("$f eksik UI sembolleri: '$missing'", missing.isEmpty())
        }
    }

    @Test fun tnumKernCaltKorunmus() {
        for (f in files) {
            val b = load(f)
            val gsub = features(b, "GSUB")
            assertTrue("$f: tnum yok ($gsub)", "tnum" in gsub)
            assertTrue("$f: calt yok ($gsub)", "calt" in gsub)
            assertTrue("$f: kern yok", "kern" in features(b, "GPOS"))
        }
    }

    @Test fun altKumeBoyutButcesi() {
        val total = files.sumOf { File("src/main/res/font/$it").length() }
        assertTrue("Inter toplam boyutu $total B; hedef <= 340000 (önceki 676596 B'ın yarısı)", total <= 340_000)
    }
}
