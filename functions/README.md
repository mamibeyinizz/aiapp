# QR Servis Cloud Functions: WP site uçları

Bu belge, WP sitelerinin servis hesabı kullanmadan çağrı oluşturup durum okuması için eklenen uçları anlatır (Faz B1). Uçlar `createCall` ve `callStatus`. Ortak imza kuralları `createQrOrder`, `syncMenu` ve `menuStatus` için de geçerli. Bölge: `europe-west1`.

## İmza (tüm site uçları)

- Başlık: `X-QRS-Signature: t=<unix saniye>,v1=<hex HMAC-SHA256(siteKey, "<t>.<ham gövde>")>`
- Saat farkı en fazla ±5 dk olabilir. Karşılaştırma sabit zamanlıdır.
- İmzalanan dizgi, gönderilen ham gövdenin **bayt bayt aynısıdır**. JSON'u imzaladıktan sonra yeniden kodlamayın.
- `siteKey` şube başına türetilir ve WP'ye yalnızca kendi şubesinin anahtarı verilir:
  - `createQrOrder`, `createCall`, `callStatus` → `HMAC-SHA256(QR_ORDER_SECRET, "qr:" + branchId [+ ":e" + epoch])`
  - `syncMenu`, `menuStatus` → aynı biçim, `"menu:"` önekiyle (`MENU_SYNC_SECRET`)
- Anahtarı üretmek için: `node scripts/derive-site-key/derive-site-key.mjs qr <branchId> [--epoch=N]`. Ana sır yalnızca ortam değişkeninden okunur.

### Anahtar dönemi (`branches/{id}.keyEpoch`)

| keyEpoch | Kabul edilen anahtar |
|---|---|
| yok veya `0` | `"qr:"+branchId`. Bugünkü anahtarla **birebir aynıdır**; sitelerde değişiklik gerekmez. |
| `N ≥ 1` | `"qr:"+branchId+":eN"` |
| `N ≥ 1` ve `keyEpochOncekiBitis` (Timestamp) gelecekte | `N` ve `N-1` (geçiş penceresi) |
| tam sayı değil veya negatif | 500 döner (yapılandırma hatası; sessizce 0 sayılmaz) |

- keyEpoch'u `createQrOrder`, `createCall` ve `callStatus` uygular.
- `syncMenu` ve `menuStatus` B1'de yalnızca epoch 0 anahtarını kabul eder (bkz. "Bilinen sınırlar").
- keyEpoch'u artıran fonksiyon henüz yok (B2'de yazılacak).

### Doğrulama sırası (maliyet sırası)

1. Yöntem, gövde boyutu, JSON ve `branchId` kontrolü.
2. Başlık biçimi ve ±5 dk penceresi. Bu adımda Firestore okuması yapılmaz.
3. IP başına hız sınırı (bellekte tutulur, Firestore okuması yapılmaz).
4. Şube belgesi okunur (`keyEpoch`).
5. HMAC karşılaştırması.

İmzasız, biçimsiz ya da süresi dolmuş istek Firestore okuması tetiklemez. Şube belgesi yoksa 401 döner; 404 dönülmez, böylece şubenin var olup olmadığı sızmaz.

## `POST createCall`

**İstek:** `Content-Type: application/json`, gövde en fazla **2048 bayt**. Bilinmeyen alan gönderilirse 400 döner.

| Alan | Zorunlu | Kural |
|---|---|---|
| `branchId` | evet | `^[A-Za-z0-9_-]{1,128}$` |
| `masaNo` **veya** `masaSlug` | biri | WP masa slug'ı `^[a-z0-9-]{1,64}$`; ≥0 tam sayı da olur (metne çevrilir). İkisi birlikte gönderilirse 400. |
| `tip` | evet | `"garson"` veya `"hesap"` |
| `odemeYontemi` | hayır | Yalnızca `tip:"hesap"` ile: `"nakit"`, `"kart"` veya `"diger"` |
| `istemciKimligi` | evet | `^[A-Za-z0-9_-]{8,64}$`. Her çağrı **denemesinde** üretilir, yeniden denemede **aynı** değer gönderilir. |

**Yanıt 200:** `{"id": "<calls belge kimliği>", "yeni": true|false}`

- **Aynı `istemciKimligi` (idempotent yeniden deneme):** aynı `id` döner, `yeni:false`. Çağrı onaylanmış olsa bile bu geçerlidir.
- **Aynı şube + masa + tip için bekleyen çağrı varsa** ve 2 saatten yeniyse, yeni belge yazılmaz; o çağrının `id`'si `yeni:false` ile döner. Bu kontrol sunucuda, tek transaction içinde yapılır. Eşzamanlı istekler tek belgeye iner, farklı cihazlardan gelen istekler de buna dahildir.
- Bekleyen çağrı onaylanınca ya da 2 saat geçince yeni çağrı yazılır.

## `POST callStatus`

**İstek:** gövde en fazla **1024 bayt**: `{"branchId": "...", "callId": "..."}`. `callId` deseni: `^[A-Za-z0-9_-]{1,128}$`.

**Yanıt 200:**

