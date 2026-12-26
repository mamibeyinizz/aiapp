# QR Servis iOS — Plan

Tarih: 2026-12-26 · Kaynak: `main` b5f5265 (Android 34.0); Faz 1–2 41677c8 (33.0) taramasıyla yazıldı · Etiketler: **[Kesin]** kaynaktan doğrulandı, **[Muhtemel]** güçlü çıkarım, **[Tahmin]** doğrulanmadı.

## 0. Önce bilinmesi gerekenler

1. **[Kesin] Bugünkü sunucuyla iPhone, ekran kilitliyken çağrıyı haber veremez.** Android çağrıyı sunucudan bildirimle değil, telefonda sürekli çalışan bir dinleyici servisle yakalıyor. iOS buna izin vermez. Çağrı oluşunca bildirim gönderen bir sunucu parçası yok (`docs/FCM_PLAN.md`: çağrı bildirimi "UYGULANMADI"). Garson telefonu cebine koyduğu an uygulama susar. Bu çözülmeden (Faz 2.5) iOS sürümü garsona dağıtılmamalı. Uygulama bunu garsona açıkça yazar: "Uygulama kapalıyken çağrı bildirimi gelmez."
2. **[Kesin] Vardiya için konum zorunluluğu Apple kuralına aykırı.** 5.1.2(i): uygulama, içeriğe erişmek için konum servisini açmayı şart koşamaz. Android'de garson konum vermezse vardiya açamıyor, vardiya açamazsa çağrı göremiyor. iOS'ta karar verildi (§5, karar 4): izin reddedilirse vardiya yine açılır.
3. **[Muhtemel] Hesap silme şartı bizi bağlıyor.** 5.1.1(v): uygulama hesap oluşturmayı destekliyorsa silmeyi de sunmalı. Müdür/admin uygulamadan personel hesabı açıyor. Faz 5'te kişinin kendi hesabını silmesi yazıldı (§4); **canlıda çalışması için `firestore.rules` yayına alınmalı**. Müdürün/adminin personel "sil"i hâlâ yalnız `users` belgesini siliyor, giriş hesabı kalıyor.
4. **[Kesin] Apple Developer hesabı olmadan iPhone'a hiçbir şey kurulamaz.** Yıllık 99 USD. Mac gerekmez, ama hesap gerekir. Karar: bireysel hesap (§5, karar 3).

## 1. Özellik envanteri (ekran ekran, rol rol)

Durum: ✅ yapıldı (Faz 1–3) · 🟡 kodu yazıldı, yeşil macOS koşusu bekliyor (Faz 4–5).

### Ortak

| Ekran | Özellikler | Faz |
|---|---|---|
| Giriş | Kullanıcı adı + şifre, şifre göster/gizle, hata metinleri, gizlilik bağlantısı, `ad@kod` çözümü, hareketli marka zemini | ✅ |
| Oturum | Rolün tam eşleşmesi, geçersiz rol/silinmiş hesap reddi, yeniden açılışta oturumun korunması, çıkış | ✅ |
| Dinleyici şeridi | İzin yok / bağlantı yok / yüklenemedi + Tekrar dene | ✅ |
| Duyurular | Zil + okunmamış sayısı, Tümü/Okunmamış, açınca okundu | ✅ |
| Ayarlar | Çağrı tipine göre ses (Zil, Çan, Ding, Klasik Bildirim, Alarm, Sessiz), ses düzeyi, titreşim, sessiz modda çal, test düğmesi | ✅ |
| Hakkında | Sürüm, gizlilik politikası, açık kaynak lisansları | ✅ |
| Hesabımı Sil | Garson, mutfak, bar, komi: Profilim; müdür: ⋮ menüsü; admin'de yok. Açık vardiya engeli, silinen/kalan bilgiler, şifreyle onay, yarım kalan silmeyi sürdürme | 🟡 F5 |

### Garson

| Ekran | Özellikler | Faz |
|---|---|---|
| Çağrılar | Canlı liste (son 24 saat), en uzun bekleyen üstte, 60 sn dikkat / 180 sn acil, aynı masayı gruplama, Onayla, Tümünü onayla (sipariş hariç), siparişte nedenli İptal, kapanan kart 20 sn görünür, onay şeridi, vardiya kapalıyken liste gizli, açık vardiya/mola satırı | ✅ |
| Çağrı sesi | Uygulama açıkken: en çok 3 sn ses, 30 sn'de tek hatırlatma, 5 sn alt sınır | ✅ |
| Geçmiş | Kendi işlemleri, Tümü/Bugün, ödeme etiketi | ✅ |
| Vardiyam | Başlat (konum doğrulamalı), molaya çık/dön, bitir (onaylı), mola geçmişi, 12 sa/16 sa ve 30 dk mola uyarıları | ✅ |
| Profilim | Ad, rol, duyurular, ses ayarları, hakkında, gizlilik, çıkış (açık vardiya uyarısıyla) | ✅ |

### Müdür

