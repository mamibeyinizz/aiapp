package com.example

import com.example.utils.HazirWindow
import com.example.utils.LastSeenStore
import com.example.utils.NewTicketDetector
import com.example.utils.ReadyTicketDetector
import com.example.utils.SeenReady
import com.example.utils.SeenTicket
import com.example.utils.StationAction
import com.example.utils.StationActions
import com.example.utils.StationUrgency
import com.example.utils.UrgencyLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** F3 saf mantık: eşikler, hazır penceresi, eylemler/alan adları, kalıcı tabanlı detector'lar. */
class StationsTest {
    private val MIN = 60_000L

    private class MemStore : LastSeenStore {
        val m = mutableMapOf<String, Long>()
        override fun get(key: String) = m[key]
        override fun put(key: String, value: Long) { m[key] = value }
    }

    // ───────── gecikme eşikleri ─────────
    @Test fun mutfak_esikleri_alt_uc_dahil() {
        fun l(ms: Long) = StationUrgency.level("mutfak", ms)
        assertEquals(UrgencyLevel.NORMAL, l(0)); assertEquals(UrgencyLevel.NORMAL, l(10 * MIN - 1))
        assertEquals(UrgencyLevel.ATTENTION, l(10 * MIN)); assertEquals(UrgencyLevel.ATTENTION, l(20 * MIN - 1))
        assertEquals(UrgencyLevel.URGENT, l(20 * MIN)); assertEquals(UrgencyLevel.URGENT, l(500 * MIN))
    }

    @Test fun bar_esikleri_alt_uc_dahil() {
        fun l(ms: Long) = StationUrgency.level("bar", ms)
        assertEquals(UrgencyLevel.NORMAL, l(3 * MIN - 1)); assertEquals(UrgencyLevel.ATTENTION, l(3 * MIN))
        assertEquals(UrgencyLevel.ATTENTION, l(6 * MIN - 1)); assertEquals(UrgencyLevel.URGENT, l(6 * MIN))
    }

    @Test fun bilinmeyen_istasyon_mutfak_esigi() {
        assertEquals(StationUrgency.thresholds("mutfak"), StationUrgency.thresholds("?"))
        assertEquals(10 * MIN to 20 * MIN, StationUrgency.thresholds("mutfak"))
        assertEquals(3 * MIN to 6 * MIN, StationUrgency.thresholds("bar"))
    }

    // ───────── hazır penceresi ─────────
    @Test fun hazir_penceresi_30dk_tam_sinirda_gizli() {
        val now = 100 * MIN
        assertEquals(70 * MIN, HazirWindow.cutoffMs(now))
        assertTrue(HazirWindow.visible(now, now))
        assertTrue(HazirWindow.visible(70 * MIN + 1, now))
        assertFalse(HazirWindow.visible(70 * MIN, now)) // tam 30 dk → gizli (hazirAt > şimdi−30dk)
        assertFalse(HazirWindow.visible(10 * MIN, now))
        assertFalse(HazirWindow.visible(null, now))
        assertEquals(15 * MIN, HazirWindow.REQUERY_MS)
    }

    // ───────── eylemler ─────────
    @Test fun mutfak_ve_bar_eylemleri() {
        assertEquals(listOf(StationAction.ONAYLA), StationActions.available("mutfak", "yeni"))
        assertEquals(listOf(StationAction.HAZIR), StationActions.available("mutfak", "hazirlaniyor"))
        assertEquals(listOf(StationAction.ONAYLA, StationAction.HAZIR), StationActions.available("bar", "yeni"))
        assertEquals(listOf(StationAction.HAZIR), StationActions.available("bar", "hazirlaniyor"))
        for (d in listOf("hazir", "teslim", "iptal", "")) {
            assertTrue(StationActions.available("mutfak", d).isEmpty()); assertTrue(StationActions.available("bar", d).isEmpty())
        }
    }

