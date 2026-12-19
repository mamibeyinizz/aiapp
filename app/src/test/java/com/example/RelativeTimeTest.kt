package com.example

import com.example.utils.RelativeTime
import java.util.Calendar
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Test

class RelativeTimeTest {
    private val tz = TimeZone.getTimeZone("Europe/Istanbul")
    private fun ms(y: Int, m: Int, d: Int, h: Int, mi: Int) =
        Calendar.getInstance(tz).apply { clear(); set(y, m - 1, d, h, mi) }.timeInMillis

    private val now = ms(2026, 3, 10, 22, 0)

    @Test fun now_under_a_minute() = assertEquals("şimdi", RelativeTime.format(now - 30_000, now, tz))
    @Test fun future_is_now() = assertEquals("şimdi", RelativeTime.format(now + 90_000, now, tz))
    @Test fun minutes() = assertEquals("12 dk önce", RelativeTime.format(now - 12 * 60_000, now, tz))
    @Test fun hours_same_day() = assertEquals("3 sa önce", RelativeTime.format(ms(2026, 3, 10, 19, 0), now, tz))
    @Test fun yesterday() = assertEquals("dün 21:36", RelativeTime.format(ms(2026, 3, 9, 21, 36), now, tz))
    @Test fun yesterday_across_year() =
        assertEquals("dün 23:50", RelativeTime.format(ms(2025, 12, 31, 23, 50), ms(2026, 1, 1, 9, 0), tz))
    @Test fun older() = assertEquals("07.03 10:05", RelativeTime.format(ms(2026, 3, 7, 10, 5), now, tz))
}
