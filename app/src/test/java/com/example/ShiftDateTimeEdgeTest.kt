package com.example

import com.example.utils.ShiftDateTimeUtils
import com.example.utils.ShiftDateTimeUtils.MAX_VALID_SHIFT_DURATION_MS
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date
import java.util.TimeZone

/** Gece yarısı, yıl dönümü, saat dilimi ve sınır değer testleri. */
class ShiftDateTimeEdgeTest {

    private fun utc(iso: String) = Timestamp(Date.from(java.time.Instant.parse(iso)))

    @Test
    fun cihazSaatDilimiFarkliOlsaBileIstanbulSaatiGosterilir() {
        val old = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
            // 20:30 UTC = 23:30 İstanbul (UTC+3, 2016'dan beri yaz saati yok)
            val d = ShiftDateTimeUtils.formatShiftTimes(utc("2026-09-02T20:30:00Z"), utc("2026-09-03T04:00:00Z"))
            assertEquals("2 Eylül 2026 · 23:30", d.girisStr)
            assertEquals("3 Eylül 2026 · 07:00", d.cikisStr)
            assertEquals("7 saat 30 dakika", d.durationStr)
        } finally {
            TimeZone.setDefault(old)
        }
    }

    @Test
    fun kisVeYazAyniOfset() {
        assertEquals("1 Ocak 2026 · 03:00", ShiftDateTimeUtils.formatShiftTimes(utc("2026-01-01T00:00:00Z"), null).girisStr)
        assertEquals("1 Temmuz 2026 · 03:00", ShiftDateTimeUtils.formatShiftTimes(utc("2026-07-01T00:00:00Z"), null).girisStr)
    }

    @Test
    fun yilDonumuGeceYarisi() {
        val d = ShiftDateTimeUtils.formatShiftTimes(utc("2026-12-31T20:00:00Z"), utc("2027-01-01T02:15:00Z"))
        assertEquals("31 Aralık 2026 · 23:00", d.girisStr)
        assertEquals("1 Ocak 2027 · 05:15", d.cikisStr)
        assertEquals("6 saat 15 dakika", d.durationStr)
        assertEquals("31 Aralık 2026, Perşembe", ShiftDateTimeUtils.formatShiftHeaderDate(utc("2026-12-31T20:00:00Z")))
    }

    @Test
    fun ustSinirTamOtuzSaatGecerli_birMsFazlasiGecersiz() {
        assertEquals("30 saat", ShiftDateTimeUtils.formatDurationDetailed(MAX_VALID_SHIFT_DURATION_MS))
        assertEquals(ShiftDateTimeUtils.LEGACY_INVALID_DURATION, ShiftDateTimeUtils.formatDurationDetailed(MAX_VALID_SHIFT_DURATION_MS + 1))
        val s = utc("2026-09-02T00:00:00Z")
        val e = Timestamp(Date(s.toDate().time + MAX_VALID_SHIFT_DURATION_MS + 1000))
        assertFalse(ShiftDateTimeUtils.formatShiftTimes(s, e).isValidDuration)
    }

    @Test
    fun sifirVeSaniyeAltiSure() {
        assertEquals("0 saniye", ShiftDateTimeUtils.formatDurationDetailed(0))
        assertEquals("0 saniye", ShiftDateTimeUtils.formatDurationDetailed(999))
        val t = utc("2026-09-02T10:00:00Z")
        assertTrue(ShiftDateTimeUtils.formatShiftTimes(t, t).isValidDuration)
    }

    @Test
    fun cikisGiristenOnceyse() {
        val d = ShiftDateTimeUtils.formatShiftTimes(utc("2026-09-02T10:00:00Z"), utc("2026-09-02T09:59:59Z"))
        assertEquals("Hatalı kayıt: zaman sırası bozuk", d.durationStr)
        assertFalse(d.isValidDuration)
    }

    @Test
    fun cihazSaatiGerideyseCanliSureVeriEksikDegilDurumMetniSade() {
        // Sunucu zamanı istemciden ileride (saat kayması): canlı süre negatif.
        val start = utc("2026-09-02T10:00:00Z")
        val now = start.toDate().time - 5_000
        assertEquals(ShiftDateTimeUtils.LEGACY_INVALID_DURATION, ShiftDateTimeUtils.formatLiveDuration(start, now))
        assertEquals("Vardiya açık", ShiftDateTimeUtils.formatLiveShiftStatus(start, now))
        assertEquals("Molada", ShiftDateTimeUtils.formatLiveBreakStatus(start, now))
    }

    @Test
    fun molaGeceYarisiVeYirmiDortSaatSiniri() {
        val s = utc("2026-09-02T20:50:00Z") // 23:50
        val e = utc("2026-09-02T21:10:00Z") // 00:10
        assertEquals("2 Eylül · 23:50 → 3 Eylül · 00:10 (20 dakika)", ShiftDateTimeUtils.formatBreakDisplay(s, e))
        val tooLong = Timestamp(Date(s.toDate().time + 24 * 3600 * 1000L + 1))
        assertEquals("2 Eylül · 23:50 → Hatalı kayıt: 24 saatten uzun", ShiftDateTimeUtils.formatBreakDisplay(s, tooLong))
        // Açık mola, saat kayması: süre yok, durum metniyle tutarlı
        assertEquals("2 Eylül · 23:50 → Devam ediyor",
            ShiftDateTimeUtils.formatBreakDisplay(s, null, s.toDate().time - 10_000))
        // Açık vardiya, saat kayması: "Veri eksik" yerine "Devam ediyor"
        assertEquals("Devam ediyor",
            ShiftDateTimeUtils.formatShiftTimes(s, null, isOpen = true, currentMs = s.toDate().time - 10_000).durationStr)
    }

    private fun live(hoursAgo: Double): ShiftDateTimeUtils.LiveShiftDuration {
        val now = utc("2026-09-03T12:00:00Z").toDate().time
        val start = Timestamp(Date(now - (hoursAgo * 3600_000).toLong()))
        return ShiftDateTimeUtils.liveShiftDuration(start, now)
    }

    @Test fun canliSure_29Saat_sureGosterir() {
        assertEquals(ShiftDateTimeUtils.LiveShiftDuration.Duration("29 saat"), live(29.0))
    }

    @Test fun canliSure_31Saat_uyariMetni() {
        val r = live(31.0)
        assertTrue(r is ShiftDateTimeUtils.LiveShiftDuration.TooLong)
        assertEquals("30 saatten uzun açık. Lütfen vardiyayı bitirin.", (r as ShiftDateTimeUtils.LiveShiftDuration.TooLong).message)
    }

    @Test fun canliSure_baslangicYoksa_okunamadi() {
        val r = ShiftDateTimeUtils.liveShiftDuration(null, 0L)
        assertEquals("Başlangıç zamanı okunamadı", (r as ShiftDateTimeUtils.LiveShiftDuration.Unreadable).message)
    }

    @Test fun canliSure_negatifFark_okunamadi() {
        val r = live(-1.0)
        assertEquals("Başlangıç zamanı okunamadı", (r as ShiftDateTimeUtils.LiveShiftDuration.Unreadable).message)
    }

    private fun label(hoursAgo: Double, isBreak: Boolean = false): ShiftDateTimeUtils.ShiftCardLabel {
        val now = utc("2026-09-03T12:00:00Z").toDate().time
        val start = Timestamp(Date(now - (hoursAgo * 3600_000).toLong()))
        return ShiftDateTimeUtils.shiftCardLabel(start, isBreak, now)
    }

    @Test fun kartEtiketi_normal() {
        assertEquals(ShiftDateTimeUtils.ShiftCardLabel("Vardiya açık · 2 saat"), label(2.0))
        assertEquals(ShiftDateTimeUtils.ShiftCardLabel("Molada · 15 dakika"), label(0.25, isBreak = true))
    }

    @Test fun kartEtiketi_30SaatUstu_uyari() {
        assertEquals(ShiftDateTimeUtils.ShiftCardLabel("Vardiya açık · 30+ saat, bitirin", warning = true), label(31.0))
    }

    @Test fun kartEtiketi_okunamadi_sadeceDurum() {
        assertEquals(ShiftDateTimeUtils.ShiftCardLabel("Vardiya açık"), ShiftDateTimeUtils.shiftCardLabel(null, false, 0L))
        assertEquals(ShiftDateTimeUtils.ShiftCardLabel("Vardiya açık"), label(-1.0))
        assertEquals(ShiftDateTimeUtils.ShiftCardLabel("Molada"), ShiftDateTimeUtils.shiftCardLabel(null, true, 0L))
    }

    @Test fun kartEtiketi_uzunMola_uyarisizMolada() {
        assertEquals(ShiftDateTimeUtils.ShiftCardLabel("Molada"), label(31.0, isBreak = true))
    }
}
