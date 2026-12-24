# Yayın notları

## 34.0
- Tablet: çağrı kartları dikeyde 2, yatayda 3 sütun; diğer ekranlar okunur genişlikte ortalanır.
- Tablet/telefon döndürülünce açık sekme, yazılan iptal nedeni, giriş bilgisi ve açık şube korunur.
- Masa başlığı: "Masa bahce-12" yerine "Bahçe 12".
- Cloud Functions Node.js 22 (Node.js 20 ile artık yayın yapılamıyor).
- Bulut özellikleri hâlâ kapalı; açma sırası `docs/SATISA_ACILIS.md`.

## Sonraki sürüm (versionCode 33 adayı) — `claude/android-cleanup`

> ### ⛔ MİGRASYON OLMADAN YAYINLAMAYIN
> Bu sürüm yalnızca `users/{uid}.rol` alanında tam olarak `admin`, `mudur`, `garson`
> değerlerini tanır. Başka bir değeri olan (ör. `Yönetici`, `patron`, `manager`,
> yalnızca `role` alanı olan) kullanıcılar **giriş yapamaz**.

### Zorunlu yayın sırası
1. **Kuru çalıştırma:** `cd tools/migrate-roles && npm install && GOOGLE_APPLICATION_CREDENTIALS=… node migrate.mjs --project <proje>`
   → "ELLE KARAR GEREKEN" listesindeki kullanıcıların rolünü Console'dan elle belirleyin. `report-*.json` dosyasını saklayın (geri alma kaydı).
2. **Uygula:** aynı komut + `--apply`. Ardından tekrar kuru çalıştırın; "otomatik düzeltilecek: 0" ve "ELLE KARAR: 0" görülmeli.
3. **İndeksleri deploy et (kurallardan ÖNCE):** `firebase deploy --only firestore:indexes` (repodaki `firestore.indexes.json`).
   Oluşması dakikalar sürebilir; Firebase konsolunda Firestore → İndeksler'de üçü de "Etkin" olana kadar bekleyin.
   Etkin olmadan yeni sürüm yayınlanırsa canlı çağrı listesi ve Çağrı Geçmişi "Veriler yüklenemedi" gösterir.
4. **Kuralları deploy et:** `firebase deploy --only firestore:rules` (repodaki `firestore.rules`).
5. **Yapılandırma belgesini oluştur:** Firestore'da `config/app` belgesini oluştur:
   `adminSiteUrl` = `https://yonetim.qrmenuofficial.com` (string). Yoksa uygulama aynı varsayılanı kullanır,
   ama adres değişirse uygulama güncellemeden yönlendirme için belge gerekir.
6. **Uygulamayı yayınla.**

Geri dönüş: kurallar Console → Rules → geçmiş sürümden geri alınabilir. Eski uygulama sürümü yeni kurallarla
müdürün vardiya geçmişi ekranında boş liste gösterir (branchId filtresi yok).

### Değişiklikler
- Rol tespiti kurallarla aynı; e-postaya bakarak admin tespiti kaldırıldı. Geçersiz rolde giriş reddedilir (yeni hata metni).
- Duyuru gönderme penceresinde şubesi olan her kullanıcının (garson dahil) müdür sayılması düzeltildi.
- Müdürün garson vardiya geçmişi sorgusu kendi şubesiyle sınırlandı.
- Çağrılar artık son 24 saat canlı dinleniyor; Çağrı Geçmişi 50'şer sayfalı.
- WordPress panelinin `hazirlaniyor/serviste/tamamlandi` durumları artık işlenmiş sayılıyor (canlı bug); durum etiketleri gösteriliyor.
- Kullanılmayan kütüphaneler kaldırıldı (APK ~3 MB küçüldü), `Screens.kt` ekran dosyalarına bölündü (davranış aynı).
