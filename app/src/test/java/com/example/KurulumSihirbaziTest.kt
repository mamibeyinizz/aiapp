package com.example

import com.example.data.Branch
import com.example.data.User
import com.example.utils.KurulumSihirbazi as K
import com.example.utils.KurulumSihirbazi.Adim
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Faz D sihirbaz durum makinesi: adım atlanamaz, kayıt adımları yalnız olayla ilerler, veriden devam. */
class KurulumSihirbaziTest {
    private val kodlu = Branch(id = "b1", ad = "Kafe", isletmeKodu = "kafe")
    private val mudur = User(uid = "u1", rol = "mudur", branchId = "b1", kullaniciAdi = "ali", isletmeKodu = "kafe")

    @Test fun tam_akis_sirasi() {
        var d = K.Durum()
        assertEquals(Adim.SUBE, d.adim)
        assertNull("şube oluşmadan ileri yok", K.ileri(d))
        assertEquals(d, K.mudurOlustu(d))
        d = K.subeOlustu(d, "b1")
        assertEquals(Adim.MUDUR, d.adim); assertEquals("b1", d.branchId)
        assertNull("müdür oluşmadan ileri yok", K.ileri(d))
        assertNull("oluşmuş şubeye geri dönülmez", K.geri(d))
        assertEquals("ikinci şube olayı yok sayılır", d, K.subeOlustu(d, "b2"))
        d = K.mudurOlustu(d)
        assertEquals(Adim.OZET, d.adim); assertTrue(d.mudurOlustu)
        assertNull(K.geri(d))
        d = K.ileri(d)!!
        assertEquals(Adim.KONTROL, d.adim)
        assertEquals(Adim.OZET, K.geri(d)!!.adim)
        assertNull(K.ileri(d))
    }

    @Test fun bos_branchId_ile_ilerlenmez() {
        assertEquals(Adim.SUBE, K.subeOlustu(K.Durum(), "").adim)
    }

    @Test fun veriden_devam() {
        assertEquals(K.Durum(Adim.MUDUR, "b1"), K.devam(kodlu, emptyList()))
        assertTrue(K.yarimKaldi(kodlu, listOf(mudur.copy(branchId = "b2"), mudur.copy(rol = "garson"))))
        assertEquals(Adim.OZET, K.devam(kodlu, listOf(mudur))!!.adim)
        assertFalse(K.yarimKaldi(kodlu, listOf(mudur)))
        assertNull("kodsuz şube sihirbaz şubesi değil", K.devam(kodlu.copy(isletmeKodu = null), emptyList()))
        assertFalse(K.yarimKaldi(kodlu.copy(isletmeKodu = ""), emptyList()))
    }

    @Test fun adim_dogrulamalari() {
        assertNotNull(K.subeHatasi("", "kafe"))
        assertNotNull(K.subeHatasi("Kafe", "admin"))
        assertNotNull(K.subeHatasi("Kafe", "-kafe"))
        assertNull(K.subeHatasi("Kafe", "kafe"))
        assertNotNull(K.mudurHatasi("", "ali", "sifre12"))
        assertNotNull(K.mudurHatasi("Ali", "a+b", "sifre12"))
        assertNotNull(K.mudurHatasi("Ali", "ali", "12345"))
        assertNull(K.mudurHatasi("Ali", "Ali.Veli", "sifre12"))
    }

    @Test fun sifre_uretimi() {
        val a = K.sifreUret(); val b = K.sifreUret()
        assertEquals(10, a.length)
        assertTrue(a != b)
        assertTrue(a.none { it in "0O1lI" })
        assertNull(K.mudurHatasi("Ali", "ali", a))
    }

    @Test fun kontrol_listesi_gerekenleri_icerir() {
        val t = K.KONTROL_LISTESI.joinToString(" ")
        for (s in listOf("30 sn", "https", "1.3.2", "Sipariş akışı", "menü eşitlendi")) assertTrue(s, t.contains(s, ignoreCase = true))
    }
}