    @Test fun alan_adlari_kurallarla_birebir() {
        assertEquals(
            mapOf("durum" to "hazirlaniyor", "hazirlaniyorAt" to "TS", "hazirlayanUid" to "u1", "hazirlayanAd" to "Ali"),
            StationActions.onaylaFields("TS", "u1", "Ali")
        )
        assertEquals(
            mapOf("durum" to "hazir", "hazirAt" to "TS", "hazirEdenUid" to "u1", "hazirEdenAd" to "Ali"),
            StationActions.hazirFields("TS", "u1", "Ali")
        )
        assertEquals(
            mapOf("durum" to "hazirlaniyor", "geriAlmaAt" to "TS", "geriAlanUid" to "u1"),
            StationActions.geriAlFields("TS", "u1")
        )
    }

    @Test fun yapan_adi_bos_olmaz_ve_80_karakter() {
        assertEquals("Ali", StationActions.actorName("Ali", "ali1", "mutfak"))
        assertEquals("ali1", StationActions.actorName("  ", "ali1", "mutfak"))
        assertEquals("Mutfak", StationActions.actorName("", "", "mutfak"))
        assertEquals(80, StationActions.actorName("x".repeat(200), "", "bar").length)
        assertEquals("Bu fiş başka bir cihazda güncellenmiş.", StationActions.MSG_RACE)
        assertEquals(5_000L, StationActions.UNDO_VISIBLE_MS)
    }

    // ───────── NewTicketDetector (kalıcı lastSeenCreatedAt) ─────────
    private fun st(d: String, t: Long?) = SeenTicket(d, t)

    @Test fun ilk_kurulumda_sessiz_taban_en_buyuk_createdAt() {
        val s = MemStore(); val d = NewTicketDetector(s, "b1", "mutfak")
        assertEquals(0, d.onSnapshot(listOf(st("yeni", 100), st("hazirlaniyor", 300), st("yeni", 200))))
        assertEquals(300L, s.m[NewTicketDetector.key("b1", "mutfak")])
    }

    @Test fun ilk_kurulumda_bos_liste_taban_sifir_sonraki_fis_uyarir() {
        val s = MemStore(); val d = NewTicketDetector(s, "b1", "bar")
        assertEquals(0, d.onSnapshot(emptyList()))
        assertEquals(0L, s.m[NewTicketDetector.key("b1", "bar")])
        assertEquals(1, d.onSnapshot(listOf(st("yeni", 50))))
    }

    @Test fun canli_gelen_fis_uyarir_tekrar_uyarmaz() {
        val s = MemStore(); val d = NewTicketDetector(s, "b1", "mutfak")
        d.onSnapshot(listOf(st("yeni", 100)))
        assertEquals(1, d.onSnapshot(listOf(st("yeni", 100), st("yeni", 200))))
        assertEquals(0, d.onSnapshot(listOf(st("yeni", 100), st("yeni", 200)))) // aynı görüntü tekrar
        assertEquals(0, d.onSnapshot(listOf(st("hazirlaniyor", 100), st("yeni", 200)))) // durum değişimi uyarı değil
        assertEquals(200L, s.m[NewTicketDetector.key("b1", "mutfak")])
    }

    @Test fun arka_planda_gelenler_donuste_TEK_uyari_N_adet() {
        val s = MemStore()
        NewTicketDetector(s, "b1", "mutfak").onSnapshot(listOf(st("yeni", 100)))
        // uygulama öldü/arka plandaydı; yeni detector (yeni oturum) kalıcı tabanı okur
        val back = NewTicketDetector(s, "b1", "mutfak")
        val n = back.onSnapshot(listOf(st("yeni", 100), st("yeni", 210), st("yeni", 220), st("yeni", 230)))
        assertEquals(3, n)
        assertEquals(0, back.onSnapshot(listOf(st("yeni", 100), st("yeni", 210), st("yeni", 220), st("yeni", 230))))
    }

