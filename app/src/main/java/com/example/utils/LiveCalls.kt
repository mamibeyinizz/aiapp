package com.example.utils

import com.example.data.Call

/** Bekleyen çağrının aciliyet seviyesi. */
enum class UrgencyLevel { NORMAL, ATTENTION, URGENT }

/** Canlı listedeki bir satır: tek çağrı kartı veya aynı masanın birden fazla bekleyen çağrısı. */
sealed interface LiveCallItem {
    /** LazyColumn key: çağrı id'si; grupta grup anahtarı. */
    val key: String

    data class Single(val call: Call) : LiveCallItem {
        override val key: String get() = call.id
    }

    data class Group(val masaNo: String, val calls: List<Call>) : LiveCallItem {
        override val key: String get() = "group_$masaNo"
    }
}

/** Aciliyet eşikleri — TEK yer. (0–60 sn normal, 60–180 sn dikkat, 180 sn+ acil.) */
object CallUrgency {
    const val ATTENTION_AFTER_MS = 60_000L
    const val URGENT_AFTER_MS = 180_000L
}

/** Saf fonksiyon: bekleme süresine (ms) göre seviye. Sınırlar alt uçta dahil: 60.000 → dikkat, 180.000 → acil. */
fun urgencyLevel(waitMs: Long): UrgencyLevel = when {
    waitMs >= CallUrgency.URGENT_AFTER_MS -> UrgencyLevel.URGENT
    waitMs >= CallUrgency.ATTENTION_AFTER_MS -> UrgencyLevel.ATTENTION
    else -> UrgencyLevel.NORMAL
}

/**
 * Canlı çağrı listesi için saf (UI'dan bağımsız, test edilebilir) yardımcılar.
 * Firestore'a yazan kod burada YOK; yalnızca gösterim/biçim mantığı.
 */
object LiveCalls {

    /** Rozette saniye gösterilmez; tüm süreler dakika çözünürlüğünde (vardiya şeridiyle aynı dil). */
    const val WAIT_UNDER_MINUTE = "<1 dk"

    /** Bekleme süresi rozeti: <1 dk · 3 dk · 12 dk · 1 sa 5 dk · 2 gün. */
    fun formatWaitBadge(waitMs: Long): String {
        val sec = waitMs.coerceAtLeast(0L) / 1000
        if (sec < 60) return WAIT_UNDER_MINUTE
        val min = sec / 60
        if (min < 60) return "$min dk"
        val hours = min / 60
        if (hours < 24) {
            val rest = min % 60
            return if (rest == 0L) "$hours sa" else "$hours sa $rest dk"
        }
        return "${hours / 24} gün"
    }

    /**
     * Canlı liste sırası:
     * 1) bekleyenler EN UZUN BEKLEYEN ÜSTTE (createdAt artan; eşit zamanda girdi sırası korunur — kararlı),
     *    createdAt'i olmayan bekleyenler bekleyen grubun en altında (çökmez);
     * 2) işlenmiş/iptal çağrılar bekleyenlerin altında, girdi sırasıyla.
     * Görünürlük (20 sn kuralı / temizle) bu fonksiyonun işi DEĞİL; filtre önceden uygulanır.
     */
    fun orderLiveCalls(calls: List<Call>): List<Call> {
        val pending = calls.filter { !CallStatus.isHandled(it.durum) }
        val handled = calls.filter { CallStatus.isHandled(it.durum) }
        val sortedPending = pending.sortedWith(compareBy(nullsLast()) { it.createdAt })
        return sortedPending + handled
    }

