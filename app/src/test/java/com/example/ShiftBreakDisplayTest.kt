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
}
