package com.example.utils

/** İstasyon panosu saati: en yeni fiş 1 dk'dan gençse 1 sn, değilse 30 sn aralık (saf; test edilebilir). */
object BoardClock {
    const val FAST_MS = 1_000L
    const val SLOW_MS = 30_000L
    const val YOUNG_MS = 60_000L

    fun nextDelayMs(newestCreatedMs: Long?, nowMs: Long): Long =
        if (newestCreatedMs != null && nowMs - newestCreatedMs < YOUNG_MS) FAST_MS else SLOW_MS
}
