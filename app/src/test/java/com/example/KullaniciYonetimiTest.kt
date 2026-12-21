package com.example

import com.example.data.User
import com.example.utils.FeatureFlags
import com.example.utils.KullaniciArama
import com.example.utils.OturumKapatma
import com.example.utils.Roles
import com.example.utils.SonGiris
import com.example.utils.TekSeferlikSifre
import com.example.utils.TopluSecim
import com.example.utils.UserAdminApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Random
import java.util.TimeZone

/** Admin turu — kullanıcı yönetimi: arama, toplu seçim, son giriş biçimi, şifre bir kez gösterim, callable sözleşmesi. */
class KullaniciYonetimiTest {
    private val ayse = User(uid = "u1", kullaniciAdi = "ayse", ad = "Ayşe Yılmaz", rol = Roles.GARSON, isletmeKodu = "kafe-a")
    private val ismail = User(uid = "u2", kullaniciAdi = "ismail", ad = "İsmail Çelik", rol = Roles.MUTFAK)
    private val mudur = User(uid = "u3", kullaniciAdi = "mudur", ad = "Can Öz", rol = Roles.MUDUR, isletmeKodu = "kafe-a")
    private val admin = User(uid = "u4", kullaniciAdi = "patron", ad = "Patron", rol = Roles.ADMIN)
    private val pasif = User(uid = "u5", kullaniciAdi = "eski", ad = "Eski Garson", rol = Roles.GARSON, aktif = false)
    private val herkes = listOf(ayse, ismail, mudur, admin, pasif)

    // ---- 8. Arama ----

    @Test fun aramaBosSorguListeyiAynenDondurur() {
        assertEquals(herkes, KullaniciArama.suz(herkes, ""))
        assertEquals(herkes, KullaniciArama.suz(herkes, "   "))
    }

    @Test fun aramaTurkceHarfVeBuyukKucukDuyarsiz() {
        assertEquals(listOf(ayse), KullaniciArama.suz(herkes, "AYSE"))
        assertEquals(listOf(ayse), KullaniciArama.suz(herkes, "yılmaz"))
        assertEquals(listOf(ismail), KullaniciArama.suz(herkes, "ISMAIL"))
        assertEquals(listOf(ismail), KullaniciArama.suz(herkes, "çelik"))
        assertEquals(listOf(mudur), KullaniciArama.suz(herkes, "oz"))
    }

    @Test fun aramaKodVeGosterimIleBulur() {
        assertEquals(listOf(ayse, mudur), KullaniciArama.suz(herkes, "kafe-a"))
        assertEquals(listOf(ayse), KullaniciArama.suz(herkes, "@kafe-a ayse"))
    }

    @Test fun aramaTumParcalarEslesmeli() {
        assertEquals(listOf(ayse), KullaniciArama.suz(herkes, "ayşe kafe"))
        assertTrue(KullaniciArama.suz(herkes, "ayşe mutfak-yok").isEmpty())
    }

    // ---- 9. Toplu seçim ----

    @Test fun topluSecimKendiniVeAdminiSecmez() {
        val s = TopluSecim().degistir(admin, "u1").degistir(ayse, "u1").degistir(ismail, "u1")
        assertEquals(setOf("u2"), s.secili)
    }

    @Test fun topluSecimDegistirIkiKezGeriAlir() {
        val s = TopluSecim().degistir(ayse, "x").degistir(ayse, "x")
        assertEquals(0, s.adet)
    }

    @Test fun tumunuYalnizGorunenAktifSecilebilirleriSecer() {
        val s = TopluSecim().tumunu(herkes, "u3")
        assertEquals(setOf("u1", "u2"), s.secili)
    }

    @Test fun hedeflerListedenDusenVePasifleriAtlar() {
        val s = TopluSecim(setOf("u1", "u2", "u5", "silinmis"))
        assertEquals(listOf(ayse, ismail), s.hedefler(herkes))
        assertEquals(listOf(ismail), s.hedefler(listOf(ismail, pasif)))
        assertEquals(0, s.temizle().adet)
        assertTrue(TopluSecim.onayMetni(3).startsWith("3 kullanıcı pasife alınacak"))
    }

    // ---- 6. Son giriş biçimi ----

    private val tz: TimeZone = TimeZone.getTimeZone("Europe/Istanbul")
    private val simdi = 1_766_239_200_000L // 2025-12-20 17:00 İstanbul

    @Test fun sonGirisBugunDunVeTarih() {
        assertEquals("son giriş: 14:20", SonGiris.metin(simdi - (2 * 60 + 40) * 60_000L, simdi, tz))
        assertEquals("son giriş: dün 14:20", SonGiris.metin(simdi - (26 * 60 + 40) * 60_000L, simdi, tz))
        assertEquals("son giriş: 15.12 09:05", SonGiris.metin(simdi - ((5 * 24 + 7) * 60 + 55) * 60_000L, simdi, tz))
    }

    @Test fun sonGirisYoksaHicGirisYapmadi() {
        assertEquals(SonGiris.HIC, SonGiris.metin(null, simdi, tz))
        assertEquals(SonGiris.HIC, SonGiris.metin(0L, simdi, tz))
    }

    // ---- 1. Şifre bir kez gösterim ----

    @Test fun guclusifreHerSinifiIcerirVeKarisanKarakterYok() {
        val rnd = Random(42)
        repeat(200) {
            val s = TekSeferlikSifre.guclu(12, rnd)
            assertEquals(12, s.length)
            assertTrue(s.any { it.isLowerCase() } && s.any { it.isUpperCase() } && s.any { it.isDigit() } && s.any { !it.isLetterOrDigit() })
            assertTrue("karışan karakter: $s", s.none { it in "0O1lI" })
        }
        assertNotEquals(TekSeferlikSifre.guclu(), TekSeferlikSifre.guclu())
    }

