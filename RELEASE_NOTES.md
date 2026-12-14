# Yayın notları

## Sonraki sürüm (versionCode 33 adayı) — `claude/android-cleanup`

> ### ⛔ MİGRASYON OLMADAN YAYINLAMAYIN
> Bu sürüm yalnızca `users/{uid}.rol` alanında tam olarak `admin`, `mudur`, `garson`
> değerlerini tanır. Başka bir değeri olan (ör. `Yönetici`, `patron`, `manager`,
> yalnızca `role` alanı olan) kullanıcılar **giriş yapamaz**.

### Zorunlu yayın sırası
1. **Kuru çalıştırma:** `cd tools/migrate-roles && npm install && GOOGLE_APPLICATION_CREDENTIALS=… node migrate.mjs --project <proje> --backfill-secrets`
   → "ELLE KARAR GEREKEN" listesindeki kullanıcıların rolünü Console'dan elle belirleyin. `report-*.json` dosyasını saklayın (geri alma kaydı).
2. **Uygula:** aynı komut + `--apply`. Ardından tekrar kuru çalıştırın; "otomatik düzeltilecek: 0" ve "ELLE KARAR: 0" görülmeli.
3. **Kuralları deploy et:** `firebase deploy --only firestore:rules` (repodaki `firestore.rules`).
   `branch_secrets` kuralı uygulamadan ÖNCE canlıda olmalı; yoksa şube ekleme / API anahtarı yenileme başarısız olur.
4. **Uygulamayı yayınla.**

Geri dönüş: kurallar Console → Rules → geçmiş sürümden geri alınabilir. Eski uygulama sürümü yeni kurallarla
müdürün vardiya geçmişi ekranında boş liste gösterir (branchId filtresi yok).

### Değişiklikler
- Rol tespiti kurallarla aynı; e-postaya bakarak admin tespiti kaldırıldı. Geçersiz rolde giriş reddedilir (yeni hata metni).
- Duyuru gönderme penceresinde şubesi olan her kullanıcının (garson dahil) müdür sayılması düzeltildi.
- Müdürün garson vardiya geçmişi sorgusu kendi şubesiyle sınırlandı.
- Şube API anahtarı `SecureRandom` ile üretiliyor; `branches` + `branch_secrets`'a birlikte yazılıyor.
- Kullanılmayan kütüphaneler kaldırıldı (APK ~3 MB küçüldü), `Screens.kt` ekran dosyalarına bölündü (davranış aynı).
