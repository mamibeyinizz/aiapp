# QR Servis Cloud Functions: WP site uçları

Bu belge, WP sitelerinin servis hesabı kullanmadan çağrı oluşturup durum okuması için eklenen uçları (Faz B1: `createCall`, `callStatus`) ve sitenin anahtarını tek kullanımlık kodla almasını (Faz B2: `pairSite`; uygulama tarafı `createPairingCode`, `rotateSiteKey`) anlatır. Ortak imza kuralları `createQrOrder`, `syncMenu` ve `menuStatus` için de geçerli. Bölge: `europe-west1`.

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

- keyEpoch'u beş uç da uygular. `createQrOrder`, `createCall`, `callStatus` şube belgesini her istekte okur.
- `syncMenu` ve `menuStatus` (B2) dönemi **örnek başına 60 sn bellek önbelleğinden** alır: isabette ek okuma yok; ıskada
  şube belgesi tek okuma. İmza önbellekteki dönemlerle tutmazsa ve kayıt ≥10 sn eskiyse bir kez tazelenir (yeni anahtar
  60 sn beklemesin). Bkz. "Bilinen sınırlar".
- keyEpoch'u yalnız `rotateSiteKey` artırır (istemci kuralları bu alanları kapatır; taslak kurallar).

### Doğrulama sırası (maliyet sırası)

1. Yöntem, gövde boyutu, JSON ve `branchId` kontrolü.
2. Başlık biçimi ve ±5 dk penceresi. Bu adımda Firestore okuması yapılmaz.
3. IP başına hız sınırı (bellekte tutulur, Firestore okuması yapılmaz).
4. Şube belgesi okunur (`keyEpoch`). Menü uçlarında önbellek isabetinde okunmaz.
5. HMAC karşılaştırması.

`menuStatus` okuma sayısı (B2): önbellek isabeti → 1 (meta; meta yoksa şube varlığı önbellekten). Iska → 2 (şube + meta).
Eskiden meta yokken yapılan ikinci okuma (şube varlığı) bu okumayla birleşti. Iskada geçersiz imza 1 okuma yapar (dönem
bilinmeden doğrulanamaz); menü uçlarının önüne bu yüzden IP sınırı (600/dk, örnek başına, çağrı uçlarından ayrı) eklendi.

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

Sipariş çağrıları (`tip: "siparis"`, `createQrOrder`'ın yazdığı `qr_…_c` kimlikleri dahil) için de aynı üç alan döner;
müşteri ekranı sipariş durumunu buradan okur.

## `POST createQrOrder` (C1b: çağrıyı sunucu yazar)

İmza `qrSiteKey` ile. Gövde (kalem sınırları: 1-40 kalem, adet 1-50, not ≤140):

| Alan | Zorunlu | Not |
|---|---|---|
| `branchId` | evet | |
| `wpOrderId` | evet | `[A-Za-z0-9-]{1,64}` (alt çizgi yok). İdempotency anahtarı. |
| `tableId` veya `masaNo` | biri | `masaNo` = WP masa slug'ı (`bahce-6`) ya da elle masada `masaNo`. İkisi birden gelirse (yalnız callId'siz yolda) tutarlı olmalı, yoksa 400. |
| `items[]` | evet | `{itemId, adet, birimFiyatKurus, porsiyonId?, ekstraIdler?, not?, notTr?}`. `notTr` ≤280, yalnız callId'siz yolda okunur. |
| `musteriNotu` | hayır | ≤300 |
| `callId` | **hayır** | Varsa: WP çağrıyı kendisi yazmıştır, davranış eskisiyle birebir. Yoksa: çağrıyı fonksiyon yazar. |
| `notDili` | hayır | Yalnız callId'siz yolda. `^[a-z]{2,3}(-[A-Za-z]{2,4})?$`, yoksa `"tr"`. |

