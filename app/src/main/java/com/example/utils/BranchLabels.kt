package com.example.utils

/** Şube başlığı yardımcıları (saf mantık, birim testli). */
object BranchLabels {
    /**
     * Şube başlığının alt satırı (slug). Ad ile aynıysa (büyük/küçük harf ve baştaki/sondaki boşluk yok sayılır,
     * ör. "Plus" / "plus") tekrar olmasın diye null döner; boş slug da null.
     */
    fun subtitle(ad: String?, slug: String?): String? {
        val s = slug?.trim().orEmpty()
        if (s.isEmpty()) return null
        return if (s.equals(ad?.trim().orEmpty(), ignoreCase = true)) null else s
    }
}
