package com.example

import com.example.utils.GirisPlani
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Faz D: giriş deneme sırası, en çok 2 Auth isteği, hata mesajı sızdırmazlık. */
class GirisPlaniTest {
    private class AuthHata(val kod: String) : Exception(kod)

    private fun plan(ad: String, kod: String = "") = GirisPlani.olustur(ad, kod) as GirisPlani.Plan

    /** [yanit]: e-posta → null (başarı) ya da hata kodu. Denenen e-postaları döndürür. */
    private fun calistir(p: GirisPlani.Plan, yanit: (String) -> String?): Pair<GirisPlani.Yurutme, List<String>> {
        val denenen = mutableListOf<String>()
        val r = runBlocking {
            GirisPlani.yurut(p, { (it as? AuthHata)?.kod }) { e ->
                denenen += e
                yanit(e)?.let { throw AuthHata(it) }
            }
        }
        return r to denenen
    }

    @Test fun kodsuz_tek_deneme_eski_bicim() {
        val p = plan("Mehmet")
        assertEquals(listOf("mehmet@qrservis.local"), p.epostalar)
        val (r, d) = calistir(p) { "ERROR_INVALID_CREDENTIAL" }
        assertEquals(1, d.size)
        assertTrue(r is GirisPlani.Basarisiz)
        assertEquals("X", GirisPlani.hataMesaji(p, "ERROR_INVALID_CREDENTIAL", "X"))
    }

    @Test fun kod_alani_once_kodlu_sonra_eski() {
        val p = plan("mehmet", " KafeAdi ")
        assertEquals(listOf("mehmet+kafeadi@qrservis.local", "mehmet@qrservis.local"), p.epostalar)
        val (r, d) = calistir(p) { if (it.contains("+")) "ERROR_INVALID_CREDENTIAL" else null }
        assertEquals(GirisPlani.Basarili(1), r)
        assertEquals(2, d.size)
    }

    @Test fun kodlu_basari_tek_istek() {
        val (r, d) = calistir(plan("mehmet", "kafeadi")) { null }
        assertEquals(GirisPlani.Basarili(0), r)
        assertEquals(1, d.size)
    }

    @Test fun kullanici_adi_alaninda_at_kod_alan_kodundan_once_gelir() {
        assertEquals("mehmet+kafeadi@qrservis.local", plan("mehmet@kafeadi", "baska").epostalar[0])
        assertEquals("mehmet+kafeadi@qrservis.local", plan("mehmet @kafeadi").epostalar[0])
    }

    @Test fun basarisiz_giris_en_fazla_iki_istek_ve_genel_mesaj() {
        for (k in listOf("ERROR_INVALID_CREDENTIAL", "ERROR_USER_NOT_FOUND", "ERROR_WRONG_PASSWORD")) {
            val p = plan("mehmet", "kafeadi")
            val (r, d) = calistir(p) { k }
            assertEquals(GirisPlani.MAX_DENEME, d.size)
            val b = r as GirisPlani.Basarisiz
            assertEquals(GirisPlani.GENEL_HATA, GirisPlani.hataMesaji(p, b.hataKodu, "X"))
        }
        // İki denemenin hata kodu farklı olsa da mesaj aynı (hangisinin düştüğü sızmaz).
        val p = plan("mehmet", "kafeadi")
        val (r1, _) = calistir(p) { if (it.contains("+")) "ERROR_USER_NOT_FOUND" else "ERROR_INVALID_CREDENTIAL" }
        val (r2, _) = calistir(p) { if (it.contains("+")) "ERROR_INVALID_CREDENTIAL" else "ERROR_USER_NOT_FOUND" }
        assertEquals(
            GirisPlani.hataMesaji(p, (r1 as GirisPlani.Basarisiz).hataKodu, "X"),
            GirisPlani.hataMesaji(p, (r2 as GirisPlani.Basarisiz).hataKodu, "X")
        )
    }

    @Test fun ag_hatasinda_yedege_gecilmez() {
        val (r, d) = calistir(plan("mehmet", "kafeadi")) { "ERROR_NETWORK_REQUEST_FAILED" }
        assertEquals(1, d.size)
        assertEquals("ag", GirisPlani.hataMesaji(plan("mehmet", "kafeadi"), (r as GirisPlani.Basarisiz).hataKodu, "ag"))
        val (_, d2) = calistir(plan("mehmet", "kafeadi")) { "ERROR_USER_DISABLED" }
        assertEquals(1, d2.size)
    }

    @Test fun gecersiz_kod_ve_bos_ad_istek_yapmadan_hata() {
        assertTrue(GirisPlani.olustur("mehmet", "-x") is GirisPlani.Hata)
        assertTrue(GirisPlani.olustur("mehmet@admin", "") is GirisPlani.Hata)
        assertTrue(GirisPlani.olustur("@kafeadi", "") is GirisPlani.Hata)
        assertTrue(GirisPlani.olustur("meh+met", "kafeadi") is GirisPlani.Hata)
        // Kodsuz eski davranış korunur ("+" içeren eski ad bile olduğu gibi denenir).
        assertEquals(listOf("meh+met@qrservis.local"), plan("meh+met").epostalar)
    }
}
