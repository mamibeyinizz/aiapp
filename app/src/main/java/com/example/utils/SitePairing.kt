package com.example.utils

import kotlin.math.ceil

/**
 * Faz B2: web sitesi eşleştirme (createPairingCode), site anahtarı yenileme (rotateSiteKey) ve sipariş akışı için
 * saf yardımcılar. Ağ/Android bağımlılığı yok → birim testlidir. Ekran: ui/screens/SitePairingCard.kt.
 */
object SitePairing {
    const val CREATE_CODE = "createPairingCode"
    const val ROTATE_KEY = "rotateSiteKey"

    const val AKIS_WP = "wp"
    const val AKIS_UYGULAMA = "uygulama"

    const val MSG_NOT_FOUND =
        "Site bağlama servisi bulunamadı. Sunucu tarafı henüz kurulmamış olabilir (Blaze planı ve fonksiyon dağıtımı gerekir)."
    const val MSG_CODE_UNKNOWN = "Eşleştirme kodu alınamadı. Tekrar deneyin."
    const val MSG_ROTATE_UNKNOWN = "Site anahtarı yenilenemedi. Tekrar deneyin."
    const val MSG_ROTATE_UNCERTAIN =
        "Sunucudan yanıt alınamadı; anahtar yenilenmiş olabilir. Tekrar denemeden önce siteyi yeniden bağlamayı deneyin."
    const val MSG_ALREADY_LINKED =
        "Bu şubeye bağlı bir site var. Yeni kodla bağlanan site eklenir, eski site bağlı kalır; eski siteyi koparmak için site anahtarını hemen yenileyin."
    const val MSG_RELINK = "Site anahtarı yenilendi. Siteyi yeniden bağlayın: \"Siteyi bağla\" ile yeni kod alıp WordPress eklentisine girin."
    const val MSG_AKIS_FAILED = "Sipariş akışı değiştirilemedi."

    private val CODE_RE = Regex("^[0-9A-HJKMNP-TV-Z]{8}$")

    /** "ABCDEFGH" → "ABCD-EFGH" (okunabilirlik). Beklenmeyen biçim olduğu gibi döner. */
    fun groupCode(kod: String): String = if (CODE_RE.matches(kod)) "${kod.take(4)}-${kod.drop(4)}" else kod

    /**
     * TalkBack: karakter karakter okunur ("A, B, 3, D. E, F, 7, H"); gruplar arası nokta duraklama verir.
     * Tire okunmaz (kod tiresiz de girilebilir).
     */
    fun spokenCode(kod: String): String =
        kod.filter { it != '-' }.chunked(4).joinToString(". ") { g -> g.toList().joinToString(", ") }

    /** Kalan tam saniye (yukarı yuvarlanır; süre bittiyse 0). */
    fun remainingSeconds(expiresAtMs: Long, nowMs: Long): Int =
        if (nowMs >= expiresAtMs) 0 else ceil((expiresAtMs - nowMs) / 1000.0).toInt()

    /** Görünen sayaç "mm:ss". */
    fun countdownText(seconds: Int): String {
        val s = seconds.coerceAtLeast(0)
        return "%d:%02d".format(s / 60, s % 60)
    }

    /**
     * Ekran okuyucu duyurusu (liveRegion polite): metin YALNIZ dakika değişince değişir → dakikada bir duyuru.
     * Saniyelik sayaç semantikten çıkarılır.
     */
    fun minuteAnnouncement(seconds: Int): String =
        if (seconds <= 0) "Kodun süresi doldu" else "Kod ${ceil(seconds / 60.0).toInt()} dakika daha geçerli"

    // ───────── Ekran durumu (saf) ─────────

    sealed class CodeState {
        data object Idle : CodeState()
        data object Loading : CodeState()
        /** [expiresAtMs]: cihaz saatine göre (sunucu saati değil: alış anı + geçerlilik süresi). */
        data class Shown(val kod: String, val expiresAtMs: Long, val alreadyLinked: Boolean, val linkedSite: String?) : CodeState()
        data object Expired : CodeState()
        data class Error(val message: String) : CodeState()
    }

    /** Sayaç tikinde: süresi dolan kod [CodeState.Expired] olur (kod bellekten de düşer). */
    fun tick(state: CodeState, nowMs: Long): CodeState =
        if (state is CodeState.Shown && remainingSeconds(state.expiresAtMs, nowMs) == 0) CodeState.Expired else state

    /** Sunucu yanıtı → ekran durumu. */
    fun toState(r: CodeResult, receivedAtMs: Long): CodeState = when (r) {
        is CodeResult.Success -> CodeState.Shown(r.kod, receivedAtMs + r.validForSec * 1000L, r.alreadyLinked, r.linkedSite)
        is CodeResult.Error -> CodeState.Error(r.message)
    }

    // ───────── Yanıt ayrıştırma ─────────

