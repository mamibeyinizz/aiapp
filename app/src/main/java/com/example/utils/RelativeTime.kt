package com.example.utils

import java.util.Calendar
import java.util.TimeZone

/** Geçmiş listesi için göreli zaman: "şimdi", "12 dk önce", "3 sa önce", "dün 21:36", "dd.MM HH:mm". */
object RelativeTime {
    fun format(thenMs: Long, nowMs: Long, tz: TimeZone = TimeZone.getDefault()): String {
        val diff = nowMs - thenMs
        if (diff < 60_000L) return "şimdi" // gelecek (saat kayması) dahil
        val min = diff / 60_000L
        if (min < 60) return "$min dk önce"
        val then = Calendar.getInstance(tz).apply { timeInMillis = thenMs }
        val now = Calendar.getInstance(tz).apply { timeInMillis = nowMs }
        val hm = "%02d:%02d".format(then.get(Calendar.HOUR_OF_DAY), then.get(Calendar.MINUTE))
        val dayDiff = dayNumber(now) - dayNumber(then)
        return when {
            dayDiff == 0L -> "${min / 60} sa önce"
            dayDiff == 1L -> "dün $hm"
            else -> "%02d.%02d %s".format(then.get(Calendar.DAY_OF_MONTH), then.get(Calendar.MONTH) + 1, hm)
        }
    }

    /** Takvim günü numarası (yerel gün sınırına göre; yıl sınırında da ardışık). */
    private fun dayNumber(c: Calendar): Long {
        val t = Calendar.getInstance(c.timeZone).apply {
            clear(); set(c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH), 12, 0)
        }
        return Math.floorDiv(t.timeInMillis + c.timeZone.getOffset(t.timeInMillis), 86_400_000L)
    }
}
