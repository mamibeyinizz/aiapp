package com.example.utils

import com.example.data.Call

/**
 * Canlı çağrı listesi için saf (UI'dan bağımsız, test edilebilir) yardımcılar.
 * Firestore'a yazan kod burada YOK; yalnızca gösterim/biçim mantığı.
 */
object LiveCalls {

    /** Bekleme süresi rozeti: 0:45 · 3 dk · 12 dk · 1 sa 5 dk · 2 gün. */
    fun formatWaitBadge(waitMs: Long): String {
        val sec = waitMs.coerceAtLeast(0L) / 1000
        if (sec < 60) return "0:%02d".format(java.util.Locale.ROOT, sec)
        val min = sec / 60
        if (min < 60) return "$min dk"
        val hours = min / 60
        if (hours < 24) {
            val rest = min % 60
            return if (rest == 0L) "$hours sa" else "$hours sa $rest dk"
        }
        return "${hours / 24} gün"
    }

    /** Çağrı tipi adı (garson/hesap/siparis; bilinmeyen/boş → garson). */
    fun typeLabel(tip: String): String = when (tip) {
        "siparis" -> "Sipariş"
        "hesap" -> "Hesap istiyor"
        else -> "Garson çağırıyor"
    }

    /** Siparişteki toplam ürün adedi (adet toplamı). */
    fun productCount(call: Call): Long = call.items.sumOf { it.adet.coerceAtLeast(0L) }
}
