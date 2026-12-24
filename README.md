# QR Servis

QR menülü restoran ve kafeler için personel uygulaması: masadan gelen garson/hesap çağrıları, QR siparişi, mutfak ve
bar ekranı, vardiya, mola, duyuru ve şube yönetimi. Müşteri tarafı WordPress eklentisidir (`qr-menu-suite`).

| Klasör | İçerik |
|---|---|
| `app/` | Android uygulaması (Kotlin, Jetpack Compose) |
| `functions/` | Cloud Functions (TypeScript, Node.js 22): site eşleştirme, çağrı, sipariş, menü eşitleme, personel |
| `firestore.rules`, `firestore.indexes.json` | Güvenlik kuralları ve indeksler |
| `firestore-tests/` | Kural testleri |
| `shared/`, `scripts/`, `tools/` | Ortak sözleşme dosyaları ve bakım betikleri |

## Testler
```bash
./gradlew testDebugUnitTest          # JDK 21 (Robolectric)
npm --prefix functions ci && npm --prefix functions test              # emülatör, JDK 21
npm --prefix firestore-tests ci && npm --prefix firestore-tests test
```
Üçü de her `main` gönderiminde ve PR'da çalışır (`.github/workflows/tests.yml`).

## Yayın
- Bulut tarafını açmak (ilk müşteriden önce): [docs/SATISA_ACILIS.md](docs/SATISA_ACILIS.md)
- Android sürümü: [docs/YAYIN_ADIMLARI.md](docs/YAYIN_ADIMLARI.md)
- Tablette elle test: [docs/TEST_LISTESI.md](docs/TEST_LISTESI.md)

`google-services` dışındaki anahtar, keystore ve servis hesabı dosyaları depoya konmaz.