| Ekran | Özellikler | Faz |
|---|---|---|
| Çağrılar | Garsonla aynı liste (vardiya şartı yok), "Onaylananları gizle", yeni yönetim duyurusu şeridi | ✅ |
| Çağrı Geçmişi | 50'lik sayfalar; Bugün/Bu Hafta/Bu Ay/tarih aralığı | ✅ |
| Ekip | Garson ekle (WordPress üzerinden), sil, vardiyada/molada rozeti, unutulan vardiyayı kapat (12 sa+), kişi detayı: brüt/mola/net süre | ✅ |
| Gün Sonu Raporu | Tipe göre çağrı, ortalama/en uzun yanıt, personel onay/vardiya/mola | ✅ |
| Duyurular | Şubeye/kişiye gönder, düzenle, pasifleştir, kim okudu | ✅ |
| Şube Konumu | Harita, GPS'ten al, elle koordinat, yarıçap; konum izni yoksa harita ve elle giriş | ✅ |
| Ekip, kişi detayı, rapor | `konumDogrulandi` tam olarak `false` ise "Konum doğrulanmadı" | ✅ |

### Admin

| Ekran | Özellikler | Faz |
|---|---|---|
| Şubeler | Liste, ekle, düzenle, aktif/pasif, sil; ad ve slug çakışma denetimi; "Konum girilmemiş" uyarısı | 🟡 F4 |
| Duyurular (genel) | Bütün duyurular tek listede, gönder | 🟡 F4 |
| Şube detayı › Kullanıcılar | Ara, süz, toplu pasife al, müdür/garson ekle, düzenle, aktif/pasif, sil | 🟡 F4 |
| Şube detayı › Personel | Vardiya detayları ve toplamlar (salt okunur) | 🟡 F4 |
| Şube detayı › Duyurular | Tüm şubeler / şube / kişi; gönder, düzenle, pasifleştir, sil, kim okudu | 🟡 F4 |
| Şube detayı › Şube | Konum ve konum kontrolü, Tehlikeli Bölge (API anahtarı bölümü bilerek yok) | 🟡 F4 |

### Mutfak / Bar / Komi

