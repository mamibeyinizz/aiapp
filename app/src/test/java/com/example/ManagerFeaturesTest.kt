package com.example

import com.example.data.Announcement
import com.example.data.Call
import com.example.data.Shift
import com.example.data.User
import com.example.utils.AnnouncementReads
import com.example.utils.DayReport
import com.example.utils.ForgottenShift
import com.example.utils.TeamRoster
import com.google.firebase.Timestamp
import java.io.File
import java.util.Date
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Müdür özellikleri: Ekip sıralaması, unutulmuş vardiya saat doğrulaması, gün sonu hesapları, duyuru okunma oranı. */
class ManagerFeaturesTest {
    private val H = 3_600_000L
    private val M = 60_000L
    private fun ts(ms: Long) = Timestamp(Date(ms))

    // ───────── 1) Ekip sıralaması ─────────
    @Test fun ekip_siralama_vardiyada_molada_degil_sonra_ad() {
        val users = listOf(
            User(uid = "u1", ad = "Zeynep"), User(uid = "u2", ad = "ali"), User(uid = "u3", ad = "Çağrı"),
            User(uid = "u4", ad = "Ömer"), User(uid = "u5", ad = "Burak"), User(uid = "u6", ad = "", kullaniciAdi = "can"),
        )
        val shifts = mapOf(
            "u1" to Shift(id = "s1", garsonUid = "u1", molada = false),
            "u4" to Shift(id = "s4", garsonUid = "u4", molada = true),
            "u5" to Shift(id = "s5", garsonUid = "u5", molada = false),
        )
        val sorted = TeamRoster.sort(users, shifts).map { it.uid }
        // vardiyada: Burak, Zeynep · molada: Ömer · değil: ali, can, Çağrı (Türkçe sıra: c < ç)
        assertEquals(listOf("u5", "u1", "u4", "u2", "u6", "u3"), sorted)
        assertEquals(TeamRoster.Status.OFF, TeamRoster.status(null))
        assertEquals(TeamRoster.Status.ON_BREAK, TeamRoster.status(shifts["u4"]))
    }

    @Test fun ekip_siralama_zamandan_bagimsiz_ve_kararli() {
        val users = listOf(User(uid = "b", ad = "Aynı"), User(uid = "a", ad = "aynı"))
        assertEquals(listOf("a", "b"), TeamRoster.sort(users, emptyMap()).map { it.uid })
    }

    @Test fun ekip_tek_zamanlayici_satirda_ticker_yok() {
        val src = File("src/main/java/com/example/ui/screens/TeamTab.kt").readText()
        assertEquals("TeamTab'da tam 1 zamanlayıcı döngüsü", 1, Regex("""while\s*\(\s*true\s*\)""").findAll(src).count())
        assertTrue(src.contains("delay(TEAM_TICK_MS)"))
        assertEquals(30_000L, com.example.ui.TEAM_TICK_MS)
        val card = src.substring(src.indexOf("private fun TeamMemberCard("))
        assertFalse("satır/yaprak kendi ticker'ını açmamalı", card.contains("LaunchedEffect") || card.contains("delay("))
        assertFalse("sıralama saatten bağımsız", Regex("""remember\([^)]*now""").containsMatchIn(src))
        assertFalse("eski sekme dosyası kaldırıldı", File("src/main/java/com/example/ui/screens/WaitersTab.kt").exists())
    }

    // ───────── 2) Unutulmuş vardiya ─────────
    @Test fun kapat_dugmesi_12_saatten_sonra() {
        val now = 100 * H
        assertFalse(ForgottenShift.canClose(null, now))
        assertFalse(ForgottenShift.canClose(Shift(baslangic = ts(now - 12 * H + 1)), now))
        assertTrue(ForgottenShift.canClose(Shift(baslangic = ts(now - 12 * H)), now))
        assertFalse("kapalı", ForgottenShift.canClose(Shift(baslangic = ts(now - 20 * H), bitis = ts(now - H)), now))
        assertFalse("başlangıç yok", ForgottenShift.canClose(Shift(), now))
    }

    @Test fun kapat_varsayilan_bitis() {
        val start = 10 * H
        assertEquals(start + 8 * H, ForgottenShift.defaultEndMs(start, start + 14 * H))
        assertEquals("şimdiyi geçerse şimdi", start + 5 * H, ForgottenShift.defaultEndMs(start, start + 5 * H))
        assertEquals("açık mola varsayılandan sonra başladıysa mola başlangıcı", start + 9 * H,
            ForgottenShift.defaultEndMs(start, start + 14 * H, openBreakStartMs = start + 9 * H))
    }

