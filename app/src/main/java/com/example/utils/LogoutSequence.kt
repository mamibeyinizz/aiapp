package com.example.utils

import kotlinx.coroutines.withTimeoutOrNull

/**
 * F8 (mevcut hata düzeltmesi, bayrak arkasında DEĞİL): çıkış sırası.
 * 1) users/{uid}.fcmToken = ""  2) FirebaseMessaging.deleteToken()  — her biri en çok [timeoutMs] beklenir;
 * hata/zaman aşımı loglanır, çıkış DURMAZ.  3) yerel tercihler (rol/şube dahil) silinir  4) signOut.
 * Ortak tablette eski kullanıcının token'ı belgede kalırsa yeni kullanıcının cihazına eskinin bildirimleri giderdi.
 */
object LogoutSequence {
    const val STEP_TIMEOUT_MS = 3000L

    interface Steps {
        suspend fun clearRemoteToken()
        suspend fun deleteLocalToken()
        fun clearLocalSession()
        fun signOut()
    }

    suspend fun run(steps: Steps, log: (String) -> Unit, timeoutMs: Long = STEP_TIMEOUT_MS) {
        guarded("fcmToken temizleme", timeoutMs, log) { steps.clearRemoteToken() }
        guarded("deleteToken", timeoutMs, log) { steps.deleteLocalToken() }
        try { steps.clearLocalSession() } catch (e: Exception) { log("yerel oturum temizlenemedi: ${e.message}") }
        steps.signOut()
    }

    private suspend fun guarded(name: String, timeoutMs: Long, log: (String) -> Unit, block: suspend () -> Unit) {
        try {
            if (withTimeoutOrNull(timeoutMs) { block(); true } == null) log("$name zaman aşımı (${timeoutMs} ms)")
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            log("$name başarısız: ${e.message}")
        }
    }
}
