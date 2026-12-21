package com.example.utils

import com.example.data.User
import java.security.SecureRandom
import java.text.Normalizer

/** Admin turu — kullanıcı yönetimi saf yardımcıları (birim testli; Android/Firebase bağımlılığı yok). */

/** 8. Anlık yerel arama: ad, kullanıcı adı, işletme kodu ve "ad @kod" gösterimi içinde; Türkçe harf/büyük-küçük duyarsız. */
object KullaniciArama {
    private val TR = mapOf('ç' to 'c', 'ğ' to 'g', 'ı' to 'i', 'ö' to 'o', 'ş' to 's', 'ü' to 'u', 'İ' to 'i', 'I' to 'i')

    fun katla(s: String): String {
        val t = s.map { TR[it] ?: it }.joinToString("").lowercase()
        return Normalizer.normalize(t, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
    }

    fun suz(users: List<User>, sorgu: String): List<User> {
        val parcalar = katla(sorgu).split(Regex("\\s+")).map { it.trimStart('@') }.filter { it.isNotEmpty() }
        if (parcalar.isEmpty()) return users
        return users.filter { u ->
            val alan = katla("${u.ad} ${u.kullaniciAdi} ${u.isletmeKodu} ${IsletmeKodu.gosterim(u.kullaniciAdi, u.isletmeKodu)}")
            parcalar.all { alan.contains(it) }
        }
    }
}

/** 9. Toplu pasife alma seçimi. Kendi hesabı ve admin seçilemez; yalnız aktif olanlar pasife alınır. */
data class TopluSecim(val secili: Set<String> = emptySet()) {
    val adet: Int get() = secili.size

    fun secilebilir(u: User, benimUid: String): Boolean = u.uid != benimUid && u.rol != Roles.ADMIN

    fun degistir(u: User, benimUid: String): TopluSecim =
        if (!secilebilir(u, benimUid)) this
        else copy(secili = if (u.uid in secili) secili - u.uid else secili + u.uid)

    /** Görünen (süzülmüş) listedeki seçilebilir aktif kullanıcıların tümü. */
    fun tumunu(gorunen: List<User>, benimUid: String): TopluSecim =
        copy(secili = gorunen.filter { secilebilir(it, benimUid) && it.aktif }.map { it.uid }.toSet())

    /** Pasife alınacaklar: seçili + hâlâ listede + aktif (liste değiştiyse düşenler atlanır). */
    fun hedefler(users: List<User>): List<User> = users.filter { it.uid in secili && it.aktif && it.rol != Roles.ADMIN }

    fun temizle(): TopluSecim = TopluSecim()

    companion object {
        fun onayMetni(n: Int): String =
            "$n kullanıcı pasife alınacak. Giriş yapamazlar; geçmiş kayıtları korunur. Sonra tek tek yeniden aktifleştirebilirsiniz."
    }
}

/** 6. Son giriş metni: "son giriş: 14:20" (bugün), "son giriş: dün 14:20", "son giriş: 03.12 14:20", "hiç giriş yapmadı". */
object SonGiris {
    const val HIC = "hiç giriş yapmadı"
    const val BILINMIYOR = "son giriş bilinmiyor"

