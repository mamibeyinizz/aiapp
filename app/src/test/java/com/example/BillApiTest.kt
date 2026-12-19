package com.example

import com.example.data.MenuItem
import com.example.data.Ticket
import com.example.utils.BillApi
import com.example.utils.MenuSearch
import com.example.utils.MiniJson
import com.example.utils.OpenOrder
import com.example.utils.TableSummaries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** F6/F7: hesap sözleşmesi ayrıştırma, masa özetinde açık siparişler, istasyon menü araması. */
class BillApiTest {
    private val bill = """{"tableId":"b1__bahce-6","masaAd":"Bahçe 6","toplamKurus":34000,"hesapOzeti":"abc",
      "siparisler":[{"orderId":"o1","kaynak":"garson","olusturanAd":"Ali","fiyatFarkUyari":false,"kampanyaUygulanmadi":true,
        "kalemler":[{"ad":"Lahmacun","adet":2,"birimKurus":18500,"tutarKurus":37000,"istasyon":"mutfak","porsiyonAd":"Duble","ekstraAdlar":["Peynir"],"iptal":false},
                    {"ad":"Çay","adet":1,"birimKurus":2000,"tutarKurus":0,"istasyon":"bar","iptal":true}],
        "toplamKurus":37000,"iptalFisler":["o1_bar"],"acikFisler":[]},
        {"orderId":"qr_b1_9","kaynak":"qr","olusturanAd":"G","fiyatFarkUyari":true,"kampanyaUygulanmadi":false,"kalemler":[],"toplamKurus":0,"acikFisler":["qr_b1_9_mutfak"]}],
      "uyarilar":[{"tip":"teslim-edilmedi","orderId":"qr_b1_9","fisId":"qr_b1_9_mutfak","istasyon":"mutfak","durum":"hazir"}]}"""

    @Test fun `MiniJson - ic ice nesne, kacis, sayi, bozuk girdi`() {
        val m = MiniJson.parse("""{"a":[1,2.5,-3],"b":"x\"y\u00e7","c":true,"d":null,"e":{}}""") as Map<*, *>
        assertEquals(listOf(1L, 2.5, -3L), m["a"]); assertEquals("x\"yç", m["b"]); assertEquals(true, m["c"])
        assertTrue(m.containsKey("d")); assertNull(m["d"])
        assertNull(MiniJson.parse("{bozuk")); assertNull(MiniJson.parse("{} fazla"))
    }

    @Test fun `parseBill - kalemler, iptal, uyari, notlar`() {
        val r = BillApi.parseBill(200, """{"result":$bill}""") as BillApi.BillResult.Ok
        val b = r.bill
        assertEquals(34000L, b.toplamKurus); assertEquals("abc", b.hesapOzeti); assertEquals(2, b.siparisler.size)
        val l = b.siparisler[0].kalemler[0]
        assertEquals("2 × Lahmacun (Duble)", BillApi.lineTitle(l)); assertEquals(listOf("Peynir"), l.ekstraAdlar)
        assertTrue(b.siparisler[0].kalemler[1].iptal)
        assertEquals("Menü fiyatı · kampanya uygulanmadı", BillApi.priceNote(b.siparisler[0]))
        assertEquals("WP fiyatı", BillApi.priceNote(b.siparisler[1])); assertEquals("QR siparişi", BillApi.orderTitle(b.siparisler[1]))
        assertTrue(b.siparisler[1].fiyatFarkUyari)
        assertEquals("Mutfak fişi teslim edilmedi (Hazır)", BillApi.warningText(b.uyarilar[0]))
    }

    @Test fun `parseBill - ozetsiz yanit ve hata kodu`() {
        assertTrue(BillApi.parseBill(200, """{"result":{"toplamKurus":1}}""") is BillApi.BillResult.Error)
        val e = BillApi.parseBill(404, """{"error":{"status":"NOT_FOUND","message":"Masa bulunamadı."}}""") as BillApi.BillResult.Error
        assertEquals("Masa bulunamadı.", e.message)
    }

