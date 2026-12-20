package com.example.utils

import java.text.Normalizer

/**
 * Faz D — işletme kodu ile kullanıcı adı ad alanı.
 *
 * E-posta: kodlu şubede `<kullaniciAdi>+<kod>@qrservis.local`, kodsuz şubede (ve mevcut hesaplarda)
 * `<kullaniciAdi>@qrservis.local`. Ayraç "+": kullanıcı adı kümesinde ([a-z0-9._-]) ve kod kümesinde
 * ([a-z0-9-]) yok, e-posta yerel kısmında geçerli → iki biçim çakışmaz, ayrıştırma tek anlamlı.
 *
 * TS karşılığı: functions/src/isletmeKodu.ts. İkisi de shared/test-vectors/isletme-kodu.json ile test edilir.
 */
object IsletmeKodu {
    const val ALAN_ADI = "qrservis.local"
    const val AYRAC = '+'
    const val MIN_UZUNLUK = 3
    const val MAX_UZUNLUK = 20

    private val KOD_RE = Regex("^[a-z0-9][a-z0-9-]{1,18}[a-z0-9]$")

    /** Ayrılmış kodlar (TS ile aynı liste). */
    val AYRILMIS: Set<String> = setOf(
        "admin", "test", "qrservis", "root", "system", "destek", "support", "api", "www", "demo",
        "null", "undefined", "yonetim", "panel", "app", "mail", "isletme", "sube"
    )

    enum class Hata(val mesaj: String) {
        BOS("İşletme kodu boş olamaz."),
        UZUNLUK("İşletme kodu 3-20 karakter olmalı."),
        KARAKTER("İşletme kodu yalnız küçük harf, rakam ve tire içerebilir; tireyle başlayıp bitemez."),
        AYRILMIS("Bu işletme kodu ayrılmış; başka bir kod seçin.")
    }

    fun normalize(raw: String?): String = raw.orEmpty().trim().lowercase()

    /** null = geçerli. Girdi olduğu gibi denetlenir (normalize edilmez). */
    fun dogrula(kod: String): Hata? = when {
        kod.isEmpty() -> Hata.BOS
        kod.length < MIN_UZUNLUK || kod.length > MAX_UZUNLUK -> Hata.UZUNLUK
        !KOD_RE.matches(kod) -> Hata.KARAKTER
        kod in AYRILMIS -> Hata.AYRILMIS
        else -> null
    }

    fun gecerli(kod: String): Boolean = dogrula(kod) == null

    /**
     * Yeni hesap e-postası (tek kaynak). Kod boş/null → eski biçim. Geçersiz kod ya da ayraç/@/boşluk
     * içeren kullanıcı adı → IllegalArgumentException (yanlış biçimde hesap açılmasın).
     */
    fun eposta(kullaniciAdi: String, kod: String?): String {
        val ad = normalize(kullaniciAdi)
        require(ad.isNotEmpty() && ad.none { it == AYRAC || it == '@' || it.isWhitespace() }) { "Geçersiz kullanıcı adı" }
        val k = normalize(kod)
        if (k.isEmpty()) return "$ad@$ALAN_ADI"
        require(gecerli(k)) { "Geçersiz işletme kodu" }
        return "$ad$AYRAC$k@$ALAN_ADI"
    }

    /** Girişteki eski davranış (AppViewModel.login, Faz D öncesi): kırp + küçük harf + alan adı. */
    fun eskiEposta(kullaniciAdi: String): String = normalize(kullaniciAdi) + "@" + ALAN_ADI

    /** Kayıtlı hesabın e-postası (users belgesinden; denetimsiz — mevcut kayıtlar için). */
    fun hesapEpostasi(kullaniciAdi: String, kod: String?): String {
        val k = normalize(kod)
        return if (k.isEmpty()) eskiEposta(kullaniciAdi) else normalize(kullaniciAdi) + AYRAC + k + "@" + ALAN_ADI
    }

    /** Ekranda gösterim: "mehmet @kafeadi" (kodsuzsa yalnız ad). */
    fun gosterim(kullaniciAdi: String, kod: String?): String {
        val k = kod?.trim().orEmpty()
        return if (k.isEmpty()) kullaniciAdi else "$kullaniciAdi @$k"
    }

    /** Kullanıcı kartı etiketi: kodsuz "@mehmet" (eski görünüm), kodlu "mehmet @kafeadi". */
    fun kartEtiketi(kullaniciAdi: String, kod: String?): String =
        if (kod.isNullOrBlank()) "@$kullaniciAdi" else gosterim(kullaniciAdi, kod)

    data class Ayrisim(val kullaniciAdi: String, val kod: String?)

    /**
     * Giriş alanı: "mehmet@kafeadi", "mehmet @kafeadi", tam e-posta ("mehmet+kafe@qrservis.local").
     * Tüm boşluklar atılır, küçük harfe çevrilir. Kod biçimi burada denetlenmez.
     */
    fun ayristir(girdi: String): Ayrisim {
        val s = girdi.filterNot { it.isWhitespace() }.lowercase()
        val at = s.indexOf('@')
        if (at < 0) return Ayrisim(s, null)
        val sol = s.substring(0, at)
        val sag = s.substring(at + 1)
        if (sag == ALAN_ADI) {
            val p = sol.indexOf(AYRAC)
            return if (p < 0) Ayrisim(sol, null)
            else Ayrisim(sol.substring(0, p), sol.substring(p + 1).ifEmpty { null })
        }
        return Ayrisim(sol, sag.ifEmpty { null })
    }

    private val TR_KATLA = mapOf(
        'ç' to 'c', 'Ç' to 'c', 'ğ' to 'g', 'Ğ' to 'g', 'ı' to 'i', 'I' to 'i', 'İ' to 'i',
        'ö' to 'o', 'Ö' to 'o', 'ş' to 's', 'Ş' to 's', 'ü' to 'u', 'Ü' to 'u'
    )

    private fun slug(ad: String): String {
        val katlanmis = ad.map { TR_KATLA[it] ?: it }.joinToString("")
        val asciiye = Normalizer.normalize(katlanmis, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        return asciiye.lowercase()
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .take(MAX_UZUNLUK)
            .trimEnd('-')
    }

    private fun ekle(taban: String, ek: String): String =
        taban.take(MAX_UZUNLUK - ek.length).trimEnd('-') + ek

    /** Şube adından öneri (geçerli olması garanti; benzersizliği çağıran denetler). */
    fun oner(subeAdi: String): String {
        val s = slug(subeAdi).ifEmpty { "isletme" }
        return if (gecerli(s)) s else ekle(s, "-1")
    }

    /** Benzersizlik denemesi için sıralı adaylar: öneri, öneri-2, öneri-3… */
    fun adaylar(subeAdi: String, n: Int): List<String> {
        val b = oner(subeAdi)
        return listOf(b) + (2..n).map { ekle(b, "-$it") }
    }
}
