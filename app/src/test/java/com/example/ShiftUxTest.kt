package com.example

import com.example.utils.ShiftDateTimeUtils
import com.example.utils.ShiftDateTimeUtils.ShiftSeverity
import com.google.firebase.Timestamp
import java.util.Date
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Uzun vardiya eşikleri, başlık süre biçimi, kısa mola etiketi/sayımı. */
class ShiftUxTest {
    private val now = 1_800_000_000_000L
    private fun ts(msAgo: Long) = Timestamp(Date(now - msAgo))
    private val h = 3_600_000L
    private val min = 60_000L

    @Test fun `vardiya siddeti - 12 sa amber, 16 sa kirmizi, sinirlar dahil`() {
        assertEquals(ShiftSeverity.NORMAL, ShiftDateTimeUtils.shiftSeverity(ts(12 * h - 1), now))
        assertEquals(ShiftSeverity.LONG, ShiftDateTimeUtils.shiftSeverity(ts(12 * h), now))
        assertEquals(ShiftSeverity.LONG, ShiftDateTimeUtils.shiftSeverity(ts(16 * h - 1), now))
        assertEquals(ShiftSeverity.VERY_LONG, ShiftDateTimeUtils.shiftSeverity(ts(16 * h), now))
        assertEquals(ShiftSeverity.VERY_LONG, ShiftDateTimeUtils.shiftSeverity(ts(40 * h), now))
        assertEquals(ShiftSeverity.NORMAL, ShiftDateTimeUtils.shiftSeverity(null, now))
        assertEquals(ShiftSeverity.NORMAL, ShiftDateTimeUtils.shiftSeverity(ts(-5 * h), now))
    }

    @Test fun `uyari mesaji ve kart etiketi uyari rengi`() {
        assertEquals("Vardiya 12 saatten uzun süredir açık — kapatmayı unuttunuz mu?", ShiftDateTimeUtils.LONG_SHIFT_MESSAGE)
        assertFalse(ShiftDateTimeUtils.shiftCardLabel(ts(11 * h), false, now).warning)
        assertTrue(ShiftDateTimeUtils.shiftCardLabel(ts(13 * h), false, now).warning)
        // Mola kartı vardiya şiddetinden etkilenmez.
        assertFalse(ShiftDateTimeUtils.shiftCardLabel(ts(5 * min), true, now).warning)
    }

    @Test fun `baslik suresi saniyesiz, saniye yalniz ilk 1 dk`() {
        assertEquals("21 sa 23 dk", ShiftDateTimeUtils.formatElapsedHeader(21 * h + 23 * min + 37_000))
        assertEquals("1 sa", ShiftDateTimeUtils.formatElapsedHeader(h + 59_000))
        assertEquals("5 dk", ShiftDateTimeUtils.formatElapsedHeader(5 * min + 40_000))
        assertEquals("1 dk", ShiftDateTimeUtils.formatElapsedHeader(60_000))
        // Saniye gösterilmez: ilk dakika "1 dk'dan kısa" (Çağrılar şeridiyle aynı dil).
        assertEquals("1 dk'dan kısa", ShiftDateTimeUtils.formatElapsedHeader(59_999))
        assertEquals("1 dk'dan kısa", ShiftDateTimeUtils.formatElapsedHeader(0))
        assertEquals("21 sa 23 dk", (ShiftDateTimeUtils.liveShiftDuration(ts(21 * h + 23 * min + 37_000), now) as ShiftDateTimeUtils.LiveShiftDuration.Duration).text)
    }

    @Test fun `60 sn den kisa tamamlanmis mola 1 dk dan kisa yazar`() {
        val r = ShiftDateTimeUtils.breakRowText(ts(5_000), ts(0), now)
        assertTrue(r.text, r.text.endsWith("(1 dk'dan kısa)"))
        val exactly = ShiftDateTimeUtils.breakRowText(ts(60_000), ts(0), now)
        assertTrue(exactly.text, exactly.text.endsWith("(1 dakika)"))
        val longer = ShiftDateTimeUtils.breakRowText(ts(5 * min), ts(0), now)
        assertTrue(longer.text, longer.text.endsWith("(5 dakika)"))
        // Devam eden kısa mola canlı süreyi gösterir.
        assertTrue(ShiftDateTimeUtils.breakRowText(ts(5_000), null, now).text.contains("Devam ediyor (5 saniye)"))
    }

    @Test fun `mola sayisi listedeki satirlarla celismez`() {
        val breaks = listOf<Pair<Timestamp?, Timestamp?>>(
            ts(10 * min) to ts(9 * min),     // 1 dk → anlamlı
            ts(8 * min) to ts(8 * min - 3_000), // 3 sn → sayılmaz
            ts(5 * min) to ts(5 * min - 59_999), // sınır altı → sayılmaz
            ts(2 * min) to null,             // devam ediyor → sayılır
            null to ts(0),                   // başlangıçsız → sayılmaz
        )
        assertEquals("2 mola · 2 kısa", ShiftDateTimeUtils.breakCountLabel(breaks))
        // Ekranda iki "1 dk'dan kısa" satırı varken başlık "mola yok" DEMEZ.
        assertEquals("1 kısa mola", ShiftDateTimeUtils.breakCountLabel(listOf(ts(8 * min) to ts(8 * min - 3_000))))
        assertEquals("2 kısa mola", ShiftDateTimeUtils.breakCountLabel(listOf(
            ts(8 * min) to ts(8 * min - 3_000), ts(6 * min) to ts(6 * min - 10_000))))
        assertEquals("1 mola", ShiftDateTimeUtils.breakCountLabel(listOf(ts(10 * min) to ts(9 * min))))
        assertEquals("mola yok", ShiftDateTimeUtils.breakCountLabel(emptyList()))
        assertEquals("mola yok", ShiftDateTimeUtils.breakCountLabel(listOf<Pair<Timestamp?, Timestamp?>>(null to ts(0))))
    }

    @Test fun `vardiya baslangici gun degisince tarihli`() {
        val tz = java.util.TimeZone.getTimeZone("Europe/Istanbul")
        fun at(d: Int, h: Int, m: Int) = java.util.Calendar.getInstance(tz).apply {
            clear(); set(2026, java.util.Calendar.DECEMBER, d, h, m)
        }.timeInMillis
        val now = at(19, 23, 11)
        assertEquals("23:11", ShiftDateTimeUtils.formatShiftStart(at(19, 23, 11), now, tz))
        assertEquals("00:05", ShiftDateTimeUtils.formatShiftStart(at(19, 0, 5), now, tz))
        assertEquals("dün 21:34", ShiftDateTimeUtils.formatShiftStart(at(18, 21, 34), now, tz))
        assertEquals("17.12 09:00", ShiftDateTimeUtils.formatShiftStart(at(17, 9, 0), now, tz))
        // Yıl sınırı: 31 Aralık → 1 Ocak "dün".
        val jan1 = java.util.Calendar.getInstance(tz).apply { clear(); set(2027, java.util.Calendar.JANUARY, 1, 1, 0) }.timeInMillis
        assertEquals("dün 22:00", ShiftDateTimeUtils.formatShiftStart(at(31, 22, 0), jan1, tz))
        // Cihaz saati geride (başlangıç ileride): yalnız saat.
        assertEquals("23:20", ShiftDateTimeUtils.formatShiftStart(at(19, 23, 20), now, tz))
    }
}
