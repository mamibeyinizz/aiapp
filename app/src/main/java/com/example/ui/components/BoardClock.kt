package com.example.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import com.example.utils.BoardClock
import kotlinx.coroutines.delay

/**
 * Pano başına TEK zamanlayıcı. Dönen [State] yalnızca kart düzeyinde OKUNMALIDIR (rozet/aciliyet);
 * ekran/liste gövdesinde okunursa her tikte tüm liste yeniden çizilir. [newestCreatedMs] değişince döngü hemen
 * yeniden başlar (yeni fiş 1 sn ritmine geçer).
 */
@Composable
fun rememberBoardClock(newestCreatedMs: Long?): State<Long> {
    val now = remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(newestCreatedMs) {
        while (true) {
            now.longValue = System.currentTimeMillis()
            delay(BoardClock.nextDelayMs(newestCreatedMs, now.longValue))
        }
    }
    return now
}

/**
 * Komi / masa / müdür panosu saati: süre metinleri dakika çözünürlüğünde ("<1 dk", "3 dk"), saniyelik
 * yeniden çizim gerekmez → her zaman yavaş aralık ([BoardClock.SLOW_MS]). Ayrı döngü yok; aynı zamanlayıcı.
 */
@Composable
fun rememberMinuteClock(): State<Long> = rememberBoardClock(null)
