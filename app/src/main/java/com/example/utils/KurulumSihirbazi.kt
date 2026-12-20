package com.example.utils

import com.example.data.Branch
import com.example.data.User
import java.security.SecureRandom

/**
 * Faz D "Yeni işletme" sihirbazının durum makinesi (saf; UI: ui/screens/OnboardingWizard.kt).
 *
 * Kayıtlar adım adım ve her adımda TEK atomik yazımla oluşur → yetim kayıt yok:
 *  SUBE  : şube + isletmeKodlari/{kod} tek batch (biri olmadan öteki yazılmaz).
 *  MUDUR : ilk müdür (createStaffUser / WP). Başarısızsa şube "kurulumu sürdür" olarak listede kalır.
 *  OZET  : özet + (SITE_PAIRING_ENABLED) siteyi bağla.  KONTROL: kurulum kontrol listesi.
 * Devam adımı veriden çıkarılır (ayrı "ilerleme" alanı yazılmaz): kodlu şube + müdür yok → MUDUR; müdür var → OZET.
 */
object KurulumSihirbazi {
    enum class Adim(val no: Int, val baslik: String) {
        SUBE(1, "Şube ve işletme kodu"),
        MUDUR(2, "İlk müdür"),
        OZET(3, "Özet"),
        KONTROL(4, "Kurulum kontrol listesi");
    }

    const val ADIM_SAYISI = 4

    data class Durum(
        val adim: Adim = Adim.SUBE,
        val branchId: String? = null,
        val mudurOlustu: Boolean = false
    )

    /** Şube kaydı oluştu → MUDUR. Başka adımda yok sayılır. */
    fun subeOlustu(d: Durum, branchId: String): Durum =
        if (d.adim == Adim.SUBE && branchId.isNotBlank()) d.copy(adim = Adim.MUDUR, branchId = branchId) else d

    /** Müdür oluştu → OZET. */
    fun mudurOlustu(d: Durum): Durum =
        if (d.adim == Adim.MUDUR && d.branchId != null) d.copy(adim = Adim.OZET, mudurOlustu = true) else d

    /** Yalnız bilgi adımları arasında serbest geçiş; kayıt adımları (SUBE, MUDUR) yalnız olayla ilerler. */
    fun ileri(d: Durum): Durum? = when (d.adim) {
        Adim.SUBE, Adim.MUDUR -> null
        Adim.OZET -> d.copy(adim = Adim.KONTROL)
        Adim.KONTROL -> null
    }

    /** Geri: yalnız KONTROL → OZET (oluşmuş kayıt yeniden oluşturulmaz). */
    fun geri(d: Durum): Durum? = if (d.adim == Adim.KONTROL) d.copy(adim = Adim.OZET) else null

    fun aktifMudurVar(branchId: String, users: List<User>): Boolean =
        users.any { it.branchId == branchId && it.rol == Roles.MUDUR }

    /** Mevcut veriden devam: null = sihirbazla sürdürülecek bir şey yok (kodsuz şube; kod şube ekranından atanır). */
    fun devam(branch: Branch, users: List<User>): Durum? {
        if (branch.isletmeKodu.isNullOrBlank()) return null
        return if (aktifMudurVar(branch.id, users)) Durum(Adim.OZET, branch.id, mudurOlustu = true)
        else Durum(Adim.MUDUR, branch.id)
    }

    /** Listede "Kurulumu sürdür" gösterilsin mi (kodlu, müdürsüz şube). */
    fun yarimKaldi(branch: Branch, users: List<User>): Boolean = devam(branch, users)?.adim == Adim.MUDUR

    fun subeHatasi(ad: String, kod: String): String? = when {
        ad.isBlank() -> "Şube adı boş olamaz."
        ad.trim().length > 80 -> "Şube adı en çok 80 karakter olabilir."
        else -> IsletmeKodu.dogrula(kod)?.mesaj
    }

    private val KULLANICI_ADI_RE = Regex("^[a-z0-9._-]{3,32}$")

    fun mudurHatasi(ad: String, kullaniciAdi: String, sifre: String): String? = when {
        ad.isBlank() -> "Müdürün adı boş olamaz."
        !KULLANICI_ADI_RE.matches(kullaniciAdi.trim().lowercase()) -> "Kullanıcı adı: ${CredentialRules.USERNAME_HINT}"
        sifre.length < CredentialRules.PASSWORD_MIN_LENGTH -> "Şifre en az ${CredentialRules.PASSWORD_MIN_LENGTH} karakter olmalı."
        else -> null
    }

    private const val SIFRE_KUMESI = "abcdefghjkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789"

    /** Okunaklı rastgele şifre (karışan 0/O, 1/l/I yok). Yalnız MUDUR adımında bellekte tutulur. */
    fun sifreUret(uzunluk: Int = 10, rnd: java.util.Random = SecureRandom()): String =
        String(CharArray(uzunluk) { SIFRE_KUMESI[rnd.nextInt(SIFRE_KUMESI.length)] })

    val KONTROL_LISTESI: List<String> = listOf(
        "Hosting: PHP en uzun çalışma süresi (max_execution_time) en az 30 sn ve site https ile açılıyor.",
        "WordPress: QR Menü eklentisi 1.3.2 veya üstü yüklü ve etkin.",
        "Uygulama: şube ekranında Sipariş akışı seçildi (WP ya da Uygulama).",
        "Menü: WP'de menü eşitlendi; uygulamada ürünler görünüyor.",
        "Personel giriş bilgisi: kullanıcı adı + işletme kodu (ör. mehmet @kod) ve şifre iletildi."
    )
}
