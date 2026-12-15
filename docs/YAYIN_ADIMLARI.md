# Yayın adımları — tablet + GitHub Codespaces

Her komut bloğunu Codespace terminaline olduğu gibi yapıştırın. `<...>` yazan yerleri kendiniz doldurun.
**Kural:** keystore (.jks), şifreler ve servis hesabı JSON'u asla commit edilmez, asla artifact olmaz,
asla bir dosyaya yazılmaz (şifreler yalnızca terminalde sorulur). `.gitignore` bu desenleri engelliyor,
ama `git status` çıktısında görürseniz durun.

## 0. Codespace'i aç
GitHub → repo → **Code** → **Codespaces** → branch `claude/android-cleanup` → **Create codespace**.
İlk açılışta JDK 17, Node 20, firebase-tools ve gh kurulur (birkaç dakika).

```bash
java -version && node -v && firebase --version && gh --version
```

## 1. Yeni upload keystore
Önce Play Console'dan sıfırlama izni gerekir: **Test ve yayınla → Uygulama bütünlüğü → Uygulama imzalama →
Yükleme anahtarını sıfırlama isteği** (form .pem ister; aşağıda üretiliyor).

Keystore yalnızca geçici bir klasörde üretilir:
```bash
mkdir -p /tmp/ks && cd /tmp/ks
read -rsp "Keystore şifresi (en az 12 karakter): " KS_PASS; echo
read -rsp "Anahtar şifresi (aynı olabilir): " KEY_PASS; echo
keytool -genkeypair -v -keystore upload.jks -alias upload \
  -keyalg RSA -keysize 2048 -validity 10000 \
  -storepass "$KS_PASS" -keypass "$KEY_PASS" \
  -dname "CN=QR Servis, O=QR Servis, C=TR"
```

Play'e yüklenecek sertifika (.pem):
```bash
keytool -export -rfc -keystore upload.jks -alias upload -storepass "$KS_PASS" -file upload_certificate.pem
```

GitHub secrets'ını güncelle (değerler terminalden doğrudan gider, dosyaya yazılmaz):
```bash
cd /workspaces/aiapp
base64 -w0 /tmp/ks/upload.jks | gh secret set KEYSTORE_BASE64
printf '%s' "$KS_PASS"  | gh secret set KEYSTORE_PASSWORD
printf '%s' "$KEY_PASS" | gh secret set KEY_PASSWORD
gh secret list
```

### İndirme ve yedekleme
Codespace dosya gezgininde (sol panel) `/tmp` görünmez; dosyaları geçici olarak çalışma alanına kopyalayın:
```bash
mkdir -p /workspaces/aiapp/_indir && cp /tmp/ks/upload.jks /tmp/ks/upload_certificate.pem /workspaces/aiapp/_indir/
git status --short   # _indir/ altındaki dosyalar GÖRÜNMEMELİ (.gitignore). Görünürse DURUN.
```
Sol panelde `_indir` → dosyaya uzun basın / sağ tık → **Download**. `.jks`'yi ve şifreleri
**iki ayrı yerde** saklayın (ör. parola yöneticisi + şifreli bulut). Kaybederseniz yeniden sıfırlama gerekir.
`.pem`'i Play Console'daki sıfırlama formuna yükleyin.

### Codespace'ten silme
```bash
rm -rf /workspaces/aiapp/_indir /tmp/ks
unset KS_PASS KEY_PASS
history -c
```

## 2. Migrasyon (rol normalizasyonu)
Firebase Console → ⚙ Proje ayarları → **Hizmet hesapları** → **Yeni özel anahtar oluştur** → JSON iner.
Codespace'e yükleyin: sol panelde herhangi bir klasöre sürükleyin / sağ tık **Upload**, sonra hemen /tmp'ye taşıyın:
```bash
mv /workspaces/aiapp/<indirilen-dosya>.json /tmp/qr-sa.json && chmod 600 /tmp/qr-sa.json
git status --short   # JSON görünmemeli
export GOOGLE_APPLICATION_CREDENTIALS=/tmp/qr-sa.json
cd /workspaces/aiapp/tools/migrate-roles && npm ci
```

