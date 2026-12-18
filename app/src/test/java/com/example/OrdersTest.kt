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

    private fun pending(): PendingOrder { var n = 0; return PendingOrder { "id${++n}" } }
    private fun cart(vararg ids: String) = ids.fold(OrderCart()) { c, id -> c.add(id, id, 100) }
    private fun id(r: PendingOrder.Prepared) = (r as PendingOrder.Prepared.Send).orderId

    @Test fun kimlik_ilk_gonderimde_uretilir_ayni_sepette_korunur() {
        val p = pending()
        assertNull(p.orderId)
        assertEquals("id1", id(p.prepare(cart("a").fingerprint("m1"))))
        assertEquals("id1", id(p.prepare(cart("a").fingerprint("m1"))))
    }

    @Test fun kesin_red_sonrasi_sepet_degisince_yeni_kimlik_degismezse_ayni() {
        val p = pending()
        assertEquals("id1", id(p.prepare(cart("a", "b").fingerprint("m1"))))
        p.onRejected()
        assertEquals("id1", id(p.prepare(cart("a", "b").fingerprint("m1")))) // değişmedi
        assertEquals("id2", id(p.prepare(cart("a").fingerprint("m1"))))       // sepet değişti → hiçbir şey yazılmamıştı
        p.onRejected()
        assertEquals("id3", id(p.prepare(cart("a").fingerprint("m2"))))       // masa değişti de sepet parmak izini değiştirir
    }

    @Test fun belirsiz_sonuc_sepet_ayniyken_ayni_kimlikle_tekrar() {
        val p = pending()
        assertEquals("id1", id(p.prepare(cart("a").fingerprint("m1"))))
        p.onUncertain()
        assertEquals("id1", id(p.prepare(cart("a").fingerprint("m1"))))
        p.onUncertain()
        // ürün ekleme sırası parmak izini etkilemez; geri alınınca yine aynı sepet
        val ab = cart("a", "b").fingerprint("m1")
        assertEquals(ab, cart("b", "a").fingerprint("m1"))
    }

    @Test fun belirsiz_sonuc_sepet_degisince_gonderim_engellenir_temizleyince_acilir() {
        val p = pending()
        p.prepare(cart("a").fingerprint("m1"))
        p.onUncertain()
        assertSame(PendingOrder.Prepared.Blocked, p.prepare(cart("a", "b").fingerprint("m1")))
        assertSame(PendingOrder.Prepared.Blocked, p.prepare(cart("a", "b").fingerprint("m1")))
        assertEquals("id1", p.orderId) // kimlik silinmedi
        // eski sepete dönülürse yine gönderilebilir
        assertEquals("id1", id(p.prepare(cart("a").fingerprint("m1"))))
        p.onUncertain()
        p.onCleared()
        assertNull(p.orderId)
        assertEquals("id2", id(p.prepare(cart("a", "b").fingerprint("m1"))))
    }

    @Test fun already_exists_belirsiz_gibi_davranir_basari_sifirlar() {
        val p = pending()
        p.prepare(cart("a").fingerprint("m1"))
        p.onConflict()
        assertSame(PendingOrder.Prepared.Blocked, p.prepare(cart("b").fingerprint("m1")))
        p.onSuccess()
        assertNull(p.orderId)
        assertEquals("id2", id(p.prepare(cart("b").fingerprint("m1"))))
    }

    @Test fun belirsizlik_kesin_redle_temizlenir() {
        val p = pending()
        p.prepare(cart("a").fingerprint("m1"))
        p.onUncertain()
        p.onRejected() // aynı kimlikle yeniden gönderim kesin reddedildi → yazılmadı
        assertEquals("id2", id(p.prepare(cart("b").fingerprint("m1"))))
    }

    @Test fun sepet_kullanilamayan_kalemleri_bulur_ve_cikarir() {
        val menu = listOf(
            com.example.data.MenuItem(id = "a", ad = "A", fiyatKurus = 100, kategori = "k"),
            com.example.data.MenuItem(id = "b", ad = "B", fiyatKurus = 100, kategori = "k", tukendi = true),
        )
        val c = cart("a", "b", "gone")
        assertEquals(setOf("b", "gone"), c.unavailableIn(menu))
        val d = c.without(setOf("b", "gone"))
        assertEquals(listOf("a"), d.lines.map { it.itemId })
        assertSame(c, c.without(emptySet()))
        assertTrue(d.unavailableIn(menu).isEmpty())
    }

    /** Gerçek istemci eşlemesi + PendingOrder.onResult: connect hatası ve read timeout vakaları. */
    private fun sendVia(p: PendingOrder, c: OrderCart, transport: TransportResult): OrderSubmitResult {
        val f = Fake(List(3) { transport })
        val r = CloudStaffClient(f, "demo-p", sleep = {}).createOrder("tok", "ORD12345", "b1", "m", c.toRequestItems())
        p.onResult(r)
        return r
    }

    @Test fun connect_hatasi_kesin_red_sepet_degisince_yeni_id() {
        val p = pending()
        val c = cart("a")
        assertEquals("id1", id(p.prepare(c.fingerprint("m1"))))
        sendVia(p, c, TransportResult.ConnectFailure(ConnectException()))
        // hiçbir şey yazılmadı → sepet değişse de yeni kimlik (engelleme yok)
        assertEquals("id2", id(p.prepare(cart("a", "b").fingerprint("m1"))))
    }

    @Test fun read_timeout_belirsiz_id_korunur_sepet_degisirse_engel() {
        val p = pending()
        val c = cart("a")
        assertEquals("id1", id(p.prepare(c.fingerprint("m1"))))
        sendVia(p, c, TransportResult.Failure(java.net.SocketTimeoutException("read timed out")))
        assertEquals("id1", id(p.prepare(c.fingerprint("m1")))) // aynı sepet → aynı id ile tekrar
        assertSame(PendingOrder.Prepared.Blocked, p.prepare(cart("a", "b").fingerprint("m1"))) // değişti → engel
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
        assertEquals(
            OrderSubmitResult.Conflict(OrderApi.MSG_CONFLICT),
            OrderApi.parseCreateOrder(409, """{"error":{"message":"farklı","status":"ALREADY_EXISTS"}}""")
        )
    }

    @Test fun sorunlu_kalem_listesi_ayristirilir() {
        val body = """{"error":{"message":"Sipariş verilemeyen ürünler var (2): Tükendi: Ayran; Menüde olmayan ürün: 9","status":"FAILED_PRECONDITION","details":{"unavailableItemIds":["201","9"]}}}"""
        assertEquals(
            OrderSubmitResult.Rejected("Sipariş verilemeyen ürünler var (2): Tükendi: Ayran; Menüde olmayan ürün: 9", listOf("201", "9")),
            OrderApi.parseCreateOrder(400, body)
        )
        assertEquals(emptyList<String>(), OrderApi.unavailableIds("""{"error":{"status":"FAILED_PRECONDITION","details":{"unavailableItemIds":[]}}}"""))
        // liste yalnızca FAILED_PRECONDITION'da dikkate alınır
        assertEquals(
            emptyList<String>(),
            (OrderApi.parseCreateOrder(400, """{"error":{"message":"Geçersiz","status":"INVALID_ARGUMENT","details":{"unavailableItemIds":["x"]}}}""") as OrderSubmitResult.Rejected).unavailableItemIds
        )
    }

    @Test fun kesin_sunucu_redleri_rejected() {
        for ((code, status) in listOf(
            400 to "INVALID_ARGUMENT", 400 to "FAILED_PRECONDITION", 403 to "PERMISSION_DENIED",
            401 to "UNAUTHENTICATED", 429 to "RESOURCE_EXHAUSTED", 404 to "NOT_FOUND",
        )) {
            val r = OrderApi.parseCreateOrder(code, """{"error":{"message":"Türkçe","status":"$status"}}""")
            assertTrue("$status → $r", r is OrderSubmitResult.Rejected)
        }
        // durum çözülemeyen 4xx (servis yok / ağ geçidi): istek işlenmedi
        assertTrue(OrderApi.parseCreateOrder(404, "Not Found") is OrderSubmitResult.Rejected)
        assertTrue(OrderApi.parseCreateOrder(401, "") is OrderSubmitResult.Rejected)
    }

    @Test fun belirsiz_sonuclar_uncertain() {
        for ((code, status) in listOf(
            500 to "INTERNAL", 503 to "UNAVAILABLE", 504 to "DEADLINE_EXCEEDED", 409 to "ABORTED", 500 to "UNKNOWN",
        )) {
            val r = OrderApi.parseCreateOrder(code, """{"error":{"message":"x","status":"$status"}}""")
            assertEquals("$status", OrderSubmitResult.Uncertain(OrderApi.MSG_UNCERTAIN), r)
        }
        assertEquals(OrderSubmitResult.Uncertain(OrderApi.MSG_UNCERTAIN), OrderApi.parseCreateOrder(500, "<html>"))
        assertEquals(OrderSubmitResult.Uncertain(OrderApi.MSG_UNCERTAIN), OrderApi.parseCreateOrder(502, ""))
        assertEquals(OrderSubmitResult.Uncertain(OrderApi.MSG_UNCERTAIN), OrderApi.parseCreateOrder(408, ""))
        // 2xx ama anlaşılmaz gövde: yazılmış olabilir
        assertEquals(OrderSubmitResult.Uncertain(OrderApi.MSG_UNCERTAIN), OrderApi.parseCreateOrder(200, """{"result":{}}"""))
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

    @Test fun createOrder_baglanti_hic_kurulamazsa_kesin_red() {
        val t = Fake(listOf(TransportResult.ConnectFailure(ConnectException())))
        assertEquals(OrderSubmitResult.Rejected(OrderApi.MSG_NOT_SENT), CloudStaffClient(t, "demo-p", sleep = {}).createOrder("tok", "ORD12345", "b1", "m", items))
        assertEquals(3, t.calls.size) // 1 + 2 yeniden deneme
    }

    @Test fun createOrder_baglanti_kurulduktan_sonra_zaman_asimi_belirsiz() {
        val t = Fake(listOf(TransportResult.Failure(java.net.SocketTimeoutException("read timed out"))))
        assertEquals(OrderSubmitResult.Uncertain(OrderApi.MSG_UNCERTAIN), CloudStaffClient(t, "demo-p", sleep = {}).createOrder("tok", "ORD12345", "b1", "m", items))
        assertEquals(1, t.calls.size) // yazılmış olabilir → yeniden deneme YOK
    }

    @Test fun createOrder_yazma_okuma_hatasi_ve_5xx_tekrar_edilmez() {
        val t1 = Fake(listOf(TransportResult.Failure(SocketException("reset")), okOrder))
        assertEquals(OrderSubmitResult.Uncertain(OrderApi.MSG_UNCERTAIN), CloudStaffClient(t1, "demo-p", sleep = {}).createOrder("tok", "ORD12345", "b1", "m", items))
        assertEquals(1, t1.calls.size)
        val t2 = Fake(listOf(TransportResult.Response(503, ""), okOrder))
        assertEquals(OrderSubmitResult.Uncertain(OrderApi.MSG_UNCERTAIN), CloudStaffClient(t2, "demo-p", sleep = {}).createOrder("tok", "ORD12345", "b1", "m", items))
        assertEquals(1, t2.calls.size)
    }

    @Test fun createOrder_proje_yoksa_istek_yok() {
        val t = Fake(listOf(okOrder))
        assertEquals(OrderSubmitResult.Rejected(OrderApi.MSG_ORDER_NOT_FOUND), CloudStaffClient(t, "", sleep = {}).createOrder("tok", "ORD12345", "b1", "m", items))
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
