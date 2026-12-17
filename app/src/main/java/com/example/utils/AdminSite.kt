package com.example.utils

/**
 * Merkez yönetim sitesi (create-user, update-password, analytics uçları).
 * Adres Firestore config/app.adminSiteUrl'den okunur, SharedPreferences'ta önbelleklenir;
 * okunamazsa DEFAULT_URL.
 */
object AdminSite {
    const val DEFAULT_URL = "https://yonetim.qrmenuofficial.com"
    const val PREF_KEY = "admin_site_url"
    const val UNREACHABLE_MESSAGE = "Yönetim sitesine ulaşılamıyor. Yöneticinize başvurun."

    const val SERVER_BUSY_MESSAGE = "Sunucu geçici olarak yanıt vermedi. Biraz sonra tekrar deneyin."

    /** Geçici hatada en fazla bu kadar yeniden deneme (ilk istek hariç). */
    const val MAX_RETRIES = 2

    /** Yeniden deneme beklemesi: 1. deneme 1 sn, 2. deneme 2 sn. */
    fun retryDelayMs(retryNumber: Int): Long = 1000L * retryNumber.coerceAtLeast(1)

    /**
     * Yalnızca 502/503. 504 DENENMEZ: ağ geçidi zaman aşımında istek arka uçta işlenmiş olabilir
     * (kullanıcı oluşmuş olabilir), tekrar çift kayıt/"zaten var" hatası üretir.
     */
    fun shouldRetryStatus(httpCode: Int): Boolean = httpCode == 502 || httpCode == 503

    /**
     * Gövde JSON ise (WordPress/uygulama kendi hatasını üretmiştir) sunucu mesajı gösterilir, denenmez.
     * org.json JVM testlerinde stub olduğundan ayrıştırma yok: '{' ile başlamıyorsa JSON sayılmaz.
     */
    fun isJsonBody(body: String?): Boolean = (body ?: "").trimStart().startsWith("{")

    /** Yeniden deneme kararı: 502/503 VE gövde JSON değil (ters vekil / bakım sayfası). */
    fun shouldRetryResponse(httpCode: Int, body: String?): Boolean =
        shouldRetryStatus(httpCode) && !isJsonBody(body)

    /**
     * YALNIZCA bağlantı kurma aşamasında (HttpURLConnection.connect()) fırlayan bu hatalar denenir:
     * istek sunucuya hiç gitmedi. Yazma/okuma aşamasındaki hiçbir hata denenmez; bu fonksiyon o
     * aşamalarda çağrılmaz.
     */
    fun isConnectPhaseRetryable(e: Throwable): Boolean =
        e is java.net.SocketTimeoutException || e is java.net.ConnectException || e is java.net.UnknownHostException

    const val ALLOWED_DOMAIN = "qrmenuofficial.com"

    /**
     * Kabul: https:// + host tam olarak qrmenuofficial.com ya da *.qrmenuofficial.com
     * (idToken ve şifre bu adrese gider). evilqrmenuofficial.com, port, kullanıcı bilgisi reddedilir.
     */
    fun sanitize(raw: String?): String? {
        val v = raw?.trim()?.trimEnd('/') ?: return null
        if (!v.startsWith("https://")) return null
        val authority = v.removePrefix("https://").substringBefore('/').substringBefore('?').substringBefore('#')
        if (authority.isEmpty() || authority.contains('@') || authority.contains(':')) return null
        val host = authority.lowercase()
        val ok = host == ALLOWED_DOMAIN ||
            (host.endsWith(".$ALLOWED_DOMAIN") && host.removeSuffix(".$ALLOWED_DOMAIN").let { sub ->
                sub.isNotEmpty() && sub.split('.').all { it.matches(Regex("[a-z0-9]([a-z0-9-]*[a-z0-9])?")) }
            })
        return if (ok) v else null
    }

    fun endpoint(base: String, path: String): String =
        "${sanitize(base) ?: DEFAULT_URL}/wp-json/qrservis/v1/$path"

    /** WordPress REST'te uç tanımlı değil: 404 + code=rest_no_route (veya JSON olmayan 404). */
    fun isNoRoute(httpCode: Int, body: String?): Boolean {
        if (httpCode != 404) return false
        // Regex: org.json JVM birim testlerinde stub; WP gövdesi {"code":"...",...}
        val code = Regex("\"code\"\\s*:\\s*\"([^\"]*)\"").find(body ?: "")?.groupValues?.get(1)
        return code == null || code == "rest_no_route"
    }
}
