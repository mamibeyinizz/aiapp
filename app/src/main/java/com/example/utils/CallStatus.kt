package com.example.utils

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot

/**
 * calls.durum değerleri — tek kaynak.
 * Android yalnızca bekliyor -> onaylandi / iptal yazar. WordPress servis paneli (Admin SDK)
 * bekliyor -> hazirlaniyor -> serviste -> tamamlandi (+ iptal) yazar; geri dönüşler
 * hazirlaniyor -> bekliyor ve serviste -> hazirlaniyor olabilir.
 */
object CallStatus {
    const val BEKLIYOR = "bekliyor"
    const val ONAYLANDI = "onaylandi"
    const val HAZIRLANIYOR = "hazirlaniyor"
    const val SERVISTE = "serviste"
    const val TAMAMLANDI = "tamamlandi"
    const val IPTAL = "iptal"

    /** "İşleme alınmış" sayılan durumlar (eskiden yalnızca onaylandi kontrol ediliyordu). */
    val PROCESSED: Set<String> = setOf(ONAYLANDI, HAZIRLANIYOR, SERVISTE, TAMAMLANDI)

    /** İşlenmiş/iptal çağrının canlı listede kalma süresi (Bildirimler sekmesi). Geçmiş etkilenmez. */
    const val HANDLED_VISIBLE_SECONDS = 20

    /**
     * İşlenmiş/iptal çağrının listede kalma süresinin başlangıcı:
     * onaylandiAt (işlenmiş) / iptalAt (iptal) → bu cihazda geçişin görüldüğü an → createdAt.
     */
    fun handledSinceMs(durum: String?, onaylandiAtMs: Long?, iptalAtMs: Long?, seenAtMs: Long?, createdAtMs: Long?): Long =
        (if (isCancelled(durum)) iptalAtMs else onaylandiAtMs) ?: seenAtMs ?: createdAtMs ?: 0L

    fun isHandledStillVisible(sinceMs: Long, nowMs: Long): Boolean =
        (nowMs - sinceMs) / 1000 <= HANDLED_VISIBLE_SECONDS

    /** Geçmiş ekranında gösterilenler (sorguda whereIn ile). */
    val HANDLED: Set<String> = PROCESSED + IPTAL

    /**
     * Canlı dinleme penceresinin başlangıcı: şimdi−24 saat, saat başına yuvarlanmış.
     * Ekran (AppViewModel) ve CallsForegroundService aynı sorguyu aynı Firestore örneğinde
     * açtığında SDK tek bir dinleme hedefi kullanır; ms farkıyla iki ayrı hedef (çift okuma) olurdu.
     */
    fun liveWindowStartMs(nowMs: Long = System.currentTimeMillis()): Long {
        val hour = 60 * 60 * 1000L
        return ((nowMs - 24 * hour) / hour) * hour
    }

    fun isPending(durum: String?): Boolean = durum == BEKLIYOR
    fun isProcessed(durum: String?): Boolean = durum in PROCESSED
    fun isCancelled(durum: String?): Boolean = durum == IPTAL
    /** Garsonun önünden kalkmış (işleme alınmış veya iptal). */
    fun isHandled(durum: String?): Boolean = isProcessed(durum) || isCancelled(durum)

    fun label(durum: String?): String = when (durum) {
        BEKLIYOR -> "Bekliyor"
        ONAYLANDI -> "Onaylandı"
        HAZIRLANIYOR -> "Hazırlanıyor"
        SERVISTE -> "Serviste"
        TAMAMLANDI -> "Tamamlandı"
        IPTAL -> "İptal"
        null, "" -> "Bilinmiyor"
        else -> durum
    }
}

/**
 * Tip güvenli okuma: WordPress (Admin SDK) bazı alanları farklı tipte yazabiliyor
 * (ör. onaylayanUid = WP kullanıcı ID'si, sayı olabilir). getString()/getTimestamp()
 * yanlış tipte RuntimeException fırlatır ve snapshot listener içinde uygulamayı çökertir.
 */
fun DocumentSnapshot.safeString(field: String): String? = when (val v = get(field)) {
    null -> null
    is String -> v
    is Number, is Boolean -> v.toString()
    else -> null
}

fun DocumentSnapshot.safeTimestamp(field: String): Timestamp? = get(field) as? Timestamp
