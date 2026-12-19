package com.example.utils

import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Utility for formatting shift dates, times, and computing duration
 * strictly using Firestore timestamps and respecting timezones.
 */
object ShiftDateTimeUtils {
    val TURKISH_LOCALE: Locale = Locale.forLanguageTag("tr-TR")
    val TURKEY_TIMEZONE: TimeZone = TimeZone.getTimeZone("Europe/Istanbul")

    // Maximum realistic single shift duration (30 hours) to prevent impossible values like 735 hours.
    /**
     * ESKİ değer: yalnızca formatDurationDetailed/formatLiveDuration'ın aralık dışı dönüşü
     * (AppViewModel'in Firestore'a yazdığı süre metni dahil; yazma mantığı değişmesin diye korunur).
     * UI'da GÖSTERİLMEZ: ekranlar [ShiftIssue] nedenli metin kullanır.
     */
    const val BREAK_TOO_LONG_MESSAGE = "Hatalı kayıt: 24 saatten uzun"
    const val LEGACY_INVALID_DURATION = "Veri eksik"

    const val MAX_VALID_SHIFT_DURATION_MS = 30 * 3600 * 1000L

    // SimpleDateFormat pahalı ve thread-safe değil: iş parçacığı başına bir kez oluşturulur.
    // (Vardiya listelerinde her satır/recomposition için yeniden yaratılıyordu.)
    private fun trFormat(pattern: String) = ThreadLocal.withInitial {
        SimpleDateFormat(pattern, TURKISH_LOCALE).apply { timeZone = TURKEY_TIMEZONE }
    }
    private val headerFormat = trFormat("d MMMM yyyy, EEEE")
    private val fullFormat = trFormat("d MMMM yyyy · HH:mm")
    private val breakFormat = trFormat("d MMMM · HH:mm")



    /**
     * Formats the header date for a shift card, e.g. "2 Eylül 2026, Çarşamba".
     * If timestamp is null, returns "Giriş kaydı yok".
     */
    fun formatShiftHeaderDate(start: Timestamp?): String {
        val startDate = start?.toDate() ?: return ShiftIssue.NO_ENTRY.message!!
        val sdf = headerFormat.get()!!
        return sdf.format(startDate)
    }

    data class ShiftTimesDisplay(
        val girisStr: String,
        val cikisStr: String,
        val durationStr: String,
        val isValidDuration: Boolean,
        val issue: ShiftIssue = ShiftIssue.NONE
    )

    /** Vardiya kaydının sorunu (UI metni bundan türetilir; string karşılaştırması yok). */
    enum class ShiftIssue(val message: String?) {
        NONE(null),
        NO_ENTRY("Giriş kaydı yok"),
        NO_EXIT("Çıkış kaydı yok"),
        TOO_LONG("Hatalı kayıt: 30 saatten uzun"),
        NEGATIVE("Hatalı kayıt: zaman sırası bozuk")
    }

    /** Saf karar: kayıt sağlam mı, değilse neden. Öncelik: giriş yok > çıkış yok > negatif > çok uzun. */
    fun classifyShift(start: Timestamp?, end: Timestamp?, isOpen: Boolean = false): ShiftIssue {
        if (start == null) return ShiftIssue.NO_ENTRY
        if (end == null) return if (isOpen) ShiftIssue.NONE else ShiftIssue.NO_EXIT
        val diffMs = end.toDate().time - start.toDate().time
        return when {
            diffMs < 0 -> ShiftIssue.NEGATIVE
            diffMs > MAX_VALID_SHIFT_DURATION_MS -> ShiftIssue.TOO_LONG
            else -> ShiftIssue.NONE
        }
    }

