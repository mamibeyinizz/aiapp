package com.example.utils

import com.example.data.Call
import java.util.Calendar
import java.util.TimeZone

/**
 * Müdür "Gün Sonu Raporu" hesapları (saf; UI ve Firestore'dan bağımsız).
 * Gün = yerel gece yarısı → ertesi gece yarısı (yaz saati geçişinde 23/25 saat olabilir).
 */
object DayReport {
    /** Vardiya + molaları (ms). [endMs] null → açık vardiya. */
    data class ShiftInput(
        val uid: String,
        val ad: String,
        val startMs: Long,
        val endMs: Long?,
        val corrected: Boolean = false,
        val breaks: List<Pair<Long, Long?>> = emptyList(),
    )

    data class CallTypeStats(
        val tip: String,
        val count: Int,
        val approved: Int,
        val cancelled: Int,
        val avgResponseMs: Long?,
        val maxResponseMs: Long?,
    )

    data class StaffStats(
        val uid: String,
        val ad: String,
        val approvals: Int,
        val avgResponseMs: Long?,
        val shiftMs: Long,
        val breakMs: Long,
        val corrected: Boolean,
        val openShift: Boolean,
    )

    data class Result(
        val totalCalls: Int,
        val callTypes: List<CallTypeStats>,
        val staff: List<StaffStats>,
        /** Çağrı sorgusu üst sınıra ulaştı: sayılar eksik olabilir. */
        val truncated: Boolean = false,
    ) {
        val isEmpty: Boolean get() = totalCalls == 0 && staff.isEmpty()
    }

    /** Sabit sıra; bilinmeyen tipler sonda alfabetik. */
    private val TYPE_ORDER = listOf("garson", "hesap", "siparis")

    fun typeLabel(tip: String): String = when (tip) {
        "garson" -> "Garson çağrısı"
        "hesap" -> "Hesap isteği"
        "siparis" -> "Sipariş"
        else -> tip.ifBlank { "Diğer" }
    }

    /** [dayMs] anının yerel gününün [başlangıç, bitiş) aralığı. */
    fun dayBounds(dayMs: Long, zone: TimeZone = TimeZone.getDefault()): Pair<Long, Long> {
        val c = Calendar.getInstance(zone).apply {
            timeInMillis = dayMs
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        val start = c.timeInMillis
        c.add(Calendar.DAY_OF_MONTH, 1)
        return start to c.timeInMillis
    }

    /** Yanıt süresi = onaylandiAt − createdAt; ikisi de yoksa veya negatifse null (onaylanmamış çağrı ortalamaya girmez). */
    fun responseMs(c: Call): Long? {
        val created = c.createdAt?.toDate()?.time ?: return null
        val approved = c.onaylandiAt?.toDate()?.time ?: return null
        return (approved - created).takeIf { it >= 0 }
    }

    private fun clip(start: Long, end: Long, from: Long, to: Long): Long = (minOf(end, to) - maxOf(start, from)).coerceAtLeast(0L)

    fun build(calls: List<Call>, shifts: List<ShiftInput>, dayStart: Long, dayEnd: Long, nowMs: Long): Result {
        val dayCalls = calls.filter { c -> c.createdAt?.toDate()?.time?.let { it in dayStart until dayEnd } == true }
        val types = dayCalls.groupBy { it.tip }.map { (tip, list) ->
            val resp = list.mapNotNull { responseMs(it) }
            CallTypeStats(
                tip = tip,
                count = list.size,
                approved = resp.size,
                cancelled = list.count { CallStatus.isCancelled(it.durum) },
                avgResponseMs = resp.takeIf { it.isNotEmpty() }?.average()?.toLong(),
                maxResponseMs = resp.maxOrNull(),
            )
        }.sortedWith(compareBy<CallTypeStats> { TYPE_ORDER.indexOf(it.tip).let { i -> if (i < 0) Int.MAX_VALUE else i } }.thenBy { it.tip })

        val approvalsByUid = dayCalls.filter { it.onaylayanUid.isNotBlank() && responseMs(it) != null }.groupBy { it.onaylayanUid }
        val limit = minOf(dayEnd, nowMs)
        val shiftsByUid = shifts.groupBy { it.uid }
        val uids = (approvalsByUid.keys + shiftsByUid.keys).filter { it.isNotBlank() }.toSet()

        val staff = uids.mapNotNull { uid ->
            val own = shiftsByUid[uid].orEmpty()
            var shiftMs = 0L
            var breakMs = 0L
            var touched = false
            for (s in own) {
                val end = s.endMs ?: nowMs
                val part = clip(s.startMs, end, dayStart, limit)
                if (part <= 0L) continue
                touched = true
                shiftMs += part
                for ((bs, be) in s.breaks) {
                    breakMs += clip(bs, minOf(be ?: end, end), dayStart, limit)
                }
            }
            val approvals = approvalsByUid[uid].orEmpty()
            if (!touched && approvals.isEmpty()) return@mapNotNull null
            val touchedShifts = own.filter { clip(it.startMs, it.endMs ?: nowMs, dayStart, limit) > 0L }
            StaffStats(
                uid = uid,
                ad = touchedShifts.firstOrNull { it.ad.isNotBlank() }?.ad
                    ?: approvals.firstOrNull { it.onaylayanAd.isNotBlank() }?.onaylayanAd ?: uid,
                approvals = approvals.size,
                avgResponseMs = approvals.mapNotNull { responseMs(it) }.takeIf { it.isNotEmpty() }?.average()?.toLong(),
                shiftMs = shiftMs,
                breakMs = breakMs,
                corrected = touchedShifts.any { it.corrected },
                openShift = touchedShifts.any { it.endMs == null },
            )
        }.sortedWith(compareBy<StaffStats> { it.ad.lowercase(java.util.Locale.forLanguageTag("tr-TR")) }.thenBy { it.uid })

        return Result(totalCalls = dayCalls.size, callTypes = types, staff = staff)
    }

    /** Yanıt süresi metni: 1 dk altı saniye ("45 sn"), üstü "3 dk" / "1 sa 5 dk"; null → "—". */
    fun formatResponse(ms: Long?): String = when {
        ms == null -> "—"
        ms < 60_000L -> "${ms.coerceAtLeast(0L) / 1000} sn"
        else -> ShiftDateTimeUtils.formatMinutesShort(ms)
    }

    /** Vardiya sorgusu alt sınırı: gün başından [ShiftDateTimeUtils.MAX_VALID_SHIFT_DURATION_MS] önce açılıp güne taşan vardiyalar da gelir. */
    fun shiftQueryFrom(dayStart: Long): Long = dayStart - ShiftDateTimeUtils.MAX_VALID_SHIFT_DURATION_MS
}