    sealed class CodeResult {
        data class Success(val kod: String, val validForSec: Int, val alreadyLinked: Boolean, val linkedSite: String?) : CodeResult()
        data class Error(val message: String) : CodeResult()
    }

    sealed class RotateResult {
        data class Success(val epoch: Long, val graceUntilIso: String?) : RotateResult()
        data class Error(val message: String) : RotateResult()
    }

    @Suppress("UNCHECKED_CAST")
    private fun result(body: String): Map<String, Any?>? =
        (MiniJson.parse(body) as? Map<String, Any?>)?.get("result") as? Map<String, Any?>

    /** createPairingCode yanıtı. 2xx ama kod biçimi bozuksa başarı SAYILMAZ. */
    fun parseCreateCode(httpCode: Int, body: String?): CodeResult {
        val text = body ?: ""
        if (httpCode !in 200..299) return CodeResult.Error(errorMessage(httpCode, text, MSG_CODE_UNKNOWN))
        val r = result(text) ?: return CodeResult.Error(MSG_CODE_UNKNOWN)
        val kod = r["kod"] as? String
        if (r["success"] != true || kod == null || !CODE_RE.matches(kod)) return CodeResult.Error(MSG_CODE_UNKNOWN)
        val sec = (r["gecerlilikSn"] as? Number)?.toInt()?.takeIf { it in 1..3600 } ?: 900
        val linked = r["uyari"] == "zaten-bagli"
        return CodeResult.Success(kod, sec, linked, (r["bagliSite"] as? String)?.takeIf { linked && it.isNotBlank() })
    }

    fun parseRotate(httpCode: Int, body: String?): RotateResult {
        val text = body ?: ""
        if (httpCode !in 200..299) return RotateResult.Error(errorMessage(httpCode, text, MSG_ROTATE_UNKNOWN))
        val r = result(text) ?: return RotateResult.Error(MSG_ROTATE_UNKNOWN)
        val epoch = (r["epoch"] as? Number)?.toLong()
        if (r["success"] != true || epoch == null || epoch < 1) return RotateResult.Error(MSG_ROTATE_UNKNOWN)
        return RotateResult.Success(epoch, r["oncekiGecerliBitis"] as? String)
    }

    /**
     * Türkçe hata: 401 oturum, 403 yetki, 429 sınır, 5xx sunucu; 404 (fonksiyon yok / Blaze yok; callable NOT_FOUND
     * gövdesi değilse) → [MSG_NOT_FOUND]. Sunucunun Türkçe mesajı yalnız güvenli durumlarda gösterilir.
     */
    fun errorMessage(httpCode: Int, body: String, unknown: String): String =
        CloudUserCreate.errorMessage(httpCode, body, unknown, MSG_NOT_FOUND)

    // ───────── Sipariş akışı ─────────

    /** Alan yoksa / bilinmeyen değer → "wp" (sunucu yalnız "uygulama"yı açık sayar: createQrOrder). */
    fun normalizeAkis(raw: String?): String = if (raw == AKIS_UYGULAMA) AKIS_UYGULAMA else AKIS_WP

    fun akisLabel(v: String): String = if (v == AKIS_UYGULAMA) "Siparişler uygulamada" else "Siparişler WP'de"

    fun akisDescription(v: String): String =
        if (v == AKIS_UYGULAMA) "QR siparişleri uygulamaya düşer; garson onaylar, mutfak/bar fişleri uygulamada oluşur."
        else "QR siparişleri WordPress'te yönetilir; uygulama yalnız çağrıları gösterir."

    fun akisConfirmMessage(to: String): String =
        if (to == AKIS_UYGULAMA) "Bu şubenin QR siparişleri bundan sonra uygulamaya düşecek ve garson onayı bekleyecek. Devam edilsin mi?"
        else "Bu şubenin QR siparişleri bundan sonra uygulamaya düşmeyecek; WordPress'te yönetilecek. Devam edilsin mi?"

    // ───────── Kart durumu ─────────

    data class SiteStatus(val linked: Boolean, val title: String, val detail: String?, val needsRelink: Boolean)

    /**
     * Bağlı site satırı. Anahtar son eşleşmeden SONRA yenilendiyse [SiteStatus.needsRelink] (site artık eski anahtarla
     * imzalıyor; 24 sa geçişte bile yeniden bağlanmalı).
     */
    fun siteStatus(siteUrl: String?, sonEslesmeMs: Long?, sonYenilemeMs: Long?, format: (Long) -> String): SiteStatus {
        val url = siteUrl?.trim().orEmpty()
        if (url.isEmpty()) return SiteStatus(false, "Bağlı değil", null, needsRelink = false)
        val relink = sonYenilemeMs != null && (sonEslesmeMs == null || sonYenilemeMs > sonEslesmeMs)
        return SiteStatus(true, url, sonEslesmeMs?.let { "Son eşleşme: ${format(it)}" }, relink)
    }
}
