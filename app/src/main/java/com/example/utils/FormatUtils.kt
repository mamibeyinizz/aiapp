package com.example.utils

import java.util.Locale

object FormatUtils {
    private val TR = Locale.forLanguageTag("tr")

    /** Çağrıda masanın adı değil adresi (slug) gelir: Türkçe harfleri silinmiş sık bölüm adları geri çevrilir. */
    private val BOLUM = mapOf(
        "bahce" to "Bahçe", "cati" to "Çatı", "ust" to "Üst", "on" to "Ön", "ic" to "İç", "dis" to "Dış",
        "kosk" to "Köşk", "sezlong" to "Şezlong", "vip" to "VIP"
    )

    /**
     * Masa başlığı: "5", "masa-5", "Masa masa-5" → "Masa 5"; adı "Masa" ile başlamayan masa → "Bahçe 12" ("Masa bahce-12" değil).
     */
    fun formatMasaTitle(masaNo: String): String {
        var clean = masaNo.trim()
        var masali = false
        while (clean.lowercase(Locale.ROOT).startsWith("masa")) {
            masali = true
            clean = clean.substring(4).trimStart('-', ' ', ':', '_')
        }
        if (clean.isEmpty()) return "Masa"

        val ad = clean.split('-', '_', ' ').filter { it.isNotEmpty() }.joinToString(" ") { k ->
            BOLUM[k.lowercase(Locale.ROOT)] ?: k.replaceFirstChar { it.titlecase(TR) }
        }
        return if (!masali && clean.first().isLetter()) ad else "Masa $ad"
    }
}
