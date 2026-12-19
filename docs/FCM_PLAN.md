# Bildirimler: dataSync FGS → FCM geçiş planı

> **Durum (F8):** Fiş bildirimleri (yeni fiş / hazır fiş) **uygulandı** — gönderen Cloud Functions (aşağıda "F8"). Çağrı ve duyuru
> bildirimlerinin WP'den gönderimi (bu belgenin geri kalanı) hâlâ **UYGULANMADI**. Bu belgedeki "Cloud Function'a gerek yok"
> varsayımı F2'den beri geçersiz (Functions/Blaze var); çağrılar için WP planı yine de geçerli seçenek olarak duruyor.
> Çıkışta token silme (Android madde 3) F8'de **uygulandı**.

## Sorun
Android 15+ (targetSdk 35+) dataSync FGS 24 saatte toplam 6 saat çalışabiliyor. Restoran vardiyası bunu aşar.
Ara çözüm: süre dolunca servis temiz durur, "Sistem uyarıları" kanalına sesli uyarı düşer.
**6 saatten sonra, uygulama kapalıyken ne çağrı ne duyuru bildirimi geliyor.** Duyurular da etkileniyor:
bugün duyuru FCM'i gönderen kod yok (Android'de yok, qr-menu-suite'te yok, Cloud Function yok;
yalnızca `rest-create-user.php:248` `fcmToken`'ı boş başlatıyor). Bildirimleri bugün yalnızca FGS dinleyicisi gösteriyor.
Firebase Console'dan elle kampanya gönderilmiş olabilir; bilinmiyor.

## Karar: gönderim WordPress'te, sıfırdan yeni modül
- Yer: `qr-menu-suite/modules/_qmo-ortak/` altında yeni sınıf (ör. `class-qmo-fcm.php`).
- Kimlik: mevcut `QMO_Firestore` servis hesabı / JWT altyapısı yeniden kullanılır; scope'a
  `https://www.googleapis.com/auth/firebase.messaging` eklenir. Erişim token'ı transient'te ~55 dk önbelleklenir.
- API: FCM HTTP v1 `POST https://fcm.googleapis.com/v1/projects/{projectId}/messages:send`.
- Cloud Function'a gerek yok: calls ve announcements'ı kim yazıyor, bilinen tek sunucu yazarı WP.
  [Muhtemel] Android'in kendisi de duyuru oluşturuyor (müdür ekranı) → bkz. "Duyuru tetikleyicisi".

## Tetikleyiciler
| Olay | Nerede | Mesaj |
|---|---|---|
| Çağrı oluşturuldu | `class-qmo-firestore.php` ~376, `rest-order.php` ~668 | `type=call` |
| Çağrı durumu değişti (servis paneli) | WP durum yazımı | `type=call_update` |
| Duyuru oluşturuldu | WP'de duyuru yazımı (varsa) | `type=announcement` |

### Duyuru tetikleyicisi — ŞÜPHELİ
Duyuruları Android uygulaması (müdür/admin) doğrudan Firestore'a yazıyor [Kesin: `AppViewModel.sendAnnouncement`].
WP bu yazımı görmez. Seçenekler:
1. Android duyuruyu yazdıktan sonra WP'de kimlik doğrulamalı bir REST uç noktasını çağırır (`/qmo/v1/notify-announcement`,
   Firebase ID token doğrulaması ile) → WP gönderir. Altyapı eklemez.
2. Cloud Function `onCreate(announcements)` → yalnız bu iş için Functions/Blaze gerekir.
Öneri: 1. Uç nokta, ID token'daki uid'in `users` kaydında rol `admin|mudur` ve duyurunun `senderUid`'i olduğunu doğrulamalı.

## Hedef kitle
`users where branchId == X and rol in ['garson','mudur'] and aktif` → `fcmToken` (boş olanlar atlanır).
Duyuruda `targetType`'a göre: `all`/şube → şube personeli; `user` → `targetUserUid`'in token'ı; `branchId=='all'` → tüm aktif personel.
Topic kullanılmıyor: şube değişince abonelikten çıkış unutulursa bildirim yanlış şubeye gider.
ŞÜPHELİ: `aktif` alanının adı ve WP'nin users'ı branchId ile sorgulayıp sorgulayamadığı (indeks) doğrulanmalı.

