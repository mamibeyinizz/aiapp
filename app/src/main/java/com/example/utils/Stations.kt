package com.example.utils

import android.content.Context

/** İstasyon fişi gecikme eşikleri — TEK yer. Sınırlar alt uçta dahildir (eşikte bir üst seviye). */
object StationUrgency {
    private const val MIN = 60_000L
    /** istasyon → (dikkat, acil) eşikleri (ms). Bilinmeyen istasyon mutfak eşiklerini kullanır. */
    private val THRESHOLDS = mapOf(
        "mutfak" to (10 * MIN to 20 * MIN),
        "bar" to (3 * MIN to 6 * MIN),
    )

    /** F4: "hazır" fişin teslim bekleme eşikleri (dikkat 5 dk, acil 10 dk); iki istasyon için aynı. */
    const val HAZIR_ATTENTION_MS = 5 * MIN
    const val HAZIR_URGENT_MS = 10 * MIN

    fun hazirLevel(waitMs: Long): UrgencyLevel = when {
        waitMs >= HAZIR_URGENT_MS -> UrgencyLevel.URGENT
        waitMs >= HAZIR_ATTENTION_MS -> UrgencyLevel.ATTENTION
        else -> UrgencyLevel.NORMAL
    }

    fun thresholds(istasyon: String): Pair<Long, Long> = THRESHOLDS[istasyon] ?: THRESHOLDS.getValue("mutfak")

    fun level(istasyon: String, waitMs: Long): UrgencyLevel {
        val (attention, urgent) = thresholds(istasyon)
        return when {
            waitMs >= urgent -> UrgencyLevel.URGENT
            waitMs >= attention -> UrgencyLevel.ATTENTION
            else -> UrgencyLevel.NORMAL
        }
    }
}

/** "Hazır" bölümü penceresi: sorgu sınırı + görüntü süzgeci + yeniden kurma aralığı (saf). */
object HazirWindow {
    const val WINDOW_MS = 30 * 60_000L
    const val REQUERY_MS = 15 * 60_000L

    /** Sorgu alt sınırı (hazirAt >= bu). */
    fun cutoffMs(nowMs: Long): Long = nowMs - WINDOW_MS

    /** Görüntü süzgeci: hazirAt > şimdi−30 dk (tam sınırda gizli). hazirAt yoksa gösterilmez. */
    fun visible(hazirAtMs: Long?, nowMs: Long): Boolean = hazirAtMs != null && hazirAtMs > cutoffMs(nowMs)
}

/** Fiş durumları arasında istasyon ekranının sunduğu eylemler. */
enum class StationAction { ONAYLA, HAZIR }

object StationActions {
    /** mutfak: yeni→Onayla, hazirlaniyor→Hazır. bar: yeni→Onayla+Hazır (doğrudan), hazirlaniyor→Hazır. */
    fun available(istasyon: String, durum: String): List<StationAction> = when (durum) {
        TicketStatus.YENI -> if (istasyon == "bar") listOf(StationAction.ONAYLA, StationAction.HAZIR) else listOf(StationAction.ONAYLA)
        TicketStatus.HAZIRLANIYOR -> listOf(StationAction.HAZIR)
        else -> emptyList()
    }

    /** Kuralın `actorOk` ad alanı boş kabul etmez: ad → kullanıcı adı → rol etiketi. En çok 80 karakter. */
    fun actorName(ad: String, kullaniciAdi: String, role: String): String =
        listOf(ad, kullaniciAdi).firstOrNull { it.isNotBlank() }?.trim()?.take(80) ?: Roles.label(role)

    // Alan adları firestore.rules.f1-taslak ile BİREBİR; [ts] = FieldValue.serverTimestamp() (testte sahte).
    fun onaylaFields(ts: Any, uid: String, ad: String): Map<String, Any> = mapOf(
        "durum" to TicketStatus.HAZIRLANIYOR, "hazirlaniyorAt" to ts, "hazirlayanUid" to uid, "hazirlayanAd" to ad
    )

    fun hazirFields(ts: Any, uid: String, ad: String): Map<String, Any> = mapOf(
        "durum" to TicketStatus.HAZIR, "hazirAt" to ts, "hazirEdenUid" to uid, "hazirEdenAd" to ad
    )

    fun geriAlFields(ts: Any, uid: String): Map<String, Any> = mapOf(
        "durum" to TicketStatus.HAZIRLANIYOR, "geriAlmaAt" to ts, "geriAlanUid" to uid
    )

