# Firebase iOS yapılandırması (Mac gerekmez)

Bugün uygulama `App/Kaynaklar/GoogleService-Info-Sahte.plist` ile derlenir: canlı sisteme bağlanamaz, girişte bunu söyler.
Gerçek dosya eklenince kod değişmeden canlı projeye bağlanır.

**Başlamadan:** Bundle ID kaydedildikten sonra değiştirilemez. `com.qrmenuofficial.qrservis` uygun değilse önce söyleyin.

## 1. iOS uygulamasını kaydet
1. https://console.firebase.google.com → mevcut QR Servis projesini açın (Android'in kullandığı; **yeni proje açmayın**).
2. Sol üstte dişli → **Project settings** → **General** → en altta **Your apps** → **Add app** → **iOS+** simgesi.
3. **Apple bundle ID:** `com.qrmenuofficial.qrservis` (harfi harfine). **App nickname:** `QR Servis iOS`. **App Store ID:** boş.
4. **Register app** → **Download GoogleService-Info.plist**.
5. Kalan adımları (SDK ekle, kod ekle) **Next** ile geçin; hepsi yapıldı.

Dosya adı tam olarak `GoogleService-Info.plist` olmalı; ikinci kez indirdiyseniz `(1)` ekini silin.

## 2. Dosyayı depoya ekle
1. GitHub'da bu dalı açın → `ios/App/Kaynaklar` klasörü → **Add file** → **Upload files**.
2. Dosyayı bırakın → **Commit changes**. CI kendiliğinden çalışır.

`GoogleService-Info-Sahte.plist` yerinde kalsın: testler her zaman onu kullanır, canlı veriye dokunmaz.

## 3. API anahtarını sınırla
Plist içindeki anahtar gizli değildir ama başka uygulamalarca kullanılmamalı.
https://console.cloud.google.com → aynı proje → **APIs & Services** → **Credentials** → `iOS key (auto created by Firebase)` →
**Application restrictions: iOS apps** → `com.qrmenuofficial.qrservis` → **Save**.

## 4. Yalnız Faz 2.5'te (bildirim)
1. https://developer.apple.com/account → **Keys** → **+** → **Apple Push Notifications service (APNs)** → `.p8` dosyasını indirin (yalnız bir kez iner). **Key ID** ve **Team ID**'yi not edin.
2. Firebase → **Project settings** → **Cloud Messaging** → **Apple app configuration** → **APNs Authentication Key** → **Upload**.
3. `.p8` dosyasını depoya koymayın, sohbete yapıştırmayın.