## Mesaj biçimi (data-only, yüksek öncelik)
```json
{ "message": { "token": "...",
  "android": { "priority": "HIGH", "ttl": "300s", "collapse_key": "call_<callId>" },
  "data": { "type": "call", "callId": "...", "branchId": "...", "masaNo": "...", "tip": "garson|hesap|siparis", "itemCount": "3" } } }
```
- `call_update`: `{type, callId, branchId, durum}`; Android `bekliyor` dışı her durumda bildirimi kaldırır.
- `announcement`: `{type, announcementId, branchId, title, message, senderRole, targetType}`; TTL 24 saat.
- `notification` bloğu YOK: olsaydı uygulama arka plandayken sistem gösterir, özel ses ve iptal çalışmazdı.
- Tüm `data` değerleri string olmalı (FCM kuralı).

## Geçersiz token temizliği (ONAYLANDI)
Yanıt `404 UNREGISTERED` veya `400 INVALID_ARGUMENT` (token hatası) → WP `users/{uid}.fcmToken = ""` yazar
(yalnızca gönderdiği token hâlâ aynıysa; yarışta yeni token'ı silmemek için önce okuyup karşılaştırır).
Yeni alan eklenmez.

## Gönderim zamanlaması: `shutdown` hook + `fastcgi_finish_request()` (seçilen)
Gerekçe:
- `wp_schedule_single_event` WP-Cron'a bağlıdır: WP-Cron bir sonraki **sayfa ziyaretinde** çalışır; birçok sunucuda
  `DISABLE_WP_CRON` açık ve sistem cron'u dakikada bir (veya hiç) çalışır, loopback isteği engellenebilir.
  Gecikme dakikalar olabilir veya hiç çalışmayabilir → çağrı bildirimi için kabul edilemez.
- `shutdown` aynı istek içinde kesin çalışır. Önce `fastcgi_finish_request()` (PHP-FPM) ile yanıt müşteriye gönderilir,
  ardından FCM istekleri yapılır → müşteri beklemez.
- PHP-FPM yoksa (mod_php) `fastcgi_finish_request` olmaz: gönderim yine shutdown'da, ama kısa zaman aşımıyla
  (bağlantı 2 sn, toplam 3 sn) ve hedef sayısı küçük olduğu için gecikme sınırlı kalır.
- Yedek: shutdown'daki gönderim ağ hatası/5xx alırsa **o zaman** `wp_schedule_single_event(time()+30, …)` ile bir kez yeniden
  denenir (TTL dolmadıysa). Yani cron yalnızca yeniden deneme için, ana yol değil.
- Gönderim hatası çağrı oluşturmayı asla bozmaz (try/catch, log).

## Android değişiklikleri (Aşama 3 sonrası)
1. `MyFirebaseMessagingService.onMessageReceived` — bugün her mesajı duyuru sayıyor [Kesin]. `data["type"]`'a göre:
   - `call` → çağrı bildirimi (FGS'teki `showCallNotification` ortak yardımcıya taşınır, aynı ses/kanal/notification id).
   - `call_update` → `bekliyor` değilse bildirimi kaldır.
   - `announcement` → duyuru bildirimi.
   - type yok (Console kampanyası) → mevcut duyuru gösterimi (geriye uyum).
   - Bilinmeyen type → yok say (ileride eklenecek türler eski sürümde yanlış gösterilmesin).
2. Kendi branchId'si ile mesajın `branchId`'si uyuşmuyorsa göstermez (hesap değişimi sonrası eski token koruması).
3. **Çıkışta token silme (ONAYLANDI; F8'de UYGULANDI, herkes için, ≤3 sn/adım, başarısızsa çıkış sürer)**: `users/{uid}.fcmToken = ""` yaz, sonra `FirebaseMessaging.deleteToken()`, sonra signOut.
   Kural zaten `fcmToken` değişimine izin veriyor (`hasOnly(['fcmToken','passwordUpdatedAt'])`); emülatör testi eklenecek.
4. FGS ve FCM aynı anda açıkken çift bildirim yok: notification id `callId.hashCode()` ikisinde aynı.
5. FGS: FCM doğrulandıktan sonra kaldırılır veya "uygulama açıkken" moduna indirilir.

## Yayın sırası
1. Android: type ayrıştırmalı sürüm (FGS açık kalır). **Eski sürümler `type:call`'ı duyuru gibi gösterir**; WP gönderimi bu sürüm yaygınlaşmadan açılmamalı.
2. WP modülü ayarla kapalı gelir; tek şubede açılır, ölçülür.
3. Tüm şubeler; ardından FGS kaldırma kararı.

## Kapsam dışı
qr-menu-suite tarafı ayrı oturum/branch'te yapılacak. Bu repoda yalnızca Android tarafı.


---

## F8 — Fiş bildirimleri (UYGULANDI; deploy YOK; `ORDERS_ENABLED` arkasında)

Sorun: uygulama ön planda değilken mutfak/bar yeni fişi, garson/komi hazır fişi duymuyordu (F3.4 bilinen sınır).

### Gönderim (functions, europe-west1, `functions/src/ticketPush.ts`)
| Tetikleyici | Koşul | Alıcı |
|---|---|---|
| `onTicketCreated` (`tickets/{id}` oluşturuldu) | `durum == "yeni"`, istasyon `mutfak`/`bar` | `users where branchId == b && rol == istasyon`, `aktif != false`, `fcmToken` dolu |
| `onTicketUpdated` | önceki ≠ `hazir` → sonraki `hazir`; **`teslim→hazir` (teslimi geri alma) HARİÇ** | `olusturanUid` (users belgesi var, aktif, rol garson/müdür/admin, aynı şube; **WP numaralı kimliklerin belgesi yok → gönderim yok**) + şubenin komileri |

Müdüre yeni fiş bildirimi yok (panoyu izliyor). Aynı token birden çok kullanıcıdaysa tek mesaj.

**Mesaj** (yüksek öncelikli DATA; `notification` bloğu YOK; TTL 10 dk; collapse yok):
```json
{ "token": "...", "android": { "priority": "high", "ttl": 600000 },
  "data": { "type": "ticket_new|ticket_ready", "ticketId": "o1_mutfak", "branchId": "b1", "masaAd": "Bahçe 6",
            "istasyon": "mutfak", "ozet": "2× Lahmacun (Duble), 1× Ayran +1", "hedef": "rol:mutfak|rol:komi|uid:<uid>" } }
```
`ozet` ≤100 karakter, en çok 3 kalem. Kalem notu ve müşteri notu YAZILMAZ (kişisel veri yok). `hedef` alıcı kontrolü içindir.

**Geçersiz token:** `messaging/registration-token-not-registered` veya `messaging/invalid-registration-token` → o token'ı tutan her
kullanıcının `fcmToken = ""` (transaction; yalnızca belge hâlâ aynı token'ı tutuyorsa — yarışta yeni token silinmez). Diğer hatalar
(ör. `internal-error`) temizlemez. Gönderim hatası yakalanır/loglanır; fiş akışını bozmaz, tetikleyici yeniden denenmez.

**Maliyet [tahmin]:** yeni fiş = 1 sorgu (okuma = o şubede o roldeki kullanıcı sayısı; boşsa 1). Hazır = 1 belge okuması + 1 sorgu
(komi sayısı). `onTicketUpdated` her fiş güncellemesinde çalışır (hazırlanıyor/teslim/iptal…); hazır geçişi değilse okumadan döner
(yalnızca çağrı ücreti). Fiş başına kabaca 4–8 okuma. `users (branchId, rol)` eşitlik sorgusu birleşik indeks gerektirmez
(uygulamanın garson listesi aynı sorguyu bugün indekssiz kullanıyor); indeks eklenmedi.

### Uygulama
- `MyFirebaseMessagingService.onMessageReceived`: `type` `ticket_*` ise `TicketPush.decide`; değilse mevcut duyuru yolu (geriye uyum).
  Bilinmeyen `ticket_*` türü yok sayılır.
- **Gösterme koşulları (hepsi):** `ORDERS_ENABLED`; oturum açık; mesajın `branchId`'si = cihazdaki kullanıcının şubesi; `hedef`
  eşleşir (`rol:X` → rol X; `uid:X` → uid X) — ortak tablette eski token koruması; "Sipariş fişi sesleri" anahtarı açık; ön plan
  bastırması yok.
- **Ön plan bastırması:** uygulama ön planda (MainActivity onStart..onStop) **VE** o tür için uygulama içi ses kaynağı etkin
  (StationBoard → `ticket_new`; komi ekranı ve garson ana ekranı → `ticket_ready`). Ön planda ama başka ekrandaki kullanıcı
  (ör. Ayarlar) bildirimi yine alır.
- **Kanallar:** `orders_new` "Yeni fiş", `orders_ready` "Hazır fiş" — ayrı, `IMPORTANCE_HIGH`, varsayılan ses + titreşim. Kanal
  sesi oluşturulduktan sonra kullanıcıya aittir; uygulamanın anahtarı yalnızca gösterimi kontrol eder.
- **Dokununca:** `push_target` ek bilgisi → `station` / `komi` (personel ekranı sekme 0), `my_tickets` (garson: Siparişler →
  Siparişlerim). Müdür → ana ekran (hedef yok).
- **İzin:** mevcut giriş isteği + MainActivity banner'ı. İstasyon ve komi ekranında izin kapalıysa kalıcı kırmızı satır ("Ayarlar"
  düğmesi). İkinci sistem istemi yok.
- **Token:** girişte `getToken` → `users/{uid}.fcmToken`; `onNewToken` günceller (ikisi F8 öncesinden). **Çıkış (herkes için,
  bayrak arkasında değil):** `fcmToken = ""` → `deleteToken()` (her biri ≤3 sn, hata/zaman aşımı loglanır, çıkış sürer) → yerel
  tercihler (rol/şube dahil) → `signOut` (bu arada başka kullanıcı girdiyse onun oturumu kapatılmaz).

### Kurallar
`users/{uid}` kendi belgesinde `changedKeys().hasOnly(['fcmToken','passwordUpdatedAt'])` — gerçek kurallar ve taslakta mevcut; değişiklik
yok. Testler: kendi token'ını yazar/boşaltır (garson, mutfak, bar, komi, pasif kullanıcı); başkasınınkini, `rol`/`branchId`/`aktif` ile
birlikte yazamaz; oturumsuz yazamaz.

### Çağrı bildirimleriyle çakışma
Yok: çağrıları bugün FGS gösteriyor (FCM ile gönderim yok). Fiş bildirimlerinin etiketi `ticketId`, çağrılarınki `callId.hashCode()`
kimliği — ayrı.

### Yayın sırası
1. Uygulama (bu sürüm). **Eski sürümler `type:ticket_*` mesajını "Müdür Duyurusu" olarak gösterir** (eski `onMessageReceived` her mesajı
   duyuru sayar). Mutfak/bar/komi rolleri yalnız yeni sürümlerde; risk eski sürümdeki garsonun hazır mesajı.
2. Functions deploy (`onTicketCreated`, `onTicketUpdated`).

### Bilinen sınırlar
- Kullanıcı başına TEK token: aynı hesap iki cihazda açıksa son giriş yapan cihaz alır.
- Anahtarı kapalı kullanıcıya giden yüksek öncelikli mesajlar bildirim üretmez; Android ileride bu uygulamanın yüksek öncelikli
  mesajlarını düşük önceliğe indirebilir [muhtemel].
- Cihaz/OEM pil kısıtlamaları (uygulamayı "zorla durdur", agresif pil yöneticileri) data mesajını engelleyebilir; doğrulanamadı.
- Cihazda doğrulanmadı: kilitli tablette ses, dokunma yönlendirmesi, kanal ayarları.
