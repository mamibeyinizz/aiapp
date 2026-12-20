package com.example

import com.example.utils.CallableTransport
import com.example.utils.CloudStaffClient
import com.example.utils.CloudUserCreate
import com.example.utils.FeatureFlags
import com.example.utils.SitePairing
import com.example.utils.SitePairing.CodeResult
import com.example.utils.SitePairing.CodeState
import com.example.utils.SitePairing.RotateResult
import com.example.utils.TransportResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.ConnectException

/** B2: eşleştirme kodu biçimi, sayaç, ekran durumu, yanıt/hata eşleme ve istemci istekleri (saf JVM). */
class SitePairingTest {
    @Test fun kodGruplanir() {
        assertEquals("AB3D-EF7H", SitePairing.groupCode("AB3DEF7H"))
        assertEquals("abc", SitePairing.groupCode("abc"))
        assertEquals("ABCDEFGU", SitePairing.groupCode("ABCDEFGU")) // U Crockford'da yok → gruplanmaz
    }

    @Test fun talkBackKarakterKarakterOkur() {
        assertEquals("A, B, 3, D. E, F, 7, H", SitePairing.spokenCode("AB3DEF7H"))
        assertEquals("A, B, 3, D. E, F, 7, H", SitePairing.spokenCode("AB3D-EF7H"))
    }

    @Test fun kalanSureYukariYuvarlanirVeSifirdaDurur() {
        assertEquals(900, SitePairing.remainingSeconds(900_000, 0))
        assertEquals(900, SitePairing.remainingSeconds(900_000, 1))
        assertEquals(1, SitePairing.remainingSeconds(900_000, 899_001))
        assertEquals(0, SitePairing.remainingSeconds(900_000, 900_000))
        assertEquals(0, SitePairing.remainingSeconds(900_000, 2_000_000))
        assertEquals("15:00", SitePairing.countdownText(900))
        assertEquals("0:09", SitePairing.countdownText(9))
        assertEquals("0:00", SitePairing.countdownText(-5))
    }

    @Test fun duyuruMetniYalnizDakikaDegisinceDegisir() {
        val texts = (900 downTo 0).map { SitePairing.minuteAnnouncement(it) }
        val changes = texts.zipWithNext().count { (a, b) -> a != b }
        assertEquals("15 dakika + 'doldu' = 15 değişim", 15, changes)
        assertEquals("Kod 15 dakika daha geçerli", SitePairing.minuteAnnouncement(900))
        assertEquals("Kod 15 dakika daha geçerli", SitePairing.minuteAnnouncement(841))
        assertEquals("Kod 14 dakika daha geçerli", SitePairing.minuteAnnouncement(840))
        assertEquals("Kod 1 dakika daha geçerli", SitePairing.minuteAnnouncement(1))
        assertEquals("Kodun süresi doldu", SitePairing.minuteAnnouncement(0))
    }

    @Test fun durum_kodSuresiDoluncaExpiredVeKodDuser() {
        val shown = SitePairing.toState(CodeResult.Success("AB3DEF7H", 900, false, null), receivedAtMs = 10_000)
        assertEquals(CodeState.Shown("AB3DEF7H", 910_000, false, null), shown)
        assertEquals(shown, SitePairing.tick(shown, 909_999))
        val exp = SitePairing.tick(shown, 910_000)
        assertEquals(CodeState.Expired, exp)
        assertFalse("süresi dolan durumda kod tutulmaz", exp.toString().contains("AB3DEF7H"))
        assertEquals(CodeState.Loading, SitePairing.tick(CodeState.Loading, 1))
        assertEquals(CodeState.Error("x"), SitePairing.toState(CodeResult.Error("x"), 0))
    }