    /**
     * Giriş/çıkış/süre metinleri; karar [classifyShift] enum'undan gelir.
     * - Normal: "8 saat"; açık vardiya: çıkış "Devam ediyor", süre canlı süre ya da "Devam ediyor".
     * - Sorunlu kayıt: süre alanı nedeni söyler ([ShiftIssue.message]).
     */
    fun formatShiftTimes(
        start: Timestamp?,
        end: Timestamp?,
        isOpen: Boolean = false,
        currentMs: Long? = null
    ): ShiftTimesDisplay {
        val sdfFull = fullFormat.get()!!
        val issue = classifyShift(start, end, isOpen)
        val endFormatted = when {
            end != null -> sdfFull.format(end.toDate())
            isOpen -> "Devam ediyor"
            else -> ShiftIssue.NO_EXIT.message!!
        }

        if (start == null) {
            return ShiftTimesDisplay(
                girisStr = ShiftIssue.NO_ENTRY.message!!,
                cikisStr = endFormatted,
                durationStr = ShiftIssue.NO_ENTRY.message!!,
                isValidDuration = false,
                issue = issue
            )
        }

        val startDate = start.toDate()
        val girisStr = sdfFull.format(startDate)

        if (end == null) {
            val durationStr = if (isOpen) {
                if (currentMs != null && currentMs >= startDate.time) formatLiveDuration(start, currentMs) else "Devam ediyor"
            } else issue.message!!
            return ShiftTimesDisplay(girisStr, endFormatted, durationStr, isValidDuration = false, issue = issue)
        }

        val durationStr = issue.message ?: formatDurationDetailed(end.toDate().time - startDate.time)
        return ShiftTimesDisplay(
            girisStr = girisStr,
            cikisStr = endFormatted,
            durationStr = durationStr,
            isValidDuration = issue == ShiftIssue.NONE,
            issue = issue
        )
    }

    /**
     * Formats duration into full Turkish words:
     * - "23 saniye"
     * - "59 saniye"
     * - "1 dakika 1 saniye"
     * - "2 dakika 37 saniye"
     * - "1 saat"
     * - "8 saat"
     * - "15 saat 39 dakika"
     * - "1 saat 12 dakika 37 saniye"
     * Never returns "0 dk" for valid timestamps.
     */
    fun formatDurationDetailed(diffMs: Long): String {
        if (diffMs < 0 || diffMs > MAX_VALID_SHIFT_DURATION_MS) {
            return LEGACY_INVALID_DURATION
        }
        val totalSeconds = diffMs / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L

        return when {
            hours > 0 && minutes > 0 && seconds > 0 -> "$hours saat $minutes dakika $seconds saniye"
            hours > 0 && minutes > 0 -> "$hours saat $minutes dakika"
            hours > 0 && seconds > 0 -> "$hours saat $seconds saniye"
            hours > 0 -> "$hours saat"
            minutes > 0 && seconds > 0 -> "$minutes dakika $seconds saniye"
            minutes > 0 -> "$minutes dakika"
            else -> "$seconds saniye"
        }
    }

    /** Toplamlar için sınırsız süre (30 saat üstü toplam geçerlidir; kayıt tek tek doğrulanmıştır). */
    fun formatTotalDuration(totalMs: Long): String {
        if (totalMs < 0) return "0 saniye"
        val totalSeconds = totalMs / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return when {
            hours > 0 && minutes > 0 && seconds > 0 -> "$hours saat $minutes dakika $seconds saniye"
            hours > 0 && minutes > 0 -> "$hours saat $minutes dakika"
            hours > 0 && seconds > 0 -> "$hours saat $seconds saniye"
            hours > 0 -> "$hours saat"
            minutes > 0 && seconds > 0 -> "$minutes dakika $seconds saniye"
            minutes > 0 -> "$minutes dakika"
            else -> "$seconds saniye"
        }
    }

    /**
     * Vardiya/mola kapatılırken "sure"/"süre" alanına yazılacak metin.
     * null → alanlar HİÇ yazılmaz (süre yok, negatif ya da 30 saatten uzun = geçersiz).
     */
    fun durationToPersist(diffMs: Long?): String? {
        if (diffMs == null) return null
        val text = formatDurationDetailed(diffMs)
        return if (text == LEGACY_INVALID_DURATION) null else text
    }

    /**
     * Formats live duration between timestamp and currentMs.
     */
    fun formatLiveDuration(start: Timestamp?, currentMs: Long = System.currentTimeMillis()): String {
        if (start == null) return LEGACY_INVALID_DURATION
        val startMs = start.toDate().time
        val diffMs = currentMs - startMs
        if (diffMs < 0 || diffMs > MAX_VALID_SHIFT_DURATION_MS) {
            return LEGACY_INVALID_DURATION
        }
        return formatDurationDetailed(diffMs)
    }