    @Test fun kapat_saat_dogrulamasi() {
        val start = 10 * H; val now = start + 14 * H
        assertNull(ForgottenShift.validate(start, start + 1, now))
        assertNull("şimdi dahil", ForgottenShift.validate(start, now, now))
        assertNotNull("başlangıçla aynı", ForgottenShift.validate(start, start, now))
        assertNotNull("başlangıçtan önce", ForgottenShift.validate(start, start - M, now))
        assertNotNull("gelecek", ForgottenShift.validate(start, now + 1, now))
        assertNotNull("açık mola başlangıcından önce", ForgottenShift.validate(start, start + 2 * H, now, openBreakStartMs = start + 3 * H))
        assertNull(ForgottenShift.validate(start, start + 3 * H, now, openBreakStartMs = start + 3 * H))
    }

    @Test fun kapat_simdiye_yakin_bitis_sunucu_saatiyle() {
        val now = 50 * H
        assertTrue(ForgottenShift.useServerTime(now, now))
        assertTrue(ForgottenShift.useServerTime(now - 2 * M + 1, now))
        assertFalse(ForgottenShift.useServerTime(now - 2 * M, now))
    }

    @Test fun garson_akisi_bitis_secemez() {
        val vm = File("src/main/java/com/example/viewmodel/AppViewModel.kt").readText()
        val endShift = vm.substring(vm.indexOf("fun endShift("), vm.indexOf("fun startBranchActiveShiftsListener("))
        assertFalse("garson endShift istemci saati yazmamalı", endShift.contains("Timestamp(java.util.Date("))
        assertFalse(Regex("""fun endShift\([^)]*Ms""").containsMatchIn(vm))
    }

    // ───────── 3) Gün sonu raporu ─────────
    private val tz = TimeZone.getTimeZone("Europe/Istanbul")
    private val day = DayReport.dayBounds(
        java.time.ZonedDateTime.of(2026, 12, 15, 12, 0, 0, 0, java.time.ZoneId.of("Europe/Istanbul")).toInstant().toEpochMilli(), tz)
    private fun call(id: String, tip: String, createdMs: Long, approvedMs: Long? = null, durum: String = if (approvedMs != null) "onaylandi" else "bekliyor", by: String = "g1") =
        Call(id = id, branchId = "b1", tip = tip, durum = durum, createdAt = ts(createdMs), onaylandiAt = approvedMs?.let { ts(it) },
            onaylayanUid = if (approvedMs != null) by else "", onaylayanAd = if (approvedMs != null) "Ad $by" else "")

    @Test fun gun_siniri_yerel_gece_yarisi() {
        val (start, end) = day
        assertEquals(24 * H, end - start)
        val c = java.util.Calendar.getInstance(tz).apply { timeInMillis = start }
        assertEquals(0, c.get(java.util.Calendar.HOUR_OF_DAY))
        assertEquals(15, c.get(java.util.Calendar.DAY_OF_MONTH))
        assertEquals("gün içindeki her an aynı sınırı verir", day, DayReport.dayBounds(end - 1, tz))
        assertEquals(end, DayReport.dayBounds(end, tz).first)
    }

    @Test fun bos_gun() {
        val r = DayReport.build(emptyList(), emptyList(), day.first, day.second, day.second + H)
        assertTrue(r.isEmpty)
        assertEquals(0, r.totalCalls)
        assertTrue(r.callTypes.isEmpty() && r.staff.isEmpty())
    }

    @Test fun gece_yarisi_siniri_cagrilar_ve_vardiya_kirpma() {
        val (start, end) = day
        val calls = listOf(
            call("önce", "garson", start - 1, start + M),        // önceki gün: sayılmaz
            call("ilk", "garson", start, start + 2 * M),          // tam gece yarısı: sayılır
            call("son", "garson", end - 1, end - 1 + 3 * M),          // 23:59:59.999: sayılır (onay ertesi gün olsa da)
            call("sonra", "garson", end, end + M),                // ertesi gün: sayılmaz
        )
        val shifts = listOf(DayReport.ShiftInput("g1", "Ad g1", start - 2 * H, start + 3 * H, breaks = listOf((start - H) to (start + H))))
        val r = DayReport.build(calls, shifts, start, end, end + 5 * H)
        assertEquals(2, r.totalCalls)
        val t = r.callTypes.single()
        assertEquals("ortalama (2 + 3) / 2 dk", 150_000L, t.avgResponseMs)
        assertEquals(3 * M, t.maxResponseMs)
        val g1 = r.staff.single()
        assertEquals("vardiya gece yarısında kırpılır", 3 * H, g1.shiftMs)
        assertEquals("mola gece yarısında kırpılır", H, g1.breakMs)
        assertEquals(2, g1.approvals)
    }