    @Test fun uretIkiAlaniDaDoldururVeGecerli() {
        val d = TekSeferlikSifre().uret(rnd = Random(1))
        assertTrue(d.uretildi && d.gecerli && d.gosterilebilir)
        assertEquals(d.sifre, d.tekrar)
        assertFalse(d.yaz("x").uretildi)
    }

    @Test fun eslesmeyenVeyaKisaGecersiz() {
        assertFalse(TekSeferlikSifre().yaz("abc12").yazTekrar("abc12").gecerli)
        assertFalse(TekSeferlikSifre().yaz("abcdef").yazTekrar("abcdeg").gecerli)
        assertTrue(TekSeferlikSifre().yaz("abcdef").yazTekrar("abcdef").gecerli)
    }

    @Test fun kaydedilinceBirKezGosterilirSonraTuketilir() {
        val k = TekSeferlikSifre().yaz("Gizli-123").yazTekrar("Gizli-123").kaydet()
        assertTrue(k.birKezGoster)
        assertEquals("Gizli-123", k.sifre)
        // Kaydedildikten sonra alanlar kilitli; yeniden gönderilemez.
        assertEquals(k, k.yaz("baska").yazTekrar("baska").uret())
        assertFalse(k.gecerli)
        val t = k.tuket()
        assertFalse(t.birKezGoster || t.gosterilebilir)
        assertEquals("", t.sifre)
        // Tüketilmiş durum yeniden doldurulamaz / kaydedilemez.
        assertEquals(t, t.yaz("yeni").uret().kaydet())
    }

    @Test fun toStringSifreyiYazmaz() {
        val k = TekSeferlikSifre().yaz("Gizli-123").yazTekrar("Gizli-123").kaydet()
        assertFalse(k.toString().contains("Gizli-123"))
    }

    @Test fun bosSifreKaydedilmez() {
        assertFalse(TekSeferlikSifre().kaydet().birKezGoster)
    }

    // ---- 5. Oturum kapatma ----

    @Test fun oturumKapatmaKarari() {
        assertFalse(OturumKapatma.zorunluCikis(null, 1000L))
        assertTrue(OturumKapatma.zorunluCikis(2000L, 1000L))
        assertFalse(OturumKapatma.zorunluCikis(1000L, 2000L))
        assertTrue(OturumKapatma.zorunluCikis(1000L, null))
        assertTrue(OturumKapatma.tokenGecersiz("ERROR_USER_TOKEN_EXPIRED"))
        assertFalse(OturumKapatma.tokenGecersiz("ERROR_NETWORK_REQUEST_FAILED"))
        assertFalse(OturumKapatma.tokenGecersiz(null))
    }

    // ---- Callable sözleşmesi ----

    @Test fun parseBasariVardiyaUyarisiVeHata() {
        assertTrue(UserAdminApi.parse(200, """{"result":{"success":true,"rol":"bar"}}""") is UserAdminApi.Basari)
        assertTrue(UserAdminApi.parse(200, """{"result":{"success":false}}""") is UserAdminApi.Hata)
        val u = UserAdminApi.parse(400, """{"error":{"status":"FAILED_PRECONDITION","message":"Kullanıcının açık vardiyası var.","details":{"aktifVardiya":true}}}""")
        assertTrue(u is UserAdminApi.VardiyaUyarisi)
        assertEquals("Kullanıcının açık vardiyası var.", (u as UserAdminApi.VardiyaUyarisi).mesaj)
        val h = UserAdminApi.parse(403, """{"error":{"status":"PERMISSION_DENIED","message":"Bu kullanıcı için yetkiniz yok."}}""")
        assertEquals("Bu kullanıcı için yetkiniz yok.", (h as UserAdminApi.Hata).mesaj)
        assertEquals(UserAdminApi.MSG_NOT_FOUND, (UserAdminApi.parse(404, "") as UserAdminApi.Hata).mesaj)
    }

    @Test fun sonGirislerAyristirilir() {
        val r = (UserAdminApi.parse(200, """{"result":{"success":true,"sonGiris":{"a":1766239200000,"b":null}}}""") as UserAdminApi.Basari).result
        assertEquals(mapOf("a" to 1_766_239_200_000L, "b" to null), UserAdminApi.sonGirisler(r))
    }

    @Test fun olayMetniSifreIcermez() {
        assertEquals("Rol değişti Garson → Bar (Admin)", UserAdminApi.olayMetni("rol", mapOf("rol" to "garson"), mapOf("rol" to "bar"), "Admin"))
        assertEquals("Şifre belirlendi (Can)", UserAdminApi.olayMetni("sifre", null, null, "Can"))
        assertEquals("Şube değişti kafe-a → kafe-b", UserAdminApi.olayMetni("sube", mapOf("isletmeKodu" to "kafe-a"), mapOf("isletmeKodu" to "kafe-b"), ""))
    }

    @Test fun bayrakVarsayilanKapali() {
        assertFalse(FeatureFlags.USER_ADMIN_V2_ENABLED)
    }

    @Test fun yeniUiDosyasindaSifreLoglanmaz() {
        val src = File("src/main/java/com/example/ui/screens/KullaniciYonetimiUi.kt").readText() +
            File("src/main/java/com/example/utils/KullaniciYonetimi.kt").readText()
        assertFalse(Regex("""(Timber|Log\.[diwe]|println)\([^)]*(sifre|Sifre|password)""").containsMatchIn(src))
    }
}
