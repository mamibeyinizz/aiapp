# QR Servis iOS — Plan

Tarih: 2026-12-23 · Kaynak: `main` 41677c8 (Android 33.0) taraması · Etiketler: **[Kesin]** kaynaktan doğrulandı, **[Muhtemel]** güçlü çıkarım, **[Tahmin]** doğrulanmadı.

## 0. Önce bilinmesi gerekenler

1. **[Kesin] Bugünkü sunucuyla iPhone, ekran kilitliyken çağrıyı haber veremez.** Android çağrıyı sunucudan bildirimle değil, telefonda sürekli çalışan bir dinleyici servisle yakalıyor. iOS buna izin vermez. Çağrı oluşunca bildirim gönderen bir sunucu parçası yok (`docs/FCM_PLAN.md`: çağrı bildirimi "UYGULANMADI"). Garson telefonu cebine koyduğu an uygulama susar. Bu çözülmeden iOS sürümü garsona dağıtılmamalı.
2. **[Kesin] Vardiya için konum zorunluluğu Apple kuralına aykırı.** 5.1.2(i): uygulama, içeriğe erişmek için konum servisini açmayı şart koşamaz. Bugün garson konum vermezse vardiya açamıyor, vardiya açamazsa çağrı göremiyor.
3. **[Muhtemel] Hesap silme şartı bizi bağlıyor.** 5.1.1(v): uygulama hesap oluşturmayı destekliyorsa silmeyi de sunmalı. Müdür/admin uygulamadan personel hesabı açıyor. Mevcut "sil" yalnız `users` belgesini siliyor, giriş hesabı kalıyor.
4. **[Kesin] Apple Developer hesabı olmadan iPhone'a hiçbir şey kurulamaz.** Yıllık 99 USD. Mac gerekmez, ama hesap gerekir.

## 1. Özellik envanteri (ekran ekran, rol rol)

Durum: ✅ Faz 1'de yapıldı · F2–F5 planlanan faz.

### Ortak

| Ekran | Özellikler | Faz |
|---|---|---|
| Giriş | Kullanıcı adı + şifre, şifre göster/gizle, hata metinleri, gizlilik bağlantısı, `ad@kod` çözümü, hareketli marka zemini | ✅ |
| Oturum | Rolün tam eşleşmesi, geçersiz rol/silinmiş hesap reddi, yeniden açılışta oturumun korunması, çıkış | ✅ |
| Dinleyici şeridi | İzin yok / bağlantı yok / yüklenemedi + Tekrar dene | ✅ |
| Duyurular | Zil + okunmamış sayısı, Tümü/Okunmamış, açınca okundu | F2 |
| Ayarlar | Çağrı tipine göre ses (Zil, Çan, Ding, Klasik Bildirim, Alarm, Sessiz), ses düzeyi, titreşim, sessiz modda çal, test düğmesi | F2 |
| Hakkında | Sürüm, gizlilik politikası, açık kaynak lisansları | F2 |

### Garson

| Ekran | Özellikler | Faz |
|---|---|---|
| Çağrılar | Canlı liste (son 24 saat), en uzun bekleyen üstte, 60 sn dikkat / 180 sn acil, aynı masayı gruplama, Onayla, Tümünü onayla (sipariş hariç), siparişte nedenli İptal, kapanan kart 20 sn görünür, onay şeridi, vardiya kapalıyken liste gizli, açık vardiya/mola satırı | ✅ |
| Çağrı sesi | Uygulama açıkken: en çok 3 sn ses, 30 sn'de tek hatırlatma, 5 sn alt sınır | F2 |
| Geçmiş | Kendi işlemleri, Tümü/Bugün, ödeme etiketi | F2 |
| Vardiyam | Başlat (konum doğrulamalı), molaya çık/dön, bitir (onaylı), mola geçmişi, 12 sa/16 sa ve 30 dk mola uyarıları | F2 |
| Profilim | Ad, rol, gizlilik, çıkış (açık vardiya uyarısıyla) ✅; duyurular, ses ayarları, hakkında | F2 |