    fun metin(ms: Long?, nowMs: Long, tz: java.util.TimeZone = java.util.TimeZone.getDefault()): String =
        if (ms == null || ms <= 0) HIC else "son giriş: ${ShiftDateTimeUtils.formatShiftStart(ms, nowMs, tz)}"
}

/**
 * 1. Şifre bir kez gösterim: yazılan/üretilen şifre yalnız o pencerede görünür. Sunucu kabul edince [kaydet] (alanlar
 * kilitlenir, şifre bir kez gösterilir/kopyalanır); pencere kapanınca [tuket] ile silinir ve bir daha gösterilemez.
 * ViewModel'de, kalıcı durumda ya da logda tutulmaz ([toString] şifreyi yazmaz).
 */
data class TekSeferlikSifre(
    val sifre: String = "",
    val tekrar: String = "",
    val uretildi: Boolean = false,
    val kaydedildi: Boolean = false,
    val tuketildi: Boolean = false,
) {
    val gosterilebilir: Boolean get() = !tuketildi && sifre.isNotEmpty()
    val gecerli: Boolean get() = !tuketildi && !kaydedildi && sifre.length >= CredentialRules.PASSWORD_MIN_LENGTH && sifre == tekrar
    /** Başarı penceresi: kaydedildi ve henüz kapatılmadı. */
    val birKezGoster: Boolean get() = kaydedildi && gosterilebilir

    fun yaz(s: String): TekSeferlikSifre = if (tuketildi || kaydedildi) this else copy(sifre = s, uretildi = false)
    fun yazTekrar(s: String): TekSeferlikSifre = if (tuketildi || kaydedildi) this else copy(tekrar = s)

    /** "Güçlü şifre oluştur": iki alan da aynı şifreyle dolar. */
    fun uret(uzunluk: Int = 12, rnd: java.util.Random = SecureRandom()): TekSeferlikSifre {
        if (tuketildi || kaydedildi) return this
        val s = guclu(uzunluk, rnd)
        return copy(sifre = s, tekrar = s, uretildi = true)
    }

    fun kaydet(): TekSeferlikSifre = if (tuketildi || sifre.isEmpty()) this else copy(tekrar = sifre, kaydedildi = true)

    fun tuket(): TekSeferlikSifre = TekSeferlikSifre(tuketildi = true)

    override fun toString(): String = "TekSeferlikSifre(uzunluk=${sifre.length}, uretildi=$uretildi, kaydedildi=$kaydedildi, tuketildi=$tuketildi)"

    companion object {
        private const val KUCUK = "abcdefghjkmnpqrstuvwxyz"
        private const val BUYUK = "ABCDEFGHJKLMNPQRSTUVWXYZ"
        private const val RAKAM = "23456789"
        private const val ISARET = "!@#%*?-_"
        private const val TUMU = KUCUK + BUYUK + RAKAM + ISARET

        /** Her sınıftan en az bir karakter; karışan 0/O, 1/l/I yok. */
        fun guclu(uzunluk: Int = 12, rnd: java.util.Random = SecureRandom()): String {
            require(uzunluk >= 8)
            val c = mutableListOf(
                KUCUK[rnd.nextInt(KUCUK.length)], BUYUK[rnd.nextInt(BUYUK.length)],
                RAKAM[rnd.nextInt(RAKAM.length)], ISARET[rnd.nextInt(ISARET.length)],
            )
            while (c.size < uzunluk) c += TUMU[rnd.nextInt(TUMU.length)]
            for (i in c.indices.reversed()) { val j = rnd.nextInt(i + 1); val t = c[i]; c[i] = c[j]; c[j] = t }
            return String(c.toCharArray())
        }
    }
}

/** 5. Oturum kapatma: sunucu users.oturumKapatildi yazar; bu cihazdaki giriş ondan önceyse çıkış zorunlu. */
object OturumKapatma {
    const val MESAJ = "Oturumunuz yönetici tarafından kapatıldı. Lütfen yeniden giriş yapın."

    fun zorunluCikis(kapatildiMs: Long?, sonGirisMs: Long?): Boolean =
        kapatildiMs != null && (sonGirisMs == null || kapatildiMs > sonGirisMs)

    /** Token yenilemede bu Firebase Auth hata kodları "oturum geçersiz" demektir (ağ hatası DEĞİL). */
    val GECERSIZ_KODLAR = setOf("ERROR_USER_TOKEN_EXPIRED", "ERROR_USER_NOT_FOUND", "ERROR_USER_DISABLED", "ERROR_INVALID_USER_TOKEN")

    fun tokenGecersiz(hataKodu: String?): Boolean = hataKodu != null && hataKodu in GECERSIZ_KODLAR
}

/** Callable sözleşmesi (functions/src/userAdmin.ts). */
object UserAdminApi {
    const val CHANGE_ROLE = "changeStaffRole"
    const val MOVE_BRANCH = "moveStaffBranch"
    const val DELETE_USER = "deleteStaffUser"
    const val REVOKE = "revokeStaffSessions"
    const val LAST_SIGN_IN = "staffLastSignIn"
    const val BULK_ACTIVE = "bulkSetStaffActive"
    const val TOPLU_LIMIT = 50
    const val MSG_UNKNOWN = "İşlem tamamlanamadı. Lütfen tekrar deneyin."
    const val MSG_NOT_FOUND = "Kullanıcı yönetimi servisi bulunamadı. Yöneticinize başvurun."

    sealed interface Sonuc
    data class Basari(val result: Map<*, *>) : Sonuc
    /** Rol değişikliğinde açık vardiya: kullanıcıya uyarı göster, onaylarsa vardiyaUyarisiOnaylandi=true ile yeniden çağır. */
    data class VardiyaUyarisi(val mesaj: String) : Sonuc
    data class Hata(val mesaj: String) : Sonuc

