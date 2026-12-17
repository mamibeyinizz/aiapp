package com.example

import com.example.data.Call
import com.example.data.CallOrderItem
import com.example.utils.LiveCalls
import org.junit.Assert.assertEquals
import org.junit.Test

class LiveCallsTest {
    @Test fun rozetSuresiBicimi() {
        assertEquals("0:00", LiveCalls.formatWaitBadge(-5_000))
        assertEquals("0:00", LiveCalls.formatWaitBadge(0))
        assertEquals("0:45", LiveCalls.formatWaitBadge(45_000))
        assertEquals("0:59", LiveCalls.formatWaitBadge(59_999))
        assertEquals("1 dk", LiveCalls.formatWaitBadge(60_000))
        assertEquals("3 dk", LiveCalls.formatWaitBadge(3 * 60_000L + 20_000))
        assertEquals("12 dk", LiveCalls.formatWaitBadge(12 * 60_000L))
        assertEquals("59 dk", LiveCalls.formatWaitBadge(59 * 60_000L + 59_000))
        assertEquals("1 sa", LiveCalls.formatWaitBadge(60 * 60_000L))
        assertEquals("1 sa 5 dk", LiveCalls.formatWaitBadge(65 * 60_000L))
        assertEquals("2 gün", LiveCalls.formatWaitBadge(49 * 3_600_000L))
    }

    @Test fun tipAdiVeUrunSayisi() {
        assertEquals("Sipariş", LiveCalls.typeLabel("siparis"))
        assertEquals("Hesap istiyor", LiveCalls.typeLabel("hesap"))
        assertEquals("Garson çağırıyor", LiveCalls.typeLabel("garson"))
        assertEquals("Garson çağırıyor", LiveCalls.typeLabel(""))
        val c = Call(tip = "siparis", items = listOf(CallOrderItem("a", 2), CallOrderItem("b", 1)))
        assertEquals(3L, LiveCalls.productCount(c))
        assertEquals(0L, LiveCalls.productCount(Call()))
    }
}
