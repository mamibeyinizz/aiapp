package com.example.utils

/** F7: tableBill / closeTable sözleşmesi (sunucu: functions/src/bill.ts). Hesap sunucuda hesaplanır; istemci gösterir. */
object BillApi {
    const val TABLE_BILL = "tableBill"
    const val CLOSE_TABLE = "closeTable"
    const val MSG_BILL_UNKNOWN = "Hesap alınamadı."
    const val MSG_CLOSE_UNKNOWN = "Masa kapatılamadı."
    const val MSG_CLOSE_UNCERTAIN = "Bağlantı koptu; ödeme kaydedilmiş olabilir. Hesabı yenileyip kontrol edin (tekrar denemek güvenli)."

    data class Line(
        val ad: String, val adet: Long, val birimKurus: Long, val tutarKurus: Long, val istasyon: String,
        val porsiyonAd: String, val ekstraAdlar: List<String>, val not: String, val iptal: Boolean,
    )
    data class Order(
        val orderId: String, val kaynak: String, val olusturanAd: String, val fiyatFarkUyari: Boolean,
        val kampanyaUygulanmadi: Boolean, val kalemler: List<Line>, val toplamKurus: Long, val acikFisler: List<String>,
    )
    data class Warning(val tip: String, val orderId: String, val istasyon: String, val durum: String)
    data class Bill(
        val tableId: String, val masaAd: String, val siparisler: List<Order>, val toplamKurus: Long,
        val uyarilar: List<Warning>, val hesapOzeti: String,
    )

    sealed class BillResult {
        data class Ok(val bill: Bill) : BillResult()
        data class Error(val message: String) : BillResult()
    }
    sealed class CloseResult {
        data class Closed(val kapanisId: String, val toplamKurus: Long, val tekrar: Boolean, val hesapCagrisi: Long) : CloseResult()
        /** Ekran açıldıktan sonra masa değişti (yeni sipariş, iptal fiş): yeni hesap gösterilir, ödeme alınmaz. */
        data class Changed(val bill: Bill) : CloseResult()
        /** Teslim edilmemiş fiş / onay bekleyen QR: onay sorulur, force ile tekrar. */
        data class NeedsConfirm(val warnings: List<Warning>, val bill: Bill) : CloseResult()
        data class Error(val message: String) : CloseResult()
        /** Bağlantı kurulduktan sonra koptu: kapanmış olabilir. Aynı closeId ile tekrar güvenli. */
        data class Uncertain(val message: String) : CloseResult()
    }

    /** Callable gövdesi: {"result": ...}. */
    private fun result(body: String?): Map<*, *>? = (MiniJson.parse(body) as? Map<*, *>)?.get("result") as? Map<*, *>

    fun billFrom(m: Map<*, *>): Bill? {
        val ozet = m.str("hesapOzeti")
        if (ozet.isBlank()) return null
        return Bill(
            tableId = m.str("tableId"), masaAd = m.str("masaAd"),
            siparisler = m.maps("siparisler").map { o ->
                Order(
                    orderId = o.str("orderId"), kaynak = o.str("kaynak"), olusturanAd = o.str("olusturanAd"),
                    fiyatFarkUyari = o.bool("fiyatFarkUyari"), kampanyaUygulanmadi = o.bool("kampanyaUygulanmadi"),
                    kalemler = o.maps("kalemler").map { k ->
                        Line(k.str("ad"), k.long("adet"), k.long("birimKurus"), k.long("tutarKurus"), k.str("istasyon"),
                            k.str("porsiyonAd"), k.strings("ekstraAdlar"), k.str("not"), k.bool("iptal"))
                    },
                    toplamKurus = o.long("toplamKurus"), acikFisler = o.strings("acikFisler"),
                )
            },
            toplamKurus = m.long("toplamKurus"),
            uyarilar = m.maps("uyarilar").map { Warning(it.str("tip"), it.str("orderId"), it.str("istasyon"), it.str("durum")) },
            hesapOzeti = ozet,
        )
    }

    fun parseBill(httpCode: Int, body: String?): BillResult {
        if (httpCode in 200..299) return result(body)?.let { billFrom(it) }?.let { BillResult.Ok(it) } ?: BillResult.Error(MSG_BILL_UNKNOWN)
        return BillResult.Error(CloudUserCreate.errorMessage(httpCode, body ?: "", MSG_BILL_UNKNOWN, MSG_BILL_UNKNOWN))
    }

    fun parseClose(httpCode: Int, body: String?): CloseResult {
        if (httpCode !in 200..299) {
            return CloseResult.Error(CloudUserCreate.errorMessage(httpCode, body ?: "", MSG_CLOSE_UNKNOWN, MSG_CLOSE_UNKNOWN))
        }
        val r = result(body) ?: return CloseResult.Error(MSG_CLOSE_UNKNOWN)
        if (r.bool("ok")) {
            val id = r.str("kapanisId")
            return if (id.isBlank()) CloseResult.Error(MSG_CLOSE_UNKNOWN)
            else CloseResult.Closed(id, r.long("toplamKurus"), r.bool("tekrar"), r.long("onaylananHesapCagrilari"))
        }
        val bill = (r["hesap"] as? Map<*, *>)?.let { billFrom(it) } ?: return CloseResult.Error(MSG_CLOSE_UNKNOWN)
        return when (r.str("kod")) {
            "hesap-degisti" -> CloseResult.Changed(bill)
            "onay-gerekli" -> CloseResult.NeedsConfirm(bill.uyarilar, bill)
            else -> CloseResult.Error(MSG_CLOSE_UNKNOWN)
        }
    }

    /** Tek ödeme (bu aşamanın arayüzü): tutar = toplam. Veri biçimi dizi (bölünmüş ödeme sonradan yalnız arayüz işi). */
    fun singlePayment(yontem: String, toplamKurus: Long): List<Map<String, Any>> = listOf(mapOf("yontem" to yontem, "tutarKurus" to toplamKurus))

    val PAYMENT_METHODS = listOf("nakit" to "Nakit", "kart" to "Kart", "diger" to "Diğer")

    fun warningText(w: Warning): String = when (w.tip) {
        "teslim-edilmedi" -> "${TicketStatus.istasyonLabel(w.istasyon)} fişi teslim edilmedi (${TicketStatus.label(w.durum)})"
        "onay-bekleyen-qr" -> "Masada onay bekleyen QR siparişi var"
        else -> "Uyarı"
    }

    /** "2 × Lahmacun (Duble)". */
    fun lineTitle(l: Line): String = "${l.adet} × ${l.ad}" + if (l.porsiyonAd.isNotBlank()) " (${l.porsiyonAd})" else ""

    /** Ekranda sipariş başlığı. */
    fun orderTitle(o: Order): String = if (o.kaynak == "qr") "QR siparişi" else "Garson: ${o.olusturanAd.ifBlank { "—" }}"

    /** Fiyat kaynağı notu: QR → WP fiyatı; garson → menü fiyatı, kampanya uygulanmadı (bilinen sınır). */
    fun priceNote(o: Order): String = if (o.kampanyaUygulanmadi) "Menü fiyatı · kampanya uygulanmadı" else "WP fiyatı"

    /** Çift dokunmaya karşı istemci kimliği (sunucu deseni ^[A-Za-z0-9_-]{8,64}$). */
    fun newCloseId(): String = "close_" + java.util.UUID.randomUUID().toString().replace("-", "")
}
