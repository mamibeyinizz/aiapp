package com.example

import com.example.utils.ShiftDateTimeUtils
import com.example.utils.ShiftDateTimeUtils.ShiftIssue
import com.google.firebase.Timestamp
import java.util.Date
import org.junit.Assert.assertEquals
import org.junit.Test

class ShiftIssueTest {
    private fun ts(ms: Long) = Timestamp(Date(ms))
    private val t0 = 1_800_000_000_000L
    private val h = 3600_000L

    @Test fun cikisYok() {
        assertEquals(ShiftIssue.NO_EXIT, ShiftDateTimeUtils.classifyShift(ts(t0), null, isOpen = false))
        assertEquals("Çıkış kaydı yok", ShiftDateTimeUtils.formatShiftTimes(ts(t0), null).durationStr)
    }

    @Test fun acikVardiyaSorunDegil() {
        assertEquals(ShiftIssue.NONE, ShiftDateTimeUtils.classifyShift(ts(t0), null, isOpen = true))
    }

    @Test fun girisYok() {
        assertEquals(ShiftIssue.NO_ENTRY, ShiftDateTimeUtils.classifyShift(null, ts(t0)))
        assertEquals("Giriş kaydı yok", ShiftDateTimeUtils.formatShiftTimes(null, ts(t0)).girisStr)
    }

    @Test fun otuzSaatSiniri() {
        assertEquals(ShiftIssue.NONE, ShiftDateTimeUtils.classifyShift(ts(t0), ts(t0 + 30 * h)))
        val d = ShiftDateTimeUtils.formatShiftTimes(ts(t0), ts(t0 + 30 * h + 1000))
        assertEquals(ShiftIssue.TOO_LONG, d.issue)
        assertEquals("Hatalı kayıt: 30 saatten uzun", d.durationStr)
    }

    @Test fun negatif() {
        val d = ShiftDateTimeUtils.formatShiftTimes(ts(t0), ts(t0 - 1000))
        assertEquals(ShiftIssue.NEGATIVE, d.issue)
        assertEquals("Hatalı kayıt: zaman sırası bozuk", d.durationStr)
    }

    @Test fun toplamOtuzSaatiAsabilir() {
        assertEquals("40 saat", ShiftDateTimeUtils.formatTotalDuration(40 * h))
    }
}