    /**
     * Masaya göre gruplama (girdi: [orderLiveCalls] çıktısı). Aynı masanın 2+ BEKLEYEN çağrısı tek grup olur;
     * grup, en eski çağrısının yerinde durur, içindeki çağrılar girdi sırasında kalır. Tek çağrılı masalar,
     * masaNo'su boş olanlar ve işlenmiş/iptal çağrılar tek başına (Single) kalır. Onay/iptal yine çağrı bazında.
     */
    fun groupLiveCalls(ordered: List<Call>): List<LiveCallItem> {
        val pendingByMasa = LinkedHashMap<String, MutableList<Call>>()
        for (c in ordered) {
            val masa = c.masaNo.trim()
            if (!CallStatus.isHandled(c.durum) && masa.isNotEmpty()) pendingByMasa.getOrPut(masa) { mutableListOf() }.add(c)
        }
        val emitted = HashSet<String>()
        val result = ArrayList<LiveCallItem>(ordered.size)
        for (c in ordered) {
            val masa = c.masaNo.trim()
            val group = if (!CallStatus.isHandled(c.durum) && masa.isNotEmpty()) pendingByMasa[masa] else null
            if (group == null || group.size < 2) {
                result.add(LiveCallItem.Single(c))
            } else if (emitted.add(masa)) {
                result.add(LiveCallItem.Group(masa, group.toList()))
            }
        }
        return result
    }

    /** Çağrı tipi adı (garson/hesap/siparis; bilinmeyen/boş → garson). */
    fun typeLabel(tip: String): String = when (tip) {
        "siparis" -> "Sipariş"
        "hesap" -> "Hesap istiyor"
        else -> "Garson çağırıyor"
    }

    /** Siparişteki toplam ürün adedi (adet toplamı). */
    fun productCount(call: Call): Long = call.items.sumOf { it.adet.coerceAtLeast(0L) }

    /** Sesli okuma için süre ("3 dakikadır"). Dakikaya yuvarlanır (her saniye değişmez). */
    private fun spokenWait(waitMs: Long): String {
        val min = waitMs.coerceAtLeast(0L) / 60_000
        return when {
            min < 1 -> "1 dakikadan az süredir"
            min < 60 -> "$min dakikadır"
            min < 24 * 60 -> "${min / 60} saattir"
            else -> "${min / (24 * 60)} gündür"
        }
    }

    /** Sesli okuma için tip ("hesap isteği", "sipariş, 3 ürün"). */
    private fun spokenType(call: Call): String = when (call.tip) {
        "siparis" -> productCount(call).let { if (it > 0) "sipariş, $it ürün" else "sipariş" }
        "hesap" -> "hesap isteği"
        else -> "garson çağrısı"
    }

    /** Kartın tek anlamsal birimi: "Masa 5, hesap isteği, 3 dakikadır bekliyor, acil". */
    fun cardDescription(masaTitle: String, call: Call, waitMs: Long): String {
        val suffix = when (urgencyLevel(waitMs)) {
            UrgencyLevel.URGENT -> ", acil"
            UrgencyLevel.ATTENTION -> ", dikkat"
            UrgencyLevel.NORMAL -> ""
        }
        return "$masaTitle, ${spokenType(call)}, ${spokenWait(waitMs)} bekliyor$suffix"
    }

    /** İşlenmiş/iptal kart: "Masa 5, hesap isteği, onaylandı" / "…, iptal edildi". */
    fun handledDescription(masaTitle: String, call: Call): String {
        val state = when {
            CallStatus.isCancelled(call.durum) -> "iptal edildi"
            call.durum == CallStatus.ONAYLANDI -> "onaylandı"
            else -> CallStatus.label(call.durum).lowercase(java.util.Locale("tr", "TR"))
        }
        return "$masaTitle, ${spokenType(call)}, $state"
    }

    /** Erişilebilirlik: "Acil, 4 dakikadır bekliyor" / "Dikkat, 2 dakikadır bekliyor" / "1 dakikadan az süredir bekliyor". */
    /** Masa kartındaki "Tümünü onayla": bekleyen, sipariş OLMAYAN çağrılar (sipariş onayı fiş üretir). */
    fun bulkApprovable(calls: List<Call>): List<Call> =
        calls.filter { it.tip != "siparis" && !CallStatus.isHandled(it.durum) }

    fun waitDescription(waitMs: Long): String {
        val prefix = when (urgencyLevel(waitMs)) {
            UrgencyLevel.URGENT -> "Acil, "
            UrgencyLevel.ATTENTION -> "Dikkat, "
            UrgencyLevel.NORMAL -> ""
        }
        return prefix + spokenWait(waitMs) + " bekliyor"
    }
}