    /** Açık vardiyanın canlı süresi: gösterilecek metin ve durumu (ekran renk/mesaj seçer). */
    sealed class LiveShiftDuration {
        data class Duration(val text: String) : LiveShiftDuration()
        /** MAX_VALID_SHIFT_DURATION_MS'den uzun açık: vardiya büyük olasılıkla unutulmuş. */
        data class TooLong(val message: String = TOO_LONG_MESSAGE) : LiveShiftDuration()
        /** Başlangıç zamanı yok ya da şimdiden ileride (negatif fark). */
        data class Unreadable(val message: String = START_UNREADABLE_MESSAGE) : LiveShiftDuration()
    }

    const val TOO_LONG_MESSAGE = "30 saatten uzun açık. Lütfen vardiyayı bitirin."
    const val START_UNREADABLE_MESSAGE = "Başlangıç zamanı okunamadı"

    /** 30 saniyeden kısa molayı bitirmeden önce onay istenir (yanlışlıkla çift dokunma koruması). */
    const val SHORT_BREAK_CONFIRM_MS = 30_000L

    /** Saf karar: devam eden mola 30 sn'den kısa mı? Başlangıç yok/okunamıyor/ileride ise false (engellenmez). 30:00 sn tam → false. */
    fun isShortBreak(molaBaslangic: Timestamp?, nowMs: Long): Boolean {
        val startMs = molaBaslangic?.toDate()?.time ?: return false
        val elapsed = nowMs - startMs
        return elapsed in 0 until SHORT_BREAK_CONFIRM_MS
    }

    /** Uzun mola eşiği (dakika) — TEK yer. Süre >= eşik olduğunda uzun mola uyarısı gösterilir (30:00 dahil). */
    const val MOLA_UZUN_DK = 30

    /** Saf: mola süresi (ms) uzun mola eşiğine ulaştı mı? 29:59 → false, 30:00 → true. */
    fun isLongBreak(durationMs: Long): Boolean = durationMs >= MOLA_UZUN_DK * 60_000L

    /** Uzun molada "Molada · 34 dk · uzun mola"; değilse (başlangıç yok/ileride dahil) null. Firestore'a yazmaz. */
    fun longBreakLabel(molaBaslangic: Timestamp?, nowMs: Long): String? {
        if (molaBaslangic == null) return null
        val diff = nowMs - molaBaslangic.toDate().time
        return if (isLongBreak(diff)) "Molada · ${formatMinutesShort(diff)} · uzun mola" else null
    }

    /** Mola satırında başlangıç yoksa gösterilen tek metin. */
    const val BREAK_START_UNREADABLE_MESSAGE = "Başlangıç okunamadı"

    /** Vardiyam > Mola Geçmişi satır metni; [unreadable] true ise yalnızca [BREAK_START_UNREADABLE_MESSAGE] (TextSecondary) çizilir. */
    data class BreakRowText(val text: String, val unreadable: Boolean = false, val warning: Boolean = false)

    fun breakRowText(start: Timestamp?, end: Timestamp?, nowMs: Long): BreakRowText {
        if (start == null) return BreakRowText(BREAK_START_UNREADABLE_MESSAGE, unreadable = true)
        val fmt = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
        val startStr = fmt.format(start.toDate())
        if (end != null) {
            val endStr = fmt.format(end.toDate())
            val ms = end.toDate().time - start.toDate().time
            // 60 sn'den kısa mola (yanlışlıkla dokunma): "5 saniye" yerine "1 dk'dan kısa".
            val dur = if (ms in 0 until SHORT_BREAK_LABEL_MS) SHORT_BREAK_LABEL else formatDurationDetailed(ms)
            return BreakRowText("$startStr – $endStr ($dur)")
        }
        val live = (nowMs - start.toDate().time).coerceAtLeast(0L)
        val base = "$startStr – Devam ediyor (${formatDurationDetailed(live)})"
        // Süren mola eşiği aştıysa aynı uyarı (tamamlanmış molalar uyarı almaz).
        return if (isLongBreak(live)) BreakRowText("$base · uzun mola", warning = true) else BreakRowText(base)
    }

