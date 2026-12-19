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

/** F5c: porsiyon/ekstra yardımcıları (sunucu `menuOptions.ts` ile aynı kurallar). */
object MenuOptions {
    private val TR = java.util.Locale.forLanguageTag("tr")

    fun normKey(s: String): String = s.trim().lowercase(TR)

    fun find(list: List<com.example.data.MenuOption>, id: String): com.example.data.MenuOption? =
        normKey(id).let { k -> list.firstOrNull { normKey(it.id) == k } }

    /** Firestore listesi → seçenekler; bozuk satırlar atlanır (sunucu zaten doğrular). */
    fun parse(raw: Any?): List<com.example.data.MenuOption> = (raw as? List<*>)?.mapNotNull { r ->
        val m = r as? Map<*, *> ?: return@mapNotNull null
        val id = m["id"] as? String ?: return@mapNotNull null
        val ad = m["ad"] as? String ?: return@mapNotNull null
        val f = (m["fiyatKurus"] as? Number)?.toLong() ?: return@mapNotNull null
        com.example.data.MenuOption(id, ad, f)
    } ?: emptyList()

    /** Ekstra üst sınırı: ekstraMaks, ekstra sayısıyla sınırlı. */
    fun maxExtras(item: com.example.data.MenuItem): Int = item.ekstraMaks.coerceIn(0, item.ekstralar.size)

    /** Birim fiyat: porsiyon (mutlak; yoksa taban) + ekstralar. */
    fun unitPrice(item: com.example.data.MenuItem, porsiyon: com.example.data.MenuOption?, ekstralar: List<com.example.data.MenuOption>): Long =
        (porsiyon?.fiyatKurus ?: item.fiyatKurus) + ekstralar.sumOf { it.fiyatKurus }

    /** Menü satırında fiyat: porsiyonluysa en düşük porsiyon "…'den". */
    fun priceLabel(item: com.example.data.MenuItem): String =
        if (item.porsiyonlar.isEmpty()) Money.format(item.fiyatKurus)
        else Money.format(item.porsiyonlar.minOf { it.fiyatKurus }) + "'den"
}

/** Fiş/sepet kalemi metni: "2 × Lahmacun (Duble)" ve "+ Acı, + Ekstra peynir". */
object TicketLineText {
    fun title(adet: Long, ad: String, porsiyonAd: String): String =
        "$adet × $ad" + if (porsiyonAd.isNotBlank()) " ($porsiyonAd)" else ""

    fun title(k: com.example.data.TicketItem): String = title(k.adet, k.ad, k.porsiyonAd)

    /** Ekstra yoksa null. */
    fun extras(names: List<String>): String? =
        names.filter { it.isNotBlank() }.takeIf { it.isNotEmpty() }?.joinToString(", ") { "+ $it" }
}

/** Sepet satırı. Fiyat/ad yalnızca GÖSTERİM içindir; sunucu menüden yeniden okur. Her porsiyon/ekstra kombinasyonu ayrı satır. */
data class CartLine(
    val itemId: String,
    val ad: String,
    /** BİRİM fiyat (porsiyon/taban + ekstralar). */
    val fiyatKurus: Long,
    val adet: Int,
    val not: String = "",
    val porsiyonId: String = "",
    val porsiyonAd: String = "",
    /** normKey sırasında, tekrarsız. */
    val ekstralar: List<com.example.data.MenuOption> = emptyList()
) {
    /** Satır kimliği: seçeneksiz üründe itemId (geriye uyum), değilse itemId|porsiyon|ekstralar (harf duyarsız). */
    val key: String get() = lineKey(itemId, porsiyonId, ekstralar.map { it.id })

    companion object {
        fun lineKey(itemId: String, porsiyonId: String, ekstraIds: List<String>): String =
            if (porsiyonId.isBlank() && ekstraIds.isEmpty()) itemId
            else itemId + "|" + MenuOptions.normKey(porsiyonId) + "|" + ekstraIds.map(MenuOptions::normKey).sorted().joinToString(",")
    }
}

/** Garson sepeti (değişmez). Satır anahtarı [CartLine.key]. Sınırlar sunucuyla aynı. */
data class OrderCart(val lines: List<CartLine> = emptyList()) {
    companion object {
        const val MAX_LINES = 40
        const val MAX_QTY = 50
        const val MAX_NOTE = 140
    }

    val isEmpty: Boolean get() = lines.isEmpty()
    val totalKurus: Long get() = lines.sumOf { it.fiyatKurus * it.adet }
    val totalQty: Int get() = lines.sumOf { it.adet }

    /** Ürünün sepetteki TOPLAM adedi (tüm kombinasyonlar). */
    fun qtyOf(itemId: String): Int = lines.filter { it.itemId == itemId }.sumOf { it.adet }
    /** Satır notu (seçeneksiz üründe key == itemId). */
    fun noteOf(key: String): String = lines.firstOrNull { it.key == key }?.not ?: ""

    /** Seçeneksiz ürün +1. Sınırda değişmez (aynı nesne döner). */
    fun add(itemId: String, ad: String, fiyatKurus: Long): OrderCart = addLine(CartLine(itemId, ad, fiyatKurus, 1))