### Müdür

| Ekran | Özellikler | Faz |
|---|---|---|
| Çağrılar | Garsonla aynı liste (vardiya şartı yok), "Onaylananları gizle", yeni yönetim duyurusu şeridi | F3 |
| Çağrı Geçmişi | 50'lik sayfalar; Bugün/Bu Hafta/Bu Ay/tarih aralığı | F3 |
| Ekip | Garson ekle (WordPress üzerinden), sil, vardiyada/molada rozeti, unutulan vardiyayı kapat (12 sa+), kişi detayı: brüt/mola/net süre | F3 |
| Gün Sonu Raporu | Tipe göre çağrı, ortalama/en uzun yanıt, personel onay/vardiya/mola | F3 |
| Duyurular | Şubeye/kişiye gönder, düzenle, pasifleştir, kim okudu | F3 |
| Şube Konumu | Harita, GPS'ten al, elle koordinat, yarıçap | F3 |

### Admin

| Ekran | Özellikler | Faz |
|---|---|---|
| Şubeler | Liste, ekle, düzenle, aktif/pasif, sil | F4 |
| Şube detayı › Kullanıcılar | Ara, süz, toplu pasife al, müdür/garson ekle, düzenle, aktif/pasif, sil | F4 |
| Şube detayı › Personel | Vardiya detayları ve toplamlar | F4 |
| Şube detayı › Duyurular | Tüm şubeler / şube / kişi | F4 |
| Şube detayı › Şube | Konum ve konum kontrolü, API anahtarı (gör, kopyala, yenile), Tehlikeli Bölge | F4 |

### Mutfak / Bar / Komi

