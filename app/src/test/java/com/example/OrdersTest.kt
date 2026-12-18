package com.example

import com.example.utils.CallableTransport
import com.example.utils.CloudStaffClient
import com.example.utils.CloudUserCreate
import com.example.utils.FeatureFlags
import com.example.utils.Money
import com.example.utils.OrderApi
import com.example.utils.OrderCart
import com.example.utils.OrderIds
import com.example.utils.OrderSubmitResult
import com.example.utils.PendingOrder
import com.example.utils.TicketStatus
import com.example.utils.TransportResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ConnectException
import java.net.SocketException

/** F2 saf yardımcıları + createOrder/setItemSoldOut istemcisi (sahte HTTP). */
class OrdersTest {
    @Test fun para_bicimi() {
        assertEquals("₺0,00", Money.format(0))
        assertEquals("₺0,05", Money.format(5))
        assertEquals("₺12,50", Money.format(1250))
        assertEquals("₺1.234,50", Money.format(123450))
        assertEquals("₺1.000.000,00", Money.format(100_000_000))
        assertEquals("-₺3,00", Money.format(-300))
    }

    @Test fun sepet_ekle_azalt_toplam() {
        var c = OrderCart()
        c = c.add("101", "Köfte", 25000).add("101", "Köfte", 25000).add("201", "Ayran", 4000)
        assertEquals(2, c.qtyOf("101"))
        assertEquals(54000L, c.totalKurus)
        assertEquals(3, c.totalQty)
        c = c.remove("201")
        assertEquals(0, c.qtyOf("201"))
        assertEquals(1, c.lines.size)
        assertSame(c, c.remove("yok"))
    }

    @Test fun sepet_sinirlari_sunucuyla_ayni() {
        var c = OrderCart()
        repeat(60) { c = c.add("1", "A", 100) }
        assertEquals(OrderCart.MAX_QTY, c.qtyOf("1"))
        var d = OrderCart()
        repeat(45) { d = d.add("i$it", "U", 100) }
        assertEquals(OrderCart.MAX_LINES, d.lines.size)
        val e = c.setNote("1", "  " + "x".repeat(200) + "  ")
        assertEquals(OrderCart.MAX_NOTE, e.noteOf("1").length)
        assertSame(c, c.setNote("yok", "n"))
    }

    @Test fun istek_kalemleri_fiyat_icermez() {
        val c = OrderCart().add("101", "Köfte", 25000).add("101", "Köfte", 25000).add("201", "Ayran", 4000).setNote("201", "buzsuz")
        val items = c.toRequestItems()
        assertEquals(listOf(mapOf("itemId" to "101", "adet" to 2), mapOf("itemId" to "201", "adet" to 1, "not" to "buzsuz")), items)
    }

    @Test fun bekleyen_siparis_kimligi_yeniden_denemede_ayni() {
        var n = 0
        val p = PendingOrder { "id${++n}" }
        assertNull(p.orderId)
        assertEquals("id1", p.idForSend())
        assertEquals("id1", p.idForSend()) // ağ hatası sonrası tekrar → aynı kimlik
        p.onSuccess()
        assertEquals("id2", p.idForSend())
        p.onCleared()
        assertEquals("id3", p.idForSend())
    }

    @Test fun siparis_kimligi_sunucu_desenine_uyar_ve_tekil() {
        val re = Regex("^[A-Za-z0-9_-]{8,64}$")
        val ids = (1..500).map { OrderIds.generate() }
        assertTrue(ids.all { re.matches(it) && it.length == 20 })
        assertEquals(500, ids.toSet().size)
    }

