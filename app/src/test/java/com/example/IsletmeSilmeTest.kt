package com.example

import com.example.utils.FeatureFlags
import com.example.utils.IsletmeSilme
import com.example.utils.IsletmeSilme.Adim
import com.example.utils.JsonYaz
import com.example.utils.MiniJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** KVKK: "İşletmeyi ve tüm verisini sil" durum makinesi. */
class IsletmeSilmeTest {
    private val bas = IsletmeSilme.baslat("kafe-a", "Kafe A")

    @Test fun mutluYol() {
        var d = bas
        assertEquals(Adim.DISA_AKTAR, d.adim)
        d = IsletmeSilme.ileri(IsletmeSilme.disaAktarildi(d))
        assertEquals(Adim.OZET, d.adim)
        assertTrue(d.indirildi)
        assertEquals(d, IsletmeSilme.ileri(d)) // özet yüklenmeden ilerlemez
        d = IsletmeSilme.ileri(IsletmeSilme.ozetYuklendi(d, mapOf("users" to 3L, "orders" to 10L)))
        assertEquals(Adim.ONAY, d.adim)
        assertEquals(d, IsletmeSilme.ileri(d)) // onaysız ilerlemez
        d = IsletmeSilme.ileri(IsletmeSilme.onayYaz(d, " kafe-a "))
        assertEquals(Adim.ILERLEME, d.adim)
        assertEquals("pasif", d.sunucuAdim)
        d = IsletmeSilme.sunucudan(d, "veri", mapOf("auth" to 3L), null)
        assertEquals(Adim.ILERLEME, d.adim)
        assertEquals(2f / 5f, d.ilerlemeOrani, 0.001f)
        d = IsletmeSilme.sunucudan(d, "bitti", mapOf("auth" to 3L, "orders" to 10L), null)
        assertEquals(Adim.BITTI, d.adim)
        assertEquals(1f, d.ilerlemeOrani, 0.001f)
    }

    @Test fun disaAktarmaAtlanabilir() {
        assertEquals(Adim.OZET, IsletmeSilme.ileri(bas).adim)
    }

    @Test fun onayKoduBirebir() {
        val o = IsletmeSilme.ileri(IsletmeSilme.ozetYuklendi(IsletmeSilme.ileri(bas), emptyMap()))
        for (yanlis in listOf("", "Kafe-A", "kafe", "Kafe A", "kafe-a2")) assertFalse(yanlis, IsletmeSilme.onayYaz(o, yanlis).onayGecerli)
        assertTrue(IsletmeSilme.onayYaz(o, "kafe-a").onayGecerli)
        // Kodsuz (eski) şube: ad birebir
        val k = IsletmeSilme.baslat(null, "Eski Şube").copy(adim = Adim.ONAY)
        assertTrue(IsletmeSilme.onayYaz(k, "Eski Şube").onayGecerli)
        assertFalse(IsletmeSilme.onayYaz(k, "eski şube").onayGecerli)
        assertFalse(IsletmeSilme.baslat("", "").copy(adim = Adim.ONAY).onayGecerli)
    }

    @Test fun geriSilmeBasladiktanSonraYok() {
        val onay = IsletmeSilme.onayYaz(IsletmeSilme.ileri(IsletmeSilme.ozetYuklendi(IsletmeSilme.ileri(bas), emptyMap())), "kafe-a")
        assertEquals(Adim.OZET, IsletmeSilme.geri(onay).adim)
        assertEquals("geri dönünce onay silinir", "", IsletmeSilme.geri(onay).onayMetni)
        val ilerleme = IsletmeSilme.ileri(onay)
        assertEquals(ilerleme, IsletmeSilme.geri(ilerleme))
        assertEquals(ilerleme, IsletmeSilme.ileri(ilerleme))
        assertEquals(ilerleme, IsletmeSilme.onayYaz(ilerleme, "x"))
    }

    @Test fun sunucuGuncellemesiYalnizIlerlemedeVeHataKorunur() {
        assertEquals(bas, IsletmeSilme.sunucudan(bas, "bitti", emptyMap(), null))
        val i = bas.copy(adim = Adim.ILERLEME, sunucuAdim = "auth")
        val h = IsletmeSilme.sunucudan(i, "auth", emptyMap(), "Auth: 1 hesap silinemedi")
        assertEquals(Adim.ILERLEME, h.adim)
        assertEquals("Auth: 1 hesap silinemedi", h.hata)
        assertEquals("auth", IsletmeSilme.sunucudan(i, "bilinmeyen", emptyMap(), null).sunucuAdim)
        assertEquals("ağ", IsletmeSilme.cagriHatasi(i, "ağ").hata)
    }

    @Test fun ozetAyiklamaVeMetin() {
        val r = MiniJson.parse("""{"sayilar":{"users":2,"orders":5,"menu":3}}""") as Map<*, *>
        val o = IsletmeSilme.ozetAyikla(r)
        assertEquals(mapOf("users" to 2L, "orders" to 5L, "menu" to 3L), o)
        assertTrue(IsletmeSilme.ozetMetni(o).startsWith("2 kullanıcı ve giriş hesabı, 8 kayıt"))
    }

    @Test fun jsonYazGidisDonus() {
        val v = mapOf("a" to "Ç\"\n\\", "n" to 5.0, "x" to 1.5, "l" to listOf(1L, null, true), "m" to mapOf("k" to "v"))
        val s = JsonYaz.yaz(v)
        assertEquals("""{"a":"Ç\"\n\\","n":5,"x":1.5,"l":[1,null,true],"m":{"k":"v"}}""", s)
        assertEquals("v", ((MiniJson.parse(s) as Map<*, *>)["m"] as Map<*, *>)["k"])
    }

    @Test fun bayrakKapaliVeEskiAkisUyarisi() {
        assertFalse(FeatureFlags.BRANCH_DELETE_V2_ENABLED)
        assertEquals("Yalnız şube kaydı silinir, veriler kalır.", IsletmeSilme.ESKI_UYARI)
        val src = File("src/main/java/com/example/ui/screens/BranchDetailScreen.kt").readText()
        assertTrue(src.contains("if (com.example.utils.FeatureFlags.BRANCH_DELETE_V2_ENABLED) showBranchDeleteV2 = true else showDeleteBranchDialog = true"))
        assertTrue(File("src/main/java/com/example/ui/screens/AdminMainScreen.kt").readText().contains("IsletmeSilme.ESKI_UYARI"))
    }
}
