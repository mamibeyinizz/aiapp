package com.example

import com.example.data.Call
import com.example.data.CallOrderItem
import com.google.firebase.Timestamp
import com.example.utils.CallUrgency
import com.example.utils.LiveCallItem
import com.example.utils.LiveCalls
import com.example.utils.UrgencyLevel
import com.example.utils.urgencyLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveCallsTest {
    @Test fun rozetSuresiBicimi() {
        // Saniye yok: aynı kartta "0:30" ile "1 dk" yan yana görünmez.
        assertEquals("<1 dk", LiveCalls.formatWaitBadge(-5_000))
        assertEquals("<1 dk", LiveCalls.formatWaitBadge(0))
        assertEquals("<1 dk", LiveCalls.formatWaitBadge(45_000))
        assertEquals("<1 dk", LiveCalls.formatWaitBadge(59_999))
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

    private fun call(id: String, durum: String, sec: Long?) =
        Call(id = id, durum = durum, createdAt = sec?.let { Timestamp(it, 0) })

    @Test fun siralamaKarisikDurum() {
        val input = listOf(
            call("yeniBekleyen", "bekliyor", 300),
            call("onayli", "onaylandi", 100),
            call("eskiBekleyen", "bekliyor", 100),
            call("iptal", "iptal", 50),
            call("ortaBekleyen", "bekliyor", 200),
        )
        assertEquals(
            listOf("eskiBekleyen", "ortaBekleyen", "yeniBekleyen", "onayli", "iptal"),
            LiveCalls.orderLiveCalls(input).map { it.id }
        )
    }

    @Test fun siralamaNullCreatedAtCokmezVeBekleyenlerinEnAltinda() {
        val input = listOf(
            call("nullBekleyen", "bekliyor", null),
            call("onayli", "onaylandi", null),
            call("bekleyen", "bekliyor", 10),
        )
        assertEquals(listOf("bekleyen", "nullBekleyen", "onayli"), LiveCalls.orderLiveCalls(input).map { it.id })
    }

    @Test fun siralamaEsitZamandaKararli() {
        val input = listOf(call("a", "bekliyor", 5), call("b", "bekliyor", 5), call("c", "bekliyor", 5))
        assertEquals(listOf("a", "b", "c"), LiveCalls.orderLiveCalls(input).map { it.id })
        assertEquals(emptyList<Call>(), LiveCalls.orderLiveCalls(emptyList()))
    }

    private fun mc(id: String, masa: String, durum: String, sec: Long?) =
        Call(id = id, masaNo = masa, durum = durum, createdAt = sec?.let { Timestamp(it, 0) })

    private fun describe(items: List<LiveCallItem>) = items.map {
        when (it) {
            is LiveCallItem.Single -> it.call.id
            is LiveCallItem.Group -> "G(" + it.masaNo + ":" + it.calls.joinToString(",") { c -> c.id } + ")"
        }
    }

    @Test fun gruplamaAyniMasaBekleyenler() {
        val ordered = LiveCalls.orderLiveCalls(listOf(
            mc("a1", "5", "bekliyor", 100),   // masa 5 en eski
            mc("b1", "7", "bekliyor", 150),
            mc("a2", "5", "bekliyor", 200),
            mc("c1", "9", "bekliyor", 250),
            mc("a3", "5", "onaylandi", 10),   // işlenmiş: gruba girmez
        ))
        val items = LiveCalls.groupLiveCalls(ordered)
        // Grup, en eski çağrısının yerinde (b1'den önce); tek çağrılı masalar normal; işlenmiş sonda.
        assertEquals(listOf("G(5:a1,a2)", "b1", "c1", "a3"), describe(items))
        assertEquals("group_5", items[0].key)
        assertEquals("b1", items[1].key)
    }

    @Test fun gruplamaTekCagrilarVeBosMasaGruplanmaz() {
        val items = LiveCalls.groupLiveCalls(listOf(
            mc("x", "", "bekliyor", 1), mc("y", "", "bekliyor", 2), mc("z", "3", "bekliyor", 3),
        ))
        assertEquals(listOf("x", "y", "z"), describe(items))
        assertTrue(items.all { it is LiveCallItem.Single })
        assertEquals(emptyList<LiveCallItem>(), LiveCalls.groupLiveCalls(emptyList()))
    }

    @Test fun gruplamaNullCreatedAtGrupIciSonda() {
        val ordered = LiveCalls.orderLiveCalls(listOf(mc("n", "4", "bekliyor", null), mc("d", "4", "bekliyor", 5)))
        assertEquals(listOf("G(4:d,n)"), describe(LiveCalls.groupLiveCalls(ordered)))
    }

    @Test fun kartAciklamasiTekBirim() {
        val hesap = Call(id = "1", masaNo = "5", tip = "hesap", durum = "bekliyor")
        assertEquals("Masa 5, hesap isteği, 3 dakikadır bekliyor, acil", LiveCalls.cardDescription("Masa 5", hesap, 3 * 60_000L))
        assertEquals("Masa 5, hesap isteği, 2 dakikadır bekliyor, dikkat", LiveCalls.cardDescription("Masa 5", hesap, 2 * 60_000L))
        assertEquals("Masa 5, garson çağrısı, 1 dakikadan az süredir bekliyor", LiveCalls.cardDescription("Masa 5", Call(tip = "garson"), 10_000))
        val siparis = Call(tip = "siparis", items = listOf(CallOrderItem("a", 2), CallOrderItem("b", 1)))
        assertEquals("Masa 5, sipariş, 3 ürün, 1 dakikadır bekliyor, dikkat", LiveCalls.cardDescription("Masa 5", siparis, 60_000))
        assertEquals("Masa 5, hesap isteği, onaylandı", LiveCalls.handledDescription("Masa 5", hesap.copy(durum = "onaylandi")))
        assertEquals("Masa 5, hesap isteği, iptal edildi", LiveCalls.handledDescription("Masa 5", hesap.copy(durum = "iptal")))
    }

    @Test fun `toplu onay siparisi ve islenmisi disarida birakir`() {
        val garson = Call(id = "g", masaNo = "2", tip = "garson", durum = "bekliyor")
        val hesap = Call(id = "h", masaNo = "2", tip = "hesap", durum = "bekliyor")
        val siparis = Call(id = "s", masaNo = "2", tip = "siparis", durum = "bekliyor")
        val onayli = Call(id = "o", masaNo = "2", tip = "garson", durum = "onaylandi")
        assertEquals(listOf("g", "h"), LiveCalls.bulkApprovable(listOf(garson, siparis, hesap, onayli)).map { it.id })
        assertEquals(emptyList<String>(), LiveCalls.bulkApprovable(listOf(siparis)).map { it.id })
    }
}
