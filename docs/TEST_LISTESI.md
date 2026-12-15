# Tablet elle test listesi (sürüm: claude/android-cleanup)

## Kurulum
- GitHub → Actions → **Debug APK (tablet testi)** → son run → `qr-servis-cleanup-debug.apk` indir (zip gelir; Dosyalar uygulamasında aç → APK'ya dokun → "bilinmeyen kaynak" izni ver).
- Tablette Play sürümü varsa **önce kaldırın** (aynı paket adı, farklı imza → kurulum reddedilir). Her yeni run'ın APK'sı da farklı geçici anahtarla imzalı: güncellemeden önce eskisini kaldırın.
- Bu APK **canlı Firebase'e bağlanır**: onay/iptal/vardiya/duyuru gerçek veriye yazar. Test şubesi/masası ve test hesaplarıyla yapın.
- Bu sürüm yeni indeks ve migrasyon bekliyor → önce aşağıdaki "Deploy öncesi çalışmayacaklar" bölümünü okuyun.

## Deploy öncesi çalışmayacaklar (yanlış alarm değil)
Canlı kurallar bu sürümün yaptığı her okuma/yazmaya izin veriyor (yeni kurallar daha sıkı, daha gevşek değil). Kırılanlar **indeks** ve **migrasyon** kaynaklı:

| Ekran / özellik | Neden | Belirti |
|---|---|---|
| Müdür/garson ana ekranı çağrı listesi | `calls` (branchId + createdAt) bileşik indeksi yok | "Veriler yüklenemedi. Tekrar deneyin." şeridi, liste boş |
| **Arka plan çağrı bildirimi (servis)** | Aynı indeks; servis hatayı ekranda gösteremez | Bildirim HİÇ gelmez, uyarı da yok |
| Çağrı Geçmişi | (branchId, durum, createdAt desc) indeksi yok | "Veriler yüklenemedi" şeridi, "Bu aralıkta kayıt yok" |
| Analiz → Masa Bazlı Siparişler | (branchId, tip, createdAt) indeksi yok | Bölüm görünmez + şerit |
| Rolü eski yazımla kayıtlı hesaplar ("Garson", "müdür", "manager" vb.) | Migrasyon çalışmadı; uygulama yalnızca tam `admin/mudur/garson` kabul ediyor | Girişte "Hesabınıza geçerli bir rol atanmamış..." ve çıkış |

İndeksleri deploy etmeden test etmek isterseniz: şeritteki hata logcat'te (debug sürüm) indeks oluşturma linkiyle yazılır; ama tabletten logcat okunamaz → en kolayı `firebase deploy --only firestore:indexes` (indeksler kuralları değiştirmez, eski sürümü bozmaz) ve "Etkin" olunca teste başlamak.
Etkilenmeyenler: giriş (rolü doğru hesaplarla), vardiya/mola, duyurular, personel, şube detayı, harita.

## En riskli 5 (önce bunlar)
1. [Garson] Uygulamayı ana ekrana al, kilitle; WP'den masa çağrısı oluştur → 5 sn içinde sesli bildirim gelir.
2. [Garson] Bildirim varken çağrıyı WP panelinden "hazirlaniyor" yap → tabletteki bildirim kendiliğinden kalkar.
3. [Admin] Şube detayı → konum/harita ekranını aç (uygulama yeni açılmışken, ilk iş) → harita çizilir, çökmez; konum seç → adres dolar.
4. [Garson] Çağrıyı onayla → kart "Onaylandı" olur, ~120 sn sonra listeden düşer; WP panelinde çağrı onaylandi görünür.
5. [Müdür] Uçak modu aç, Geçmiş'e gir; sonra kapat → çökme yok; uçak modunda önbellek ya da şerit; bağlantı gelince veri yenilenir.

## Giriş
- [Tümü] Doğru kullanıcı adı/şifre → rolün ana ekranı açılır.
- [Tümü] Yanlış şifre → hata metni, uygulama açık kalır.
- [Tümü] Çıkış yap → giriş ekranı; geri tuşu ana ekrana döndürmez.
- [Tümü] Uygulamayı kapat-aç → oturum korunur, doğru ekran.

## Çağrılar
- [Garson] WP'den garson çağrısı → listede "Bekliyor" kartı, sesli uyarı.
- [Garson] Hesap çağrısı → "Hesap istiyor" kartı.
- [Garson] Sipariş (QR menüden) → "Yeni Sipariş" kartı, ürün sayısı doğru.
- [Garson] Çağrıyı onayla → "Onaylandı", diğer garson tabletinde de bekleyen kart kalkar.
- [Garson] Siparişi iptal et (neden seç) → "İptal" etiketi; WP'de iptal görünür.
- [Garson] Onaylanmış çağrıda iptal butonu → görünmez veya işlem reddedilir.
- [Müdür] WP'de sipariş durumunu hazirlaniyor → serviste → tamamlandi yap → kartta etiket sırayla "Hazırlanıyor / Serviste / Tamamlandı".
- [Müdür] WP panelinden onaylanan çağrı → onaylayan adı boş/"Personel" görünür, çökme yok.
- [Garson] Onay bildirimi: başka garson onaylayınca "Masa X onaylandı" bilgisi gelir.

## Çağrı Geçmişi
- [Müdür] Bugün filtresi → işlenmiş + iptal çağrılar en yeni üstte.
- [Müdür] Hafta/Ay filtresi, 50'den fazla kayıt → aşağı kaydırınca devamı yüklenir, tekrar eden kart yok.
- [Müdür] Özel tarih aralığı → yalnızca o günler; filtre değişince liste baştan yüklenir.
- [Müdür] Kayıtsız aralık → "Bu aralıkta kayıt yok".

## Analiz
- [Müdür] Bugün → "X masa · toplam Y sipariş"; Y = WP panelindeki bugünkü sipariş sayısı.
- [Müdür] Yoğun bir gün seç (>200 çağrı) → sayı eski sürümden büyük olabilir (eski sürüm 200'de kesiyordu, beklenen).
- [Müdür] Görüntülenme/en çok ürün kartları → WP analiziyle aynı.

## Vardiya
- [Garson] Vardiya başlat (konum izni ver, şube yakınında) → "Vardiya açık — süre" sayacı.
- [Garson] Şubeden uzakta başlat → konum hatası metni, vardiya açılmaz.
- [Garson] Molaya çık → "Molada — süre"; moladan dön → mola listede süresiyle.
- [Garson] Vardiyayı kapat → onay diyalogu → kapanır; müdür ekranında süre doğru.
- [Garson] Tablet saatini 5 dk geri al, mola başlat → "Molada" (süresiz), "(0 saniye)" YOK.
- [Müdür] Personel → garson → vardiya geçmişi; gece yarısını geçen vardiya iki tarihle doğru.
- [Müdür] Başka şubenin garsonu listede görünmez.

## Duyurular
- [Müdür] Şubeye duyuru gönder → garson tabletinde listede ve bildirim olarak görünür.
- [Garson] Duyuruyu aç → okundu işaretlenir; müdür ekranında okuyan sayısı artar.
- [Admin] Tüm şubelere duyuru → farklı şube garsonu da görür.
- [Müdür] Kendi duyurusunu düzenle/pasifleştir → garson listesinden kalkar.
- [Garson] Başka şubeye gönderilmiş duyuru → görünmez.

## Şube / harita (admin)
- [Admin] Yeni şube ekle → listede; API anahtarı alanı görünür (ŞÜPHELİ özellik, dokunulmadı).
- [Admin] Konum seç ekranı → haritayı kaydır → adres alanı güncellenir; kaydet → şube kartında adres.
- [Admin] Konum ekranından geri çık, tekrar gir (3 kez) → çökme yok.

## Bildirim izni şeridi
- [Garson] İlk girişte izin diyaloğu → "İzin verme" iki kez → ana ekranda "Bildirimler kapalı..." şeridi.
- [Garson] "Ayarları aç" → uygulamanın bildirim ayarları açılır; açıp geri dön → şerit kaybolur.
- [Garson] Şeridi X ile kapat → uygulamayı kapat-aç → şerit görünmez (24 saat).

## Hata şeridi
- [Garson] Uçak modu → uygulamayı aç → çökme yok; veriler önbellekten veya "Bağlantı yok..." şeridi.
- [Garson] Uçak modunu kapat → şerit kalkar, liste güncellenir.
- [Müdür] (indeks deploy edilmeden) Geçmiş → "Veriler yüklenemedi" + "Tekrar dene" → buton tıklanır, çökme yok.

## Arka plan
- [Garson] Uygulama arka planda, ekran kapalı, 10 dk bekle → WP'den çağrı → sesli bildirim.
- [Garson] Bildirime dokun → uygulama ana ekranda açılır.
- [Garson] Tableti yeniden başlat, uygulamayı açmadan çağrı oluştur → (Android 14+'da bildirim gelmeyebilir; FCM'e kadar bilinen sınır) not alın.
- [Garson] 6 saatten uzun açık bırak (Android 15+) → "Çağrı dinleme durdu" sesli uyarısı; dokununca uygulama açılır.