"Yakında" ekranı, Vardiyam, Profilim (Faz 1'de iskelet ✅; Vardiyam F2). Android'de de sipariş bayrağı kapalı olduğu için ana sekmeleri boş.

### Kapalı bayraklı özellikler — iOS'ta da KAPALI

Yedi bayrak `OzellikBayraklari.swift` içinde `false`; `BayrakEsitligiTests` Android dosyasıyla karşılaştırır, ayrışırsa test kırılır.

| Bayrak | Kapattığı özellikler |
|---|---|
| `USE_CLOUD_USER_CREATE` | Cloud Functions ile kullanıcı açma, mutfak/bar/komi rolü açma, şifre güncelleme |
| `ORDERS_ENABLED` | Garson Siparişler, yeni sipariş, menü/tükendi, fişler, istasyon panosu, komi ekranı, masalar, müdür Pano, hesap ekranı, fiş bildirimleri |
| `SITE_PAIRING_ENABLED` | Admin "Web sitesi" kartı |
| `ISLETME_KODU_ENABLED` | Girişte işletme kodu alanı, şubede kod atama |
| `ONBOARDING_WIZARD_ENABLED` | Yeni işletme sihirbazı |
| `USER_ADMIN_V2_ENABLED` | Rol değiştir, şube taşı, tam silme, oturum kapatma, son giriş, kullanıcı olayları, veri indirme |
| `BRANCH_DELETE_V2_ENABLED` | İşletmeyi ve tüm verisini silme |

Bu özellikler iOS'ta hiç yazılmayacak; Android'de açılmaları kararlaştırılınca ayrı faz olur. Analiz ekranı Android'de de hiçbir menüden açılmıyor, taşınmayacak.

## 2. iOS'ta aynısı yapılamayanlar ve karşılıkları

| Android'de | iOS'ta neden olmaz | Karşılığı |
|---|---|---|
| Arka planda sürekli Firestore dinleme (ön plan servisi) | Uygulama arka plana geçince birkaç saniyede askıya alınır; genel amaçlı kalıcı servis yok (2.5.4) | **Sunucudan APNs bildirimi.** Çağrı kaydını yazan tarafın (WordPress ya da Cloud Function) FCM ile `apns` bloklu bildirim yollaması gerekir |
| Yalnız veri taşıyan FCM mesajı + uygulamanın kendi sesi | iOS sessiz veri mesajlarını geciktirebilir/atabilir | Görünür bildirim: `apns.payload.aps.alert` + `sound` (en çok 30 sn, uygulama içinde gömülü ses) |
| Sessiz modda da çalma (alarm kanalı) | Arka planda yalnız Critical Alerts sessiz anahtarını aşar; Apple'ın özel izni gerekir | Ön planda: `AVAudioSession.playback` ile sessiz anahtarına rağmen çalar. Arka planda: **Time Sensitive** (Odak'ı aşar, sessiz anahtarını aştığı Apple belgesinde yazmıyor) + titreşim. Critical Alerts başvurusu yapılabilir; restoran çağrısı için onay **[Tahmin]** düşük |
| Pil optimizasyonu izni ve şeridi | iOS'ta böyle bir ayar yok | Kaldırılır. Yerine "Bildirimler kapalı" ve "Odak modunda Time Sensitive kapalı" şeridi |
| Cihaz açılınca servisi başlatma | Uygulama kendini başlatamaz | Gerek kalmaz: APNs, uygulama hiç açılmasa da gelir |
| "N çağrı bekliyor" kalıcı bildirimi | Kalıcı bildirim yok | Uygulama simgesi rozeti; isteğe bağlı sonra Live Activity |
| Başka garson onaylayınca bildirimin kalkması | Kilitli cihazda garantili uzaktan silme yok | `apns-collapse-id` = çağrı kimliği ile bildirimi "Onaylandı" olarak güncelleme; uygulama açılınca eskileri temizleme |
| 30 sn sonra tek hatırlatma (arka planda) | Uygulama uyuyorken zamanlayıcı çalışmaz | Sunucu 30 sn sonra durum hâlâ `bekliyor` ise ikinci bildirimi yollar |
| Çağrı tipine göre kullanıcının seçtiği ses | Sesi bildirimi yollayan belirler | Tercih sunucuya yazılır ya da Notification Service Extension sesi değiştirir |
| Konumsuz vardiya başlatamama | Mağaza kuralı 5.1.2(i) | İzin verilmezse "Müdür onayı iste" yolu **[karar gerekli]** |
| Geri tuşuyla çıkış onayı | Donanım geri tuşu yok, uygulama kendini kapatamaz | Kaldırılır |
| MapLibre + OpenFreeMap haritası | Engel yok | MapKit: ek bağımlılık ve anahtar gerektirmez |

**Tek token sorunu.** [Kesin] `users/{uid}.fcmToken` tek değer. Aynı kişi hem Android hem iPhone kullanırsa son giriş yapan diğerinin bildirimini keser. Kural da kullanıcıya yalnız `fcmToken` ve `passwordUpdatedAt` yazdırıyor. Faz 2.5'te ayrı alan ya da alt koleksiyon için **küçük bir kural değişikliği gerekecek**. Faz 1 bu alana hiç dokunmaz.

**Bildirimi kim yollasın?** Önerim WordPress: çağrıyı zaten o yazıyor, Blaze gerekmiyor, tasarımı `docs/FCM_PLAN.md`'de hazır (yalnız `apns` bloğu eksik). Cloud Function (`calls` oluşunca) daha temiz ama Blaze ister ve bugün Functions'ın canlıda olduğu doğrulanmadı.

## 3. Fazlar

