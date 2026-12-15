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

    /** Yalnızca https ve boş olmayan host kabul edilir (idToken ve şifre bu adrese gider). */
    fun sanitize(raw: String?): String? {
        val v = raw?.trim()?.trimEnd('/') ?: return null
        if (!v.startsWith("https://")) return null
        val host = v.removePrefix("https://").substringBefore('/')
        if (host.isBlank() || host.contains(' ')) return null
        return v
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
