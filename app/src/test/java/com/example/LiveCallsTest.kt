package com.example

import com.example.data.Call
import com.example.data.CallOrderItem
import com.example.utils.CallUrgency
import com.example.utils.LiveCalls
import com.example.utils.UrgencyLevel
import com.example.utils.urgencyLevel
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

    @Test fun aciliyetSinirlari() {
        assertEquals(UrgencyLevel.NORMAL, urgencyLevel(0))
        assertEquals(UrgencyLevel.NORMAL, urgencyLevel(-1))
        assertEquals(UrgencyLevel.NORMAL, urgencyLevel(59_999))
        assertEquals(UrgencyLevel.ATTENTION, urgencyLevel(60_000))
        assertEquals(UrgencyLevel.ATTENTION, urgencyLevel(179_999))
        assertEquals(UrgencyLevel.URGENT, urgencyLevel(180_000))
        assertEquals(UrgencyLevel.URGENT, urgencyLevel(3_600_000))
        // eşikler tek yerde
        assertEquals(60_000L, CallUrgency.ATTENTION_AFTER_MS)
        assertEquals(180_000L, CallUrgency.URGENT_AFTER_MS)
    }

    @Test fun anlamsalAciklama() {
        assertEquals("1 dakikadan az süredir bekliyor", LiveCalls.waitDescription(45_000))
        assertEquals("Dikkat, 1 dakikadır bekliyor", LiveCalls.waitDescription(60_000))
        assertEquals("Dikkat, 2 dakikadır bekliyor", LiveCalls.waitDescription(179_999))
        assertEquals("Acil, 3 dakikadır bekliyor", LiveCalls.waitDescription(180_000))
        assertEquals("Acil, 4 dakikadır bekliyor", LiveCalls.waitDescription(4 * 60_000L + 5_000))
        assertEquals("Acil, 2 saattir bekliyor", LiveCalls.waitDescription(2 * 3_600_000L))
    }
}
