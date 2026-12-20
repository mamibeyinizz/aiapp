package com.example.utils

/**
 * Faz D giriş deneme sırası (saf; AppViewModel.login kullanır).
 * - Kullanıcı adı alanında "@kod" varsa o kod, yoksa "İşletme kodu" alanı.
 * - Kod varsa: 1) kodlu e-posta, 2) yalnız kimlik hatasında eski biçim (mevcut hesaplar). En çok 2 Auth isteği.
 * - Kod yoksa: tek deneme, eski biçim.
 * - Kodlu planda son kimlik hatası tek genel mesajla bildirilir (hangi denemenin düştüğü sızmaz).
 */
object GirisPlani {
    const val MAX_DENEME = 2
    const val GENEL_HATA = "Kullanıcı adı, işletme kodu veya şifre hatalı."
    const val BOS_HATA = "Kullanıcı adı ve şifre boş olamaz."
    const val AD_HATA = "Kullanıcı adı geçersiz."

    /** Eski biçime geçişe izin veren Firebase Auth hata kodları (WRONG_PASSWORD: e-posta koruması kapalı projelerdeki karşılığı). */
    val YEDEGE_GEC: Set<String> = setOf("ERROR_INVALID_CREDENTIAL", "ERROR_USER_NOT_FOUND", "ERROR_WRONG_PASSWORD")

    sealed interface Sonuc
    data class Plan(val epostalar: List<String>, val kod: String?) : Sonuc
    data class Hata(val mesaj: String) : Sonuc

    fun olustur(kullaniciAdiGirdi: String, kodGirdi: String): Sonuc {
        val a = IsletmeKodu.ayristir(kullaniciAdiGirdi)
        if (a.kullaniciAdi.isEmpty()) return Hata(BOS_HATA)
        val kod = a.kod ?: IsletmeKodu.normalize(kodGirdi).filterNot { it.isWhitespace() }.ifEmpty { null }
            ?: return Plan(listOf(IsletmeKodu.eskiEposta(a.kullaniciAdi)), null)
        IsletmeKodu.dogrula(kod)?.let { return Hata(it.mesaj) }
        val kodlu = try { IsletmeKodu.eposta(a.kullaniciAdi, kod) } catch (_: IllegalArgumentException) { return Hata(AD_HATA) }
        return Plan(listOf(kodlu, IsletmeKodu.eskiEposta(a.kullaniciAdi)), kod)
    }

    fun yedegeGec(hataKodu: String?): Boolean = hataKodu != null && hataKodu in YEDEGE_GEC

    sealed interface Yurutme
    data class Basarili(val deneme: Int) : Yurutme
    data class Basarisiz(val hata: Throwable, val hataKodu: String?) : Yurutme

    /**
     * [dene] e-postayla giriş yapar; başarıda normal döner, başarısızlıkta fırlatır. [kodAl] hatadan Auth kodunu çıkarır.
     * Planın sırasına uyar; ikinci deneme yalnız [yedegeGec] ise yapılır.
     */
    suspend fun yurut(plan: Plan, kodAl: (Throwable) -> String?, dene: suspend (String) -> Unit): Yurutme {
        var son: Basarisiz? = null
        for ((i, e) in plan.epostalar.take(MAX_DENEME).withIndex()) {
            if (i > 0 && !yedegeGec(son?.hataKodu)) break
            try {
                dene(e)
                return Basarili(i)
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                son = Basarisiz(t, kodAl(t))
            }
        }
        return son!!
    }

    /** Kodlu planda kimlik hatası → [GENEL_HATA]; diğer hatalar (ağ, devre dışı…) [varsayilan]. */
    fun hataMesaji(plan: Plan, hataKodu: String?, varsayilan: String): String =
        if (plan.kod != null && yedegeGec(hataKodu)) GENEL_HATA else varsayilan
}
