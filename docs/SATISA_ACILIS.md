# Satışa açılış: bulut tarafı

24 Aralık 2026'da canlı projede (`mami-af076`) `pairSite`, `createCall`, `callStatus`, `createQrOrder`, `syncMenu`,
`menuStatus` ve `createPairingCode` adreslerinin hepsi **404** döndü: fonksiyonlar yayında değil. Yayınlanana kadar
yeni bir müşterinin sitesi uygulamaya bağlanamaz; garson çağrısı, hesap isteme ve QR siparişi yalnız siteye servis
hesabı dosyası konarak çalışır. **O dosyayı müşteri sitesine koymayın:** tek dosya bütün müşterilerin verisini açar.

## 1. Faturalandırma (Blaze)
Google Cloud Console → Faturalandırma → projenin bağlı olduğu hesabı yeniden açın ya da projeyi açık bir hesaba bağlayın.
Aynı ekranda bütçe uyarısı kurun. Firebase konsolunda proje rozeti **Blaze** olmalı.

## 2. Sırlar, indeksler, kurallar, fonksiyonlar
Codespace terminalinde (`docs/YAYIN_ADIMLARI.md` 0. adım), depo kökünde:

```bash
firebase login --no-localhost
firebase use mami-af076
openssl rand -hex 32 | firebase functions:secrets:set QR_ORDER_SECRET --data-file -
openssl rand -hex 32 | firebase functions:secrets:set MENU_SYNC_SECRET --data-file -
npm --prefix functions ci
firebase deploy --only firestore:indexes     # konsolda hepsi "Etkin" olana kadar bekleyin
firebase deploy --only firestore:rules
firebase deploy --only functions
```

Sırları bir kez belirleyin. Sonradan değiştirirseniz bağlı bütün siteler yeniden eşleştirme ister.
Fonksiyonlar Node.js 22 ile çalışır; Node.js 20, 30 Ekim 2026'da kapandığı için onunla yayın yapılamaz.

Kontrol (404 yerine 405 ya da 401 görmelisiniz):

```bash
for f in pairSite createCall callStatus createQrOrder syncMenu menuStatus; do
  curl -s -o /dev/null -w "$f %{http_code}\n" https://europe-west1-mami-af076.cloudfunctions.net/$f; done
```

## 3. Uygulama bayrakları
`app/src/main/java/com/example/utils/FeatureFlags.kt` içinde, fonksiyonlar yayına girdikten **sonra**:

| Bayrak | Açtığı |
|---|---|
| `USE_CLOUD_USER_CREATE` | Uygulamadan personel ekleme, şifre yenileme, mutfak/bar/komi rolleri |
| `SITE_PAIRING_ENABLED` | Şube ekranında "Web sitesi" kartı: eşleştirme kodu, sipariş akışı |
| `ORDERS_ENABLED` | Garson siparişi, mutfak/bar ekranı, adisyon |

Bu üçü birlikte açılır. Kapalı olduklarını denetleyen testler (`CloudUserCreateTest`, `SitePairingTest`, `OrdersTest`)
aynı değişiklikte güncellenir. Sonra Actions → **Build Release AAB** → Play Console.

## 4. İlk müşteri sitesi
1. Uygulama → şube → Web sitesi → **Siteyi bağla**: 8 haneli kod çıkar (15 dakika geçerli).
2. WordPress → Firebase & Şube Ayarları → **Uygulamaya bağla** → kodu yapıştırın → **Bağlantıyı test et**.
3. Uygulama → şube → Sipariş akışı → **Siparişler uygulamada**.
4. WordPress → Diğer Ayarlar → QR Servis Sipariş Akışı → açın, kategorileri Mutfak/Bar olarak seçin, **Kaydet**.
   Menü ve masalar o anda uygulamaya gider.
5. Bir masa QR'ından sipariş verin: garsona düşmeli, onaylayınca mutfak ekranında fiş açılmalı.

Bu zincir 24 Aralık 2026'da eklentinin gerçek kodu ve bu depodaki fonksiyonlarla emülatörde uçtan uca denendi
(eşleştirme, menü ve masa eşitleme, sipariş, onay, fiş, tükendi). Canlı projede ve gerçek telefonda **denenmedi**.
