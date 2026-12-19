package com.example

import androidx.compose.ui.graphics.Color
import com.example.ui.theme.*
import kotlin.math.pow
import org.junit.Assert.assertTrue
import org.junit.Test

/** WCAG AA (4.5:1) — metin renkleri koyu yüzeylerde okunur olmalı. */
class ContrastTest {
    private fun lin(c: Float): Double { val v = c.toDouble(); return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4) }
    private fun lum(c: Color) = 0.2126 * lin(c.red) + 0.7152 * lin(c.green) + 0.0722 * lin(c.blue)
    private fun ratio(a: Color, b: Color): Double { val l1 = lum(a); val l2 = lum(b); return (maxOf(l1, l2) + 0.05) / (minOf(l1, l2) + 0.05) }

    @Test fun status_texts_pass_aa_on_surfaces() {
        for (bg in listOf(DarkSurface, DarkBg)) {
            for ((name, fg) in listOf("green" to StatusGreenText, "red" to StatusRedText, "amber" to StatusAmber, "muted" to TextSecondary)) {
                val r = ratio(fg, bg)
                assertTrue("$name on $bg = $r", r >= 4.5)
            }
        }
    }

    @Test fun `durum rozetleri AA`() {
        // Hazır rozeti: koyu metin açık yeşil zeminde; iptal: açık metin kırmızı zeminde; uyarı şeridi: kırmızıda açık metin.
        assertTrue(ratio(DarkBg, StatusGreenText) >= 4.5)
        assertTrue(ratio(BrandOffWhite, StatusRed) >= 4.5)
        assertTrue(ratio(DarkBg, StatusAmber) >= 4.5)
        assertTrue(ratio(DarkBg, BrandGold) >= 4.5)
    }
}
