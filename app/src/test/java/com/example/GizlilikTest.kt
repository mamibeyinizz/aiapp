package com.example

import com.example.utils.Gizlilik
import com.example.utils.KonumAciklama
import com.example.utils.KonumAciklama.Durum
import com.example.utils.KonumAciklama.Eylem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class GizlilikTest {
    @Test fun izinVarsa_pencereYok_vardiyaBaslar() {
        assertEquals(Durum.KAPALI to Eylem.VARDIYA_BASLAT, KonumAciklama.basla(izinVar = true, kaliciRet = false))
        assertEquals(Durum.KAPALI to Eylem.VARDIYA_BASLAT, KonumAciklama.basla(izinVar = true, kaliciRet = true))
    }

    @Test fun izinYoksa_herDenemedeAciklama_devamSistemIzni_vazgecKapatir() {
        repeat(2) { assertEquals(Durum.ACIKLAMA to Eylem.PENCERE_AC, KonumAciklama.basla(false, false)) }
        assertEquals(Durum.KAPALI to Eylem.SISTEM_IZNI_ISTE, KonumAciklama.devam(Durum.ACIKLAMA))
        assertEquals(Durum.KAPALI to Eylem.YOK, KonumAciklama.vazgec())
    }

    @Test fun kaliciRet_ayarlaraYonlendirir() {
        // Ret + gerekçe gösterilemiyor → kalıcı.
        assertEquals(true to Eylem.YOK, KonumAciklama.izinSonucu(verildi = false, gerekceGosterilebilir = false))
        assertEquals(false to Eylem.YOK, KonumAciklama.izinSonucu(verildi = false, gerekceGosterilebilir = true))
        assertEquals(false to Eylem.VARDIYA_BASLAT, KonumAciklama.izinSonucu(verildi = true, gerekceGosterilebilir = false))
        assertEquals(Durum.AYARLAR to Eylem.PENCERE_AC, KonumAciklama.basla(false, kaliciRet = true))
        assertEquals(Durum.KAPALI to Eylem.AYARLARI_AC, KonumAciklama.devam(Durum.AYARLAR))
    }

    @Test fun aciklamaMetni_sunucuyaGonderilmezDer() {
        assertTrue(KonumAciklama.METIN.contains("sunucuya gönderilmez ve saklanmaz"))
    }

    @Test fun politikaSabiti_veKullanimYerleri() {
        assertEquals("https://qrmenuofficial.com/gizlilik/personel-uygulamasi/", Gizlilik.POLITIKA_URL)
        val ekran = File("src/main/java/com/example/ui/screens")
        for (f in listOf("LoginScreen.kt", "WaiterMainScreen.kt", "ManagerMainScreen.kt", "AdminMainScreen.kt")) {
            val t = File(ekran, f).readText()
            assertTrue(f, t.contains("Gizlilik.politikayiAc("))
            assertTrue(f, !t.contains("qrmenuofficial.com/gizlilik"))
        }
    }
}