- `{"durum": "bekliyor|onaylandi|hazirlaniyor|serviste|tamamlandi|iptal", "tip": "garson|hesap|siparis", "guncellenme": "<ISO-8601>"}`
  - `guncellenme`, belgenin Firestore'daki son yazım zamanıdır.
- Belge yoksa **veya başka şubeye aitse**: `{"durum": "yok"}`. İki durum birbirinden ayırt edilmez.

Başka hiçbir alan dönmez.

## Hata kodları (iki uç)

| Kod | Ne zaman | Gövde |
|---|---|---|
| 400 | JSON değil, `branchId` eksik, bilinmeyen alan, alan kuralı ihlali | `{"ok":false,"hata":"…"}` |
| 401 | İmza yok, biçimsiz, süresi dolmuş, yanlış; şube yok; sunucu sırrı tanımsız | `{"ok":false,"hata":"…"}` |
| 405 | POST dışında bir yöntem | |
| 409 | `createCall`: `kod:"sube-pasif"` (şube `aktif:false`) veya `kod:"farkli-icerik"` (aynı istemciKimligi farklı içerikle) | |
| 413 | Gövde sınırı aşıldı | |
| 429 | IP (imzadan önce) veya şube (imzadan sonra) hız sınırı | Bir dakika sonra yeniden deneyin |
| 500 | Geçersiz `keyEpoch` ya da beklenmeyen hata | Yeniden deneme: aynı `istemciKimligi` ile güvenlidir |

## Örnek imza (SAHTE anahtar)

```text
siteKey = SAHTE-0123456789abcdef-ornek-anahtar
t       = 1800000000
gövde   = {"branchId":"sube-ornek","masaNo":"bahce-6","tip":"garson","istemciKimligi":"wp-7f3a9c21e0"}
başlık  = t=1800000000,v1=1678b438a3f9e0901b2f66ab5dc110eb270d7cc44e7488d4eb686c31b34a644f
```

PHP (WP):

```php
$body = wp_json_encode([
  'branchId' => $branchId, 'masaNo' => $slug, 'tip' => 'garson', 'istemciKimligi' => $istemciKimligi,
]);
$t = time();
$sig = 't=' . $t . ',v1=' . hash_hmac('sha256', $t . '.' . $body, $siteKey);
$r = wp_remote_post($url, [
  'headers' => ['Content-Type' => 'application/json', 'X-QRS-Signature' => $sig],
  'body' => $body,   // imzalanan dizginin AYNISI
  'timeout' => 10,
]);
```

Node:

```js
const sig = `t=${t},v1=${createHmac("sha256", siteKey).update(`${t}.${body}`).digest("hex")}`;
```

`siteKey`'i loglamayın ve tarayıcıya göndermeyin. Bu uçlar sunucudan sunucuya çağrılır ve CORS kapalıdır.

## Fonksiyon ayarları

| Fonksiyon | maxInstances | Bellek / süre | Not |
|---|---|---|---|
| `createCall` | 10 | 256MiB / 15 sn | IP sınırı 600/dk (imza öncesi), şube sınırı 120/dk (sayaçlar örnek başına) |
| `callStatus` | 10 | 256MiB / 15 sn | IP sınırı 600/dk, şube sınırı 600/dk (müşteri sayfası durum yoklaması) |

## Bilinen sınırlar

- **Menü uçlarında epoch yok:** `syncMenu` ve `menuStatus` B1'de keyEpoch uygulamaz, yalnızca epoch 0 anahtarını kabul eder. Sebep: `menuStatus`'un "geçerli istekte tek okuma, imza hatasında hiç okuma yok" sözleşmesi, ki mevcut testler bunu doğrular. Epoch'u bu uçlara taşımak, şube başına bellek içi önbellek gerektirir; bu iş B2'de anahtar döndürme fonksiyonuyla birlikte yapılmalıdır. O zamana kadar keyEpoch elle artırılırsa menü anahtarı **değişmez**.
- **Hız sınırları örnek başınadır:** sınırlar bellekte tutulur; gerçek tavan `maxInstances × sınır`'dır. IP için `req.ip` kullanılır. Cloud Run'ın vekil sunucu arkasında bu değerin gerçek istemci IP'si olup olmadığı canlıda doğrulanmadı. Değer vekil sunucunun IP'siyse sınır, örnek başına genel bir tavana dönüşür.
- **Eski çağrılarla tekilleştirme yok:** tekilleştirme kilidi (`call_dedup/{branchId}__{masa}__{tip}`) yalnızca `createCall` ile yazılan çağrıları bilir. WP'nin geçiş döneminde doğrudan yazdığı çağrılarla tekilleştirme yapılmaz.
- **Masa doğrulanmıyor:** `masaNo`'nun `tables` koleksiyonunda bulunup bulunmadığı kontrol edilmez, yalnızca desen doğrulanır. Masa senkronu bütün sitelerde çalışmadan zorunlu kılınmamalıdır.
- **`call_dedup` için kural yok:** koleksiyonun Firestore kuralı olmadığından istemci erişimi varsayılan olarak kapalıdır. Yalnızca Admin SDK erişir.