    /** F4: hazir → teslim (kural alanlarıyla BİREBİR). */
    fun teslimFields(ts: Any, uid: String, ad: String): Map<String, Any> = mapOf(
        "durum" to TicketStatus.TESLIM, "teslimAt" to ts, "teslimEdenUid" to uid, "teslimEdenAd" to ad
    )

    /** F4: teslim → hazir (teslim eden, 60 sn). */
    fun teslimGeriAlFields(ts: Any, uid: String): Map<String, Any> = mapOf(
        "durum" to TicketStatus.HAZIR, "teslimGeriAlmaAt" to ts, "teslimGeriAlanUid" to uid
    )

    const val UNDO_VISIBLE_MS = 5_000L
    const val MSG_RACE = "Bu fiş başka bir cihazda güncellenmiş."
}

/** Kalıcı "en son görülen" değerler (SharedPreferences; testte bellek içi). */
interface LastSeenStore {
    fun get(key: String): Long?
    fun put(key: String, value: Long)
}

class PrefsLastSeenStore(context: Context) : LastSeenStore {
    private val prefs = context.applicationContext.getSharedPreferences("qr_servis_lastseen", Context.MODE_PRIVATE)
    override fun get(key: String): Long? = if (prefs.contains(key)) prefs.getLong(key, 0L) else null
    override fun put(key: String, value: Long) { prefs.edit().putLong(key, value).apply() }
}

/** İstasyon ekranı için görülen fiş özeti (saf; Firestore yok). */
data class SeenTicket(val durum: String, val createdAtMs: Long?)

/**
 * Yeni fiş bildirimi: taban kalıcı `lastSeenCreatedAt` (şube+istasyon anahtarlı). Her anlık görüntüde
 * `createdAt > lastSeen` ve `durum == yeni` olan fişler TEK uyarı (adet = N) üretir, sonra lastSeen = en büyük
 * createdAt (tüm durumlar). Böylece arka planda gelen fişler dönüşte tek sesle bildirilir; canlı gelen fiş de aynı
 * yoldan geçer. Değer yoksa (ilk kurulum) sessiz taban: mevcut en büyük createdAt (boşsa 0).
 */
class NewTicketDetector(private val store: LastSeenStore, branchId: String, istasyon: String) {
    private val key = key(branchId, istasyon)

    /** @return yeni fiş sayısı (>0 → ses + "N yeni fiş"); 0 → sessiz. */
    fun onSnapshot(tickets: List<SeenTicket>): Int {
        val maxCreated = tickets.mapNotNull { it.createdAtMs }.maxOrNull()
        val last = store.get(key)
        if (last == null) {
            store.put(key, maxCreated ?: 0L)
            return 0
        }
        val fresh = tickets.count { it.durum == TicketStatus.YENI && (it.createdAtMs ?: Long.MIN_VALUE) > last }
        if (maxCreated != null && maxCreated > last) store.put(key, maxCreated)
        return fresh
    }

    companion object {
        fun key(branchId: String, istasyon: String) = "lastSeenCreatedAt_${branchId}_$istasyon"
    }
}

/** Garson: kendi fişi "hazır" olduğunda. Taban kalıcı `lastSeenHazirAt` (şube+uid anahtarlı). */
data class SeenReady(val masaAd: String, val istasyon: String, val durum: String, val hazirAtMs: Long?)

class ReadyTicketDetector(private val store: LastSeenStore, branchId: String, uid: String) {
    private val key = key(branchId, uid)

    /** @return yeni hazır olan fişler (boş → sessiz). Tek ses/bildirim çağıranın işi. */
    fun onSnapshot(tickets: List<SeenReady>): List<SeenReady> {
        val maxHazir = tickets.mapNotNull { it.hazirAtMs }.maxOrNull()
        val last = store.get(key)
        if (last == null) {
            store.put(key, maxHazir ?: 0L)
            return emptyList()
        }
        val fresh = tickets.filter { it.durum == TicketStatus.HAZIR && (it.hazirAtMs ?: Long.MIN_VALUE) > last }
        if (maxHazir != null && maxHazir > last) store.put(key, maxHazir)
        return fresh
    }

    companion object {
        fun key(branchId: String, uid: String) = "lastSeenHazirAt_${branchId}_$uid"

        /** "Masa 5 · Mutfak hazır" / "3 fiş hazır". */
        fun message(ready: List<SeenReady>): String =
            if (ready.size == 1) "${ready[0].masaAd} · ${TicketStatus.istasyonLabel(ready[0].istasyon)} hazır"
            else "${ready.size} fiş hazır"
    }
}
