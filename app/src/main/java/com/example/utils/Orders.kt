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

/** QR fişi ve uyarılı satır etiketleri (F5a). */
object QrTicket {
    const val KAYNAK_QR = "qr"

    fun isQr(kaynak: String): Boolean = kaynak == KAYNAK_QR

    /** Uyarılı satır etiketi; uyarı yoksa null. Renk tek başına anlam taşımaz: metin her zaman yazılır. */
    fun warningLabel(uyari: String): String? = when (uyari) {
        "tukendi" -> "TÜKENDİ"
        "pasif" -> "PASİF"
        else -> null
    }

    /** Erişilebilirlik metni (TalkBack). */
    fun warningDescription(ad: String, uyari: String): String? = when (uyari) {
        "tukendi" -> "$ad: ürün tükendi, müşteri yine de sipariş verdi"
        "pasif" -> "$ad: ürün menüde pasif, müşteri yine de sipariş verdi"
        else -> null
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

    /** Sepet+masa parmak izi: sıra bağımsız; yalnızca itemId/adet/not (ad/fiyat gösterim içindir). */
    fun fingerprint(tableId: String): String =
        tableId + "|" + lines.sortedBy { it.itemId }.joinToString(";") { "${it.itemId}:${it.adet}:${it.not}" }

    /** Aktif menüde olmayan ya da tükenmiş kalemlerin itemId'leri ([menu] yalnızca aktif ürünleri içerir). */
    fun unavailableIn(menu: List<com.example.data.MenuItem>): Set<String> {
        val byId = menu.associateBy { it.id }
        return lines.filter { l -> byId[l.itemId].let { it == null || it.tukendi || !it.aktif } }.map { it.itemId }.toSet()
    }

    /** Verilen kalemler çıkarılmış sepet. */
    fun without(itemIds: Set<String>): OrderCart =
        if (itemIds.isEmpty()) this else copy(lines = lines.filter { it.itemId !in itemIds })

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
 * Gönderilmekte olan siparişin kimliği ve yaşam döngüsü.
 *  - Kesin sunucu reddi ([onRejected]): hiçbir şey yazılmadı → sepet değişirse YENİ kimlik.
 *  - Belirsiz sonuç ([onUncertain]: bağlantı koptu/zaman aşımı/okuma hatası/5xx/internal…): sipariş yazılmış
 *    olabilir → kimlik korunur; sepet DEĞİŞMEDEN tekrar gönderilebilir (sunucu idempotent), değişirse
 *    [Prepared.Blocked] (kullanıcı Siparişlerim'i kontrol eder ya da Sepeti temizler).
 *  - already-exists ([onConflict]): belirsiz gibi davranır (sipariş bir biçimde var).
 *  - Başarı / "Sepeti temizle": sıfırlanır.
 * Sepet kimliği [OrderCart.fingerprint] ile izlenir.
 */
class PendingOrder(private val newId: () -> String = OrderIds::generate) {
    sealed class Prepared {
        data class Send(val orderId: String) : Prepared()
        /** Belirsiz sonuçlu siparişin sepeti değişti: göndermeyin. */
        object Blocked : Prepared()
    }

    var orderId: String? = null
        private set
    private var fingerprint: String? = null
    private var uncertain = false

    fun prepare(fingerprint: String): Prepared {
        val id = orderId
        if (id != null && fingerprint == this.fingerprint) return Prepared.Send(id)
        if (id != null && uncertain) return Prepared.Blocked
        val fresh = newId()
        orderId = fresh
        this.fingerprint = fingerprint
        uncertain = false
        return Prepared.Send(fresh)
    }

    /**
     * Sonuca göre kimlik durumunu günceller. Kesin red (bağlantı hiç kurulamadı dahil) → yazılmadı;
     * belirsiz/already-exists → kimlik korunur; başarı → sıfırlanır.
     */
    fun onResult(result: OrderSubmitResult) = when (result) {
        is OrderSubmitResult.Success -> onSuccess()
        is OrderSubmitResult.Rejected -> onRejected()
        is OrderSubmitResult.Uncertain -> onUncertain()
        is OrderSubmitResult.Conflict -> onConflict()
    }

    fun onRejected() { uncertain = false }
    fun onUncertain() { uncertain = true }
    fun onConflict() { uncertain = true }
    fun onSuccess() = reset()
    fun onCleared() = reset()

    private fun reset() { orderId = null; fingerprint = null; uncertain = false }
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
    /** Aynı orderId farklı içerikle daha önce gönderilmiş (already-exists). */
    data class Conflict(val message: String) : OrderSubmitResult()
    /** KESİN sunucu reddi: yanıt geldi, hiçbir şey yazılmadı. [unavailableItemIds] sunucunun işaretlediği kalemler. */
    data class Rejected(val message: String, val unavailableItemIds: List<String> = emptyList()) : OrderSubmitResult()
    /** Sonuç BELİRSİZ: sipariş yazılmış olabilir (bağlantı koptu, zaman aşımı, 5xx, internal…). */
    data class Uncertain(val message: String) : OrderSubmitResult()
}

/** createOrder / setItemSoldOut yanıt ayrıştırma (org.json'suz; JVM testli). */
object OrderApi {
    const val CREATE_ORDER = "createOrder"
    const val SET_SOLD_OUT = "setItemSoldOut"
    const val MSG_ORDER_UNKNOWN = "Sipariş gönderilemedi."
    const val MSG_ORDER_NOT_FOUND = "Sipariş servisi bulunamadı. Yöneticinize başvurun."
    const val MSG_CONFLICT = "Bu sipariş farklı içerikle gönderilmiş olabilir, Siparişlerim'i kontrol edin."
    const val MSG_UNCERTAIN = "Bağlantı sorunu: sipariş gönderilmiş olabilir. Sepeti değiştirmeden tekrar gönderebilir ya da Siparişlerim'i kontrol edebilirsiniz."
    const val MSG_CART_CHANGED_UNCERTAIN = "Önceki gönderimin sonucu belli değil, sipariş oluşmuş olabilir. Siparişlerim'i kontrol edin; gerekirse Sepeti temizleyip yeniden başlayın."
    const val MSG_NOT_SENT = "Bağlantı kurulamadı. Sipariş gönderilmedi, tekrar deneyebilirsiniz."
    const val MSG_SOLD_OUT_UNKNOWN = "Ürün durumu güncellenemedi."

    /** Hiçbir şey yazılmadığı KESİN olan sunucu durumları. */
    private val DEFINITE = setOf(
        "INVALID_ARGUMENT", "FAILED_PRECONDITION", "PERMISSION_DENIED", "UNAUTHENTICATED", "RESOURCE_EXHAUSTED", "NOT_FOUND"
    )

    /** Hata gövdesinden details.unavailableItemIds (kaçışsız dizeler; sunucu id'leri '/' ve '"' içermez). */
    fun unavailableIds(text: String): List<String> {
        val arr = Regex("\"unavailableItemIds\"\\s*:\\s*\\[([^\\]]*)\\]").find(text)?.groupValues?.get(1) ?: return emptyList()
        return Regex("\"([^\"]*)\"").findAll(arr).map { it.groupValues[1] }.filter { it.isNotEmpty() }.toList()
    }

    fun parseCreateOrder(httpCode: Int, body: String?): OrderSubmitResult {
        val text = body ?: ""
        if (httpCode in 200..299) {
            val ok = text.contains("\"result\"") && Regex("\"success\"\\s*:\\s*true").containsMatchIn(text)
            val id = Regex("\"orderId\"\\s*:\\s*\"([^\"]+)\"").find(text)?.groupValues?.get(1)
            // 2xx ama anlaşılmaz gövde: sunucu yazmış olabilir → belirsiz.
            if (!ok || id == null) return OrderSubmitResult.Uncertain(MSG_UNCERTAIN)
            val tekrar = Regex("\"tekrar\"\\s*:\\s*true").containsMatchIn(text)
            val toplam = Regex("\"araToplamKurus\"\\s*:\\s*(\\d+)").find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
            return OrderSubmitResult.Success(id, tekrar, toplam)
        }
        val status = CloudUserCreate.status(text)
        if (status == "ALREADY_EXISTS") return OrderSubmitResult.Conflict(MSG_CONFLICT)
        val definite = when {
            status != null -> status in DEFINITE
            // Durum çözülemedi (ör. HTML gövde): 5xx belirsiz; diğer 4xx (401/404/429…) istek işlenmedi.
            else -> httpCode in 400..499 && httpCode != 409 && httpCode != 408
        }
        if (!definite) return OrderSubmitResult.Uncertain(MSG_UNCERTAIN)
        return OrderSubmitResult.Rejected(
            CloudUserCreate.errorMessage(httpCode, text, MSG_ORDER_UNKNOWN, MSG_ORDER_NOT_FOUND),
            if (status == "FAILED_PRECONDITION") unavailableIds(text) else emptyList()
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
