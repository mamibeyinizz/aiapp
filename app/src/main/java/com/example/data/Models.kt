package com.example.data

import com.google.firebase.Timestamp

data class Branch(
    val id: String = "",
    val ad: String = "",
    val slug: String = "",
    // ŞÜPHELİ: apiKey 3 public depoda (license-server, anasite, qr-menu-suite) kullanılmıyor; private depolar doğrulanınca özellik silinecek.
    val apiKey: String = "",
    val lat: Double? = null,
    val lng: Double? = null,
    val radius: Double? = 150.0,
    val locationCheckEnabled: Boolean = true,
    val aktif: Boolean = true,
    val createdAt: Timestamp? = null,
    val address: String? = null,
    // B2 (yalnız sunucu yazar): bağlı WP sitesi, son eşleşme, son anahtar yenileme. siparisAkisi: "wp" | "uygulama".
    val siteUrl: String? = null,
    val sonEslesme: Timestamp? = null,
    val sonAnahtarYenileme: Timestamp? = null,
    val siparisAkisi: String? = null,
    // Faz D: işletme kodu (kullanıcı adı ad alanı). Atandıktan sonra değiştirilemez (kurallar).
    val isletmeKodu: String? = null
)

data class User(
    val uid: String = "",
    val kullaniciAdi: String = "",
    val rol: String = "", // admin, mudur, garson
    val branchId: String = "",
    val ad: String = "",
    val fcmToken: String = "",
    val aktif: Boolean = true,
    val createdAt: Timestamp? = null,
    // Faz D: kodlu şubede açılan hesabın işletme kodu (boş = eski, global biçim). kullaniciAdi yalnız ad.
    val isletmeKodu: String = ""
)

data class Table(
    val id: String = "",
    val branchId: String = "",
    val masaNo: String = "",
    /** F5d: WP'den gelen gösterim adı ("Bahçe 6"); elle eklenmiş masalarda boş. */
    val ad: String = "",
    /** F5d: WP listesinde olmayan masa false olur (silinmez). Alan yoksa (elle eklenmiş) aktif. */
    val aktif: Boolean = true,
    val kaynak: String = "",
    val createdAt: Timestamp? = null
)

data class CallOrderItem(
    val urunAdi: String = "",
    val adet: Long = 1,
    val notOrijinal: String? = null,
    val notTr: String? = null,
    val ceviri_hata: Boolean? = null
)

data class Call(
    val id: String = "",
    val branchId: String = "",
    val masaNo: String = "",
    val tip: String = "", // "garson", "hesap", "siparis"
    val durum: String = "", // utils/CallStatus: bekliyor, onaylandi, hazirlaniyor, serviste, tamamlandi, iptal
    val onaylayanUid: String = "",
    val onaylayanAd: String = "",
    val createdAt: Timestamp? = null,
    val onaylandiAt: Timestamp? = null,
    val items: List<CallOrderItem> = emptyList(),
    val notDili: String? = null,
    val iptalNedeni: String = "",
    val iptalEdenAd: String = "",
    val iptalAt: Timestamp? = null,
    val odemeYontemi: String? = null // yalnızca okunur (WP/Firestore yazar); UI utils/PaymentLabel ile etiketler
)

data class Shift(
    val id: String = "",
    val branchId: String = "",
    val garsonUid: String = "",
    val garsonAd: String = "",
    val baslangic: Timestamp? = null,
    val bitis: Timestamp? = null,
    val durum: String = "", // "acik", "kapali"
    val molada: Boolean = false,
    val molaBaslangic: Timestamp? = null,
    val startAt: Timestamp? = baslangic,
    val endAt: Timestamp? = bitis
)

data class ShiftBreak(
    val id: String = "",
    val baslangic: Timestamp? = null,
    val bitis: Timestamp? = null,
    val startAt: Timestamp? = baslangic,
    val endAt: Timestamp? = bitis,
    val sure: String = ""
)

data class ShiftWithBreaks(
    val shift: Shift,
    val breaks: List<ShiftBreak> = emptyList()
)

