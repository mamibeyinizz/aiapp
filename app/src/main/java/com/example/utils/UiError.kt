package com.example.utils

import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.FirebaseFirestoreException.Code

/** Firestore dinleyici hatalarının kullanıcıya gösterilen tek modeli. */
sealed class UiError(val message: String, val retryable: Boolean) {
    data object Permission : UiError("Bu veriyi görme yetkiniz yok. Yöneticinize başvurun.", false)
    data object Network : UiError("Bağlantı yok. Bağlantı gelince veriler otomatik yenilenecek.", false)
    /** İndeks eksik (FAILED_PRECONDITION) dahil diğer her şey. */
    data object Other : UiError("Veriler yüklenemedi. Tekrar deneyin.", true)

    companion object {
        const val RETRY_LABEL = "Tekrar dene"

        fun from(code: Code?): UiError = when (code) {
            Code.PERMISSION_DENIED, Code.UNAUTHENTICATED -> Permission
            Code.UNAVAILABLE, Code.DEADLINE_EXCEEDED -> Network
            else -> Other
        }

        fun from(e: Throwable?): UiError = from((e as? FirebaseFirestoreException)?.code)

        /** FAILED_PRECONDITION mesajı indeks oluşturma linkini içerir; logda tam haliyle kalsın. */
        fun indexLink(message: String?): String? =
            message?.let { Regex("https://console\\.firebase\\.google\\.com/\\S+").find(it)?.value }
    }
}
