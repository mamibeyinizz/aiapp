package com.example.utils

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast

/** Gizlilik politikası bağlantısı (tek sabit) ve konum izni açıklama akışı. */
object Gizlilik {
    const val POLITIKA_URL = "https://qrmenuofficial.com/gizlilik/personel-uygulamasi/"
    const val POLITIKA_ETIKETI = "Gizlilik politikası"

    /** Tarayıcıda açar (Custom Tabs yok; yeni bağımlılık eklenmez). */
    fun politikayiAc(context: Context) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(POLITIKA_URL)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "Tarayıcı bulunamadı: $POLITIKA_URL", Toast.LENGTH_LONG).show()
        }
    }

    /** Uygulamanın sistem ayarları sayfası (kalıcı ret sonrası izni elle açmak için). */
    fun uygulamaAyarlariniAc(context: Context) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try { context.startActivity(intent) } catch (_: ActivityNotFoundException) { }
    }
}

/**
 * Vardiya başlatırken konum izni açıklaması. İzin yokken HER denemede önce açıklama gösterilir;
 * kalıcı ret (sistem penceresi artık açılmıyor) ise "Devam" yerine ayarlara yönlendirilir.
 */
object KonumAciklama {
    const val METIN = "Vardiya başlatırken işyerinde olduğunuzu doğrulamak için konumunuz yalnız bu cihazda şube konumuyla " +
        "karşılaştırılır; sunucuya gönderilmez ve saklanmaz."
    const val KALICI_RET_METNI = "Konum izni kalıcı olarak reddedilmiş. Vardiya başlatmak için Ayarlar › İzinler › Konum " +
        "bölümünden izin verin."

    enum class Durum { KAPALI, ACIKLAMA, AYARLAR }
    enum class Eylem { VARDIYA_BASLAT, PENCERE_AC, SISTEM_IZNI_ISTE, AYARLARI_AC, YOK }

    /** "Vardiyayı Başlat" basıldı. */
    fun basla(izinVar: Boolean, kaliciRet: Boolean): Pair<Durum, Eylem> = when {
        izinVar -> Durum.KAPALI to Eylem.VARDIYA_BASLAT
        kaliciRet -> Durum.AYARLAR to Eylem.PENCERE_AC
        else -> Durum.ACIKLAMA to Eylem.PENCERE_AC
    }

    /** Pencerede "Devam" (ACIKLAMA) veya "Ayarları aç" (AYARLAR). */
    fun devam(d: Durum): Pair<Durum, Eylem> = when (d) {
        Durum.ACIKLAMA -> Durum.KAPALI to Eylem.SISTEM_IZNI_ISTE
        Durum.AYARLAR -> Durum.KAPALI to Eylem.AYARLARI_AC
        Durum.KAPALI -> Durum.KAPALI to Eylem.YOK
    }

    fun vazgec(): Pair<Durum, Eylem> = Durum.KAPALI to Eylem.YOK

    /**
     * Sistem izni sonucu. Reddedildi ve gerekçe gösterilemiyorsa (shouldShowRequestPermissionRationale=false)
     * kalıcı ret sayılır; sonraki denemede ayarlara yönlendirilir.
     */
    fun izinSonucu(verildi: Boolean, gerekceGosterilebilir: Boolean): Pair<Boolean, Eylem> = when {
        verildi -> false to Eylem.VARDIYA_BASLAT
        else -> !gerekceGosterilebilir to Eylem.YOK
    }
}