    /** Mola Geçmişi: bundan kısa tamamlanmış mola "anlamlı" sayılmaz (sayıya girmez, satırda "1 dk'dan kısa"). */
    const val SHORT_BREAK_LABEL_MS = 60_000L
    const val SHORT_BREAK_LABEL = "1 dk'dan kısa"

    /** Devam eden mola her zaman anlamlıdır; tamamlanmışsa süre >= 60 sn. Başlangıç yoksa sayılmaz. */
    fun isMeaningfulBreak(start: Timestamp?, end: Timestamp?): Boolean {
        if (start == null) return false
        if (end == null) return true
        return end.toDate().time - start.toDate().time >= SHORT_BREAK_LABEL_MS
    }

    /** Tamamlanmış ve 60 sn'den kısa (yanlışlıkla dokunma) mola; satırda "1 dk'dan kısa" görünür. */
    fun isShortBreak(start: Timestamp?, end: Timestamp?): Boolean {
        if (start == null || end == null) return false
        return end.toDate().time - start.toDate().time in 0 until SHORT_BREAK_LABEL_MS
    }

    /**
     * Liste başlığı listedeki satırlarla çelişmez: anlamlı molalar "N mola", kısalar ayrıca "N kısa".
     * Hiç gösterilebilir mola yoksa "mola yok".
     */
    fun breakCountLabel(breaks: List<Pair<Timestamp?, Timestamp?>>): String {
        val n = breaks.count { isMeaningfulBreak(it.first, it.second) }
        val short = breaks.count { isShortBreak(it.first, it.second) }
        return when {
            n == 0 && short == 0 -> "mola yok"
            n == 0 -> "$short kısa mola"
            short == 0 -> "$n mola"
            else -> "$n mola · $short kısa"
        }
    }

    /** Vardiya başlangıcı: bugünse "HH:mm", dünse "dün HH:mm", daha eskiyse "dd.MM HH:mm". */
    fun formatShiftStart(startMs: Long, nowMs: Long, tz: java.util.TimeZone = java.util.TimeZone.getDefault()): String {
        val start = java.util.Calendar.getInstance(tz).apply { timeInMillis = startMs }
        val now = java.util.Calendar.getInstance(tz).apply { timeInMillis = nowMs }
        val hm = "%02d:%02d".format(java.util.Locale.ROOT, start.get(java.util.Calendar.HOUR_OF_DAY), start.get(java.util.Calendar.MINUTE))
        val sameDay = start.get(java.util.Calendar.YEAR) == now.get(java.util.Calendar.YEAR) &&
            start.get(java.util.Calendar.DAY_OF_YEAR) == now.get(java.util.Calendar.DAY_OF_YEAR)
        if (sameDay || startMs > nowMs) return hm
        val yesterday = (now.clone() as java.util.Calendar).apply { add(java.util.Calendar.DAY_OF_YEAR, -1) }
        val isYesterday = start.get(java.util.Calendar.YEAR) == yesterday.get(java.util.Calendar.YEAR) &&
            start.get(java.util.Calendar.DAY_OF_YEAR) == yesterday.get(java.util.Calendar.DAY_OF_YEAR)
        if (isYesterday) return "dün $hm"
        return "%02d.%02d %s".format(java.util.Locale.ROOT, start.get(java.util.Calendar.DAY_OF_MONTH), start.get(java.util.Calendar.MONTH) + 1, hm)
    }

    // ---- Uzun vardiya uyarısı ----
    const val LONG_SHIFT_MS = 12 * 3600 * 1000L
    const val VERY_LONG_SHIFT_MS = 16 * 3600 * 1000L
    const val LONG_SHIFT_MESSAGE = "Vardiya 12 saatten uzun süredir açık — kapatmayı unuttunuz mu?"

    /** NORMAL < 12 sa; LONG >= 12 sa (amber); VERY_LONG >= 16 sa (kırmızı). Başlangıç yok/ileride → NORMAL. */
    enum class ShiftSeverity { NORMAL, LONG, VERY_LONG }

