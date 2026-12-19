package com.example

import com.example.data.Ticket
import com.example.utils.BranchWindow
import com.example.utils.KomiQueue
import com.example.utils.ManagerBoard
import com.example.utils.StationActions
import com.example.utils.StationUrgency
import com.example.utils.TableSummaries
import com.example.utils.TicketUrgency
import com.example.utils.UrgencyLevel
import com.google.firebase.Timestamp
import java.util.Date
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BranchBoardTest {
    private val now = 1_800_000_000_000L
    private val min = 60_000L
    private fun ts(agoMs: Long) = Timestamp(Date(now - agoMs))
    private fun t(
        id: String, durum: String, istasyon: String = "mutfak", table: String = "t1", masa: String = "Masa 1",
        created: Long? = 0, hazir: Long? = null, kaynak: String = "garson", uid: String = "g1"
    ) = Ticket(
        id = id, tableId = table, masaAd = masa, istasyon = istasyon, durum = durum,
        createdAt = created?.let { ts(it) }, hazirAt = hazir?.let { ts(it) }, kaynak = kaynak, olusturanUid = uid
    )

    @Test fun hazir_esigi_5_10_dk() {
        assertEquals(UrgencyLevel.NORMAL, StationUrgency.hazirLevel(5 * min - 1))
        assertEquals(UrgencyLevel.ATTENTION, StationUrgency.hazirLevel(5 * min))
        assertEquals(UrgencyLevel.ATTENTION, StationUrgency.hazirLevel(10 * min - 1))
        assertEquals(UrgencyLevel.URGENT, StationUrgency.hazirLevel(10 * min))
        assertEquals(5 * min, StationUrgency.HAZIR_ATTENTION_MS)
        assertEquals(10 * min, StationUrgency.HAZIR_URGENT_MS)
        // F3 eşikleri değişmedi
        assertEquals(UrgencyLevel.URGENT, StationUrgency.level("bar", 6 * min))
        assertEquals(UrgencyLevel.ATTENTION, StationUrgency.level("mutfak", 10 * min))
    }

    @Test fun aciliyet_hazirda_hazirAt_digerlerinde_createdAt() {
        // 30 dk önce açıldı ama 2 dk önce hazır oldu → teslim bekleme 2 dk → normal
        assertEquals(UrgencyLevel.NORMAL, TicketUrgency.level(t("a", "hazir", created = 30 * min, hazir = 2 * min), now))
        assertEquals(UrgencyLevel.URGENT, TicketUrgency.level(t("b", "hazir", created = 30 * min, hazir = 11 * min), now))
        assertEquals(UrgencyLevel.URGENT, TicketUrgency.level(t("c", "yeni", created = 21 * min), now))
        assertEquals(UrgencyLevel.NORMAL, TicketUrgency.level(t("d", "yeni", created = null), now))
        assertEquals(UrgencyLevel.NORMAL, TicketUrgency.level(t("e", "teslim", created = 99 * min), now))
    }

    @Test fun komi_kuyrugu_yalniz_hazir_en_eski_ustte_hazirAtsiz_sonda() {
        val q = KomiQueue.order(listOf(
            t("yeni", "yeni"), t("h3", "hazir", hazir = 1 * min), t("h1", "hazir", hazir = 9 * min),
            t("hn", "hazir", hazir = null), t("h2", "hazir", hazir = 4 * min), t("teslim", "teslim")
        ))
        assertEquals(listOf("h1", "h2", "h3", "hn"), q.map { it.id })
    }

    @Test fun masa_ozeti_sayilar_en_eski_bekleme_ve_wp_numarali_qr_fisi_dahil() {
        val list = listOf(
            t("a_m", "yeni", table = "t1", masa = "Masa 1", created = 3 * min),
            t("a_b", "hazir", istasyon = "bar", table = "t1", masa = "Masa 1", created = 9 * min, hazir = 1 * min),
            // WP panelinden onaylanan QR fişi: olusturanUid bir WP numarası; yine de görünür
            t("q_m", "hazirlaniyor", table = "t2", masa = "Masa 2", created = 7 * min, kaynak = "qr", uid = "4821"),
            t("old", "teslim", table = "t1"), t("iptal", "iptal", table = "t3")
        )
        val s = TableSummaries.build(list, now)
        assertEquals(listOf("t1", "t2"), s.map { it.key })   // hazır fişi olan masa önce
        val t1 = s[0]
        assertEquals(Triple(1, 0, 1), Triple(t1.yeni, t1.hazirlaniyor, t1.hazir))
        assertEquals(9 * min, t1.oldestWaitMs)
        assertEquals(2, t1.total)
        assertFalse(t1.hasQr)
        val t2 = s[1]
        assertTrue(t2.hasQr)
        assertEquals(1, t2.hazirlaniyor)
        assertEquals(7 * min, t2.oldestWaitMs)
        assertEquals("4821", t2.tickets.single().olusturanUid)
    }

    @Test fun masa_sirasi_hazirsizlar_en_uzun_bekleyen_once_ve_bos_liste() {
        val s = TableSummaries.build(listOf(
            t("x", "yeni", table = "a", masa = "A", created = 2 * min),
            t("y", "yeni", table = "b", masa = "B", created = 8 * min),
            t("z", "yeni", table = "c", masa = "C", created = null)
        ), now)
        assertEquals(listOf("b", "a", "c"), s.map { it.key })
        assertEquals(null, s.last().oldestWaitMs)
        assertTrue(TableSummaries.build(emptyList(), now).isEmpty())
    }

    @Test fun tableId_yoksa_masaAd_ile_gruplanir() {
        val s = TableSummaries.build(listOf(t("a", "yeni", table = "", masa = "Bahçe 3"), t("b", "yeni", table = "", masa = "Bahçe 3")), now)
        assertEquals(1, s.size)
        assertEquals("Bahçe 3", s[0].masaAd)
        assertEquals(2, s[0].yeni)
    }

    @Test fun pano_sayaclari_ve_gecikmis_liste() {
        val list = listOf(
            t("m1", "yeni", created = 25 * min),                       // mutfak gecikti
            t("m2", "hazirlaniyor", created = 12 * min),               // mutfak dikkat
            t("m3", "yeni", created = 1 * min),                        // normal
            t("b1", "yeni", istasyon = "bar", created = 7 * min),      // bar gecikti
            t("b2", "hazir", istasyon = "bar", created = 30 * min, hazir = 6 * min), // teslim dikkat
            t("b3", "hazir", istasyon = "bar", created = 30 * min, hazir = 1 * min)  // normal
        )
        val c = ManagerBoard.counts(list, now).associateBy { it.istasyon }
        assertEquals(listOf(2, 1, 0, 1), c.getValue("mutfak").let { listOf(it.yeni, it.hazirlaniyor, it.hazir, it.gecikti) })
        assertEquals(listOf(1, 0, 2, 1), c.getValue("bar").let { listOf(it.yeni, it.hazirlaniyor, it.hazir, it.gecikti) })
        val od = ManagerBoard.overdue(list, now).map { it.id }
        assertEquals(listOf("m1", "m2", "b1", "b2"), od)   // en uzun bekleyen üstte: 25, 12, 7, 6 dk
    }

    @Test fun teslim_alanlari_kural_ile_birebir() {
        val f = StationActions.teslimFields("TS", "u1", "Ad")
        assertEquals(setOf("durum", "teslimAt", "teslimEdenUid", "teslimEdenAd"), f.keys)
        assertEquals("teslim", f["durum"]); assertEquals("u1", f["teslimEdenUid"])
        val g = StationActions.teslimGeriAlFields("TS", "u1")
        assertEquals(setOf("durum", "teslimGeriAlmaAt", "teslimGeriAlanUid"), g.keys)
        assertEquals("hazir", g["durum"]); assertEquals("u1", g["teslimGeriAlanUid"])
    }

    @Test fun pencere_12_saat() {
        assertEquals(now - 12 * 60 * min, BranchWindow.cutoffMs(now))
        assertEquals(200, BranchWindow.TICKET_LIMIT)
        assertEquals(50, BranchWindow.PENDING_QR_LIMIT)
    }
}
