package com.example

import com.example.data.MenuItem
import com.example.data.MenuOption
import com.example.data.TicketItem
import com.example.utils.CartLine
import com.example.utils.MenuOptions
import com.example.utils.OrderCart
import com.example.utils.TicketLineText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class MenuOptionsTest {
    private val normal = MenuOption("Normal", "Normal", 10000)
    private val duble = MenuOption("Duble", "Duble", 16000)
    private val peynir = MenuOption("Ekstra peynir", "Ekstra peynir", 2500)
    private val aci = MenuOption("Acı", "Acı", 0)
    private val icli = MenuOption("İçli", "İçli", 4000)
    private val lahmacun = MenuItem(
        id = "l", ad = "Lahmacun", fiyatKurus = 10000, istasyon = "mutfak", kategori = "Ana",
        porsiyonlar = listOf(normal, duble), ekstralar = listOf(peynir, aci, icli), ekstraMaks = 2
    )
    private val cay = MenuItem(id = "c", ad = "Çay", fiyatKurus = 2000, istasyon = "bar", kategori = "İçecek")

    @Test fun normKey_turkce_harf_duyarsiz_ve_trim() {
        assertEquals(MenuOptions.normKey(" DUBLE "), MenuOptions.normKey("duble"))
        assertEquals(MenuOptions.normKey("İÇLİ"), MenuOptions.normKey("içli"))
        assertEquals(icli, MenuOptions.find(lahmacun.ekstralar, " içli"))
        assertNull(MenuOptions.find(lahmacun.ekstralar, "sucuk"))
    }

    @Test fun parse_bozuk_satirlari_atlar() {
        val raw = listOf(mapOf("id" to "A", "ad" to "A", "fiyatKurus" to 5L), mapOf("ad" to "B"), "x", mapOf("id" to "C", "ad" to "C", "fiyatKurus" to 1.0))
        assertEquals(listOf(MenuOption("A", "A", 5), MenuOption("C", "C", 1)), MenuOptions.parse(raw))
        assertTrue(MenuOptions.parse(null).isEmpty())
    }

    @Test fun birim_fiyat_ve_etiketler() {
        assertEquals(16000L + 2500, MenuOptions.unitPrice(lahmacun, duble, listOf(peynir, aci)))
        assertEquals(2000L, MenuOptions.unitPrice(cay, null, emptyList()))
        assertTrue(MenuOptions.priceLabel(lahmacun).endsWith("'den"))
        assertEquals(2, MenuOptions.maxExtras(lahmacun))
        assertEquals(1, MenuOptions.maxExtras(lahmacun.copy(ekstralar = listOf(aci), ekstraMaks = 5)))
        assertTrue(lahmacun.copy(wpTukendi = true).tukendiEtkin)
        assertFalse(lahmacun.tukendiEtkin)
    }

    @Test fun her_kombinasyon_ayri_satir_ayni_kombinasyon_adet_artirir() {
        var c = OrderCart().addConfigured(lahmacun, duble, listOf(peynir, aci))
        c = c.addConfigured(lahmacun, duble, listOf(aci, peynir)) // sıra farkı aynı satır
        c = c.addConfigured(lahmacun, normal, emptyList())
        c = c.add(cay.id, cay.ad, cay.fiyatKurus)
        assertEquals(3, c.lines.size)
        assertEquals(3, c.qtyOf("l"))
        val dbl = c.lines.first { it.porsiyonId == "Duble" }
        assertEquals(2, dbl.adet)
        assertEquals(18500L, dbl.fiyatKurus)
        assertEquals(listOf("Acı", "Ekstra peynir"), dbl.ekstralar.map { it.id })
        assertEquals("seçeneksiz ürün anahtarı itemId (geriye uyum)", "c", c.lines.first { it.itemId == "c" }.key)
        assertEquals(2L * 18500 + 10000 + 2000, c.totalKurus)
        // satır bazlı azalt/artır/not
        c = c.remove(dbl.key).increment(dbl.key).setNote(dbl.key, "  az acı ")
        assertEquals(2, c.lines.first { it.key == dbl.key }.adet)
        assertEquals("az acı", c.noteOf(dbl.key))
        assertEquals("", c.noteOf("c"))
    }

    @Test fun istek_kalemleri_porsiyon_ekstra_gonderir_fiyat_gondermez() {
        val c = OrderCart().addConfigured(lahmacun, duble, listOf(peynir)).add("c", "Çay", 2000)
        val items = c.toRequestItems()
        assertEquals(mapOf("itemId" to "l", "adet" to 1, "porsiyonId" to "Duble", "ekstraIdler" to listOf("Ekstra peynir")), items[0])
        assertEquals(mapOf("itemId" to "c", "adet" to 1), items[1])
    }

    @Test fun parmak_izi_porsiyon_ekstra_icerir() {
        val a = OrderCart().addConfigured(lahmacun, duble, listOf(peynir))
        val b = OrderCart().addConfigured(lahmacun, normal, listOf(peynir))
        val d = OrderCart().addConfigured(lahmacun, duble, listOf(aci))
        assertTrue(a.fingerprint("t1") != b.fingerprint("t1"))
        assertTrue(a.fingerprint("t1") != d.fingerprint("t1"))
        assertEquals(a.fingerprint("t1"), OrderCart().addConfigured(lahmacun, duble, listOf(peynir)).fingerprint("t1"))
    }

    @Test fun menuye_gore_gecersiz_satirlar_isaretlenir() {
        val c = OrderCart(listOf(
            CartLine("l", "Lahmacun", 1, 1, porsiyonId = "Duble"),                                       // geçerli
            CartLine("l", "Lahmacun", 1, 1),                                                             // porsiyon yok
            CartLine("l", "Lahmacun", 1, 1, porsiyonId = "Üçlü"),                                        // porsiyon kalkmış
            CartLine("l", "Lahmacun", 1, 1, porsiyonId = "normal", ekstralar = listOf(MenuOption("Sucuk", "Sucuk", 1))), // ekstra kalkmış
            CartLine("l", "Lahmacun", 1, 1, porsiyonId = "Normal", ekstralar = listOf(peynir, aci, icli)), // maks aşımı
            CartLine("c", "Çay", 1, 1, porsiyonId = "Büyük"),                                            // porsiyonsuz üründe porsiyon
        ))
        val bad = c.unavailableIn(listOf(lahmacun, cay))
        assertEquals(c.lines.drop(1).map { it.key }.toSet(), bad)
        assertEquals(c.lines.map { it.key }.toSet(), c.unavailableIn(listOf(lahmacun.copy(wpTukendi = true), cay.copy(tukendi = true))))
        // sunucu itemId döndürür → ürünün tüm satırları
        assertEquals(c.lines.filter { it.itemId == "l" }.map { it.key }.toSet(), c.keysOfItems(listOf("l")))
        assertSame(c, c.without(emptySet()))
    }

    @Test fun fis_satir_metni() {
        val k = TicketItem(itemId = "l", ad = "Lahmacun", adet = 2, porsiyonAd = "Duble", ekstraAdlar = listOf("Ekstra peynir", "Acı"))
        assertEquals("2 × Lahmacun (Duble)", TicketLineText.title(k))
        assertEquals("+ Ekstra peynir, + Acı", TicketLineText.extras(k.ekstraAdlar))
        assertEquals("1 × Çay", TicketLineText.title(TicketItem(ad = "Çay", adet = 1)))
        assertNull(TicketLineText.extras(emptyList()))
        assertNull(TicketLineText.extras(listOf(" ")))
    }
}