    fun shiftSeverity(start: Timestamp?, nowMs: Long): ShiftSeverity {
        val diff = nowMs - (start?.toDate()?.time ?: return ShiftSeverity.NORMAL)
        return when {
            diff >= VERY_LONG_SHIFT_MS -> ShiftSeverity.VERY_LONG
            diff >= LONG_SHIFT_MS -> ShiftSeverity.LONG
            else -> ShiftSeverity.NORMAL
        }
    }

    /**
     * Başlıktaki geçen süre: saniyesiz ("21 sa 23 dk", "1 sa", "5 dk"); ilk 1 dakika "1 dk'dan kısa".
     */
    fun formatElapsedHeader(ms: Long): String {
        val t = ms.coerceAtLeast(0L)
        if (t < 60_000L) return SHORT_BREAK_LABEL
        return formatMinutesShort(t)
    }

    /** "Veri eksik" yerine iki ayrı durum: çok uzun açık vardiya / okunamayan başlangıç. */
    fun liveShiftDuration(start: Timestamp?, currentMs: Long = System.currentTimeMillis()): LiveShiftDuration {
        if (start == null) return LiveShiftDuration.Unreadable()
        val diffMs = currentMs - start.toDate().time
        return when {
            diffMs < 0 -> LiveShiftDuration.Unreadable()
            diffMs > MAX_VALID_SHIFT_DURATION_MS -> LiveShiftDuration.TooLong()
            else -> LiveShiftDuration.Duration(formatElapsedHeader(diffMs))
        }
    }

    /** Dakika çözünürlüğünde kısa süre: 0 → "0 dk", 4 dk → "4 dk", 60 → "1 sa", 72 → "1 sa 12 dk". Saniye gösterilmez. */
    fun formatMinutesShort(ms: Long): String {
        val totalMin = (ms.coerceAtLeast(0L) / 60_000L)
        val h = totalMin / 60
        val m = totalMin % 60
        return when {
            h == 0L -> "$m dk"
            m == 0L -> "$h sa"
            else -> "$h sa $m dk"
        }
    }

    /**
     * Müdür > Personel listesi, "Vardiyada" rozetinin altındaki geçen süre ("2 sa 15 dk"; saniyesiz, [formatMinutesShort]).
     * Başlangıç yok / ileride (cihaz saati geri) / 30 saatten uzun (hatalı kayıt) → null: süre gösterilmez, rozet yeter.
     */
    fun staffShiftElapsed(start: Timestamp?, nowMs: Long): String? {
        val diff = nowMs - (start?.toDate()?.time ?: return null)
        if (diff < 0 || diff > MAX_VALID_SHIFT_DURATION_MS) return null
        return formatMinutesShort(diff)
    }

    /**
     * Personel listesinde mola rozeti metni: "Molada · 5 dk"; mola başlangıcı okunamıyorsa yalnız "Molada".
     * 24 saatten uzun mola hatalı sayılır (BREAK_TOO_LONG_MESSAGE ile aynı eşik) → "Molada".
     */
    fun staffBreakLabel(breakStart: Timestamp?, nowMs: Long): String {
        val diff = nowMs - (breakStart?.toDate()?.time ?: return "Molada")
        if (diff < 0 || diff > 24 * 3600 * 1000L) return "Molada"
        return "Molada · ${formatMinutesShort(diff)}"
    }

    /** Rapor toplamı (personel özeti): saniyesiz; 0 → "0 dk", 1 dk altı → "1 dk'dan kısa". */
    fun formatReportTotal(ms: Long): String = when {
        ms <= 0L -> "0 dk"
        ms < SHORT_BREAK_LABEL_MS -> SHORT_BREAK_LABEL
        else -> formatMinutesShort(ms)
    }

    /** Çağrılar ekranındaki tek satırlık vardiya/mola kartı metni; [warning] true ise uyarı rengiyle çizilir. */
    data class ShiftCardLabel(val text: String, val warning: Boolean = false)