    fun parse(httpCode: Int, body: String?): Sonuc {
        val text = body.orEmpty()
        val json = MiniJson.parse(text) as? Map<*, *>
        if (httpCode in 200..299) {
            val r = json?.get("result") as? Map<*, *>
            return if (r != null && r["success"] == true) Basari(r) else Hata(MSG_UNKNOWN)
        }
        val err = json?.get("error") as? Map<*, *>
        val details = err?.get("details") as? Map<*, *>
        val msg = CloudUserCreate.errorMessage(httpCode, text, MSG_UNKNOWN, MSG_NOT_FOUND)
        return if (details?.get("aktifVardiya") == true) VardiyaUyarisi(msg) else Hata(msg)
    }

    /** staffLastSignIn sonucu: uid → ms (null = hiç giriş yok). */
    fun sonGirisler(r: Map<*, *>): Map<String, Long?> =
        ((r["sonGiris"] as? Map<*, *>) ?: emptyMap<String, Any?>()).entries.mapNotNull { (k, v) ->
            (k as? String)?.let { it to (v as? Long ?: (v as? Double)?.toLong()) }
        }.toMap()

    /** bulkSetStaffActive sonucu: (başarılı sayısı, başarısız satırların mesajları). */
    fun topluSonuc(r: Map<*, *>): Pair<Int, List<String>> {
        val satirlar = (r["sonuc"] as? List<*>).orEmpty().mapNotNull { it as? Map<*, *> }
        val hatalar = satirlar.filter { it["ok"] != true }.map { (it["mesaj"] as? String).orEmpty().ifBlank { MSG_UNKNOWN } }
        return satirlar.count { it["ok"] == true } to hatalar
    }

    val OLAY_ETIKETI = mapOf(
        "sifre" to "Şifre belirlendi", "rol" to "Rol değişti", "sube" to "Şube değişti",
        "silme" to "Hesap silindi", "oturum" to "Oturumlar kapatıldı",
        "aktif" to "Aktiflik değişti",
    )

    /** Olay satırı metni (şifre hiçbir zaman yer almaz; kayıtta da yok). */
    fun olayMetni(olay: String, onceki: Map<*, *>?, yeni: Map<*, *>?, yapanAd: String): String {
        val e = OLAY_ETIKETI[olay] ?: olay
        val detay = when (olay) {
            "rol" -> "${Roles.label(onceki?.get("rol") as? String)} → ${Roles.label(yeni?.get("rol") as? String)}"
            "sube" -> listOfNotNull((onceki?.get("isletmeKodu") as? String)?.ifEmpty { null }, (yeni?.get("isletmeKodu") as? String)?.ifEmpty { null })
                .joinToString(" → ").ifEmpty { "kodsuz şube" }
            else -> ""
        }
        return listOf(e, detay, yapanAd.ifBlank { null }?.let { "($it)" }).filter { !it.isNullOrBlank() }.joinToString(" ")
    }
}

/** 7. kullaniciOlaylari satırı (istemci yalnız okur; şifre alanı kayıtta yoktur). */
data class KullaniciOlayi(
    val id: String,
    val olay: String,
    val onceki: Map<*, *>?,
    val yeni: Map<*, *>?,
    val yapanAd: String,
    val zamanMs: Long?,
) {
    fun metin(): String = UserAdminApi.olayMetni(olay, onceki, yeni, yapanAd)

    companion object {
        const val LIMIT = 20L
    }
}

/**
 * Admin turu kapanış — bayrak yönlendirmesi (birim testli).
 * USER_ADMIN_V2_ENABLED açıkken rol istemciden YAZILMAZ (changeStaffRole: vardiya uyarısı + olay kaydı);
 * toplu aktiflik bulkSetStaffActive ile ≤50'lik parçalarla gider. Kapalıyken eski istemci yolları aynen.
 */
object KullaniciYonlendirme {
    data class DuzenlePlani(val istemciAlanlari: Map<String, String>, val callableRol: String?)

    fun duzenle(v2: Boolean, eskiRol: String, ad: String, rol: String): DuzenlePlani =
        if (!v2) DuzenlePlani(mapOf("ad" to ad.trim(), "rol" to rol), null)
        else DuzenlePlani(mapOf("ad" to ad.trim()), rol.takeIf { it != eskiRol })

    /** Toplu pasif: callable (true) mı istemci batch'i (false) mı, ve parça boyutu. */
    fun topluParcalar(v2: Boolean, uids: List<String>): Pair<Boolean, List<List<String>>> =
        v2 to uids.chunked(if (v2) UserAdminApi.TOPLU_LIMIT else 400)
}