    @Test fun kodYanitiAyristirilir() {
        val ok = SitePairing.parseCreateCode(200, """{"result":{"success":true,"branchId":"b1","kod":"AB3DEF7H","expiresAt":"2027-01-01T00:00:00.000Z","gecerlilikSn":900}}""")
        assertEquals(CodeResult.Success("AB3DEF7H", 900, false, null), ok)
        val linked = SitePairing.parseCreateCode(200, """{"result":{"success":true,"kod":"AB3DEF7H","gecerlilikSn":900,"uyari":"zaten-bagli","bagliSite":"https://eski.example"}}""")
        assertEquals(CodeResult.Success("AB3DEF7H", 900, true, "https://eski.example"), linked)
        // Bozuk/eksik → başarı SAYILMAZ
        for (b in listOf("""{"result":{"success":true,"kod":"ABCDEFGU"}}""", """{"result":{"success":false,"kod":"AB3DEF7H"}}""", """{"result":{}}""", "bozuk", "")) {
            assertEquals(b, CodeResult.Error(SitePairing.MSG_CODE_UNKNOWN), SitePairing.parseCreateCode(200, b))
        }
        assertEquals("gecerlilikSn yoksa 15 dk", 900, (SitePairing.parseCreateCode(200, """{"result":{"success":true,"kod":"AB3DEF7H"}}""") as CodeResult.Success).validForSec)
    }

    @Test fun hatalarTurkceVeAyirtEdici() {
        // Fonksiyon yok / Blaze yok: cloudfunctions.net HTML 404
        assertEquals(CodeResult.Error(SitePairing.MSG_NOT_FOUND), SitePairing.parseCreateCode(404, "<html>Not Found</html>"))
        assertTrue(SitePairing.MSG_NOT_FOUND.contains("Blaze"))
        // Callable NOT_FOUND (şube yok) → sunucunun Türkçe mesajı
        assertEquals(CodeResult.Error("Şube bulunamadı."), SitePairing.parseCreateCode(404, """{"error":{"message":"Şube bulunamadı.","status":"NOT_FOUND"}}"""))
        assertEquals(CodeResult.Error(CloudUserCreate.MSG_FORBIDDEN), SitePairing.parseCreateCode(403, """{"error":{"message":"PERMISSION_DENIED","status":"FORBIDDEN"}}"""))
        assertEquals(CodeResult.Error(CloudUserCreate.MSG_UNAUTHENTICATED), SitePairing.parseCreateCode(401, ""))
        assertEquals(CodeResult.Error(CloudUserCreate.MSG_SERVER), SitePairing.parseCreateCode(500, "boom: stack trace"))
        assertEquals(RotateResult.Error(SitePairing.MSG_NOT_FOUND), SitePairing.parseRotate(404, ""))
    }

    @Test fun yenilemeYanitiAyristirilirAnahtarBeklenmez() {
        assertEquals(RotateResult.Success(1, "2027-01-02T00:00:00.000Z"),
            SitePairing.parseRotate(200, """{"result":{"success":true,"branchId":"b1","epoch":1,"oncekiGecerliBitis":"2027-01-02T00:00:00.000Z"}}"""))
        assertEquals(RotateResult.Success(2, null), SitePairing.parseRotate(200, """{"result":{"success":true,"epoch":2,"oncekiGecerliBitis":null}}"""))
        assertEquals(RotateResult.Error(SitePairing.MSG_ROTATE_UNKNOWN), SitePairing.parseRotate(200, """{"result":{"success":true,"epoch":0}}"""))
        assertEquals(RotateResult.Error(SitePairing.MSG_ROTATE_UNKNOWN), SitePairing.parseRotate(200, "{}"))
    }

    @Test fun siparisAkisiVarsayilanWp() {
        assertEquals("wp", SitePairing.normalizeAkis(null))
        assertEquals("wp", SitePairing.normalizeAkis("baska"))
        assertEquals("uygulama", SitePairing.normalizeAkis("uygulama"))
        assertEquals("Siparişler WP'de", SitePairing.akisLabel("wp"))
        assertEquals("Siparişler uygulamada", SitePairing.akisLabel("uygulama"))
        assertTrue(SitePairing.akisConfirmMessage("uygulama").contains("garson onayı"))
    }

