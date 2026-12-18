package com.example.utils

/** Hesap çağrısındaki `odemeYontemi` (Firestore'dan yalnızca okunur) → okunur etiket. */
object PaymentLabel {
    /** null/boş → null (satır çizilmez). Bilinmeyen değer → "Diğer". Ham değer asla gösterilmez. */
    fun label(raw: String?): String? {
        val v = raw?.trim()?.lowercase(java.util.Locale.forLanguageTag("tr")) ?: return null
        if (v.isEmpty()) return null
        return when (v) {
            "nakit", "cash" -> "Nakit"
            "kart", "kredi karti", "kredi kartı", "banka karti", "banka kartı", "card", "pos" -> "Kart"
            else -> "Diğer"
        }
    }

    /** Geçmiş satırı metni: yalnızca hesap çağrısı + ödeme bilgisi varsa "Ödeme: …", yoksa null. */
    fun historyLine(callTip: String, raw: String?): String? =
        if (callTip == "hesap") label(raw)?.let { "Ödeme: $it" } else null
}
