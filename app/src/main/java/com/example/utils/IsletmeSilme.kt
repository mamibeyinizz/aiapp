package com.example.utils

/**
 * KVKK — "İşletmeyi ve tüm verisini sil" akışı (BRANCH_DELETE_V2_ENABLED). Saf durum makinesi (birim testli):
 * DISA_AKTAR (öneri, atlanabilir) → OZET (etki özeti yüklenmeli) → ONAY (işletme kodu birebir) → ILERLEME
 * (silmeIsleri/{branchId} dinlenir) → BITTI. Sunucu (deleteBranchData) onayı ayrıca doğrular.
 */
object IsletmeSilme {
    enum class Adim { DISA_AKTAR, OZET, ONAY, ILERLEME, BITTI }

    /** Sunucu adımları (functions/src/branchData.ts SILME_ADIMLARI) ve kullanıcı metni. */
    val SUNUCU_ADIMLARI = listOf("pasif", "auth", "veri", "kod", "sube", "bitti")
    val ADIM_ETIKETI = mapOf(
        "pasif" to "Şube pasife alınıyor, site anahtarı geçersiz kılınıyor",
        "auth" to "Personel giriş hesapları siliniyor",
        "veri" to "Kayıtlar siliniyor",
        "kod" to "İşletme kodu kapatılıyor",
        "sube" to "Şube ve menü siliniyor",
        "bitti" to "Tamamlandı",
    )

    data class Durum(
        val adim: Adim = Adim.DISA_AKTAR,
        val kod: String = "",
        val ad: String = "",
        val indirildi: Boolean = false,
        val ozet: Map<String, Long>? = null,
        val onayMetni: String = "",
        val sunucuAdim: String? = null,
        val sayilar: Map<String, Long> = emptyMap(),
        val hata: String? = null,
    ) {
        /** Onay: kodlu şubede KOD birebir; kodsuz (eski) şubede ad birebir. */
        val beklenenOnay: String get() = kod.ifBlank { ad }
        val onayGecerli: Boolean get() = beklenenOnay.isNotBlank() && onayMetni.trim() == beklenenOnay
        val ilerlemeOrani: Float get() =
            (SUNUCU_ADIMLARI.indexOf(sunucuAdim ?: "pasif").coerceAtLeast(0)).toFloat() / (SUNUCU_ADIMLARI.size - 1)
        val ileriGidebilir: Boolean get() = when (adim) {
            Adim.DISA_AKTAR -> true
            Adim.OZET -> ozet != null
            Adim.ONAY -> onayGecerli
            Adim.ILERLEME, Adim.BITTI -> false
        }
    }

    fun baslat(kod: String?, ad: String?) = Durum(kod = kod.orEmpty().trim(), ad = ad.orEmpty().trim())

    fun ileri(d: Durum): Durum = if (!d.ileriGidebilir) d else when (d.adim) {
        Adim.DISA_AKTAR -> d.copy(adim = Adim.OZET, hata = null)
        Adim.OZET -> d.copy(adim = Adim.ONAY, hata = null)
        Adim.ONAY -> d.copy(adim = Adim.ILERLEME, sunucuAdim = "pasif", hata = null)
        else -> d
    }

    /** Geri: silme başladıktan sonra geri yok (yarıda bırakmak veriyi tutarsız bırakır; sunucu devam eder). */
    fun geri(d: Durum): Durum = when (d.adim) {
        Adim.OZET -> d.copy(adim = Adim.DISA_AKTAR)
        Adim.ONAY -> d.copy(adim = Adim.OZET, onayMetni = "")
        else -> d
    }

    fun disaAktarildi(d: Durum) = d.copy(indirildi = true)
    fun ozetYuklendi(d: Durum, ozet: Map<String, Long>) = d.copy(ozet = ozet)
    fun onayYaz(d: Durum, metin: String) = if (d.adim == Adim.ONAY) d.copy(onayMetni = metin) else d

    /** silmeIsleri belgesi geldi. Belge "bitti" ise BITTI; hata varsa gösterilir (sunucu 5 dk'da bir kendisi sürdürür). */
    fun sunucudan(d: Durum, adim: String?, sayilar: Map<String, Long>, hata: String?): Durum {
        if (d.adim != Adim.ILERLEME && d.adim != Adim.BITTI) return d
        val a = adim?.takeIf { it in SUNUCU_ADIMLARI } ?: d.sunucuAdim
        return d.copy(adim = if (a == "bitti") Adim.BITTI else Adim.ILERLEME, sunucuAdim = a, sayilar = sayilar, hata = hata)
    }

    /** Callable hatası ILERLEME'de: durum korunur, mesaj gösterilir (yeniden dene). */
    fun cagriHatasi(d: Durum, mesaj: String) = d.copy(hata = mesaj)

    /** Özet satırları: kullanıcı ve toplam kayıt. */
    fun ozetMetni(ozet: Map<String, Long>): String {
        val kullanici = ozet["users"] ?: 0
        val kayit = ozet.filterKeys { it != "users" }.values.sum()
        return "$kullanici kullanıcı ve giriş hesabı, $kayit kayıt (sipariş, fiş, vardiya, çağrı, menü, olay…) kalıcı olarak silinecek."
    }

    const val ESKI_UYARI = "Yalnız şube kaydı silinir, veriler kalır."

    const val FN_OZET = "branchDeletionSummary"
    const val FN_SIL = "deleteBranchData"
    const val FN_DISA = "exportBranchData"
    const val FN_PERSONEL_DISA = "exportStaffData"
    val DISA_KOLEKSIYONLAR = listOf("orders", "tickets", "shifts")

    /** branchDeletionSummary sonucu → koleksiyon başına sayı. */
    fun ozetAyikla(r: Map<*, *>): Map<String, Long> =
        ((r["sayilar"] as? Map<*, *>) ?: emptyMap<String, Any?>()).entries.mapNotNull { (k, v) ->
            val n = (v as? Number)?.toLong() ?: return@mapNotNull null
            (k as? String)?.let { it to n }
        }.toMap()
}

/** Küçük JSON yazıcı (dışa aktarılan veriyi dosyaya yazmak için; MiniJson'un tersi). */
object JsonYaz {
    fun yaz(v: Any?): String = StringBuilder().also { ekle(it, v) }.toString()

    private fun ekle(sb: StringBuilder, v: Any?) {
        when (v) {
            null -> sb.append("null")
            is String -> dize(sb, v)
            is Boolean -> sb.append(v)
            is Double -> if (v == Math.floor(v) && !v.isInfinite() && Math.abs(v) < 1e15) sb.append(v.toLong()) else sb.append(v)
            is Number -> sb.append(v)
            is Map<*, *> -> {
                sb.append('{')
                v.entries.forEachIndexed { i, (k, x) -> if (i > 0) sb.append(','); dize(sb, k.toString()); sb.append(':'); ekle(sb, x) }
                sb.append('}')
            }
            is Iterable<*> -> {
                sb.append('[')
                v.forEachIndexed { i, x -> if (i > 0) sb.append(','); ekle(sb, x) }
                sb.append(']')
            }
            else -> dize(sb, v.toString())
        }
    }

    private fun dize(sb: StringBuilder, s: String) {
        sb.append('"')
        for (c in s) when {
            c == '"' -> sb.append("\\\"")
            c == '\\' -> sb.append("\\\\")
            c == '\n' -> sb.append("\\n")
            c == '\r' -> sb.append("\\r")
            c == '\t' -> sb.append("\\t")
            c < ' ' -> sb.append("\\u%04x".format(c.code))
            else -> sb.append(c)
        }
        sb.append('"')
    }
}