    @Test fun siteDurumuVeYenidenBaglaUyarisi() {
        val f: (Long) -> String = { "T$it" }
        assertEquals(SitePairing.SiteStatus(false, "Bağlı değil", null, false), SitePairing.siteStatus(null, null, null, f))
        assertEquals(SitePairing.SiteStatus(false, "Bağlı değil", null, false), SitePairing.siteStatus("  ", 5, null, f))
        assertEquals(SitePairing.SiteStatus(true, "https://a.example", "Son eşleşme: T5", false), SitePairing.siteStatus("https://a.example", 5, null, f))
        assertTrue("eşleşmeden sonra yenilendi", SitePairing.siteStatus("https://a.example", 5, 6, f).needsRelink)
        assertFalse("yenilemeden sonra eşleşti", SitePairing.siteStatus("https://a.example", 7, 6, f).needsRelink)
    }

    @Test fun bayrakVarsayilanKapali() {
        assertFalse(FeatureFlags.SITE_PAIRING_ENABLED)
    }

    // ───────── İstemci (sahte HTTP) ─────────
    private class Fake(private val r: TransportResult) : CallableTransport {
        val calls = mutableListOf<Pair<String, String>>()
        override fun post(url: String, bearerToken: String, jsonBody: ByteArray): TransportResult {
            calls += url to String(jsonBody, Charsets.UTF_8); return r
        }
    }

    @Test fun istemciIstekleriDogruUcaGider() {
        val f = Fake(TransportResult.Response(200, """{"result":{"success":true,"kod":"AB3DEF7H","gecerlilikSn":900}}"""))
        val c = CloudStaffClient(f, "demo-proj") { }
        assertTrue(c.createPairingCode("tok", "b1") is CodeResult.Success)
        assertEquals("https://europe-west1-demo-proj.cloudfunctions.net/createPairingCode" to """{"data":{"branchId":"b1"}}""", f.calls.single())
        val g = Fake(TransportResult.Response(200, """{"result":{"success":true,"epoch":1}}"""))
        CloudStaffClient(g, "demo-proj") { }.rotateSiteKey("tok", "b1", hemen = true)
        assertEquals("https://europe-west1-demo-proj.cloudfunctions.net/rotateSiteKey" to """{"data":{"branchId":"b1","hemen":true}}""", g.calls.single())
        assertEquals(CodeResult.Error(SitePairing.MSG_NOT_FOUND), CloudStaffClient(f, "") { }.createPairingCode("tok", "b1"))
    }

    @Test fun yenilemeGonderildiktenSonraKopmaBelirsizBaglantiKurulamadiysaAgHatasi() {
        val sent = CloudStaffClient(Fake(TransportResult.Failure(IOException("reset"))), "p") { }
        assertEquals(RotateResult.Error(SitePairing.MSG_ROTATE_UNCERTAIN), sent.rotateSiteKey("t", "b1", false))
        val fCalls = Fake(TransportResult.ConnectFailure(ConnectException("x")))
        val notSent = CloudStaffClient(fCalls, "p") { }
        assertEquals(RotateResult.Error(CloudUserCreate.MSG_NETWORK), notSent.rotateSiteKey("t", "b1", false))
        assertEquals(CodeResult.Error(CloudUserCreate.MSG_NETWORK), notSent.createPairingCode("t", "b1"))
        assertTrue("bağlantı kurulamazsa yeniden denenir", fCalls.calls.size > 1)
    }

    @Test fun kodHicbirKalıcıAlandaYok() {
        // Faz D: isletmeKodu (kalıcı, gizli olmayan işletme kodu) eşleştirme kodu değildir; yalnız o muaf.
        assertNull("Branch modelinde kod alanı yok", com.example.data.Branch::class.java.declaredFields.firstOrNull { it.name.contains("kod", true) && it.name != "isletmeKodu" })
    }
}
