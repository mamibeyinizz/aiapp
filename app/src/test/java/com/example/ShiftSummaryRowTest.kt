package com.example

import com.example.utils.ShiftDateTimeUtils
import com.google.firebase.Timestamp
import java.util.Date
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** Çağrılar vardiya özet satırı: dakika çözünürlüğü, saniye yok; Vardiyam sayacı (saniyeli) değişmez. */
class ShiftSummaryRowTest {
    private val now = 1_800_000_000_000L
    private fun start(msAgo: Long) = Timestamp(Date(now - msAgo))
    private fun row(msAgo: Long, brk: Boolean = false) = ShiftDateTimeUtils.shiftCardLabel(start(msAgo), brk, now).text

    @Test fun dakikaCozunurlugu() {
        assertEquals("Vardiya açık · 0 dk", row(45_000))
        assertEquals("Vardiya açık · 4 dk", row(4 * 60_000L + 59_000))
        assertEquals("Vardiya açık · 59 dk", row(59 * 60_000L + 59_000))
    }

    @Test fun saatVeDakika() {
        assertEquals("Vardiya açık · 1 sa", row(60 * 60_000L))
        assertEquals("Vardiya açık · 1 sa 12 dk", row((72 * 60_000L) + 37_000))
        assertEquals("Vardiya açık · 2 sa 5 dk", row(125 * 60_000L))
    }

    @Test fun satirdaSaniyeYok() {
        val t = row(1 * 3600_000L + 12 * 60_000L + 37_000)
        assertFalse("saniye/saniye birimi görünmemeli: $t", t.contains("saniye") || Regex("\\d+ sn").containsMatchIn(t))
        assertEquals("Vardiya açık · 1 sa 12 dk", t)
    }

    @Test fun molaSatiri() {
        assertEquals("Molada · 4 dk", row(4 * 60_000L + 10_000, brk = true))
        assertEquals("Molada · 34 dk · uzun mola", row(34 * 60_000L, brk = true))
        assertEquals("Molada · 1 sa 5 dk · uzun mola", row(65 * 60_000L, brk = true))
    }

    @Test fun vardiyamSayaciSaniyeliKalir() {
        // Vardiyam büyük sayacı formatDurationDetailed kullanır (değişmedi)
        assertEquals("1 saat 12 dakika 37 saniye", ShiftDateTimeUtils.formatDurationDetailed(3600_000L + 12 * 60_000L + 37_000))
        assertEquals("23 saniye", ShiftDateTimeUtils.formatDurationDetailed(23_000))
    }
}
