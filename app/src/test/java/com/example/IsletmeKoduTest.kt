package com.example

import com.example.utils.IsletmeKodu
import com.example.utils.MiniJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

/** Faz D: shared/test-vectors/isletme-kodu.json — TS isletmeKodu.test.ts ile aynı vektörler. */
class IsletmeKoduTest {
    private val v: Map<*, *> = run {
        val f = listOf(File("../shared/test-vectors/isletme-kodu.json"), File("shared/test-vectors/isletme-kodu.json")).first { it.isFile }
        MiniJson.parse(f.readText()) as Map<*, *>
    }

    private fun maps(k: String) = (v[k] as List<*>).map { it as Map<*, *> }
    private fun strs(k: String) = (v[k] as List<*>).map { it as String }

    @Test fun ayrac_ve_alan_adi_vektorle_ayni() {
        assertEquals(v["ayrac"], IsletmeKodu.AYRAC.toString())
        assertEquals(v["alanAdi"], IsletmeKodu.ALAN_ADI)
    }

    @Test fun eposta_bicimi_vektorleri() {
        for (c in maps("eposta")) {
            val ad = c["kullaniciAdi"] as String
            val kod = c["kod"] as String?
            if (c["hata"] == true) {
                try { IsletmeKodu.eposta(ad, kod); fail("hata bekleniyordu: $ad/$kod") } catch (_: IllegalArgumentException) {}
            } else {
                assertEquals("$ad/$kod", c["beklenen"], IsletmeKodu.eposta(ad, kod))
            }
        }
    }

    @Test fun kod_dogrulama_ve_ayrilmis_kodlar() {
        strs("kodGecerli").forEach { assertNull(it, IsletmeKodu.dogrula(it)) }
        strs("kodGecersiz").forEach { assertNotNull(it, IsletmeKodu.dogrula(it)) }
        strs("ayrilmis").forEach { assertEquals(it, IsletmeKodu.Hata.AYRILMIS, IsletmeKodu.dogrula(it)) }
        assertEquals(strs("ayrilmis").toSet(), IsletmeKodu.AYRILMIS)
    }

    @Test fun mehmet_at_kafeadi_ayristirma_ve_gosterim() {
        for (c in maps("ayristir")) {
            val r = IsletmeKodu.ayristir(c["girdi"] as String)
            assertEquals(c["girdi"] as String, IsletmeKodu.Ayrisim(c["kullaniciAdi"] as String, c["kod"] as String?), r)
        }
        for (c in maps("gosterim")) {
            assertEquals(c["beklenen"], IsletmeKodu.gosterim(c["kullaniciAdi"] as String, c["kod"] as String?))
        }
    }

    @Test fun ad_slug_onerisi_ve_adaylar() {
        for (c in maps("oneri")) {
            val o = IsletmeKodu.oner(c["ad"] as String)
            assertEquals(c["ad"] as String, c["beklenen"], o)
            assertTrue(o, IsletmeKodu.gecerli(o))
        }
        for (c in maps("adaylar")) {
            val r = IsletmeKodu.adaylar(c["ad"] as String, (c["n"] as Long).toInt())
            assertEquals(c["beklenen"], r)
            r.forEach { assertTrue(it, IsletmeKodu.gecerli(it)) }
        }
    }

    @Test fun eski_eposta_degismedi() {
        assertEquals("mehmet@qrservis.local", IsletmeKodu.eskiEposta(" Mehmet "))
    }
}
