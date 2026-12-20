package com.example.utils

import com.example.data.Shift
import com.example.data.User
import java.text.Collator
import java.util.Locale

/** Müdür "Ekip" sekmesi: durum ve sıralama (saf; UI'dan bağımsız). */
object TeamRoster {
    enum class Status(val rank: Int) { ON_SHIFT(0), ON_BREAK(1), OFF(2) }

    fun status(shift: Shift?): Status = when {
        shift == null -> Status.OFF
        shift.molada -> Status.ON_BREAK
        else -> Status.ON_SHIFT
    }

    private val collator: Collator = Collator.getInstance(Locale.forLanguageTag("tr-TR")).apply { strength = Collator.SECONDARY }

    fun displayName(u: User): String = u.ad.ifBlank { u.kullaniciAdi }

    /** Vardiyada > molada > vardiyada değil; eşitlikte ada göre (Türkçe harf sırası, büyük/küçük duyarsız), sonra uid. */
    fun sort(users: List<User>, activeShifts: Map<String, Shift>): List<User> =
        users.sortedWith(
            compareBy<User> { status(activeShifts[it.uid]).rank }
                .thenComparator { a, b -> collator.compare(displayName(a), displayName(b)) }
                .thenBy { it.uid }
        )
}

/**
 * Unutulmuş vardiyayı müdürün kapatması. Bitiş: başlangıçtan SONRA, şimdiden ÖNCE (eşit olabilir).
 * Varsayılan: başlangıç + 8 sa; şimdiyi geçiyorsa şimdi.
 */
object ForgottenShift {
    const val DEFAULT_LENGTH_MS = 8 * 60 * 60 * 1000L
    /** Şimdiye bu kadar yakın bitiş sunucu saatiyle yazılır (cihaz saati ilerideyse kural `bitis <= request.time` reddetmesin). */
    const val SERVER_TIME_WINDOW_MS = 2 * 60 * 1000L

    /** Satırda "Vardiyayı kapat" görünür mü: açık vardiya, başlangıcı bilinen ve 12 saati geçmiş. */
    fun canClose(shift: Shift?, nowMs: Long): Boolean {
        val start = shift?.baslangic?.toDate()?.time ?: return false
        return shift.bitis == null && nowMs - start >= ShiftDateTimeUtils.LONG_SHIFT_MS
    }

    fun defaultEndMs(startMs: Long, nowMs: Long, openBreakStartMs: Long? = null): Long =
        maxOf(minOf(startMs + DEFAULT_LENGTH_MS, nowMs), minOf(openBreakStartMs ?: Long.MIN_VALUE, nowMs))

    /** Hata metni; geçerliyse null. */
    fun validate(startMs: Long, endMs: Long, nowMs: Long, openBreakStartMs: Long? = null): String? = when {
        endMs <= startMs -> "Bitiş, başlangıçtan sonra olmalı."
        endMs > nowMs -> "Bitiş şimdiden sonra olamaz."
        openBreakStartMs != null && endMs < openBreakStartMs -> "Bitiş, açık molanın başlangıcından önce olamaz."
        else -> null
    }

    fun useServerTime(endMs: Long, nowMs: Long): Boolean = nowMs - endMs < SERVER_TIME_WINDOW_MS
}