Kuru çalıştırma → uygula → tekrar kuru:
```bash
node migrate.mjs --project <proje-id>
node migrate.mjs --project <proje-id> --apply
node migrate.mjs --project <proje-id>
```
Son çıktıda `otomatik düzeltilecek: 0` ve `ELLE KARAR GEREKEN: 0` olmalı. `calls.durum dağılımı` bilgi amaçlı.

Bitince anahtarı silin ve Console'dan iptal edin:
```bash
rm -f /tmp/qr-sa.json report-*.json; unset GOOGLE_APPLICATION_CREDENTIALS
```
Firebase Console → Hizmet hesapları → Google Cloud'da yönet → hesabın **Anahtarlar** sekmesi → az önce oluşturulan anahtarı **sil**.

## 3. İndeksler ve kurallar
```bash
cd /workspaces/aiapp
firebase login --no-localhost      # çıkan linki tabletin tarayıcısında açın, kodu terminale yapıştırın
firebase use <proje-id>
firebase deploy --only firestore:indexes
```
Durum kontrolü (üçü de READY olana kadar birkaç dakikada bir tekrarlayın):
```bash
gcloud --version >/dev/null 2>&1 || echo "gcloud yok: Console'dan kontrol edin"
```
Console: Firebase → Firestore → **İndeksler** → üç `calls` indeksi **Etkin**. "Oluşturuluyor" iken kurallara/yayına geçmeyin.

Kurallar:
```bash
firebase deploy --only firestore:rules
```
Alternatif: `firestore.rules` dosyasını Codespace'te açıp tümünü kopyalayın → Firebase Console → Firestore → **Kurallar**
→ yapıştır → **Yayınla**.

## 4. API anahtarı kısıtlama (paket + SHA-1)
Google Cloud Console → **API'ler ve Hizmetler → Kimlik bilgileri** → Android anahtarı → **Uygulama kısıtlamaları:
Android uygulamaları** → **Öğe ekle**, her SHA-1 için bir satır, paket adı `com.aistudio.qrservis.pqwtzm`:

1. **Play uygulama imzalama SHA-1** (asıl): Play Console → Uygulama bütünlüğü → Uygulama imzalama → "Uygulama imzalama anahtarı sertifikası" → SHA-1.
2. **Upload SHA-1** (Play dışı yüklenen sürümler için, isteğe bağlı): aynı sayfadaki "Yükleme anahtarı sertifikası".
3. **Debug SHA-1**: debug APK'yı derleyen makinenin debug keystore'u. Codespace'te üretip okumak için:
   ```bash
   mkdir -p ~/.android
   [ -f ~/.android/debug.keystore ] || keytool -genkeypair -keystore ~/.android/debug.keystore \
     -storepass android -keypass android -alias androiddebugkey -keyalg RSA -keysize 2048 \
     -validity 10000 -dname "CN=Android Debug,O=Android,C=US"
   keytool -list -v -keystore ~/.android/debug.keystore -alias androiddebugkey -storepass android | grep SHA1
   ```
   Not: Her makine/Codespace kendi debug keystore'unu üretir; Codespace silinirse SHA-1 değişir. Debug APK'yı
   başka yerde derliyorsanız o makinenin SHA-1'ini ekleyin.

**API kısıtlamaları**: "Anahtarı kısıtla" → Firebase'in kullandıkları (Identity Toolkit, Token Service, Cloud Firestore,
Firebase Installations, FCM Registration). Kaydettikten sonra uygulamada giriş yapıp çalıştığını doğrulayın;
bir şey kırılırsa kısıtlamayı geri alıp hangi API'nin eksik olduğunu bana yazın.

## 5. Uygulamayı yayınla
GitHub → **Actions → Build Release AAB → Run workflow** (main). Bitince run sayfasından `app-release-aab` ve
`r8-mapping` artifact'larını indirin. Play Console → Yeni sürüm → AAB'yi yükle → sürüm sayfasında
**Uygulama paketi gezgini → Deobfuscation file → mapping.txt**.

## Sıra özeti
Repo private → (eski keygen artifact'larını sil) → upload key sıfırla + secrets → API anahtarı kısıtla →
sign-up kapat → migrasyon → indeksler (Etkin) → kurallar → AAB yayını + mapping.