    /** Karar [liveShiftDuration] sonucundan verilir (metin karşılaştırması yok). */
    fun shiftCardLabel(start: Timestamp?, isBreak: Boolean, currentMs: Long = System.currentTimeMillis()): ShiftCardLabel {
        val prefix = if (isBreak) "Molada" else "Vardiya açık"
        return when (val d = liveShiftDuration(start, currentMs)) {
            is LiveShiftDuration.Duration -> {
                val long = if (isBreak) longBreakLabel(start, currentMs) else null
                // Çağrılar satırında süre dakika çözünürlüğünde ("4 dk", "1 sa 12 dk"); saniye yok.
                if (long != null) ShiftCardLabel(long, warning = true)
                else ShiftCardLabel(
                    "$prefix · ${formatMinutesShort(currentMs - start!!.toDate().time)}",
                    warning = !isBreak && shiftSeverity(start, currentMs) != ShiftSeverity.NORMAL
                )
            }
            is LiveShiftDuration.TooLong ->
                if (isBreak) ShiftCardLabel(prefix) else ShiftCardLabel("$prefix · 30+ saat, bitirin", warning = true)
            is LiveShiftDuration.Unreadable -> ShiftCardLabel(prefix)
        }
    }

    /**
     * Formats live break status string:
     * - "Molada — 23 saniye"
     * - "Molada — 2 dakika 37 saniye"
     */
    fun formatLiveBreakStatus(molaBaslangic: Timestamp?, currentMs: Long = System.currentTimeMillis()): String {
        if (molaBaslangic == null) return "Molada"
        val duration = formatLiveDuration(molaBaslangic, currentMs)
        return if (duration == LEGACY_INVALID_DURATION) "Molada" else "Molada — $duration"
    }

    /**
     * Formats live shift status string:
     * - "Vardiya açık — 23 saniye"
     * - "Vardiya açık — 2 dakika 37 saniye"
     * - "Vardiya açık — 1 saat 12 dakika 37 saniye"
     */
    fun formatLiveShiftStatus(shiftStart: Timestamp?, currentMs: Long = System.currentTimeMillis()): String {
        if (shiftStart == null) return "Vardiya açık"
        val duration = formatLiveDuration(shiftStart, currentMs)
        return if (duration == LEGACY_INVALID_DURATION) "Vardiya açık" else "Vardiya açık — $duration"
    }

    /**
     * Formats break entry and exit times with date and duration:
     * - "2 Eylül · 09:48 → 2 Eylül · 09:48 (23 saniye)"
     * - "2 Eylül · 09:48 → 2 Eylül · 09:50 (2 dakika 37 saniye)"
     * - "2 Eylül · 09:48 → Devam ediyor (23 saniye)" (if currentMs passed)
     * - "2 Eylül · 09:48 → Devam ediyor" (if ongoing and no currentMs)
     * - "Hatalı kayıt: …" / "Giriş kaydı yok" (if corrupt/missing)
     */
    fun formatBreakDisplay(breakStart: Timestamp?, breakEnd: Timestamp?, currentMs: Long? = null): String {
        if (breakStart == null) return ShiftIssue.NO_ENTRY.message!!
        val startDate = breakStart.toDate()
        val sdfDate = breakFormat.get()!!
        val startStr = sdfDate.format(startDate)

        if (breakEnd == null) {
            // Cihaz saati sunucudan geride (negatif süre): süre gösterilmez, açık vardiya/mola
            // durum metinleriyle tutarlı olarak yalnızca "Devam ediyor".
            return if (currentMs != null && currentMs > startDate.time) {
                val liveDiffMs = currentMs - startDate.time
                if (liveDiffMs > 24 * 3600 * 1000L) {
                    "$startStr → ${BREAK_TOO_LONG_MESSAGE}"
                } else {
                    "$startStr → Devam ediyor (${formatDurationDetailed(liveDiffMs)})"
                }
            } else {
                "$startStr → Devam ediyor"
            }
        }

        val endDate = breakEnd.toDate()
        val diffMs = endDate.time - startDate.time

        if (diffMs < 0) return "$startStr → ${ShiftIssue.NEGATIVE.message}"
        if (diffMs > 24 * 3600 * 1000L) return "$startStr → ${BREAK_TOO_LONG_MESSAGE}"

        val endStr = sdfDate.format(endDate)
        val durationStr = formatDurationDetailed(diffMs)
        return "$startStr → $endStr ($durationStr)"
    }


}