    @Test fun fis_durum_etiketleri() {
        assertEquals("Yeni", TicketStatus.label("yeni"))
        assertEquals("Hazırlanıyor", TicketStatus.label("hazirlaniyor"))
        assertEquals("Hazır", TicketStatus.label("hazir"))
        assertEquals("Teslim edildi", TicketStatus.label("teslim"))
        assertEquals("İptal", TicketStatus.label("iptal"))
        assertTrue(TicketStatus.waiterCanCancel("yeni"))
        listOf("hazirlaniyor", "hazir", "teslim", "iptal").forEach { assertFalse(TicketStatus.waiterCanCancel(it)) }
    }

    @Test fun json_govdesi_ic_ice_ve_kacisli() {
        val s = CloudUserCreate.jsonBodyOf(
            mapOf("a" to "x\"y", "n" to 3, "b" to true, "z" to null, "l" to listOf(mapOf("k" to 1L), "s"))
        )
        assertEquals("""{"data":{"a":"x\"y","n":3,"b":true,"z":null,"l":[{"k":1},"s"]}}""", s)
        // eski string-harita davranışı aynen
        assertEquals("""{"data":{"k":"v"}}""", CloudUserCreate.jsonBody(mapOf("k" to "v")))
        try { CloudUserCreate.jsonBodyOf(mapOf("d" to 1.5)); throw AssertionError("beklenmedi") } catch (_: IllegalArgumentException) {}
    }

    @Test fun createOrder_yaniti_ayristirma() {
        assertEquals(
            OrderSubmitResult.Success("o1", false, 54000),
            OrderApi.parseCreateOrder(200, """{"result":{"success":true,"orderId":"o1","tekrar":false,"fisler":["o1_mutfak"],"araToplamKurus":54000}}""")
        )
        assertEquals(true, (OrderApi.parseCreateOrder(200, """{"result":{"success":true,"orderId":"o1","tekrar":true,"araToplamKurus":1}}""") as OrderSubmitResult.Success).tekrar)
        assertEquals(OrderSubmitResult.Error(OrderApi.MSG_ORDER_UNKNOWN), OrderApi.parseCreateOrder(200, """{"result":{}}"""))
        assertEquals(
            OrderSubmitResult.Conflict(OrderApi.MSG_CONFLICT),
            OrderApi.parseCreateOrder(409, """{"error":{"message":"farklı","status":"ALREADY_EXISTS"}}""")
        )
        assertEquals(
            OrderSubmitResult.Error("Tükendi: Ayran"),
            OrderApi.parseCreateOrder(400, """{"error":{"message":"Tükendi: Ayran","status":"FAILED_PRECONDITION"}}""")
        )
        assertEquals(OrderSubmitResult.Error(CloudUserCreate.MSG_SERVER), OrderApi.parseCreateOrder(500, "<html>"))
        assertEquals(OrderSubmitResult.Error(OrderApi.MSG_ORDER_NOT_FOUND), OrderApi.parseCreateOrder(404, "Not Found"))
        assertEquals(OrderSubmitResult.Error(OrderApi.MSG_ORDER_UNKNOWN), OrderApi.parseCreateOrder(400, """{"error":{"message":"internal english","status":"INTERNAL"}}"""))
    }

    private class Fake(private val script: List<TransportResult>) : CallableTransport {
        val calls = mutableListOf<Pair<String, String>>()
        override fun post(url: String, bearerToken: String, jsonBody: ByteArray): TransportResult {
            calls += url to String(jsonBody, Charsets.UTF_8)
            return script[(calls.size - 1).coerceAtMost(script.size - 1)]
        }
    }

    private val okOrder = TransportResult.Response(200, """{"result":{"success":true,"orderId":"ORD12345","tekrar":false,"araToplamKurus":4000}}""")
    private val items = OrderCart().add("201", "Ayran", 4000).toRequestItems()

