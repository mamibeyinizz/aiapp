package com.example.utils

/**
 * Faz D — uygulama → WP /create-user sözleşmesi (WP tarafı ayrı fazda).
 *
 * Kodsuz şube: istek AYNEN eski alanlar (kullaniciAdi, sifre, rol, ad, branchId) → eski biçim hesap.
 * Kodlu şube: `kullaniciAdi` alanı BİLEREK GÖNDERİLMEZ; yerine `kodluKullaniciAdi` + `isletmeKodu` + `eposta`.
 *   - Eski eklenti yeni alanları tanımaz, `kullaniciAdi` boş kalır → hesap açamaz (yanlış biçimde hesap oluşmaz).
 *   - Yeni eklenti `eposta` ile hesabı açar; yanıtta `isletmeKodu` ve `email` alanlarını geri döndürür (hata yanıtında da `isletmeKodu`).
 * Yanıt onaylamıyorsa "WP eklentisini güncelleyin" hatası.
 */
object WpKullaniciSozlesmesi {
    const val GUNCELLE_MESAJI =
        "WP eklentisini güncelleyin: bu şubenin işletme kodu var, eklentiniz kodlu kullanıcı açmayı desteklemiyor. Hesap açılmadı."
    const val ONAYSIZ_BASARI_MESAJI =
        "WP eklentisini güncelleyin: eklenti işletme kodunu onaylamadı. Kullanıcı listesini kontrol edin."

    fun istek(kullaniciAdi: String, sifre: String, rol: String, ad: String, branchId: String, isletmeKodu: String?): Map<String, String> {
        val u = kullaniciAdi.trim().lowercase()
        val kod = IsletmeKodu.normalize(isletmeKodu)
        val ortak = linkedMapOf("sifre" to sifre, "rol" to rol, "ad" to ad.trim(), "branchId" to branchId)
        if (kod.isEmpty()) return linkedMapOf("kullaniciAdi" to u) + ortak
        return linkedMapOf(
            "kodluKullaniciAdi" to u,
            "isletmeKodu" to kod,
            "eposta" to IsletmeKodu.eposta(u, kod)
        ) + ortak
    }

    sealed interface Karar
    data object Basarili : Karar
    data class Guncelle(val mesaj: String) : Karar
    /** WP'nin kendi hatası (yeni eklenti ya da kodsuz şube): mevcut hata gösterimi kullanılır. */
    data object SunucuHatasi : Karar

    fun degerlendir(istek: Map<String, String>, success: Boolean, yanit: Map<*, *>?): Karar {
        val kod = istek["isletmeKodu"] ?: return if (success) Basarili else SunucuHatasi
        val onayKod = yanit?.get("isletmeKodu") as? String
        if (success) {
            return if (onayKod == kod && yanit["email"] == istek["eposta"]) Basarili else Guncelle(ONAYSIZ_BASARI_MESAJI)
        }
        return if (yanit != null && yanit.containsKey("isletmeKodu")) SunucuHatasi else Guncelle(GUNCELLE_MESAJI)
    }
}