"Yakında" ekranı, Vardiyam, Profilim ✅. Android'de de sipariş bayrağı kapalı olduğu için ana sekmeleri boş.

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
| Arka planda sürekli Firestore dinleme (ön plan servisi) | Uygulama arka plana geçince birkaç saniyede askıya alınır; genel amaçlı kalıcı servis yok (2.5.4) | **Sunucudan APNs bildirimi.** `calls` belgesi oluşunca **Cloud Function** FCM ile `apns` bloklu bildirim yollar (§5, karar 2) |
| Yalnız veri taşıyan FCM mesajı + uygulamanın kendi sesi | iOS sessiz veri mesajlarını geciktirebilir/atabilir | Görünür bildirim: `apns.payload.aps.alert` + `sound` (en çok 30 sn, uygulama içinde gömülü ses) |
| Sessiz modda da çalma (alarm kanalı) | Arka planda yalnız Critical Alerts sessiz anahtarını aşar; Apple'ın özel izni gerekir | Ön planda: `AVAudioSession.playback` ile sessiz anahtarına rağmen çalar. Arka planda: **Time Sensitive** (Odak'ı aşar, sessiz anahtarını aştığı Apple belgesinde yazmıyor) + titreşim. Critical Alerts başvurusu yapılabilir; restoran çağrısı için onay **[Tahmin]** düşük |
| Pil optimizasyonu izni ve şeridi | iOS'ta böyle bir ayar yok | Kaldırılır. Yerine "Bildirimler kapalı" ve "Odak modunda Time Sensitive kapalı" şeridi |
| Cihaz açılınca servisi başlatma | Uygulama kendini başlatamaz | Gerek kalmaz: APNs, uygulama hiç açılmasa da gelir |
| "N çağrı bekliyor" kalıcı bildirimi | Kalıcı bildirim yok | Uygulama simgesi rozeti; isteğe bağlı sonra Live Activity |
| Başka garson onaylayınca bildirimin kalkması | Kilitli cihazda garantili uzaktan silme yok | `apns-collapse-id` = çağrı kimliği ile bildirimi "Onaylandı" olarak güncelleme; uygulama açılınca eskileri temizleme |
| 30 sn sonra tek hatırlatma (arka planda) | Uygulama uyuyorken zamanlayıcı çalışmaz | Cloud Function 30 sn sonra durum hâlâ `bekliyor` ise ikinci bildirimi yollar (Cloud Tasks ya da işlev içinde bekleme; Faz 2.5'te seçilir) |
| Çağrı tipine göre kullanıcının seçtiği ses | Sesi bildirimi yollayan belirler | Tercih sunucuya yazılır ya da Notification Service Extension sesi değiştirir |
| Konumsuz vardiya başlatamama | Mağaza kuralı 5.1.2(i) | **Karar verildi:** izin yoksa vardiya açılır ve kayda `konumDogrulandi: false` yazılır; doğrulandıysa `true`. İzin var ama garson şube dışındaysa Android'deki gibi engellenir (ayrıntı aşağıda) |
| Geri tuşuyla çıkış onayı | Donanım geri tuşu yok, uygulama kendini kapatamaz | Kaldırılır |
| MapLibre + OpenFreeMap haritası | Engel yok | MapKit: ek bağımlılık ve anahtar gerektirmez |

**Tek token sorunu.** [Kesin] `users/{uid}.fcmToken` tek değer. Aynı kişi hem Android hem iPhone kullanırsa son giriş yapan diğerinin bildirimini keser. Kural da kullanıcıya yalnız `fcmToken` ve `passwordUpdatedAt` yazdırıyor. Faz 2.5'te ayrı alan ya da alt koleksiyon için **küçük bir kural değişikliği gerekecek**. Faz 1 bu alana hiç dokunmaz.

**Bildirimi kim yollar — karar: Cloud Function.** `calls` belgesi oluşunca tetiklenir, şubede vardiyası açık ve molada olmayan garsonlara gönderir. Gerekçe: müşteri sitelerinde servis hesabı tutulmayacak; WordPress'in göndermesi her sitede FCM yetkili anahtar demekti. Sonuç: **Faz 2.5, Firebase projesinin Blaze planına bağlıdır.** Blaze açılmadan iPhone'a arka plan bildirimi gelmez; bunun iOS tarafında çözümü yok. `docs/FCM_PLAN.md`'deki "WordPress gönderir" tasarımı bu kararla geçersizdir.

### Konum doğrulaması: `shifts.konumDogrulandi`

Alan yalnız vardiya **açılırken** yazılır (kurallar sonradan değiştirmeye izin vermez).

| Durum | Vardiya | `konumDogrulandi` |
|---|---|---|
| İzin var, garson yarıçap içinde | Açılır | `true` |
| İzin var, garson yarıçap dışında | **Açılmaz** ("İşyerinde olmadığınız için…") | — |
| İzin var, cihaz konum alamadı | **Açılmaz**, tekrar denenir (Android ile aynı) | — |
| İzin reddedildi / kısıtlı / Konum Servisleri kapalı / yalnız "yaklaşık konum" verildi | Açılır | `false` |
| Şubede konum kontrolü kapalı ya da şube koordinatı girilmemiş | Açılır | **Alan yazılmaz** (kontrol istenmedi; "doğrulanmadı" demek yanıltıcı olur) |

- [Kesin] **Kural değişikliği gerekmiyor.** `shifts` create kuralında alan listesi sınırı yok; emülatörde depodaki `firestore.rules` ile garson, mutfak, bar, komi için `true`, `false` ve alansız kayıt denendi, üçü de geçti. Aynı test CI'da `EmulatorTests` içinde.
- [Kesin] `konumDogrulandi` bir **kanıt değildir**: istemcinin beyanıdır, kural mesafeyi denetlemez. Konum iznini bilerek kapatan garson da vardiya açar; tek yaptırım müdürün "Konum doğrulanmadı" yazısını görmesidir.

**Android tarafında gereken değişiklik (bu fazda YAPILMADI, yalnız not):**

1. `data/Models.kt` › `Shift`: `val konumDogrulandi: Boolean? = null` (null = bilinmiyor / kontrol istenmedi). Vardiya belgesini elle okuyan yerlerin (`AppViewModel` içindeki vardiya dinleyicileri ve rapor okumaları) hepsinde `doc.getBoolean("konumDogrulandi")` okunmalı.
2. Müdür ekranları (Ekip listesi, kişi vardiya detayı, Gün Sonu Raporu): değer **tam olarak `false`** ise "Konum doğrulanmadı" etiketi; `null` ve `true` için hiçbir şey. Eski kayıtlar ve Android'den açılan vardiyalar böylece yanlış işaretlenmez.
3. `AppViewModel.startShift(...)`: `startShiftWithLocationCheck` mesafeyi doğruladıysa `konumDogrulandi = true` yazmalı; kontrol kapalıysa / şube konumu yoksa alan yazılmamalı. Android'de izinsiz vardiya açılmadığı sürece `false` hiç yazılmaz.
4. Android yapılmadan iPhone'dan açılan doğrulanmamış vardiya, Android kullanan müdüre **görünmez**; Faz 3'ü beklememesi önerilir.

## 3. Fazlar

| Faz | İçerik | Ön koşul |
|---|---|---|
| **1** ✅ | İskelet, tema, giriş, oturum, rol kabukları, garson çağrı listesi + onay/iptal, CI | — |
| **2** ✅ | Garson tamam: vardiya/mola, geçmiş, duyurular, ses ve titreşim (ön plan), ayarlar, hakkında; mutfak/bar/komi için Vardiyam | Konum kararı (§5) |
| **2.5** | **Arka plan bildirimi**: `calls` oluşunca Cloud Function gönderimi, APNs anahtarı, token alanı, izin ekranı | **Blaze planı**, Apple hesabı (bireysel), kural değişikliği (iOS token alanı) |
| **TestFlight** | İmzalı derleme (CI'da), gerçek iPhone'da garson denemesi | Apple hesabı, gerçek Firebase dosyası |
| **3** ✅ | Müdür: çağrılar, geçmiş, ekip, gün sonu raporu, duyuru gönderme/düzenleme/pasifleştirme, şube konumu; ekip, kişi detayı ve raporda `konumDogrulandi == false` için **"Konum doğrulanmadı"**. `0e46140` koşusu yeşil, görüntüler incelendi, 2026-12-25'te kapandı | Android'deki aynı gösterim (§2 notu) yapılmadı |
| **4** 🟡 | Admin: şubeler, kullanıcılar, personel, duyurular, şube ayarları. Üç koşu da kırmızı (nedenler §6). `bae8c5c`de şube ayarları dışındaki bütün admin testleri geçti, 49–58 ve 62 görüntüleri incelendi. **Şube silme, konumsuz şube ve "Silinmiş şube" adımları henüz hiç koşmadı.** `121b811` onaylandı, 9. koşu atlandı: kalan adımlar Faz 5 ile aynı koşuda denenecek (1 Ocak); yeşil çıkmadan tamam sayılmaz | — |
| **5** 🟡 | Mağaza, Apple hesabı gerektirmeyen kısım: Hesabımı Sil, kural değişikliği, sürüm 1.0.0 (1), Release denetimi, gizlilik bildirimi, `MAGAZA.md`. **Kalan (Apple hesabı ister):** imza, gerçek Firebase dosyası, TestFlight, iPad 13 inç görüntüsü, demo şube, gönderim | Kuralın yayına alınması, Apple hesabı |

Garsona dağıtım eşiği Faz 2.5'tir, Faz 2 değil.

### Android'den bilinçli farklar

Faz 1:

- Bağlantı kesilince "çevrimdışı" şeridi çıkar; Android'de yok.
- Acil süre rozeti `StatusRedText` rengiyle (koyu zeminde okunurluk).
- Sekme çubuğu iOS'un yerel çubuğu; renk ve yazı tipi temadan. Simge çizimleri SF Symbols, Material değil.
- iPhone yalnız dikey; iPad her yönde.
- iOS girişten sonra "Parolayı kaydet?" diye sorabilir; sistem penceresidir. Ortak kullanılan telefonda "Şimdi Değil" seçilmeli.

Faz 2:

- **Çağrı sesi yalnız vardiya açık ve molada değilken çalar.** Android'de uygulama ekrandayken vardiya kapalı ya da molada olsa da çalıyor (`AppViewModel.pushCallAlerts` vardiyaya bakmıyor); hata gibi duruyor, Android'de düzeltilmedi.
- **Telefon kilitlenince ses kesilir.** Uygulamaya dönünce hâlâ bekleyen ve duyurulmamış çağrı bir kez çalar. Ekranın kendiliğinden kapanması engellenmedi (pil).
- Sesler iPhone'un kendi zil sesleri değil: iOS bunları uygulamalara açmıyor. Aynı adlarla beş ses `ios/ci/sesler.py` ile üretildi.
- Ses düzeyi, telefonun ses tuşlarıyla ayarlanan düzeyin yüzdesidir. iOS'ta uygulama ayrı alarm düzeyi kullanamaz.
- Konum açıklamasında yalnız "Devam" var, "Vazgeç" yok: Apple, sistem penceresinden önce çıkış düğmesine izin vermiyor (5.1.1(iv)). İzin önceden reddedildiyse "Konumsuz Başlat / Ayarları Aç / Vazgeç" sorulur.
- Yalnız "yaklaşık konum" verilmişse tam konum bir kez istenir; verilmezse `konumDogrulandi: false`.
- Mola başlatma/bitirme tek toplu yazmadır; Android'de iki ayrı yazma olduğu için bağlantı koparsa yarım kalabiliyor.
- Molalar, yeni vardiya sunucuya yazıldıktan sonra dinlenir. Daha erken dinlenirse mola okuma kuralı vardiya belgesini bulamaz ve "Bu veriyi görme yetkiniz yok" şeridi kalıcı olur (iOS'ta görüldü, düzeltildi). Android aynı sırayı kullanıyor (`AppViewModel.listenActiveShiftBreaks`); orada da olabilir, denenmedi.
- Pil optimizasyonu ve fiş uyarısı satırları yok (iOS'ta karşılığı yok / `ORDERS_ENABLED` kapalı). Titreşim satırı iPad'de gizli.
- Geçmiş, Android'deki gibi yalnız son 24 saati gösterir.

Faz 3:

- **Düzenle ve Pasifleştir Android'in müdür ekranında yok.** `firestore.rules` gönderene `title`, `message`, `active` alanlarını açıyor; iOS buna göre yazıldı. Pasif duyuru hiçbir listede görünmez, geri açma ekranı yok. Düzenlemede okuyanlar sıfırlanmaz.
- **Android duyuruyu gönderdikten sonra hedefin bildirim jetonu yoksa "bildirim gönderilemedi" diyor.** iOS yalnız "Duyuru gönderildi" der; bildirimi istemci yollamıyor.
- **"Konum doğrulanmadı" yalnız iPhone/iPad'den açılan vardiyalarda çıkabilir**: Android 34.0 `konumDogrulandi` alanını yazmıyor da okumuyor da (§2 notu duruyor).
- Kişi detayında kişinin bütün vardiyaları okunur, dönem cihazda süzülür: garsonUid + branchId + baslangic yeni bir bileşik indeks isterdi.
- Unutulan vardiyayı kapatırken bitiş, başlangıç ile şimdi arasında serbestçe seçilir; Android yalnız ilk üç günü sunuyor.
- 12 saati geçen açık vardiyanın rozeti ve simgesi Ekip'te kehribardır, VoiceOver "vardiya 12 saati geçti" der; Android'de yeşil kalıyor.
- Gün Sonu Raporu'nda tarih bir kez yazar ("Bugün", "Dün" ya da gün adı + tarih seçici). O gün vardiya kaydı olmayan kişide "Vardiya yok" yazar; Android "Vardiya 0 dk · Mola 0 dk" yazıyor.
- Kişi detayında özet başlığı "Özet · Bu Ay" biçimindedir; Android'de "Aralık Özet Bilgisi (…)".
- Garson ekleme, vardiya kapatma, duyuru ve kim okudu pencerelerinin yüksekliği içeriğe göredir. iPad'de bu iOS 18 ister; iPadOS 16–17'de pencere tam yükseklikte açılır.
- Personelin aktif/pasif durumu yalnız gösterilir; Android'de müdür değiştirebiliyor, Faz 3 kapsamında istenmedi.
- Garson eklerken: site yönlendirme yaparsa şifre ve oturum anahtarı ikinci adrese gönderilmez, hata verilir. Yanıt gelmeden zaman aşımı olursa istek yinelenmez, "hesap açılmış olabilir" denir. Android bağlantı aşamasındaki zaman aşımında yeniden deniyor.
- Şube Konumu MapKit kullanır, adres araması yok; adres alanı yazılmaz. Konum açıklaması (Info.plist) müdürün kullanımını da anlatacak şekilde değişti: garson ve müdür aynı metni görür.
- Duyuru ve şube konumu, denetim kaydıyla tek toplu yazmadadır; Android önce işi, sonra kaydı ayrı yazıyor.
- Raporda personel Türkçe alfabeye göre sıralanır; Android "Ç"yi "Z"den sonraya koyuyor. Sayılar aynı (`GunRaporuTests`, Android `ManagerFeaturesTest` verisi).
- Masa başlığı Android 34.0'daki kurala göre güncellendi ("Teras 2", önceden "Masa Teras 2").

**Faz 3'te bulunan Android hataları (düzeltilmedi, iOS'a taşınmadı):**

1. Çağrı Geçmişi: yükleme sürerken seçilen süzgeç yok sayılıyor; ekranda eski dönemin verisi kalıyor.
2. Kişi detayı: toplama dahil edilmeyen (açık ya da hatalı) vardiyaların molası da netten düşülüyor; net süre olduğundan kısa çıkabiliyor.
3. Gün Sonu Raporu: mola okuması başarısız olursa mola 0 sayılıyor, hata gösterilmiyor.
4. Şube Konumu: haritadan ve GPS'ten kaydederken yarıçap sınırları (20–5000 m) denetlenmiyor; konum taşınınca eski `address` belgede kalıyor.
5. Personel silme yalnız `users` belgesini siliyor, giriş hesabı kalıyor (iOS'ta da aynı: istemciden silinemez; §4 "Hesap silme").

`firestore.rules` ile Android arasında müdür izinlerinde çelişki bulunmadı. Yeni kural ya da indeks gerekmedi.

Faz 4:

- Her admin yazması denetim kaydıyla tek toplu yazmadadır. Android'de kullanıcı silme, aktif/pasif, toplu pasif, ad/rol değişikliği ve duyuru silme hiç kayıt bırakmıyor; şube işlemlerinde kayıt ayrı yazılıyor.
- Toplu pasife alma 399 kullanıcı + 1 denetim kaydı = en çok 400 yazımlık parçalarla gider. Düşen parça diğerlerini durdurmaz; "399 kullanıcı pasife alındı, 1 kullanıcı alınamadı ve hâlâ aktif" denir.
- Şube düzenlerken ad ve slug çakışması da denetlenir; denetim listeden değil sunucudan taze okunarak yapılır, okunamazsa kaydedilmez. İki admin aynı anda aynı slug'ı kaydederse kural bunu engellemez.
- `createdAt` alanı olmayan şube de listelenir (Android sıralama yüzünden gizliyor).
- Konum kontrolü açık ama koordinatı olmayan şube, kartında ve ayarında "Konum girilmemiş" yazar.
- **API anahtarı ekranı yok (karar, 2026-12-26).** Android'deki gösterme, kopyalama ve yenileme iOS'tan kaldırıldı: anahtarı kullanan sunucu ya da WordPress kodu bulunamadı, `bae8c5c` koşusunda da ekrandaki anahtarın erişilebilirlik ağacına sızdığı görüldü. iOS `apiKey` alanını modeline almaz; yalnız yeni şube eklerken 32 karakterlik değeri yazar, çünkü Android bu alanı gösteriyor.
- Şube silme penceresi yalnız şube kaydının silindiğini söyler, kullanıcı varsa sayısını gösterir, şube adını yazdırır.
- Personel sekmesi admin için salt okunurdur: vardiya kapatma ve silme düğmeleri yok.
- Kullanıcı şifresi güncelleme penceresi yazılmadı (istenen kapsamda yok).
- Mutfak/bar/komi eklenemez; var olanlar listelenir, adı düzenlenir, pasife alınır, silinir.
- Pasife alma metni "giriş yapamaz" demez: bugün iki uygulama da pasif kullanıcının girişini engellemiyor, yalnız kurallar veriyi kapatıyor.
- Müdür ve admin köklerinde başlık solda durur. iOS sığan başlığı ortalayıp sığmayanı sola alıyordu. Ortadaki sistem başlığının yerini 1×1 görünmez bir öğe tutar; `accessibilityHidden` olduğu halde iOS ona çubuğun başlığını etiket olarak veriyor. Testler başlığı bu yüzden adla değil `sol_baslik` kimliği + adla arar.

**Final telefon testine not (VoiceOver): başlık iki kez okunuyor mu?** `bae8c5c` dökümünde `sol_baslik` ağaçta, etiketi doğru; ama 1×1 yer tutucu da aynı etiketle ayrı bir StaticText. Şimdilik dokunulmadı. Gerçek iPhone'da müdürün üç sekmesinde ve admin kökünde (a) üstüne basınca, (b) kaydırarak gezerken, (c) rotorda "Başlıklar" seçiliyken başlık bir kez ve "başlık" olarak okunmalı.

**Faz 4'te bulunan Android hataları ve açıkları (düzeltilmedi):**

1. **Şube `apiKey` alanını o şubenin bütün personeli okuyabilir.** `branches` okuma kuralı alan ayırmıyor; garsonun ve müdürün okuyabildiği emülatörde denendi. Çözüm kural ya da veri taşıma ister. Android kaynağındaki nota göre anahtar açık depolarda kullanılmıyor.
2. Kurallar adminin kendisini ya da başka bir admini pasife almasını ve silmesini engellemez; koruma yalnız uygulamadadır.
3. Toplu pasife almada ikinci parça düşerse sonuç yanlış bildiriliyor.
4. Şube düzenlemede çakışma denetimi yok; "İ" harfi slug'da birleşik noktalı "i̇" bırakıyor.
5. Şube silinince kullanıcılarına hiçbir ekrandan ulaşılamıyor.
6. Şube listesi `address` alanını okumuyor.
7. Onay metinleri pasif kullanıcının "artık giriş yapamayacağını" söylüyor; doğru değil.

Yeni kural ya da indeks gerekmedi.

Faz 5:

- **Hesabımı Sil, Android'de yok.** Sıra: şifreyle yeniden doğrulama → `users/{uid}` → giriş hesabı → yerel önbellek → giriş ekranı. Belge silinip giriş hesabı silinemezse ana ekran kapanır, "Silme tamamlanmadı / Yeniden dene" gelir; uygulama kapansa ya da kişi çıkıp yeniden girse de silme buradan sürer. Belge silme işlem (transaction) içindedir: çevrimdışıyken kuyruğa girmez, hata verir.
- **Kural değişti:** `users` silme koşuluna "kendi belgesi ve rolü admin değil" eklendi. **Admin kuralda engellenmez:** var olan `isAdmin()` izni durduğu için admin kendi belgesini teknik olarak hâlâ silebilir. Bunu yalnız uygulama önler (düğme yok, `hesabiSil` admin'i reddeder).
- **Açık vardiya engeli de yalnız uygulamadadır;** kural vardiyaya bakmaz. Pasif hesapta ya da belgesi zaten silinmiş hesapta vardiya okunamaz, silme yine de sürer.
- Geçmiş vardiya, mola, çağrı ve duyuru kayıtları kişinin adıyla kalır. Dayanağı gizlilik politikasında yazmalı (`MAGAZA.md` §3).
- Ses ayarları silinmez: kişinin değil telefonun ayarıdır.
- `firestore.rules.f1-taslak` güncellenmedi (izin verilen dosyalar dışında). Kendi başlığına göre ana dosyayla eş gitmeli; F1 yayına alınırken bu satır oraya da taşınmazsa Hesabımı Sil durur.
- **Release derlemesi:** `project.yml` › `postGenCommand`, `Info-Magaza.plist` dosyasını yerel ağ izni olmadan üretir; sahte Firebase dosyası pakete girmez; `denetim/magaza.sh` gerçek dosya yoksa, proje `demo-` ise ya da kimlik tutmuyorsa derlemeyi durdurur. Demo modu ve emülatör adresi yalnız DEBUG'da derlenir. CI yalnız Debug derlediği için **Release derlemesi henüz hiç denenmedi**.

## 4. App Store engelleri

Kaynak: App Review Guidelines (son güncelleme 16 Ekim 2026), 2026-12-23'te okundu.

| Engel | Kural | Yapılacak |
|---|---|---|
| **Hesap silme** 🟡 | 5.1.1(v): "If your app supports account creation, you must also offer account deletion within the app." Pasife alma yetmez | **Yapıldı (Faz 5), sunucusuz:** kişi kendi belgesini ve giriş hesabını istemciden siler; Cloud Function ve Blaze gerekmez. Ön koşul: `firestore.rules` yayına alınmalı |
| **Demo hesap** | 2.1(a): giriş varsa demo hesap ve çalışan sunucu şart | Canlı projede ayrı "Apple İnceleme" şubesi; müdür ve garson hesapları, silme denemesi için bir garson daha; örnek çağrı (24 saatte listeden düşer). Adımlar `MAGAZA.md` §5. Şubede konum kontrolü kapalı olmalı: inceleyici izin verirse şube dışında sayılır ve vardiya açamaz. Uygulama içi demo modu yalnız Apple önceden onaylarsa olur |
| **Zorunlu izin** | 5.1.2(i) konum ve bildirim şart koşulamaz | Konumsuz vardiya yolu Faz 2'de yapıldı; bildirim reddedilince uygulama çalışmaya devam eder (Faz 2.5) |
| **Gizlilik beyanı** | App Store Connect'te etiket + uygulama ve mağazada politika bağlantısı (5.1.1(i)) | **Beyan: ad, kullanıcı kimliği, diğer kullanıcı içeriği, tam konum, diğer veri (vardiya/mola).** Hepsi kimliğe bağlı, amaç "App Functionality", izleme yok. Tam konum **[Kesin] gerekir**: müdürün kaydettiği koordinat kimliğiyle sunucuya yazılır; garsonun konumu cihazda kaldığı için sayılmaz. Kaynak ve gerekçe `MAGAZA.md` §3. FCM gelince cihaz kimliği eklenir. Politika sayfası iOS'u, hesap silmeyi ve kalan kayıtları anlatmalı |
| **Dağıtım türü** | aşağıda | **Öneri: Unlisted** |
| **Tek uygulama** | 4.3(a): aynı uygulamanın birden çok Bundle ID'si yasak | Müşteri başına ayrı uygulama çıkarma; tek uygulama, şube girişle ayrılır |
| **Ödeme** | 3.1.3(c): kurumlara doğrudan satılan hizmet uygulama dışında satılabilir | Uygulamada fiyat, satın alma, "abone ol" metni olmasın |
| **Üçüncü taraf girişi** | 4.8 | Kendi hesap sistemimiz: Apple ile Giriş şart değil |
| **Araç şartı** | 28 Nisan 2026'dan beri Xcode 26 / iOS 26 SDK | CI `macos-26` / Xcode 26 ile derliyor ✅ |
| **Şirket hesabı** | Kuruluş hesabı D-U-N-S ve tüzel kişilik ister; bireysel hesapta satıcı adı olarak kişi adı görünür. AB'de satış için DSA "trader" beyanı | **Karar: bireysel hesap** (firma henüz yok). Mağazada satıcı adı olarak kişinin adı görünür. Firma kurulunca hesap kuruluşa çevrilebilir ya da uygulama yeni hesaba aktarılabilir **[Muhtemel]** |

**Dağıtım türü karşılaştırması**

| Tür | Uygun mu | Neden |
|---|---|---|
| **Unlisted** | **Evet** | Mağaza aramasında çıkmaz, yalnız bağlantıyla kurulur; müşterinin ek kaydı gerekmez. Normal incelemeden geçer, ayrıca form doldurulur |
| Herkese açık | Olur | Aramada görünür; "hesabım yok" yorumları gelir. Unlisted reddedilirse geri dönüş |
| Custom App (Apple Business) | Hayır | Her restoranın Apple Business kaydı olması gerekir; onaydan sonra tür değiştirilemez |
| Enterprise Program | Hayır | 100+ çalışan, yalnız kendi personeliniz; müşteriye dağıtım yasak |
| TestFlight | Yalnız deneme | Sürüm 90 günde sona erer; kalıcı dağıtım değil |

## 5. Kararlar

Verildi (2026-12-24):

1. **Bundle ID: `com.qrmenuofficial.qrservis`.** Onaylandı. Firebase ve Apple kaydı bu kimlikle yapılır; kayıttan sonra değişmez.
2. **Çağrı bildirimini Cloud Function gönderir**, WordPress değil. Müşteri sitelerinde servis hesabı tutulmaz. Faz 2.5 Blaze'e bağlıdır (§2).
3. **Apple Developer hesabı bireysel açılır**; firma henüz yok (§4, "Şirket hesabı").
4. **Konumsuz vardiya:** izin reddedilirse vardiya yine açılır, `konumDogrulandi: false`; doğrulandıysa `true`; izin var ama şube dışındaysa engellenir (§2). Müdürde "Konum doğrulanmadı" gösterimi Faz 3; Android değişikliği §2'de not.

Bekliyor:

1. **Blaze planı ne zaman açılır?** Faz 2.5'in tek sert ön koşulu; o zamana kadar iOS sürümü yalnız ekranı açık telefonda işe yarar.
2. ~~Hesap silme yolu~~: verildi (2026-12-26), istemciden silme; §3 Faz 5.
3. **iPad 13 inç mağaza görüntüsü** mü, yalnız iPhone yayını mı (`MAGAZA.md` §8).

## 6. macOS dakika maliyeti

### Codemagic (şu an kullanılan)

Ücretsiz bütçe **ayda 250 dk, M2 makine**. Koşu yalnız elle başlatılır; push, PR ya da etiket hiçbir şey tetiklemez.

| Koşu | Süre | Sonuç |
|---|---|---|
| `7bfe68f`, 1. | 18 dk 30 sn | Yeşil |
| `7bfe68f`, 2. | 19 dk 27 sn | Yeşil |
| `f7c72cf` (Faz 3) | 28 dk 17 sn | Kırmızı: `testVardiyaVeSubeDinleyicileri`, beklenen değerde yeni `garsonUid`/`garsonAd` yoktu |
| `0e46140` (Faz 3) | 36 dk 52 sn | Yeşil; yavaş makine, derleme 8 dk 17 sn |
| `41921f8` (Faz 4) | bildirilmedi | Kırmızı: iPhone 182 geçti, 4 kırık (test4, 5, 10, 11; hepsi başlıkta `isHittable`); iPad 3/3 |
| `5c84343` (Faz 4) | 21 dk 41 sn | Kırmızı: iPhone 182 geçti, 4 kırık (test4, 5, 10, 11); iPad 3/3. (1) Başlık denetimi soldaki yazı yerine 1×1 yer tutucuyu buldu; `41921f8`in nedeni de büyük olasılıkla buydu. (2) test11: dolu slug alanına dokununca metnin tamamı seçildi, "2" ekleneceğine üstüne yazıldı ve şube "@2" oldu |
| `bae8c5c` (Faz 4) | 34 dk 5 sn | Kırmızı: iPhone 188 geçti, 1 kırık (test14); iPad 3/3. "Göster"e basınca API anahtarı erişilebilirlik ağacında göründü: test doğru, uygulama hatalıydı. Özellik kaldırıldı |

- `0e46140`dan sonra bu ay için yaklaşık 121 dk kalmıştı **[Tahmin]**; `5c84343` ve `bae8c5c` düşülünce yaklaşık 65 dk. `41921f8`in süresi bildirilmediği için bundan düşülmedi.
- `0e46140` için verilen 25 dk 30 sn – 27 dk tahmini tutmadı: makine yavaştı (derleme 8 dk 17 sn). Süre tahminleri iki kez üst üste düşük çıktı.
- Kısaltmalar: zaten ekranda olan öğe beklenmiyor; testler hazır `.xctestrun` ile koşuyor (dosya yoksa ya da birden çoksa `ci/test.sh` hatayla durur); konusu giriş olmayan demo testleri oturumu açık başlıyor (yalnız DEBUG derlemesi ve `-demoVeri` ile); admin akışı iPad'de yalnız ana ekranı görüntülüyor.
- 9. koşu atlandı. Sonraki koşu (1 Ocak, bütçe yenilenince) **[Tahmin]** 36–40 dk: son koşuya test14'ün kalan adımları, test15, 14 birim ve 4 emülatör testi eklenir. Yavaş makinede 45 dk görülebilir. Üst sınır (`max_build_duration`) 60 dk.

### GitHub Actions (Faz 1–2 geçmişi)

[Kesin] Depo özel. Fiyat: macOS 0,062 USD/dk, Linux 0,006 USD/dk (yaklaşık 10 kat). Her iş yukarı yuvarlanır. Aylık dahil kullanım: Free 12 USD, Pro 18 USD; Android iş akışlarıyla ortak.

Ölçülen (bu oturum, 9 koşu):

| Koşu | Süre | Ücretlenen | Tutar |
|---|---|---|---|
| Tam yeşil koşu (derleme + 60 test + 18 görüntü) | 12 dk 4 sn – 15 dk 10 sn | 13–16 dk | 0,81–0,99 USD |
| Derleme hatasında duran koşu | 4 dk 4 sn | 5 dk | 0,31 USD |
| **Oturumun toplamı** | | yaklaşık 97 dk | **yaklaşık 6,00 USD** |

Faz 2 (sınır 4 tam koşu; 2'si kullanıldı):

| Koşu | Süre | Tutar | Sonuç |
|---|---|---|---|
| 51488117477 (`e2da993`) | 17 dk 16 sn | ≈ 1,12 USD | Kırmızı: emülatör temizliği 499 (test düzeneği) |
| 51490943219 (`0a16de5`) | 18 dk 10 sn | ≈ 1,18 USD | Kırmızı: test şubesinin konumu boş yazılıyordu; mola şeridi hatası burada görüldü |
| 51494212917 (`1df5dd1`) | 0 | 0 | Başlamadı: GitHub ödeme/harcama sınırı |

Faz 2 ile tam koşu yaklaşık 18–19 dk, 1,1–1,2 USD oldu; aşağıdaki "ayda tam iOS koşusu" sayıları Faz 1 süresine göredir, artık yaklaşık 6 (Free) ve 11 (Pro).

| Aylık bütçe | Free (12 USD) | Pro (18 USD) |
|---|---|---|
| Android iş akışları (1–23 Aralık: 134 koşu, 754 dk; süre üst sınır) | ≈ 4,5 USD | ≈ 4,5 USD |
| iOS'a kalan | ≈ 7,5 USD | ≈ 13,5 USD |
| Ayda tam iOS koşusu | **≈ 8–9** | **≈ 15** |

[Muhtemel] Yoğun bir geliştirme ayında (30–40 koşu) aylık 25–40 USD çıkar; Free/Pro dahil kullanımı yetmez. Hesabın planını buradan göremedim. Hesaptaki diğer özel depolar da aynı bütçeyi yer.

Aldığım önlemler: yalnız `ios/**` değişince çalışır, `.md` değişikliği tetiklemez, yeni push eskisini iptal eder, Firebase paketleri önbellekte. Kota biterse ve ödeme sınırı 0 ise **Android derlemeleri de durur**: GitHub › Settings › Billing › Budgets kısmına bir sınır koyun.