    @Test fun `parseClose - kapandi, hesap degisti, onay gerekli, hata`() {
        val c = BillApi.parseClose(200, """{"result":{"ok":true,"kapanisId":"close_1","toplamKurus":500,"siparisSayisi":1,"onaylananHesapCagrilari":1,"tekrar":true}}""")
        assertEquals(BillApi.CloseResult.Closed("close_1", 500, true, 1), c)
        assertTrue(BillApi.parseClose(200, """{"result":{"ok":false,"kod":"hesap-degisti","hesap":$bill}}""") is BillApi.CloseResult.Changed)
        val n = BillApi.parseClose(200, """{"result":{"ok":false,"kod":"onay-gerekli","onayGerekli":true,"uyarilar":[],"hesap":$bill}}""")
        assertEquals(1, (n as BillApi.CloseResult.NeedsConfirm).warnings.size)
        val err = BillApi.parseClose(400, """{"error":{"status":"INVALID_ARGUMENT","message":"Ödeme toplamı uyuşmuyor."}}""")
        assertEquals(BillApi.CloseResult.Error("Ödeme toplamı uyuşmuyor."), err)
        assertTrue(BillApi.parseClose(200, """{"result":{"ok":true}}""") is BillApi.CloseResult.Error)
    }

    @Test fun `odeme dizisi ve closeId deseni`() {
        assertEquals(listOf(mapOf("yontem" to "kart", "tutarKurus" to 1200L)), BillApi.singlePayment("kart", 1200))
        val id = BillApi.newCloseId()
        assertTrue(Regex("^[A-Za-z0-9_-]{8,64}$").matches(id))
        assertTrue(id != BillApi.newCloseId())
    }

    @Test fun `masa ozeti - fisi kalmamis acik siparisli masa da gorunur, hesap dugmesi, unutulmus`() {
        val t = Ticket(id = "o1_mutfak", tableId = "b1__a", masaAd = "A", durum = "yeni", istasyon = "mutfak")
        val orders = listOf(
            OpenOrder("o1", "b1__a", "A", 1L, false),
            OpenOrder("o2", "b1__b", "B", 1L, true), OpenOrder("o3", "b1__b", "B", 2L, false),
        )
        val s = TableSummaries.build(listOf(t), 10_000L, orders)
        assertEquals(listOf("b1__a", "b1__b"), s.map { it.tableId })
        assertEquals(1, s[0].acikSiparis); assertTrue(s[0].canBill)
        assertEquals(2, s[1].acikSiparis); assertTrue(s[1].acikKaldi); assertEquals(0, s[1].total)
        assertEquals(listOf("B" to 2), TableSummaries.forgotten(orders).map { it.first to 2 })
        // sipariş listesi yoksa eski davranış: hesap düğmesi yok
        assertTrue(TableSummaries.build(listOf(t), 10_000L).none { it.canBill })
    }

    @Test fun `istasyon menusu - yalniz kendi istasyonu, turkce harf duyarsiz arama`() {
        val items = listOf(
            MenuItem(id = "1", ad = "İçli Köfte", istasyon = "mutfak", kategori = "Ana"),
            MenuItem(id = "2", ad = "Çay", istasyon = "bar", kategori = "İçecek"),
            MenuItem(id = "3", ad = "Izgara", istasyon = "mutfak", kategori = "Ana"),
        )
        assertEquals(listOf("1", "3"), MenuSearch.filter(items, "mutfak", "").map { it.id })
        assertEquals(listOf("1"), MenuSearch.filter(items, "mutfak", "içli").map { it.id })
        assertEquals(listOf("2"), MenuSearch.filter(items, "bar", "İÇECEK").map { it.id })
        assertTrue(MenuSearch.filter(items, "bar", "köfte").isEmpty())
    }
}