**callId yoksa** fonksiyon `orders/{qr_<branchId>_<wpOrderId>}` ile **aynı transaction'da** `calls/{qr_<branchId>_<wpOrderId>_c}`
yazar (128 karakteri aşarsa `qr_<sha256 40 hex>_c`). Kimlik deterministiktir: tekrar denemede ikinci çağrı oluşmaz.
Çağrı belgesi (WP'nin bugün yazdığıyla birebir + `kaynak`):

| Alan | Değer | Kaynak |
|---|---|---|
| `branchId` | gövde | |
| `masaNo` | masa kaydının `masaNo`'su (WP masalarında slug); kayıtta yoksa gövdedeki `masaNo` | sunucu |
| `tip` / `durum` | `"siparis"` / `"bekliyor"` | sabit |
| `onaylayanUid` / `onaylayanAd` | `""` / `""` | sabit |
| `notDili` | gövde ya da `"tr"` | |
| `items[].urunAdi` | menü adı + ` (porsiyon)` + ` + ekstra, …` | **menü** |
| `items[].adet` | gövde (tam sayı) | |
| `items[].notOrijinal` | gövdedeki `not` (kontrol karakterleri temizlenir) | |
| `items[].notTr` | gövdedeki `notTr`, yoksa `notOrijinal` | |
| `items[].ceviri_hata` | `false` | sabit |
| `items[].birimFiyat` | menü birim fiyatı (porsiyon + ekstralar) / 100, TL | **menü** |
| `createdAt` | sunucu zamanı | |
| `kaynak` | `"site"` | sabit |

**Yanıt 200** (iki yolda da `callId` eklendi):

```json
{"ok": true, "orderId": "qr_ornekSube01_wp-1042", "callId": "qr_ornekSube01_wp-1042_c", "tekrar": false,
 "durum": "onay_bekliyor", "araToplamKurus": 67000, "uyarilar": [], "fiyatFarkUyari": false}
```

Örnek istek (SAHTE değerler; imza başlığı "Örnek imza" bölümündeki gibi):

```json
{"branchId": "ornekSube01", "wpOrderId": "wp-1042", "masaNo": "bahce-6", "notDili": "en",
 "items": [{"itemId": "kofte", "adet": 2, "birimFiyatKurus": 32000, "not": "no onion", "notTr": "soğansız"},
           {"itemId": "cay", "adet": 1, "birimFiyatKurus": 3000}]}
```

Hatalar (`{"ok": false, "hata": "<Türkçe>", "kod"?}`): 400 gövde/alan (`masaNo` tutarsız ya da belirlenemedi dahil),
401 imza, 404 şube/masa/pasif masa, 405, 409 `kod: "akis-kapali"` (şubede `siparisAkisi != "uygulama"`; **hiçbir belge
yazılmaz**), 409 `kod: "farkli-icerik"` (aynı `wpOrderId`, farklı içerik; yol değişimi de farklı içeriktir), 422
`kod: "yonlendirilemeyen-urun"`, 429 oran sınırı. Aynı içerikli tekrar → 200 `tekrar: true`, aynı `orderId` + `callId`.

Onay zinciri değişmedi: garson çağrıyı onaylayınca `onQrCallUpdated` fişleri oluşturur, iptal edince sipariş iptal olur.

## Hata kodları (createCall, callStatus)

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

## `POST pairSite` (WP eklentisi, kimliksiz; Faz C bunu kullanır)

Akış: admin uygulamada "Siteyi bağla" → `createPairingCode` 8 karakterlik kod verir (15 dk, tek kullanımlık; Crockford
base32: `0-9 A-Z`, `I L O U` yok) → yönetici kodu eklentiye girer → eklenti **sunucudan** `pairSite` çağırır → yanıttaki
anahtarları WP seçeneklerinde saklar (tarayıcıya ya da loga yazmaz).

- Adres: `https://europe-west1-<projectId>.cloudfunctions.net/pairSite`
- Yalnız `POST`, `Content-Type: application/json`, gövde ≤ 1024 bayt, imza YOK (kodun kendisi kimlik belgesidir). CORS kapalı.
- Gövde:
  - `kod` (zorunlu): `"AB3D-EF7H"`, `"ab3def7h"` de kabul (büyük harfe çevrilir, tire/boşluk atılır, `O→0`, `I/L→1`).
  - `siteUrl` (zorunlu): `https://`, en çok 200 karakter, kullanıcı adı/şifre içermez. Sorgu/parça atılır, sondaki `/` kırpılır.
  - `eklentiSurumu` (isteğe bağlı): `[0-9A-Za-z.+-]{1,32}`.
- Başarıda (200) kod tüketilir (`used=true`), `branches/{id}.siteUrl` ve `sonEslesme` güncellenir.

Örnek (SAHTE değerler):

```http
POST /pairSite
Content-Type: application/json

{"kod":"AB3D-EF7H","siteUrl":"https://lokanta.example","eklentiSurumu":"1.4.0"}
```

```json
{
  "ok": true,
  "projectId": "ornek-proje",
  "branchId": "ornekSube01",
  "epoch": 1,
  "qrSiteKey": "SAHTE-qr-0123456789abcdef0123456789abcdef0123456789abcdef01234567",
  "menuSiteKey": "SAHTE-menu-0123456789abcdef0123456789abcdef0123456789abcdef0123",
  "uclar": {
    "createCall": "https://europe-west1-ornek-proje.cloudfunctions.net/createCall",
    "callStatus": "https://europe-west1-ornek-proje.cloudfunctions.net/callStatus",
    "createQrOrder": "https://europe-west1-ornek-proje.cloudfunctions.net/createQrOrder",
    "syncMenu": "https://europe-west1-ornek-proje.cloudfunctions.net/syncMenu",
    "menuStatus": "https://europe-west1-ornek-proje.cloudfunctions.net/menuStatus"
  }
}
```

Gerçek anahtarlar 64 karakter küçük harf hex'tir. `qrSiteKey` → `createQrOrder`/`createCall`/`callStatus`, `menuSiteKey` →
`syncMenu`/`menuStatus` imzası. `epoch` bilgi amaçlıdır; anahtar zaten o döneme göre türetilmiştir. Yanıtta
`Cache-Control: no-store` vardır.

Hata kodları (`{"ok": false, "hata": "<kod>", "mesaj": "<Türkçe>"}`):

| HTTP | `hata` | Anlam | Kodu tüketir mi / kilit sayacı |
|---|---|---|---|
| 401 | `gecersiz-kod` | Kod yok, kullanılmış, süresi dolmuş, biçimsiz ya da şubesi silinmiş. **Hepsi aynı gövde**; ayırt edilmez. | Hayır / **evet** |
| 429 | `cok-fazla-deneme` | Bu IP 15 dk içinde 10 hatalı kod denedi; 15 dk kilit. Kilitliyken geçerli kod da reddedilir. | Hayır / — |
| 429 | `cok-fazla-istek` | IP başına 20 istek/dk aşıldı. | Hayır / hayır |
| 400 | `govde-gecersiz`, `site-adresi-gecersiz`, `eklenti-surumu-gecersiz` | Gövde/alan hatası (kod kontrolünden önce). | Hayır / hayır |
| 405 | `yalnizca-post` | | Hayır / hayır |
| 413 | `govde-cok-buyuk` | > 1024 bayt | Hayır / hayır |
| 500 | `sunucu-yapilandirilmamis`, `sunucu-hatasi` | Sır/proje eksik ya da beklenmeyen hata. Tekrar deneyin. | Hayır / hayır |

Eklenti 401'de kullanıcıya "Kod geçersiz veya süresi dolmuş; uygulamadan yeni kod alın" demelidir.

### Uygulama tarafı (callable, yalnız admin; Faz D'de "sahip")

- `createPairingCode {branchId}` → `{success, branchId, kod, expiresAt, gecerlilikSn: 900, uyari?: "zaten-bagli", bagliSite?}`.
  Kod yalnız bu yanıtta döner; `pairings/{sha256(kod)}` = `{branchId, expiresAt, used:false, createdBy, createdAt}` saklanır.
  Aynı şubenin kullanılmamış eski kodları silinir. `uyari`: yeni kodla bağlanan site eklenir, eski site bağlı kalır; koparmak
  için `rotateSiteKey {hemen:true}`.
- `rotateSiteKey {branchId, hemen?: false}` → `{success, branchId, epoch, oncekiGecerliBitis: ISO | null}`. Yeni anahtar
  **dönmez**; site yeniden eşleştirilir. `hemen=false`: önceki dönem 24 sa geçerli. `hemen=true`: önceki dönem anında geçersiz.
- İkisi de `rate_limits/site_{uid}` ile 10 dk'da 20 işlemle sınırlı. Olaylar: `siteAnahtarOlaylari/{oto}` =
  `{branchId, olay, epoch, yapanUid, zaman}` (`kod-olusturuldu`, `anahtar-yenilendi-24s|hemen`, `eslesme-basarili|basarisiz`
  + `neden`, `siteUrl`). Kod, kodun özeti ve anahtar bu kayıtlara yazılmaz.

## Fonksiyon ayarları

| Fonksiyon | maxInstances | Bellek / süre | Not |
|---|---|---|---|
| `createCall` | 10 | 256MiB / 15 sn | IP sınırı 600/dk (imza öncesi), şube sınırı 120/dk (sayaçlar örnek başına) |
| `callStatus` | 10 | 256MiB / 15 sn | IP sınırı 600/dk, şube sınırı 600/dk (müşteri sayfası durum yoklaması) |
| `pairSite` | 5 | 256MiB / 15 sn | IP 20/dk + 10 hatada 15 dk kilit (örnek başına); sırlar: QR_ORDER_SECRET + MENU_SYNC_SECRET |
| `createPairingCode`, `rotateSiteKey` | 5 | 256MiB / 30 sn | callable, yalnız admin |
| `syncMenu`, `menuStatus` | 5 | 256MiB / 120 / 30 sn | B2: keyEpoch önbelleği 60 sn + IP sınırı 600/dk |

## Bilinen sınırlar

- **Menü uçlarında dönem önbelleği (≤60 sn):** anahtar yenilendikten sonra eski dönem, önbelleği dolu örneklerde en çok
  60 sn daha kabul edilebilir (`hemen=true` dahil). Yalnız menü uçları için; çağrı/sipariş uçları her istekte okur.
  24 sa geçiş penceresi yanında önemsiz; anlık kopuş gerekiyorsa menü uçlarında 60 sn hesaba katılmalı.
- **Menü uçlarında ıskada geçersiz imza 1 okuma yapar** (eskiden 0). IP sınırı ve önbellek bunu sınırlar; çok sayıda farklı
  sahte `branchId` ile her istek bir okuma maliyetidir (IP başına 600/dk × örnek).
- **pairSite kilidi örnek başınadır:** 10 hata/15 dk sayacı bellektedir; gerçek tavan `5 örnek × 10` deneme/15 dk/IP.
  40 bit kod uzayında (≈10¹²) 15 dk ömür için yeterli; dağıtık (çok IP'li) deneme yine de IP başına sınırlanır, küresel değil.
- **Kod özeti tuzsuz sha256:** `pairings` belgesi okunabilse 40 bit kod kaba kuvvetle bulunabilir; belge istemcilere kapalı
  ve 15 dk ömürlüdür. `pairings.expiresAt` için Firestore TTL politikası önerilir (kullanılmış kayıtlar birikir).
- **Eşzamanlı iki `createPairingCode`** aynı şube için nadiren iki geçerli kod bırakabilir (sorgu kilidi yok); ikisi de 15 dk'da biter.
- **Hız sınırları örnek başınadır:** sınırlar bellekte tutulur; gerçek tavan `maxInstances × sınır`'dır. IP için `req.ip` kullanılır. Cloud Run'ın vekil sunucu arkasında bu değerin gerçek istemci IP'si olup olmadığı canlıda doğrulanmadı. Değer vekil sunucunun IP'siyse sınır, örnek başına genel bir tavana dönüşür.
- **Eski çağrılarla tekilleştirme yok:** tekilleştirme kilidi (`call_dedup/{branchId}__{masa}__{tip}`) yalnızca `createCall` ile yazılan çağrıları bilir. WP'nin geçiş döneminde doğrudan yazdığı çağrılarla tekilleştirme yapılmaz.
- **Masa doğrulanmıyor:** `masaNo`'nun `tables` koleksiyonunda bulunup bulunmadığı kontrol edilmez, yalnızca desen doğrulanır. Masa senkronu bütün sitelerde çalışmadan zorunlu kılınmamalıdır.
- **createQrOrder çağrısında `birimFiyat` menüden, sipariş fiyatı WP'den:** kampanyalı üründe garsonun gördüğü çağrı fiyatı
  ile hesap (`orders.kalemler[].fiyatKurus`, WP'nin imzalı fiyatı) farklı olabilir. Android `birimFiyat` okumuyor.
- **`birimFiyat` tam TL'de tamsayı tipinde saklanır** (Admin SDK tamsayıyı `integerValue` yazar; WP `double` yazıyordu).
  Firestore sayı karşılaştırmasında fark yok; alanı tip duyarlı okuyan bir istemci varsa ikisini de kabul etmeli.
- **Sunucu yolunda çağrı tekilleştirmesi yok:** `call_dedup` yalnız garson/hesap çağrılarını bilir; her yeni `wpOrderId` yeni
  sipariş çağrısıdır (bugünkü WP davranışıyla aynı).
- **`call_dedup`, `pairings` canlı kurallarda yok:** canlı `firestore.rules`'ta eşleşme olmadığından istemci erişimi varsayılan
  olarak kapalıdır. Taslakta (`firestore.rules.f1-taslak`) açıkça kapatıldı; `siteAnahtarOlaylari` yalnız admin okur.
  Korunan şube alanları (`keyEpoch`, `keyEpochOncekiBitis`, `siteUrl`, `sonEslesme`, `sonAnahtarYenileme`) **canlı kurallarda
  admin tarafından hâlâ yazılabilir**; taslak canlıya alınana kadar bu bir açıktır.

## Veri saklama (KVKK): TTL alanları (deploy edilmedi)

Süreler `src/retention.ts` içindeki `POLITIKALAR` tablosundan gelir. Firestore TTL politikası açılması gereken alanlar (konsol veya gcloud; **bu dalda uygulanmadı**):

| Koleksiyon | Alan | Süre |
|---|---|---|
| calls | expireAt | 90 gün |
| orders | expireAt | 365 gün |
| tickets | expireAt | 365 gün |
| kullaniciOlaylari | expireAt | 730 gün |
| siteAnahtarOlaylari | expireAt | 730 gün |
| pairings | expireAt | süre sonu/kullanım + 1 gün |
| call_dedup | expireAt | 1 gün |
| rate_limits | expireAt | 1 gün |
| silmeKayitlari | expireAt | 1825 gün |

Örnek (yalnız belge): `gcloud firestore fields ttls update expireAt --collection-group=calls --enable-ttl`

TTL dışı (istemci yazar veya eski belgeler): `shifts` (730 gün, `baslangic`, alt `molalar`/`breaks`) ve `table_closes` (365 gün, `kapandiAt`) `cleanupOrders` içinde `saklamaSupur` ile silinir. Tarama sayfalıdır (400), 240 sn bütçeyle çalışır ve `sistem/saklamaSupurme.sira` ile kaldığı yerden sürer.
