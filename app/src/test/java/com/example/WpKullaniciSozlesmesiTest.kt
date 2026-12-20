package com.example

import com.example.utils.MiniJson
import com.example.utils.WpKullaniciSozlesmesi as W
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Faz D: WP /create-user isteği ve yanıt onayı (eski eklenti kodlu hesap AÇAMAZ, onaysız yanıt hata). */
class WpKullaniciSozlesmesiTest {
    private fun j(s: String) = MiniJson.parse(s) as Map<*, *>

    @Test fun kodsuz_sube_istek_eski_alanlarla_aynen() {
        val r = W.istek(" Ali ", "sifre1", "garson", " Ali V ", "b1", null)
        assertEquals(mapOf("kullaniciAdi" to "ali", "sifre" to "sifre1", "rol" to "garson", "ad" to "Ali V", "branchId" to "b1"), r)
        assertEquals(W.Basarili, W.degerlendir(r, true, j("""{"success":true}""")))
        assertEquals(W.SunucuHatasi, W.degerlendir(r, false, j("""{"success":false,"msg":"x"}""")))
    }

    @Test fun kodlu_sube_istekte_kullaniciAdi_yok_eposta_var() {
        val r = W.istek("Mehmet", "sifre1", "garson", "M", "b1", "kafe-a")
        assertFalse(r.containsKey("kullaniciAdi"))
        assertEquals("mehmet", r["kodluKullaniciAdi"])
        assertEquals("kafe-a", r["isletmeKodu"])
        assertEquals("mehmet+kafe-a@qrservis.local", r["eposta"])
    }

    @Test fun kodlu_sube_yanit_onayi() {
        val r = W.istek("mehmet", "sifre1", "garson", "M", "b1", "kafe-a")
        assertEquals(W.Basarili, W.degerlendir(r, true, j("""{"success":true,"isletmeKodu":"kafe-a","email":"mehmet+kafe-a@qrservis.local"}""")))
        // başarı ama onay yok / yanlış e-posta / yanlış kod → güncelle
        for (y in listOf("""{"success":true}""", """{"success":true,"isletmeKodu":"kafe-a","email":"mehmet@qrservis.local"}""",
                """{"success":true,"isletmeKodu":"kafe-b","email":"mehmet+kafe-a@qrservis.local"}""")) {
            assertTrue(y, W.degerlendir(r, true, j(y)) is W.Guncelle)
        }
        // eski eklenti hatası (kodu tanımıyor) → güncelle; yeni eklenti hatası → sunucu mesajı
        assertEquals(W.Guncelle(W.GUNCELLE_MESAJI), W.degerlendir(r, false, j("""{"success":false,"msg":"Kullanıcı adı gerekli"}""")))
        assertEquals(W.Guncelle(W.GUNCELLE_MESAJI), W.degerlendir(r, false, null))
        assertEquals(W.SunucuHatasi, W.degerlendir(r, false, j("""{"success":false,"isletmeKodu":"kafe-a","msg":"Bu kullanıcı adı zaten kullanılıyor"}""")))
    }
}