    /** Porsiyon/ekstralı ürün +1 (aynı kombinasyon varsa adedi artar). Fiyat menüden hesaplanır (gösterim). */
    fun addConfigured(item: com.example.data.MenuItem, porsiyon: com.example.data.MenuOption?, ekstralar: List<com.example.data.MenuOption>): OrderCart {
        val sorted = ekstralar.distinctBy { MenuOptions.normKey(it.id) }.sortedBy { MenuOptions.normKey(it.id) }
        return addLine(CartLine(
            itemId = item.id, ad = item.ad, fiyatKurus = MenuOptions.unitPrice(item, porsiyon, sorted), adet = 1,
            porsiyonId = porsiyon?.id ?: "", porsiyonAd = porsiyon?.ad ?: "", ekstralar = sorted
        ))
    }

    private fun addLine(n: CartLine): OrderCart {
        val i = lines.indexOfFirst { it.key == n.key }
        if (i < 0) {
            if (lines.size >= MAX_LINES) return this
            return copy(lines = lines + n)
        }
        val l = lines[i]
        if (l.adet >= MAX_QTY) return this
        return copy(lines = lines.toMutableList().also { it[i] = l.copy(adet = l.adet + 1) })
    }

    /** Satır +1 (özetten). */
    fun increment(key: String): OrderCart = lines.firstOrNull { it.key == key }?.let { addLine(it.copy(adet = 1)) } ?: this

    /** −1; 0'a inen satır silinir. [key] seçeneksiz üründe itemId'dir. */
    fun remove(key: String): OrderCart {
        val i = lines.indexOfFirst { it.key == key }
        if (i < 0) return this
        val l = lines[i]
        return copy(lines = lines.toMutableList().also { if (l.adet <= 1) it.removeAt(i) else it[i] = l.copy(adet = l.adet - 1) })
    }

    /** Not 140 karakterde kesilir, baş/son boşluk atılır. */
    fun setNote(key: String, note: String): OrderCart {
        val i = lines.indexOfFirst { it.key == key }
        if (i < 0) return this
        val clean = note.trim().take(MAX_NOTE)
        return copy(lines = lines.toMutableList().also { it[i] = lines[i].copy(not = clean) })
    }

    /** Sepet+masa parmak izi: sıra bağımsız; satır anahtarı (porsiyon/ekstra dahil) + adet + not. */
    fun fingerprint(tableId: String): String =
        tableId + "|" + lines.sortedBy { it.key }.joinToString(";") { "${it.key}:${it.adet}:${it.not}" }

    /**
     * Sipariş verilemeyecek satırların anahtarları ([menu] yalnızca aktif ürünleri içerir): ürün yok/tükendi (tukendi||wpTukendi),
     * porsiyonlu üründe porsiyon yok ya da menüden kalkmış, porsiyonsuz üründe porsiyon, ekstra kalkmış, ekstra sınırı aşılmış.
     */
    fun unavailableIn(menu: List<com.example.data.MenuItem>): Set<String> {
        val byId = menu.associateBy { it.id }
        return lines.filter { l ->
            val m = byId[l.itemId] ?: return@filter true
            if (m.tukendiEtkin || !m.aktif) return@filter true
            val porsiyonOk = if (m.porsiyonlar.isEmpty()) l.porsiyonId.isBlank() else MenuOptions.find(m.porsiyonlar, l.porsiyonId) != null
            val ekstraOk = l.ekstralar.all { MenuOptions.find(m.ekstralar, it.id) != null } && l.ekstralar.size <= MenuOptions.maxExtras(m)
            !(porsiyonOk && ekstraOk)
        }.map { it.key }.toSet()
    }

    /** Sunucunun döndürdüğü itemId'lere ait TÜM satır anahtarları. */
    fun keysOfItems(itemIds: Collection<String>): Set<String> = lines.filter { it.itemId in itemIds }.map { it.key }.toSet()

    /** Verilen satırlar çıkarılmış sepet. */
    fun without(keys: Set<String>): OrderCart =
        if (keys.isEmpty()) this else copy(lines = lines.filter { it.key !in keys })

    /** createOrder `items` alanı: itemId/adet/not + porsiyonId/ekstraIdler (fiyat GÖNDERİLMEZ). */
    fun toRequestItems(): List<Map<String, Any>> = lines.map { l ->
        buildMap {
            put("itemId", l.itemId)
            put("adet", l.adet)
            if (l.not.isNotBlank()) put("not", l.not)
            if (l.porsiyonId.isNotBlank()) put("porsiyonId", l.porsiyonId)
            if (l.ekstralar.isNotEmpty()) put("ekstraIdler", l.ekstralar.map { it.id })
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

/** F6: istasyon menüsü — yalnız kendi istasyonunun ürünleri, ada göre arama (Türkçe, harf duyarsız). */
object MenuSearch {
    private fun norm(s: String) = s.trim().lowercase(java.util.Locale.forLanguageTag("tr"))

    fun filter(items: List<com.example.data.MenuItem>, istasyon: String?, query: String): List<com.example.data.MenuItem> {
        val q = norm(query)
        return items.filter { (istasyon == null || it.istasyon == istasyon) && (q.isEmpty() || norm(it.ad).contains(q) || norm(it.kategori).contains(q)) }
    }
}
