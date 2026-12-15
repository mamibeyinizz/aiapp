# Çağrı bildirimleri: dataSync FGS → FCM geçiş planı (UYGULANMADI)

## Sorun
Android 15+ (targetSdk 35+) dataSync FGS 24 saatte toplam 6 saat. Restoran vardiyası bunu aşar.
Ara çözüm (commit "onTimeout ile temiz durdurma"): süre dolunca servis durur, kullanıcı bildirim alır.
Yani **bugün 6 saatten sonra uygulama kapalıyken çağrı bildirimi gelmiyor**.

## Karar: tetikleyici WordPress'te (Cloud Function değil)
| | WordPress (önerilen) | Cloud Function (onCreate calls) |
|---|---|---|
| Çağrıyı kim oluşturuyor | WP, Admin SDK ile (`class-qmo-firestore.php` ~376, `rest-order.php` ~668) | aynı |
| Ek altyapı | yok; aynı servis hesabıyla FCM HTTP v1 | Blaze planı + Functions deploy + ayrı izleme |
| Gecikme | çağrı yazıldıktan hemen sonra | +soğuk başlatma (sn'ler) |
| Risk | WP isteği FCM'i beklerse müşteri tarafı yavaşlar → yazımdan **sonra**, zaman aşımı kısa (≤3 sn), hata çağrıyı bozmasın | Android dışı bir yazım yolu eklenirse de çalışır |
[Muhtemel] WP tek yazım yolu olduğu sürece WP daha basit. Başka bir istemci calls yazmaya başlarsa Cloud Function'a taşınmalı.

## Hedef kitle
Şubenin aktif garson/müdürleri: `users where branchId == X and rol in [garson, mudur] and aktif`
→ `fcmToken`. N küçük (şube başına onlarca) → token başına tek istek ya da topic.
- **Seçenek A – token listesi** (önerilen): WP users'ı okur, her token'a gönderir. Geçersiz token (404/UNREGISTERED) yanıtında WP `fcmToken`'ı silebilir — bu bir şema yazımıdır, onayına tabi.
- Seçenek B – topic `branch_<id>`: istemci giriş/çıkışta subscribe/unsubscribe eder; şube değişiminde unsubscribe unutulursa yanlış şubeye bildirim → güvenlik riski. Önermiyorum.

## Mesaj biçimi (data-only, high priority)
```json
{ "message": { "token": "...", "android": { "priority": "HIGH", "ttl": "300s" },
  "data": { "type": "call", "callId": "...", "branchId": "...", "masaNo": "...", "tip": "garson|hesap|siparis", "itemCount": "3" } } }
```
- `notification` bloğu YOK: aksi halde uygulama arka plandayken sistem gösterir, özel ses/titreşim ve iptal çalışmaz.
- Durum değişince (onaylandi/hazirlaniyor/…/iptal) `{type: "call_cancel", callId}` gönderilir → diğer cihazlardaki bildirim kalkar.
- TTL 300 sn: eski çağrı saatler sonra çalmasın.

## Android değişiklikleri
1. `MyFirebaseMessagingService.onMessageReceived`: **bugün her mesajı duyuru sayıyor** [Kesin]. `data.type` ile ayrıştır: `call` → mevcut `showCallNotification` mantığı (ortak yardımcıya taşınır), `call_cancel` → iptal, diğer/yok → duyuru (geriye uyum).
2. `onNewToken` zaten `users.fcmToken` yazıyor; kural izin veriyor (`hasOnly(['fcmToken','passwordUpdatedAt'])`). Değişiklik yok.
3. Çıkışta `fcmToken` silinmeli (yoksa çıkış yapmış cihaz bildirim alır) — kurala `fcmToken` silme zaten dahil mi emülatörde test edilecek.
4. FGS: FCM yayına girince kaldırılır (veya ayarlarda "uygulama açıkken canlı dinleme" olarak tutulur). İki yol birden açıkken çift bildirim olmaması için `callId` bazlı notification id zaten tekil.
5. POST_NOTIFICATIONS kalıcı reddedildiyse uyarı (Aşama 3 adayı) FCM ile daha kritik hale gelir.

## WordPress değişiklikleri (qr-menu-suite)
- Çağrı oluşturma (2 nokta) sonrası `qmo_send_call_push($branchId, $callId, ...)`; durum değişimi sonrası `call_cancel`.
- FCM HTTP v1: mevcut servis hesabıyla OAuth token (`https://www.googleapis.com/auth/firebase.messaging`), önbellekle (~55 dk).
- Gönderim yanıt beklemesin: `wp_remote_post(... 'blocking' => false)` ya da `shutdown` hook / Action Scheduler.

## Yayın sırası
1. Android: type ayrıştırmalı sürüm (FGS hâlâ açık). Eski sürümler `type:call` mesajını duyuru gibi gösterir → **WP gönderimini Android sürümü yaygınlaşmadan açma** ya da `minAppVersion` kontrolü.
2. WP: gönderim bayrakla (ayar) açılır, önce tek şubede.
3. Ölçüm sonrası FGS kaldırılır.

## Açık sorular
- ŞÜPHELİ: Duyuru FCM'lerini bugün kim gönderiyor? Android'de gönderen kod yok; WP mi?
- `aktif` alan adı ve kullanıcı sorgusu WP'de mevcut mu?