    @Test fun baska_cihazda_hazirlanmaya_alinan_kacan_fis_sayilmaz_ama_taban_ilerler() {
        val s = MemStore(); val d = NewTicketDetector(s, "b1", "mutfak")
        d.onSnapshot(listOf(st("yeni", 100)))
        assertEquals(1, d.onSnapshot(listOf(st("yeni", 200), st("hazirlaniyor", 300))))
        assertEquals(300L, s.m[NewTicketDetector.key("b1", "mutfak")])
    }

    @Test fun createdAt_bos_fis_cokmez_ve_sayilmaz() {
        val s = MemStore(); val d = NewTicketDetector(s, "b1", "mutfak")
        d.onSnapshot(listOf(st("yeni", 100)))
        assertEquals(0, d.onSnapshot(listOf(st("yeni", null), st("yeni", 100))))
    }

    @Test fun taban_sube_ve_istasyona_gore_ayri() {
        val s = MemStore()
        NewTicketDetector(s, "b1", "mutfak").onSnapshot(listOf(st("yeni", 500)))
        // bar için ayrı taban yok → ilk kurulum, sessiz
        assertEquals(0, NewTicketDetector(s, "b1", "bar").onSnapshot(listOf(st("yeni", 100))))
        assertNull(s.m[NewTicketDetector.key("b2", "mutfak")])
        assertEquals(500L, s.m[NewTicketDetector.key("b1", "mutfak")])
    }

    // ───────── ReadyTicketDetector (kalıcı lastSeenHazirAt) ─────────
    private fun rd(durum: String, hazir: Long?, masa: String = "Masa 5", ist: String = "mutfak") = SeenReady(masa, ist, durum, hazir)

    @Test fun garson_ilk_kurulum_sessiz_sonra_hazir_olan_uyarir() {
        val s = MemStore(); val d = ReadyTicketDetector(s, "b1", "g1")
        assertTrue(d.onSnapshot(listOf(rd("hazir", 100), rd("yeni", null))).isEmpty())
        assertEquals(100L, s.m[ReadyTicketDetector.key("b1", "g1")])
        val fresh = d.onSnapshot(listOf(rd("hazir", 100), rd("hazir", 200, "Masa 7", "bar")))
        assertEquals(1, fresh.size)
        assertEquals("Masa 7 · Bar hazır", ReadyTicketDetector.message(fresh))
        assertTrue(d.onSnapshot(listOf(rd("hazir", 100), rd("hazir", 200, "Masa 7", "bar"))).isEmpty())
    }

    @Test fun garson_arka_planda_hazir_olanlar_donuste_tek_toplu_mesaj() {
        val s = MemStore()
        ReadyTicketDetector(s, "b1", "g1").onSnapshot(listOf(rd("hazir", 100)))
        val back = ReadyTicketDetector(s, "b1", "g1")
        val fresh = back.onSnapshot(listOf(rd("hazir", 100), rd("hazir", 300), rd("hazir", 400, "Masa 2", "bar")))
        assertEquals(2, fresh.size)
        assertEquals("2 fiş hazır", ReadyTicketDetector.message(fresh))
    }

    @Test fun garson_hazir_olup_teslim_edilen_uyarmaz_ama_taban_ilerler() {
        val s = MemStore(); val d = ReadyTicketDetector(s, "b1", "g1")
        d.onSnapshot(listOf(rd("yeni", null)))
        assertTrue(d.onSnapshot(listOf(rd("teslim", 250))).isEmpty())
        assertEquals(250L, s.m[ReadyTicketDetector.key("b1", "g1")])
    }

    @Test fun garson_tabani_kullaniciya_ozel() {
        val s = MemStore()
        ReadyTicketDetector(s, "b1", "g1").onSnapshot(listOf(rd("hazir", 100)))
        assertTrue(ReadyTicketDetector(s, "b1", "g2").onSnapshot(listOf(rd("hazir", 50))).isEmpty()) // g2 ilk kurulum
        assertEquals(100L, s.m[ReadyTicketDetector.key("b1", "g1")])
    }
}
