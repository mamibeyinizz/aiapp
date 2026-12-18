package com.example.utils

import java.security.SecureRandom

/** Kuruş (int) → "₺1.234,50". Yerel ayardan bağımsız (JVM/cihaz farkı olmasın). */
object Money {
    fun format(kurus: Long): String {
        val neg = kurus < 0
        val abs = kotlin.math.abs(kurus)
        val lira = (abs / 100).toString().reversed().chunked(3).joinToString(".").reversed()
        val k = (abs % 100).toString().padStart(2, '0')
        return (if (neg) "-" else "") + "₺$lira,$k"
    }
}

/** Fiş durum etiketleri (tickets.durum). */
object TicketStatus {
    const val YENI = "yeni"
    const val HAZIRLANIYOR = "hazirlaniyor"
    const val HAZIR = "hazir"
    const val TESLIM = "teslim"
    const val IPTAL = "iptal"

    fun label(durum: String): String = when (durum) {
        YENI -> "Yeni"
        HAZIRLANIYOR -> "Hazırlanıyor"
        HAZIR -> "Hazır"
        TESLIM -> "Teslim edildi"
        IPTAL -> "İptal"
        else -> "Bilinmiyor"
    }

    /** Garson yalnızca 'yeni' fişi iptal eder (taslak kurallarla aynı). */
    fun waiterCanCancel(durum: String): Boolean = durum == YENI

    fun istasyonLabel(istasyon: String): String = when (istasyon) {
        "mutfak" -> "Mutfak"
        "bar" -> "Bar"
        else -> istasyon
    }
}

/** Sepet satırı. Fiyat/ad yalnızca GÖSTERİM içindir; sunucu menüden yeniden okur. */
data class CartLine(val itemId: String, val ad: String, val fiyatKurus: Long, val adet: Int, val not: String = "")

/** Garson sepeti (değişmez). Ürün başına tek satır. Sınırlar sunucuyla aynı. */
data class OrderCart(val lines: List<CartLine> = emptyList()) {
    companion object {
        const val MAX_LINES = 40
        const val MAX_QTY = 50
        const val MAX_NOTE = 140
    }

    val isEmpty: Boolean get() = lines.isEmpty()
    val totalKurus: Long get() = lines.sumOf { it.fiyatKurus * it.adet }
    val totalQty: Int get() = lines.sumOf { it.adet }
    fun qtyOf(itemId: String): Int = lines.firstOrNull { it.itemId == itemId }?.adet ?: 0
    fun noteOf(itemId: String): String = lines.firstOrNull { it.itemId == itemId }?.not ?: ""

    /** +1. Sınırda değişmez (aynı nesne döner). */
    fun add(itemId: String, ad: String, fiyatKurus: Long): OrderCart {
        val i = lines.indexOfFirst { it.itemId == itemId }
        if (i < 0) {
            if (lines.size >= MAX_LINES) return this
            return copy(lines = lines + CartLine(itemId, ad, fiyatKurus, 1))
        }
        val l = lines[i]
        if (l.adet >= MAX_QTY) return this
        return copy(lines = lines.toMutableList().also { it[i] = l.copy(adet = l.adet + 1) })
    }

    /** −1; 0'a inen satır silinir. */
    fun remove(itemId: String): OrderCart {
        val i = lines.indexOfFirst { it.itemId == itemId }
        if (i < 0) return this
        val l = lines[i]
        return copy(lines = lines.toMutableList().also { if (l.adet <= 1) it.removeAt(i) else it[i] = l.copy(adet = l.adet - 1) })
    }

    /** Not 140 karakterde kesilir, baş/son boşluk atılır. */
    fun setNote(itemId: String, note: String): OrderCart {
        val i = lines.indexOfFirst { it.itemId == itemId }
        if (i < 0) return this
        val clean = note.trim().take(MAX_NOTE)
        return copy(lines = lines.toMutableList().also { it[i] = lines[i].copy(not = clean) })
    }

    /** createOrder `items` alanı: yalnızca itemId/adet/not (fiyat GÖNDERİLMEZ). */
    fun toRequestItems(): List<Map<String, Any>> = lines.map { l ->
        buildMap {
            put("itemId", l.itemId)
            put("adet", l.adet)
            if (l.not.isNotBlank()) put("not", l.not)
        }
    }
}