data class Announcement(
    val id: String = "",
    val branchId: String = "",
    val branchName: String = "",
    val senderUid: String = "",
    val senderName: String = "",
    val senderRole: String = "mudur",
    val targetType: String = "all", // "all_staff" (Tüm Personel), "all" (Tüm Garsonlar), "branch" (Belirli Şube), "user" (Belirli Personel)
    val targetBranchId: String = "",
    val targetBranchName: String = "",
    val targetUserUid: String = "",
    val targetUserId: String = targetUserUid,
    val targetUserName: String = "",
    val title: String = "",
    val message: String = "",
    val createdAt: Timestamp? = null,
    val active: Boolean = true,
    val readUids: List<String> = emptyList()
) {
    fun isRead(uid: String): Boolean = readUids.contains(uid)

    fun isManagement(): Boolean = com.example.utils.Roles.isManagementAnnouncement(senderRole, targetType, branchId)

    fun isManager(): Boolean = !isManagement()

    fun getSourceCategoryName(): String = if (isManagement()) "Yönetim Duyurusu" else "Müdür Duyurusu"
}

data class AnnouncementRead(
    val uid: String = "",
    val readAt: Timestamp? = null
)

data class AuditLog(
    val id: String = "",
    val branchId: String = "",
    val actorUid: String = "",
    val actorName: String = "",
    val action: String = "",
    val details: String = "",
    val createdAt: Timestamp? = null
)

data class DailyTask(
    val id: String = "",
    val branchId: String = "",
    val title: String = "",
    val description: String = "",
    val completed: Boolean = false,
    val completedByName: String = "",
    val completedAt: Timestamp? = null,
    val createdAt: Timestamp? = null
)

data class ShiftPlan(
    val id: String = "",
    val branchId: String = "",
    val userUid: String = "",
    val userName: String = "",
    val dayOfWeek: String = "",
    val startTime: String = "",
    val endTime: String = "",
    val isOffDay: Boolean = false,
    val notes: String = ""
)

/** branches/{b}/menu/{itemId} — tek kaynak WP (syncMenu); istemci YAZMAZ (tükendi callable ile). */
/** F5c: porsiyon / ekstra seçeneği. WP'de kimlik yok: id = ad (metin); eşleşme harf duyarsız + trim. */
data class MenuOption(val id: String = "", val ad: String = "", val fiyatKurus: Long = 0)

data class MenuItem(
    val id: String = "",
    val ad: String = "",
    val fiyatKurus: Long = 0,
    val istasyon: String = "", // mutfak | bar
    val kategori: String = "",
    val aktif: Boolean = true,
    /** Uygulamadaki anahtar (müdür/admin). */
    val tukendi: Boolean = false,
    val sira: Long = 0,
    /** WP'nin kendi tükendisi (_rma_tukendi); uygulamadan değiştirilemez. */
    val wpTukendi: Boolean = false,
    /** MUTLAK fiyatlı porsiyonlar; boş değilse porsiyon seçimi ZORUNLU. */
    val porsiyonlar: List<MenuOption> = emptyList(),
    val ekstralar: List<MenuOption> = emptyList(),
    val ekstraMaks: Int = 0
) {
    /** Etkin tükendi (sunucuyla aynı): tukendi || wpTukendi. */
    val tukendiEtkin: Boolean get() = tukendi || wpTukendi
    val hasOptions: Boolean get() = porsiyonlar.isNotEmpty() || ekstralar.isNotEmpty()
}

data class TicketItem(
    val itemId: String = "",
    val ad: String = "",
    val adet: Long = 1,
    val fiyatKurus: Long = 0,
    val not: String = "",
    /** F5c: seçilen porsiyonun adı (boş = porsiyonsuz). */
    val porsiyonAd: String = "",
    val ekstraAdlar: List<String> = emptyList(),
    /** QR siparişinde ürün sipariş anında "tukendi" | "pasif" idi (boş = uyarı yok). */
    val uyari: String = ""
)

/** tickets/{orderId}_{istasyon} — createOrder yazar. */
data class Ticket(
    val id: String = "",
    val orderId: String = "",
    val branchId: String = "",
    val tableId: String = "",
    val masaAd: String = "",
    val istasyon: String = "",
    val kalemler: List<TicketItem> = emptyList(),
    val durum: String = "",
    val createdAt: Timestamp? = null,
    val olusturanUid: String = "",
    val olusturanAd: String = "",
    val hazirAt: Timestamp? = null,
    val hazirEdenUid: String = "",
    /** "qr" | "garson" (boş = eski kayıt, garson sayılır). */
    val kaynak: String = "",
    /** Yalnızca QR: müşterinin siparişe yazdığı not. */
    val musteriNotu: String = "",
    /** Yerel yazma sunucuya henüz gitmedi (çevrimdışı/bekleyen): kartta "gönderiliyor". */
    val hasPendingWrites: Boolean = false
)
