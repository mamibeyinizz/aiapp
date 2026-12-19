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
        assertEquals("59 saniye", ShiftDateTimeUtils.formatElapsedHeader(59_999))
        assertEquals("0 saniye", ShiftDateTimeUtils.formatElapsedHeader(0))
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

    @Test fun `mola sayisi yalniz anlamli molalari sayar`() {
        val breaks = listOf<Pair<Timestamp?, Timestamp?>>(
            ts(10 * min) to ts(9 * min),     // 1 dk → anlamlı
            ts(8 * min) to ts(8 * min - 3_000), // 3 sn → sayılmaz
            ts(5 * min) to ts(5 * min - 59_999), // sınır altı → sayılmaz
            ts(2 * min) to null,             // devam ediyor → sayılır
            null to ts(0),                   // başlangıçsız → sayılmaz
        )
        assertEquals("2 mola", ShiftDateTimeUtils.breakCountLabel(breaks))
        assertEquals("mola yok", ShiftDateTimeUtils.breakCountLabel(listOf(ts(8 * min) to ts(8 * min - 3_000))))
        assertEquals("mola yok", ShiftDateTimeUtils.breakCountLabel(emptyList()))
    }
}