| Faz | İçerik | Ön koşul |
|---|---|---|
| **1** ✅ | İskelet, tema, giriş, oturum, rol kabukları, garson çağrı listesi + onay/iptal, CI | — |
| **2** | Garson tamam: vardiya/mola, geçmiş, duyurular, ses ve titreşim (ön plan), ayarlar | Konum kararı (§5) |
| **2.5** | **Arka plan bildirimi**: sunucu gönderimi, APNs anahtarı, token alanı, izin ekranı | Apple hesabı, WP/Functions işi, kural değişikliği |
| **TestFlight** | İmzalı derleme (CI'da), gerçek iPhone'da garson denemesi | Apple hesabı, gerçek Firebase dosyası |
| **3** | Müdür: çağrılar, geçmiş, ekip, gün sonu raporu, duyuru gönderme, şube konumu | — |
| **4** | Admin: şubeler, kullanıcılar, personel, duyurular, API anahtarı | — |
| **5** | Mağaza: hesap silme, demo şube, gizlilik beyanı, ekran görüntüleri, inceleme | §4 kararları |

Garsona dağıtım eşiği Faz 2.5'tir, Faz 2 değil.

### Faz 1'de Android'den bilinçli farklar

- Vardiya kapalı kartında "Başlat" düğmesi yok; vardiya şimdilik Android'den açılır (Faz 2).
- Bağlantı kesilince "çevrimdışı" şeridi çıkar; Android'de yok.
- Acil süre rozeti `StatusRedText` rengiyle (koyu zeminde okunurluk).
- Sekme çubuğu iOS'un yerel çubuğu; renk ve yazı tipi temadan. Simge çizimleri SF Symbols, Material değil.
- iPhone yalnız dikey; iPad her yönde.
- iOS girişten sonra "Parolayı kaydet?" diye sorabilir; sistem penceresidir. Ortak kullanılan telefonda "Şimdi Değil" seçilmeli.

## 4. App Store engelleri

Kaynak: App Review Guidelines (son güncelleme 16 Ekim 2026), 2026-12-23'te okundu.

| Engel | Kural | Yapılacak |
|---|---|---|
| **Hesap silme** | 5.1.1(v): "If your app supports account creation, you must also offer account deletion within the app." Pasife alma yetmez; web sayfasına bağlantı olabilir; telefon/e-posta ile talep yeterli sayılmaz | Profilim > Hesabımı sil. Auth hesabı + `users` belgesi silinmeli → sunucu tarafı gerekir (`deleteStaffUser` hazır, bayrağı kapalı, deploy durumu doğrulanmadı). Alternatif: hesap **açmayı** iOS'tan çıkarmak; şartı büyük ölçüde düşürür **[Muhtemel]**, ama inceleyici yine isteyebilir |
| **Demo hesap** | 2.1(a): giriş varsa demo hesap ve çalışan sunucu şart | Canlı projede ayrı "Apple İnceleme" şubesi; admin, müdür, garson hesapları; örnek çağrı ve sipariş. Şubede konum kontrolü kapalı olmalı, yoksa inceleyici vardiya açamaz. Uygulama içi demo modu yalnız Apple önceden onaylarsa olur |
| **Zorunlu izin** | 5.1.2(i) konum ve bildirim şart koşulamaz | Konumsuz vardiya yolu; bildirim reddedilince uygulama çalışmaya devam eder |
| **Gizlilik beyanı** | App Store Connect'te etiket + uygulama ve mağazada politika bağlantısı (5.1.1(i)) | Beyan: ad, kullanıcı kimliği, kullanıcı içeriği (onay, vardiya, duyuru), FCM gelince cihaz kimliği. Hepsi kimliğe bağlı, amaç "App Functionality", izleme yok. Garsonun konumu yalnız cihazda karşılaştırıldığı için "toplanan veri" değil. `PrivacyInfo.xcprivacy` eklendi. Politika sayfası iOS'u ve hesap silmeyi anlatmalı |
| **Dağıtım türü** | aşağıda | **Öneri: Unlisted** |
| **Tek uygulama** | 4.3(a): aynı uygulamanın birden çok Bundle ID'si yasak | Müşteri başına ayrı uygulama çıkarma; tek uygulama, şube girişle ayrılır |
| **Ödeme** | 3.1.3(c): kurumlara doğrudan satılan hizmet uygulama dışında satılabilir | Uygulamada fiyat, satın alma, "abone ol" metni olmasın |
| **Üçüncü taraf girişi** | 4.8 | Kendi hesap sistemimiz: Apple ile Giriş şart değil |
| **Araç şartı** | 28 Nisan 2026'dan beri Xcode 26 / iOS 26 SDK | CI `macos-26` / Xcode 26 ile derliyor ✅ |
| **Şirket hesabı** | Kuruluş hesabı D-U-N-S ve tüzel kişilik ister; bireysel hesapta satıcı adı olarak kişi adı görünür. AB'de satış için DSA "trader" beyanı | Hesabı kuruluş olarak aç |

**Dağıtım türü karşılaştırması**

| Tür | Uygun mu | Neden |
|---|---|---|
| **Unlisted** | **Evet** | Mağaza aramasında çıkmaz, yalnız bağlantıyla kurulur; müşterinin ek kaydı gerekmez. Normal incelemeden geçer, ayrıca form doldurulur |
| Herkese açık | Olur | Aramada görünür; "hesabım yok" yorumları gelir. Unlisted reddedilirse geri dönüş |
| Custom App (Apple Business) | Hayır | Her restoranın Apple Business kaydı olması gerekir; onaydan sonra tür değiştirilemez |
| Enterprise Program | Hayır | 100+ çalışan, yalnız kendi personeliniz; müşteriye dağıtım yasak |
| TestFlight | Yalnız deneme | Sürüm 90 günde sona erer; kalıcı dağıtım değil |

## 5. Bekleyen kararlar

1. **Bundle ID.** Koda `com.qrmenuofficial.qrservis` yazdım. Android kimliği (`com.aistudio.qrservis.pqwtzm`) sizin alan adınız değil. Firebase'e ve Apple'a kaydedildikten sonra değişmez; `FIREBASE_KURULUM.md`'ye geçmeden onaylayın.
2. **Konumsuz vardiya.** Önerim: konum reddedilirse vardiya "müdür onayı bekliyor" açılır.
3. **Bildirimi kim gönderir.** Önerim: WordPress (§2).
4. **Apple Developer hesabı.** Kuruluş olarak açılması; D-U-N-S süreci uzayabildiği için şimdi başlatın.

## 6. macOS dakika maliyeti

[Kesin] Depo özel. Fiyat: macOS 0,062 USD/dk, Linux 0,006 USD/dk (yaklaşık 10 kat). Her iş yukarı yuvarlanır. Aylık dahil kullanım: Free 12 USD, Pro 18 USD; Android iş akışlarıyla ortak.

Ölçülen (bu oturum, 9 koşu):

| Koşu | Süre | Ücretlenen | Tutar |
|---|---|---|---|
| Tam yeşil koşu (derleme + 60 test + 18 görüntü) | 12 dk 4 sn – 15 dk 10 sn | 13–16 dk | 0,81–0,99 USD |
| Derleme hatasında duran koşu | 4 dk 4 sn | 5 dk | 0,31 USD |
| **Oturumun toplamı** | | yaklaşık 97 dk | **yaklaşık 6,00 USD** |

| Aylık bütçe | Free (12 USD) | Pro (18 USD) |
|---|---|---|
| Android iş akışları (1–23 Aralık: 134 koşu, 754 dk; süre üst sınır) | ≈ 4,5 USD | ≈ 4,5 USD |
| iOS'a kalan | ≈ 7,5 USD | ≈ 13,5 USD |
| Ayda tam iOS koşusu | **≈ 8–9** | **≈ 15** |

[Muhtemel] Yoğun bir geliştirme ayında (30–40 koşu) aylık 25–40 USD çıkar; Free/Pro dahil kullanımı yetmez. Hesabın planını buradan göremedim. Hesaptaki diğer özel depolar da aynı bütçeyi yer.

Aldığım önlemler: yalnız `ios/**` değişince çalışır, `.md` değişikliği tetiklemez, yeni push eskisini iptal eder, Firebase paketleri önbellekte. Kota biterse ve ödeme sınırı 0 ise **Android derlemeleri de durur**: GitHub › Settings › Billing › Budgets kısmına bir sınır koyun.