/**
 * Gönderilmekte olan siparişin kimliği. İlk "Gönder"de bir kez üretilir ve yeniden denemelerde AYNEN
 * kullanılır (sunucu idempotent). Yalnızca başarıda ya da "Sepeti temizle"de sıfırlanır: ağ hatasında
 * sipariş sunucuya ulaşmış olabilir, yeni kimlik çift sipariş üretirdi.
 */
class PendingOrder(private val newId: () -> String = OrderIds::generate) {
    var orderId: String? = null
        private set

    fun idForSend(): String = orderId ?: newId().also { orderId = it }
    fun onSuccess() { orderId = null }
    fun onCleared() { orderId = null }
}

object OrderIds {
    private const val ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"
    private val rng = SecureRandom()

    /** 20 karakter base62 (~119 bit); sunucu deseni ^[A-Za-z0-9_-]{8,64}$. */
    fun generate(length: Int = 20): String = buildString(length) {
        repeat(length) { append(ALPHABET[rng.nextInt(ALPHABET.length)]) }
    }
}

/** createOrder sonucu. */
sealed class OrderSubmitResult {
    data class Success(val orderId: String, val tekrar: Boolean, val araToplamKurus: Long) : OrderSubmitResult()
    /** Aynı orderId farklı içerikle daha önce gönderilmiş. */
    data class Conflict(val message: String) : OrderSubmitResult()
    data class Error(val message: String) : OrderSubmitResult()
}

/** createOrder / setItemSoldOut yanıt ayrıştırma (org.json'suz; JVM testli). */
object OrderApi {
    const val CREATE_ORDER = "createOrder"
    const val SET_SOLD_OUT = "setItemSoldOut"
    const val MSG_ORDER_UNKNOWN = "Sipariş gönderilemedi."
    const val MSG_ORDER_NOT_FOUND = "Sipariş servisi bulunamadı. Yöneticinize başvurun."
    const val MSG_CONFLICT = "Bu sipariş farklı içerikle gönderilmiş olabilir, Siparişlerim'i kontrol edin."
    const val MSG_SOLD_OUT_UNKNOWN = "Ürün durumu güncellenemedi."

    fun parseCreateOrder(httpCode: Int, body: String?): OrderSubmitResult {
        val text = body ?: ""
        if (httpCode in 200..299) {
            val ok = text.contains("\"result\"") && Regex("\"success\"\\s*:\\s*true").containsMatchIn(text)
            val id = Regex("\"orderId\"\\s*:\\s*\"([^\"]+)\"").find(text)?.groupValues?.get(1)
            if (!ok || id == null) return OrderSubmitResult.Error(MSG_ORDER_UNKNOWN)
            val tekrar = Regex("\"tekrar\"\\s*:\\s*true").containsMatchIn(text)
            val toplam = Regex("\"araToplamKurus\"\\s*:\\s*(\\d+)").find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
            return OrderSubmitResult.Success(id, tekrar, toplam)
        }
        val status = CloudUserCreate.status(text)
        if (status == "ALREADY_EXISTS") return OrderSubmitResult.Conflict(MSG_CONFLICT)
        return OrderSubmitResult.Error(
            CloudUserCreate.errorMessage(httpCode, text, MSG_ORDER_UNKNOWN, MSG_ORDER_NOT_FOUND)
        )
    }

    fun parseSoldOut(httpCode: Int, body: String?): CloudUserCreate.Result {
        val text = body ?: ""
        if (httpCode in 200..299) {
            val ok = text.contains("\"result\"") && Regex("\"success\"\\s*:\\s*true").containsMatchIn(text)
            return if (ok) CloudUserCreate.Result.Success("") else CloudUserCreate.Result.Error(MSG_SOLD_OUT_UNKNOWN)
        }
        return CloudUserCreate.Result.Error(
            CloudUserCreate.errorMessage(httpCode, text, MSG_SOLD_OUT_UNKNOWN, MSG_SOLD_OUT_UNKNOWN)
        )
    }
}
