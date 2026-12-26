# QR Servis iOS — Mağaza bilgileri

Tarih: 2026-12-26 · Sürüm 1.0.0 (1) · Etiketler: **[Kesin]** kaynaktan okundu, **[Muhtemel]** çıkarım, **[Tahmin]** doğrulanmadı.

**Göndermeden önce:** `firestore.rules` canlıya alınmadan Hesabımı Sil çalışmaz; inceleyici denerse uygulama reddedilir. Köşeli ayraçlı yerler App Store Connect'te doldurulur, bu dosyaya yazılmaz.

## 1. Metinler

Sınırlar **[Kesin]**: [App information](https://developer.apple.com/help/app-store-connect/reference/app-information/app-information), [Platform version information](https://developer.apple.com/help/app-store-connect/reference/app-information/platform-version-information).

| Alan | Değer | Sınır |
|---|---|---|
| Ad | `QR Servis` | 30 karakter |
| Alt başlık | `Restoran ekibi için çağrılar` | 30 karakter |
| Anahtar kelimeler | `garson,kafe,masa,vardiya,mola,personel,müdür,şube,duyuru,rapor,işletme,mutfak,lokanta` | 100 **bayt** (Türkçe harf 2 bayt) |
| Birincil kategori | Business (İş) | |
| İkincil kategori | Food & Drink (Yiyecek ve İçecek) | isteğe bağlı |
| Birincil dil | Türkçe | |
| Telif | `2026 [SATICI ADI]` | |
| Destek adresi | `https://qrmenuofficial.com/destek/` (öneri) | gerçek iletişim bilgisi içermeli |
| Gizlilik politikası | `https://qrmenuofficial.com/gizlilik/personel-uygulamasi/` | zorunlu |

Adın mağazada boş olup olmadığı ancak kayıt açılırken görülür **[Tahmin]**. Doluysa: `QR Servis Personel`. Destek sayfasının var olup olmadığına bakmadım; yoksa göndermeden açılmalı.

### Tanıtım metni (170 karakter)

<!-- tanitim -->
Masalardan gelen çağrıları görün, onaylayın, vardiyanızı ve molanızı tek yerden yönetin. Hesabınızı çalıştığınız işletme açar.
<!-- /tanitim -->

### Açıklama (4000 karakter)

<!-- aciklama -->
QR Servis, QR menü kullanan restoran ve kafelerin çalışanları içindir. Misafir masadaki QR menüden garson çağırdığında ya da hesap istediğinde çağrı ekibin ekranına düşer.

Uygulamayı kullanmak için hesap gerekir. Hesabı işletmeniz açar; uygulamadan kayıt olunmaz.

GARSON
• Bekleyen çağrılar canlı listede, en uzun bekleyen üstte
• Tek dokunuşla onaylama
• Geciken çağrılar renkle ayrılır
• Vardiya başlatma ve bitirme, mola takibi
• Kendi çağrı geçmişi

MÜDÜR
• Şubenin bütün çağrıları ve çağrı geçmişi
• Ekipte kim vardiyada, kim molada
• Gün sonu raporu: çağrı sayıları, yanıt süreleri, vardiya ve mola süreleri
• Ekibe ya da tek kişiye duyuru, kimlerin okuduğu
• Şube konumu ve garson ekleme

YÖNETİCİ
• Şubeler, kullanıcılar ve duyurular tek yerde

ÇAĞRI SESİ
Çağrı sesi uygulama ekranda açıkken çalar. Her çağrı türü için ayrı ses, ses düzeyi ve titreşim seçilebilir.

KONUM
Garsonun konumu yalnız vardiya başlatırken, işyerinde olduğunu doğrulamak için bir kez okunur; telefonda karşılaştırılır, sunucuya gönderilmez. İzin vermeyen garson da vardiya başlatabilir. Müdür isterse bulunduğu yeri şubenin konumu olarak kaydeder.

HESAP SİLME
Çalışanlar ve müdürler hesaplarını uygulamadan silebilir.
<!-- /aciklama -->

"Uygulama ekranda açıkken çalar" cümlesi bilerek duruyor: arka plan bildirimi (Faz 2.5) yok. Sipariş de anlatılmıyor.

## 2. Yaş sınıfı

Beklenen sonuç: **4+** **[Muhtemel]**. Tanımlar: [Age ratings](https://developer.apple.com/help/app-store-connect/reference/app-information/age-ratings-values-and-definitions).

| Soru | Cevap | Neden |
|---|---|---|
| Messaging and Chat | Evet | Müdür ve yönetici personele duyuru yazar. Karşılıklı sohbet yok; temkinli cevap |
| User-Generated Content | Hayır | Herkese açık içerik yok; duyuru yalnız işletme içinde |
| Shared Location | Hayır | Kullanıcılar birbirinin yerini görmez |
| Unrestricted Web Access | Hayır | Yalnız gizlilik sayfası, Safari'de açılır |
| Advertising | Hayır | |
| Şiddet, cinsellik, kumar, alkol, korku, sağlık ve diğerleri | Hayır / None | |

## 3. Gizlilik etiketi (App Privacy)

İzleme (tracking): **Hayır**. Hepsi **kimliğe bağlı (linked)**, amaç yalnız **App Functionality**. `PrivacyInfo.xcprivacy` aynı beş türü bildirir.

| Tür | Kodda ne |
|---|---|
| Contact Info › Name | `users.ad`; çağrı, vardiya ve duyuru kayıtlarındaki ad |
| Identifiers › User ID | Giriş kimliği, kullanıcı adı |
| Location › Precise Location | Müdür ya da yönetici şube konumunu kaydedince koordinat, kaydedenin kimliğiyle sunucuya yazılır |
| User Content › Other User Content | Duyuru metinleri, sipariş/çağrı işlem notları |
| Other Data › Other Data Types | Vardiya ve mola saatleri, `konumDogrulandi`, çağrı onay kayıtları |

**Beyan edilmeyenler:** e-posta (girişteki adres uygulamanın ürettiği `@qrservis.local`, gerçek e-posta değil), cihaz kimliği (bildirim jetonu yok; Faz 2.5'te eklenirse Device ID eklenmeli), kullanım verisi, çökme kaydı, reklam verisi.

**Precise Location gerekli mi? Evet.** Kaynak: [App privacy details](https://developer.apple.com/app-store/app-privacy-details/) **[Kesin]**

- Tanım: "Information that describes the location of a user or device with the same or greater resolution as a latitude and longitude with three or more decimal places". Kaydedilen koordinat müdürün o an bulunduğu yerdir ve bu çözünürlüktedir.
- "Collect" sunucuya gönderip isteği karşılamaktan uzun süre saklamaktır; şube konumu kalıcı saklanır.
- Garsonun konumu sayılmaz: "Data that is processed only on device is not “collected”". Ama aynı madde, veriden türetilip gönderilenin ayrıca değerlendirilmesini ister; `konumDogrulandi` bu yüzden Other Data Types'ta.
- İsteğe bağlı beyan istisnasına güvenilmedi: ölçütlerin hepsinin birden sağlanmasını istiyor.

**Gizlilik politikası sayfasında bulunması gerekenler:** iOS uygulaması; uygulamadan hesap silme; silmeden sonra kalan vardiya, mola, çağrı ve duyuru kayıtları (adla birlikte), neden ve ne kadar tutuldukları; müdürün kaydettiği şube konumu.

**Risk [Muhtemel]:** Apple, yasal olarak saklanması gerekmeyen kişisel verinin hesapla birlikte silinmesini ister ([Offering account deletion](https://developer.apple.com/support/offering-account-deletion-in-your-app/)). Kalan kayıtlarda ad duruyor. Dayanak (işverenin çalışma süresi kaydı) politikada yazılı değilse inceleyici sorabilir; bunu bir hukukçuya doğrulatın.

## 4. Dışa aktarma (şifreleme)

Uygulama yalnız HTTPS ve Firebase kullanır; kendi şifreleme kodu yok. `ITSAppUsesNonExemptEncryption: false` pakette yazılı, App Store Connect ayrıca sormaz **[Muhtemel]**.

## 5. Demo şube (elle, canlı sistemde)

1. Android'den ya da iOS'tan yönetici olarak yeni şube açın: ad `Apple İnceleme`. Gerçek müşteri şubesini kullanmayın.
2. Şube › Konum Doğrulama & GPS › **GPS Kısıtı kapalı**. Açık kalırsa konuma izin veren inceleyici "işyerinde olmadığınız için" uyarısıyla vardiya açamaz.
3. Bu şubeye bir **müdür**, bir **garson** hesabı ekleyin. Şifreleri başka yerde kullanmayın, yalnız App Store Connect'in giriş bilgisi alanlarına yazın.
4. Aynı şubeye bir garson daha ekleyin: **silme denemesi hesabı**. İnceleyici Hesabımı Sil'i denerse hesap gerçekten silinir; asıl demo hesap sonraki incelemeye kalmaz.
5. Örnek kayıt oluşturun: 2–3 bekleyen çağrı (en az biri hesap isteme), müdürden bir duyuru, bir bitmiş vardiya.
6. **Örnek çağrı 24 saatte listeden düşer.** İnceleme sürerken her gün yeni çağrı oluşturun ya da inceleme notuna o şubeye bağlı QR menü adresini koyun ki inceleyici çağrıyı kendisi göndersin.
7. İki hesapla gerçek iPhone'da girişi, vardiya başlatmayı ve çağrı onayını deneyin.
8. İnceleme bitene kadar hesapların şifresini değiştirmeyin, pasife almayın. Apple demo hesabın süresinin dolmamasını ister **[Kesin]**.

## 6. İnceleme notu (Review Notes, İngilizce, 4000 bayt)

<!-- not -->
QR Servis is a staff app for restaurants and cafes that use our QR menu service. Guests scan a QR code at their table and, on a web page, call a waiter or ask for the bill. The call appears in this app and a staff member approves it. The app interface is in Turkish.

ACCOUNTS
There is no sign-up in the app. The restaurant creates accounts for its employees. Nothing is sold in the app; the service is sold directly to businesses.

Manager account: [MANAGER USERNAME] / password in the sign-in information fields
Waiter account: [WAITER USERNAME] / password: [ENTER IN APP STORE CONNECT ONLY]
Extra waiter account for testing account deletion: [DELETION TEST USERNAME] / password: [ENTER IN APP STORE CONNECT ONLY]

These accounts belong to a separate demo branch with sample data.

WAITER: HOW TO TEST
1. Sign in. Tap "Vardiyayı Başlat" (Start shift). Calls are hidden until a shift is started.
2. If the location explanation appears, tap "Devam" (Continue). You may allow or deny location; the shift starts in both cases. Location checking is turned off for the demo branch.
3. Waiting calls are listed on the "Çağrılar" (Calls) tab. Tap "Onayla" (Approve).
4. The "Vardiyam" (My shift) tab has breaks and "Vardiyayı Bitir" (End shift).
To create a new call yourself, open the demo menu: [DEMO MENU URL]

MANAGER: HOW TO TEST
Tabs: Çağrılar (Calls), Geçmiş (History), Ekip (Team). The menu at the top right has the daily report, branch location and account deletion.

ACCOUNT DELETION (5.1.1(v))
Waiter and other staff: Profilim (Profile) > Hesabımı Sil (Delete my account).
Manager: top right menu > Hesabımı Sil.
An open shift must be ended first. The app asks for the password, then deletes the user record and the sign-in account immediately. Please use the extra waiter account, because deletion is permanent.

LOCATION
Used only while the app is open. For waiters, location is read once when starting a shift, compared with the branch location on the device and not sent to our servers. A manager can choose to save the current position as the branch location.

NOTIFICATIONS
This version does not send push notifications. Call sounds play while the app is open on screen.

DISTRIBUTION
We are requesting unlisted distribution, because the app is useful only to employees of our customers.
<!-- /not -->

## 7. Unlisted başvurusu

**[Kesin]** [Unlisted app distribution](https://developer.apple.com/support/unlisted-app-distribution): uygulama önce incelemeye gönderilir, inceleme notuna unlisted istendiği yazılır, [istek formu](https://developer.apple.com/contact/request/unlisted-app/) doldurulur. Deneme sürümü kabul edilmez. Bağlantıyı bilen herkes uygulamayı kurabilir; koruma giriş hesabıdır.

<!-- unlisted -->
QR Servis is a staff app for restaurants and cafes that are customers of our QR menu service. Waiters, kitchen staff and managers use it to see and approve table calls, track shifts and breaks, and read announcements from their manager.

Every user needs an account created by their employer. There is no public sign-up, so the app has no use for the general public, and a public listing would lead people to download an app they cannot sign in to.

Our customers are independent businesses, and we cannot require each of them to enroll in Apple's business programs or manage their employees' devices, so custom app distribution is not practical. We will share the unlisted link directly with each customer, who will pass it on to their employees.
<!-- /unlisted -->

## 8. Mağaza görüntüleri

Kaynak: [Screenshot specifications](https://developer.apple.com/help/app-store-connect/reference/app-information/screenshot-specifications/). Her boyda 1–10 görüntü, .png ya da .jpg, saydamlık yok **[Kesin]**.

| Cihaz | Zorunlu | Ölçü (dikey) |
|---|---|---|
| iPhone, Dynamic Island orta boy | En az 1 | 1206×2622 ya da 1179×2556 |
| iPad 13 inç | En az 1 (uygulama iPad'de de çalışıyor) | 2064×2752 ya da 2048×2732 |

Sayfa kendi içinde çelişkili: 6,5 inç satırı, büyük boy (1320×2868 gibi) görüntü verilmezse 6,5 inçin zorunlu olduğunu da yazıyor. App Store Connect yüklerken bunu isterse aşağıdaki 2. adım yeter.

**Öneri (kod ve CI değişmeden):**

1. **iPhone: ek süre 0.** 1 Ocak koşusu zaten iPhone 17'de 1206×2622 görüntü üretir. Seçilecekler: `03-garson-cagrilar`, `19-vardiyam-acik`, `24-gecmis`, `35-mudur-cagrilar`, `37-mudur-ekip`, `41-mudur-rapor`. İçlerindeki adlar uydurma. Bugünkü iPad (A16) görüntüleri 1640×2360'tır, 13 inç yerine geçmez.
2. **iPad 13 inç: ayrı koşu açmayın.** Zaten gerekecek imzalı derleme koşusunda `ci/test.sh` içindeki iPad adı `iPad Pro 13-inch` modeliyle değiştirilir; aynı üç test koşar, ek süre yaklaşık 0–1 dk **[Tahmin]**. Büyük iPhone boyu istenirse aynı yerde `iPhone 17 Pro Max` yazılır.
3. Seçenek: iPhone'a özel yayımlamak (`TARGETED_DEVICE_FAMILY: "1"`) iPad görüntüsü şartını kaldırır, ama iPad'de uygulama küçük pencerede çalışır. Karar sizin.