    @Test fun createOrder_govde_ve_adres() {
        val t = Fake(listOf(okOrder))
        val r = CloudStaffClient(t, "demo-p", sleep = {}).createOrder("tok", "ORD12345", "b1", "b1_masa_1", items)
        assertEquals(OrderSubmitResult.Success("ORD12345", false, 4000), r)
        assertEquals("https://europe-west1-demo-p.cloudfunctions.net/createOrder", t.calls.single().first)
        assertEquals("""{"data":{"orderId":"ORD12345","branchId":"b1","tableId":"b1_masa_1","items":[{"itemId":"201","adet":1}]}}""", t.calls.single().second)
        assertFalse(t.calls.single().second.contains("fiyat"))
    }

    @Test fun createOrder_yalnizca_baglanti_hatasinda_ayni_govdeyle_tekrar() {
        val t = Fake(listOf(TransportResult.ConnectFailure(ConnectException()), TransportResult.ConnectFailure(ConnectException()), okOrder))
        val r = CloudStaffClient(t, "demo-p", sleep = {}).createOrder("tok", "ORD12345", "b1", "m", items)
        assertTrue(r is OrderSubmitResult.Success)
        assertEquals(3, t.calls.size)
        assertEquals(1, t.calls.map { it.second }.toSet().size)
    }

    @Test fun createOrder_yazma_okuma_hatasi_ve_5xx_tekrar_edilmez() {
        val t1 = Fake(listOf(TransportResult.Failure(SocketException("reset")), okOrder))
        assertEquals(OrderSubmitResult.Error(CloudUserCreate.MSG_NETWORK), CloudStaffClient(t1, "demo-p", sleep = {}).createOrder("tok", "ORD12345", "b1", "m", items))
        assertEquals(1, t1.calls.size)
        val t2 = Fake(listOf(TransportResult.Response(503, ""), okOrder))
        assertEquals(OrderSubmitResult.Error(CloudUserCreate.MSG_SERVER), CloudStaffClient(t2, "demo-p", sleep = {}).createOrder("tok", "ORD12345", "b1", "m", items))
        assertEquals(1, t2.calls.size)
    }

    @Test fun createOrder_proje_yoksa_istek_yok() {
        val t = Fake(listOf(okOrder))
        assertEquals(OrderSubmitResult.Error(OrderApi.MSG_ORDER_NOT_FOUND), CloudStaffClient(t, "", sleep = {}).createOrder("tok", "ORD12345", "b1", "m", items))
        assertTrue(t.calls.isEmpty())
    }

    @Test fun setItemSoldOut_govde_ve_hatalar() {
        val t = Fake(listOf(TransportResult.Response(200, """{"result":{"success":true,"itemId":"201","tukendi":true}}""")))
        assertEquals(CloudUserCreate.Result.Success(""), CloudStaffClient(t, "demo-p", sleep = {}).setItemSoldOut("tok", "b1", "201", true))
        assertEquals("https://europe-west1-demo-p.cloudfunctions.net/setItemSoldOut", t.calls.single().first)
        assertEquals("""{"data":{"branchId":"b1","itemId":"201","tukendi":true}}""", t.calls.single().second)
        val t2 = Fake(listOf(TransportResult.Response(403, """{"error":{"message":"Yalnızca kendi şubenizin menüsünü değiştirebilirsiniz.","status":"PERMISSION_DENIED"}}""")))
        assertEquals(
            CloudUserCreate.Result.Error("Yalnızca kendi şubenizin menüsünü değiştirebilirsiniz."),
            CloudStaffClient(t2, "demo-p", sleep = {}).setItemSoldOut("tok", "b2", "201", true)
        )
        val t3 = Fake(listOf(TransportResult.Response(404, """{"error":{"message":"Ürün bulunamadı.","status":"NOT_FOUND"}}""")))
        assertEquals(CloudUserCreate.Result.Error("Ürün bulunamadı."), CloudStaffClient(t3, "demo-p", sleep = {}).setItemSoldOut("tok", "b1", "x", false))
    }

    @Test fun siparis_bayragi_kapali() {
        assertFalse("F2 ekranları deploy öncesi görünmemeli", FeatureFlags.ORDERS_ENABLED)
    }
}
