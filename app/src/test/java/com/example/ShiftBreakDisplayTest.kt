package com.example

import com.example.utils.ShiftDateTimeUtils
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShiftBreakDisplayTest {
    private val t0 = 1_700_000_000_000L
    private fun ts(ms: Long) = Timestamp(ms / 1000, 0)

    @Test fun molaSatiri_baslangicYok_yalnizcaOkunamadi() {
        val r = ShiftDateTimeUtils.breakRowText(null, null, t0)
        assertEquals("Başlangıç okunamadı", r.text)
        assertTrue(r.unreadable)
        // bitiş dolu olsa bile başlangıç yoksa aynı tek metin; "--:--" ve "Devam ediyor" asla görünmez
        val r2 = ShiftDateTimeUtils.breakRowText(null, ts(t0), t0)
        assertEquals("Başlangıç okunamadı", r2.text)
        assertFalse(r2.text.contains("--:--") || r2.text.contains("Devam ediyor"))
    }

    @Test fun molaSatiri_normalBicim() {
        val live = ShiftDateTimeUtils.breakRowText(ts(t0 - 5 * 60_000L), null, t0)
        assertFalse(live.unreadable)
        assertTrue(live.text, Regex("""\d\d:\d\d – Devam ediyor \(.+\)""").matches(live.text))
        val done = ShiftDateTimeUtils.breakRowText(ts(t0 - 5 * 60_000L), ts(t0), t0)
        assertTrue(done.text, Regex("""\d\d:\d\d – \d\d:\d\d \(.+\)""").matches(done.text))
    }

    private fun long(sec: Long) = ShiftDateTimeUtils.longBreakLabel(ts(t0 - sec * 1000), t0)

    @Test fun uzunMola_esikSinirlari() {
        assertEquals(30, ShiftDateTimeUtils.MOLA_UZUN_DK)
        assertFalse(ShiftDateTimeUtils.isLongBreak(29 * 60_000L + 59_000L))   // 29:59
        assertTrue(ShiftDateTimeUtils.isLongBreak(30 * 60_000L))              // 30:00
        assertEquals(null, long(29 * 60 + 59))
        assertEquals("Molada · 30 dk · uzun mola", long(30 * 60))
        assertEquals("Molada · 34 dk · uzun mola", long(34 * 60 + 10))
        assertEquals(null, ShiftDateTimeUtils.longBreakLabel(null, t0))
        assertEquals(null, ShiftDateTimeUtils.longBreakLabel(ts(t0 + 60_000L), t0)) // saat ileride
    }

    @Test fun uzunMola_cagrilarKartiUyariRenkli() {
        val l = ShiftDateTimeUtils.shiftCardLabel(ts(t0 - 34 * 60_000L), true, t0)
        assertEquals(ShiftDateTimeUtils.ShiftCardLabel("Molada · 34 dk · uzun mola", warning = true), l)
        // 29:59 → eski davranış (uyarı yok)
        val ok = ShiftDateTimeUtils.shiftCardLabel(ts(t0 - (29 * 60 + 59) * 1000L), true, t0)
        assertFalse(ok.warning)
        assertTrue(ok.text.startsWith("Molada · "))
        // vardiya (mola değil) satırı etkilenmez
        assertFalse(ShiftDateTimeUtils.shiftCardLabel(ts(t0 - 90 * 60_000L), false, t0).warning)
    }

    @Test fun uzunMola_vardiyamSatiri() {
        val long = ShiftDateTimeUtils.breakRowText(ts(t0 - 31 * 60_000L), null, t0)
        assertTrue(long.warning)
        assertTrue(long.text, long.text.endsWith("· uzun mola"))
        val short = ShiftDateTimeUtils.breakRowText(ts(t0 - 29 * 60_000L - 59_000L), null, t0)
        assertFalse(short.warning)
        // tamamlanmış uzun mola uyarı almaz
        assertFalse(ShiftDateTimeUtils.breakRowText(ts(t0 - 60 * 60_000L), ts(t0), t0).warning)
    }
}