    @Test fun onaylanmamis_ve_iptal_cagri_ortalamaya_girmez() {
        val (start, end) = day
        val calls = listOf(
            call("a", "hesap", start + H, start + H + 30_000),
            call("b", "hesap", start + 2 * H),                                 // bekliyor
            call("c", "siparis", start + 3 * H, durum = "iptal"),              // iptal
            call("d", "siparis", start + 4 * H, start + 4 * H + 4 * M),
            call("e", "garson", start + 5 * H, start + 5 * H - 1000),          // saat bozuk (negatif): ortalamaya girmez
        )
        val r = DayReport.build(calls, emptyList(), start, end, end + H)
        assertEquals(5, r.totalCalls)
        assertEquals(listOf("garson", "hesap", "siparis"), r.callTypes.map { it.tip })
        val hesap = r.callTypes.first { it.tip == "hesap" }
        assertEquals(2, hesap.count); assertEquals(1, hesap.approved); assertEquals(0, hesap.cancelled)
        assertEquals(30_000L, hesap.avgResponseMs); assertEquals(30_000L, hesap.maxResponseMs)
        val siparis = r.callTypes.first { it.tip == "siparis" }
        assertEquals(1, siparis.cancelled); assertEquals(4 * M, siparis.avgResponseMs)
        val garson = r.callTypes.first { it.tip == "garson" }
        assertNull(garson.avgResponseMs); assertEquals(0, garson.approved)
        assertEquals("30 sn", DayReport.formatResponse(hesap.avgResponseMs))
        assertEquals("4 dk", DayReport.formatResponse(siparis.avgResponseMs))
        assertEquals("—", DayReport.formatResponse(null))
        assertEquals("yalnız onayı olan personel", 2, r.staff.single().approvals)
    }

    @Test fun duzeltilmis_vardiya_isaretli_ve_acik_vardiya_simdiye_kadar() {
        val (start, end) = day
        val now = start + 20 * H
        val shifts = listOf(
            DayReport.ShiftInput("g1", "Ali", start + H, start + 9 * H, corrected = true,
                breaks = listOf((start + 3 * H) to (start + 3 * H + 30 * M), (start + 8 * H) to null)), // açık kalmış mola vardiya sonunda biter
            DayReport.ShiftInput("g2", "Can", start + 10 * H, null),
        )
        val r = DayReport.build(emptyList(), shifts, start, end, now)
        val ali = r.staff.first { it.uid == "g1" }
        assertTrue(ali.corrected); assertFalse(ali.openShift)
        assertEquals(8 * H, ali.shiftMs)
        assertEquals(90 * M, ali.breakMs)
        val can = r.staff.first { it.uid == "g2" }
        assertFalse(can.corrected); assertTrue(can.openShift)
        assertEquals("açık vardiya şimdiye kadar", 10 * H, can.shiftMs)
        assertEquals(listOf("Ali", "Can"), r.staff.map { it.ad })
    }

    @Test fun vardiya_sorgusu_guna_tasan_vardiyalari_kapsar() {
        assertEquals(day.first - 30 * H, DayReport.shiftQueryFrom(day.first))
    }

    // ───────── 4) Duyuru okunma oranı ─────────
    @Test fun duyuru_okundu_orani_ve_listeler() {
        val sent = 1_000 * H
        val roster = listOf(
            User(uid = "g1", ad = "Ali", rol = "garson", createdAt = ts(sent - H)),
            User(uid = "g2", ad = "Can", rol = "mutfak", createdAt = ts(sent - H)),
            User(uid = "g3", ad = "Ece", rol = "komi", createdAt = ts(sent - H), aktif = false),     // pasif, okumadı: sayılmaz
            User(uid = "g4", ad = "Ufuk", rol = "bar", createdAt = ts(sent + H)),                     // sonradan eklendi, okumadı: sayılmaz
            User(uid = "g5", ad = "Deniz", rol = "garson", createdAt = ts(sent + H)),                 // sonradan eklendi ama okudu: sayılır
            User(uid = "g6", ad = "Banu", rol = "garson", aktif = false),                             // pasif ama okudu: sayılır
            User(uid = "m1", ad = "Müdür", rol = "mudur"),
        )
        val a = Announcement(id = "a", senderUid = "m1", targetType = "branch", createdAt = ts(sent), readUids = listOf("g1", "g5", "g6"))
        val s = AnnouncementReads.stats(a, roster)
        assertEquals("3/4 okudu", s.label)
        assertEquals(listOf("Ali", "Banu", "Deniz"), s.read.map { it.name })
        assertEquals(listOf("Can"), s.unread.map { it.name })
    }

    @Test fun kisiye_ozel_duyuru() {
        val roster = listOf(User(uid = "g1", ad = "Ali", rol = "garson"), User(uid = "g2", ad = "Can", rol = "garson"))
        val a = Announcement(id = "a", senderUid = "m1", targetType = "user", targetUserUid = "g2", targetUserName = "Can")
        assertEquals("0/1 okudu", AnnouncementReads.stats(a, roster).label)
        assertEquals("1/1 okudu", AnnouncementReads.stats(a.copy(readUids = listOf("g2")), roster).label)
    }
}
