# F1 Tasarım: Manuel sipariş + mutfak / bar / komi

Durum: **TASLAK**. Canlıya hiçbir şey gönderilmedi. Asıl `firestore.rules` değişmedi.
Çıktılar: bu doküman, `firestore.rules.f1-taslak`, `firestore-tests/f1.test.mjs` (+ `npm run test:f1`).

Etiketler: **[Kesin]** kodla/emülatörle doğrulandı · **[Muhtemel]** güçlü çıkarım · **[Tahmin]** varsayım.

---

## 0. Önce rahatsız eden üç gerçek

1. **[Kesin] Kalem bazlı doğrulama (adet 1..50, kalemde izinli alanlar) Firestore kurallarında yapılamıyor.**
   Kurallarda döngü yok; 40 konumu tek tek yazmak, tek bir doküman değerlendirmesinde **1000 ifade sınırını** aşıyor.
   Emülatörde ölçüldü (aşağıda §5.3): yalnızca `adet` aralığı kontrolüyle bile 30 kalem geçiyor, 40 kalem
   `maximum of 1000 expressions` ile reddediliyor; tam kalem kontrolüyle 10 kalem bile geçmiyor.
   → Kurallar yalnızca **yapısal** sınırı uygular (liste, 1..40 öğe). Adet/alan doğrulaması **istemcide** (saf fonksiyon + test)
   ve mutfak ekranında görsel uyarı olarak yapılır. Karar 3'teki "adet(1..50)" kuralı bu yüzden **sunucuda zorlanamaz**;
   kötü niyetli bir şube çalışanı adet 999 yazabilir (izi `olusturanUid` ile kalır). Testte bu boşluk bilerek sabitlendi.
2. **[Kesin] Spark planının 50.000 okuma/gün sınırı şube başına değil, PROJE başınadır.** Tahminî F1 yükü şube başına
   ~13–16 bin okuma/gün (§7). 3 şube + mevcut çağrı/vardiya/duyuru dinleyicileri → sınıra dayanır veya aşar.
   Dinleyiciler "bugünün tümü" yerine yalnızca **aktif durum** filtresiyle açılmazsa tek bir yeniden bağlanma fırtınası
   günlük kotayı bitirebilir.
3. **[Kesin] Fiş dinleyicisini arka planda tutacak mevcut mekanizma (dataSync foreground servis) Android 15+'ta 24 saatte
   6 saatle sınırlı** (`docs/FCM_PLAN.md`). Mutfak/bar tableti 12 saatlik serviste 6. saatten sonra sessizleşir.
   → Mutfak/bar ekranı **ön planda, ekranı açık kalan** bir Activity olarak tasarlanmalı; FGS'ye güvenilmemeli.

---

## 1. Kararlar ve itirazlar

| # | Karar | Uyuldu mu | İtiraz / not |
|---|---|---|---|
| 1 | 6 rol, WP /create-user, müdür kendi şubesinde garson/mutfak/bar/komi | Evet | Rol yazımı küçük harf, `Roles.kt` katı liste. **Eski uygulama sürümleri** yeni rolü `""` (yetkisiz) görür → yeni rollü kullanıcı ancak yeni sürüm yayınlandıktan sonra oluşturulmalı. |
| 2 | Menü WP'den `menus/{branchId}/items/{itemId}`, istemci yazamaz | Evet | Tükendi (F6) eklendiğinde WP'nin tam senkronu `tukendi`'yi ezmemeli: alan sahipliği F6'da ayrıca karara bağlanmalı. |
| 3 | `orders` + `tickets`, orderId istemcide, fiyat tutulmaz | Kısmen | **İtiraz (fiyat):** fiyatın siparişte tutulmaması, sipariş ile hesap arasında fiyat değişirse hesabı yeni fiyatla çıkarır (müşteri itirazı, gün sonu tutarsızlığı). Önerim: kalemde **gösterim amaçlı** `fiyat` anlık görüntüsü (kurallar güvenmez, hesapta referans). Taslakta karara uyuldu: `fiyat` alanı yok, fazladan alan reddediliyor (sipariş/fiş seviyesinde). **İtiraz (adet):** bkz. §0.1. |
| 4 | Rol bazlı geçişler, `hasOnly`, `request.time`, geri geçiş yok | Evet | **İtiraz:** mutfak tableti bozulursa fişi kimse ilerletemez (müdür yetkisiz). Taslak karara uyuyor (yalnızca istasyon rolü + admin); müdüre istasyon geçişi yetkisi **açık soru** (öneri: ver). |
| 5 | QR: onayda istemci aynı batch'i kurar (`kaynak='qr'`, `callId`) | Evet | **[Kesin]** Bugün QR çağrı kalemlerinde `itemId` ve `istasyon` YOK (`CallOrderItem`: `urunAdi, adet, notOrijinal, notTr, ceviri_hata`). WP'nin kalemlere `itemId` eklemesi F5 ön koşulu. |
| 6 | Bildirim: FGS + rol bazlı dinleyici, FCM yok | Evet | §0.3: mutfak/bar için FGS değil ön plan ekranı. |

Taslakta kararlara ek olarak yaptığım (gerekçeli) seçimler:
- **ticketId = `orderId + '_' + istasyon`** (kuralla zorunlu): sipariş başına istasyon başına en çok bir fiş → çift fiş imkânsız.
- **Sipariş, aynı batch'te en az bir fiş olmadan oluşturulamaz** (`existsAfter`): boş/yarım sipariş yok.
- **QR siparişinde orderId = `'qr_' + callId`** ve çağrının **aynı batch'te bu kullanıcı tarafından onaylanmış** olması zorunlu:
  iki garson aynı çağrıyı onaylarsa ikinci batch tümden reddedilir.
- **`siparisNotu` fişe kopyalanır**: mutfak/bar `orders`'ı okuyamaz (gereksiz okuma ve yetki); sipariş notu (alerji vb.) fişte görünmeli.
- **`istemciZamani` (opsiyonel)**: çevrimdışı kuyruktan geç düşen siparişi mutfakta "X dk gecikmeli gönderildi" diye işaretlemek için (§8).

---

## 2. Veri şeması

### 2.1 `users/{uid}` (değişiklik: rol listesi)
| Alan | Tip | Zorunlu | Not |
|---|---|---|---|
| rol | string | E | `admin` \| `mudur` \| `garson` \| `mutfak` \| `bar` \| `komi` |
| branchId | string | E (admin hariç) | |
| ad, kullaniciAdi, aktif, fcmToken, passwordUpdatedAt | — | — | mevcut |

### 2.2 `menus/{branchId}/items/{itemId}` (yazan: yalnızca WP Admin SDK)
| Alan | Tip | Zorunlu | Not |
|---|---|---|---|
| ad | string | E | |
| kategori | string | E | |
| fiyat | number | O | yalnızca gösterim |
| istasyon | string | E | `mutfak` \| `bar` (kategori varsayılanı + ürün geçersiz kılma; WP'de çözülür) |
| tukendi | bool | E | F6'ya kadar yalnız WP |
| aktif | bool | E | `false` → listede gösterilmez |
| sira | int | O | |
| updatedAt | timestamp | O | WP senkron zamanı (önerim) |

İstasyonu olmayan ürün **senkronlanmaz** (WP müdüre uyarı gösterir).

### 2.3 `orders/{orderId}` (bir "gönderim")
| Alan | Tip | Zorunlu | Kural |
|---|---|---|---|
| branchId | string | E | garson/müdür: kendi şubesi; admin: her şube |
| masa | string | E | 1..20 karakter |
| kaynak | string | E | `manuel` \| `qr` |
| callId | string | yalnız `qr` | `qr` ise zorunlu ve orderId = `qr_`+callId; `manuel` ise YASAK |
| olusturanUid | string | E | = auth.uid |
| olusturanAd | string | E | 1..80 |
| createdAt | timestamp | E | = request.time (serverTimestamp) |
| notlar | string | O | ≤500 |
| istemciZamani | timestamp | O | istemci saati (yalnızca gecikme uyarısı için; güvenilmez) |
| durum | string | E | oluştururken `acik` |
| kapandiAt, kapatanUid | ts, string | geçişte | acik→kapandi |
| iptalAt, iptalEdenUid, iptalNedeni | ts, string, string | geçişte | acik→iptal |

orderId: istemcide üretilir, `^[A-Za-z0-9_-]{8,64}$`. Sepet açılırken üretilir, gönderim **başarıyla onaylanana kadar** değişmez.

### 2.4 `tickets/{ticketId}` (ticketId = orderId + `_` + istasyon)
| Alan | Tip | Zorunlu | Kural |
|---|---|---|---|
| orderId | string | E | bağlı sipariş (aynı batch'te veya önceden) açık, aynı şube/masa/oluşturan |
| branchId, masa | string | E | siparişle aynı |
| istasyon | string | E | `mutfak` \| `bar` |
| kalemler | list | E | 1..40 öğe (yapısal). Öğe: `{itemId, ad, adet, not?}` — **öğe içi kurallarda doğrulanmaz** (§0.1) |
| siparisNotu | string | O | ≤500 |
| durum | string | E | oluştururken `yeni` |
| createdAt | timestamp | E | = request.time |
| olusturanUid, olusturanAd | string | E | = auth.uid |
| hazirlaniyorAt, hazirlayanUid, hazirlayanAd | | geçişte | yeni→hazirlaniyor |
| hazirAt, hazirEdenUid, hazirEdenAd | | geçişte | hazirlaniyor→hazir |
| teslimAt, teslimEdenUid, teslimEdenAd | | geçişte | hazir→teslim |
| iptalAt, iptalEdenUid, iptalEdenAd, iptalNedeni | | geçişte | →iptal |

Kalem öğesi (istemci doğrular): `itemId` string 1..128, `ad` string 1..120 (menüden anlık kopya), `adet` int 1..50, `not` string ≤200.

---

## 3. Durum makineleri

### 3.1 Fiş
```
            (garson/müdür/admin)          (yalnız müdür/admin)
       ┌──────────── iptal ◄───────────┬───────────────┐
       │                               │               │
  [yeni] ──istasyon──► [hazirlaniyor] ──istasyon──► [hazir] ──komi/garson/müdür──► [teslim]
                                                                (son durum)
  Geri geçiş YOK. Atlama YOK (yeni→hazir, yeni→teslim reddedilir). teslim→iptal YOK.
```
| Geçiş | Kim | Değişebilen alanlar (hasOnly) | Zaman |
|---|---|---|---|
| yeni → hazirlaniyor | fişin istasyonuyla aynı rol (mutfak/bar), admin | durum, hazirlaniyorAt, hazirlayanUid(=uid), hazirlayanAd | hazirlaniyorAt = request.time |
| hazirlaniyor → hazir | aynı | durum, hazirAt, hazirEdenUid(=uid), hazirEdenAd | hazirAt = request.time |
| hazir → teslim | komi, garson, müdür, admin | durum, teslimAt, teslimEdenUid(=uid), teslimEdenAd | teslimAt = request.time |
| yeni → iptal | garson, müdür, admin | durum, iptalAt, iptalEdenUid(=uid), iptalEdenAd, iptalNedeni? | iptalAt = request.time |
| hazirlaniyor/hazir → iptal | müdür, admin | aynı | aynı |

Tüm geçişlerde ek koşul: kullanıcı aktif ve fiş kendi şubesinde (admin hariç), okuma yetkisi var.

### 3.2 Sipariş
```
[acik] ──garson/müdür/admin──► [kapandi]
[acik] ──müdür/admin────────► [iptal]
```
Sipariş durumu fişlerden otomatik türetilmez (kurallar diğer dokümanları sayamaz). "Kapandi" hesabın ne zaman
kapanacağıyla ilgili — **açık soru** (§14).

---

## 4. Yetki tablosu (rol × koleksiyon × işlem) — taslak kurallar

Kısaltma: Ş = yalnızca kendi şubesi · — = yok · A = admin her şube

| Koleksiyon / işlem | admin | mudur | garson | mutfak | bar | komi |
|---|---|---|---|---|---|---|
| **menus/items** okuma | A | Ş | Ş | Ş | Ş | Ş |
| menus/items yazma | — | — | — | — | — | — |
| **orders** okuma | A | Ş | Ş | — | — | Ş |
| orders oluşturma | A | Ş | Ş | — | — | — |
| orders acik→kapandi | A | Ş | Ş | — | — | — |
| orders acik→iptal | A | Ş | — | — | — | — |
| **tickets** okuma | A | Ş tümü | Ş tümü | Ş istasyon=mutfak | Ş istasyon=bar | Ş tümü |
| tickets oluşturma (batch) | A | Ş | Ş | — | — | — |
| yeni→hazirlaniyor→hazir | A | — (açık soru) | — | Ş mutfak | Ş bar | — |
| hazir→teslim | A | Ş | Ş | — | — | Ş |
| iptal (yeni) | A | Ş | Ş | — | — | — |
| iptal (hazirlaniyor/hazir) | A | Ş | — | — | — | — |
| **calls** okuma/onay | A | Ş | Ş | — | — | — |
| **announcements** okuma / okundu | A | Ş | Ş | Ş | Ş | Ş |
| announcements oluşturma | A | Ş | — | — | — | — |
| **shifts** | mevcut | mevcut | mevcut | **karar** | **karar** | **karar** |
| **branches** okuma | A | Ş | Ş | Ş | Ş | Ş |
| **tables** okuma | A | Ş | Ş | Ş | Ş | Ş |
| **config** okuma | E | E | E | E | E | E |
| **users** oluşturma/güncelleme/silme | A | Ş (garson/mutfak/bar/komi; rol değişmez) | — | — | — | — |
| users okuma (başkası) | A | Ş | Ş | — | — | — |
| **audit_logs** yazma | A | Ş | Ş | — | — | — |

Vardiya: taslakta `isShiftUser()` bugün yalnızca garson; karar verilince tek fonksiyon değişir.

---

## 5. Kurallar taslağı (`firestore.rules.f1-taslak`)

### 5.1 Mevcut kurallara etkisi
- `isStaff()` anlamı **korundu** (admin/müdür/garson) → calls, audit_logs, users-okuma birebir aynı.
- Yeni `isAnyStaff()` (6 rol) yalnızca şu yerlerde: branches/tables/config okuma, duyuru okuma/okundu, menü okuma.
- shifts/molalar kurallarında `isWaiter()` → `isShiftUser()` (bugün aynı anlam).
- users: müdürün yönetebildiği roller `['garson','mutfak','bar','komi']`; müdür oluşturamaz; rol değiştirilemez.
- **[Kesin]** Mevcut 15 kural/sorgu testi taslağa karşı da yeşil (`npm run test:f1` hepsini taslakla çalıştırır).

### 5.2 Önemli kural tasarımları
- **Çift gönderim:** aynı orderId ile ikinci `set` → create değil update → sipariş update kuralı yalnızca durum geçişine izin verir → batch tümden reddedilir. [Kesin: test]
- **Boş sipariş yok:** sipariş create'te `existsAfter(tickets/{orderId}_mutfak) || existsAfter(..._bar)`. [Kesin: test]
- **Fiş ↔ sipariş tutarlılığı:** fiş create'te `getAfter(orders/{orderId})` ile şube, masa, açık durum, aynı oluşturan. [Kesin: test]
- **QR:** `getAfter(calls/{callId})`: aynı şube, `tip=='siparis'`, `durum=='onaylandi'`, `onaylayanUid==auth.uid`. [Kesin: test]
- **Okuma sorguları:** mutfak/bar listesi `where('istasyon','==', rol)` filtresi içermek zorunda (kural `resource.data.istasyon == myRole()`); filtresiz şube sorgusu reddedilir. [Kesin: test]

### 5.3 Ölçülen kural sınırları (emülatör, firebase-tools 14 / emulator v1.19.8)
| Deney (tek doküman, kalem başına kontrol) | 10 | 20 | 30 | 40 |
|---|---|---|---|---|
| Tam kalem kontrolü (anahtarlar + tipler + adet) | ✗ | ✗ | ✗ | ✗ |
| Yalnız `adet is int && 1..50` (fonksiyonlu) | ✓ | ✓ | ✗ | ✗ |
| Yalnız `adet` aralığı (satır içi) | ✓ | ✓ | ✓ | ✗ |
| `adet in [1..50]` (liste sabiti) | ✓ | ✗ | ✗ | ✗ |
| Aynı batch'te 2 doküman × 20 kalem | ✓ (sınır **doküman başına**) | | | |

✗ = "Unable to evaluate the expression as the maximum of 1000 expressions to evaluate has been reached".
Sonuç [Kesin]: 40 kalemlik öğe doğrulaması kurallarda mümkün değil. [Muhtemel] Canlı Firestore aynı sınırı uygular
(dokümante limit: istek başına 1000 ifade). Diğer dokümante sınır: istek başına `get/exists` 10 (tek doküman) / 20 (batch);
en ağır batch (çağrı onayı + sipariş + 2 fiş) farklı doküman olarak users, calls, orders, tickets×2'ye erişir → sınırın altında.

---

## 6. İndeksler (önerilen `firestore.indexes.json` ekleri — dağıtılmadı)

| # | Koleksiyon | Alanlar | Kullanan sorgu |
|---|---|---|---|
| 1 | tickets | branchId ↑, istasyon ↑, durum ↑, createdAt ↑ | Mutfak/bar: `istasyon==X, durum in [yeni,hazirlaniyor] orderBy createdAt` |
| 2 | tickets | branchId ↑, durum ↑, createdAt ↑ | Komi/garson: `durum=='hazir'`; müdür: `durum in [yeni,hazirlaniyor,hazir]` |
| 3 | tickets | branchId ↑, olusturanUid ↑, durum ↑, createdAt ↑ | Garson: kendi fişlerinin durumu |
| 4 | tickets | orderId ↑ (tek alan, otomatik) | Sipariş detayı |
| 5 | orders | branchId ↑, durum ↑, createdAt ↓ | Açık siparişler |
| 6 | orders | branchId ↑, masa ↑, durum ↑ | Masa bazlı açık siparişler (hesap) |

Not [Muhtemel]: sonuç kümeleri küçük (aktif fişler) olduğundan `orderBy` istemcide yapılırsa yalnızca eşitlik/`in`
filtreleri tek alan indeks birleştirmesiyle çalışır ve 1–3 gereksizleşebilir. F2'de karar verilir.

---

## 7. Okuma maliyeti tahmini

Varsayım [Tahmin]: şube başına günde 300 sipariş, sipariş başına 1,5 fiş → 450 fiş (300 mutfak, 150 bar).
Cihazlar: 1 mutfak, 1 bar, 2 komi, 5 garson, 1 müdür. Snapshot dinleyicisi, sorgu sonucuna giren/değişen/çıkan her doküman için 1 okuma.

| Dinleyici (aktif durum filtresiyle) | Olay/fiş | Fiş | Cihaz | Okuma/gün |
|---|---|---|---|---|
| Mutfak: istasyon=mutfak, durum in [yeni, hazirlaniyor] | 3 (giriş, hazırlanıyor, çıkış) | 300 | 1 | 900 |
| Bar: aynı, bar | 3 | 150 | 1 | 450 |
| Komi + garson: durum == hazir | 2 (giriş, çıkış) | 450 | 7 | 6.300 |
| Garson: kendi fişleri durum in [yeni, hazirlaniyor, hazir] | 4 | 90/garson | 5 | 1.800 |
| Müdür: tüm aktif fişler | 4 | 450 | 1 | 1.800 |
| Yeniden bağlanma/uygulama açılışı (aktif küme ~10 doküman, 20 kez/cihaz) | | | 10 | ~2.000 |
| Kurallardaki `get()` (her yazımda users dokümanı) [Muhtemel faturalanır] | | ~2.400 yazım | | ~2.400 |
| **F1 toplam** | | | | **~15.600** |

Yazma: 450 fiş × 4 + 300 sipariş × 2 ≈ **2.400 yazma/gün** (Spark: 20.000) — sorun değil.

Spark karşılaştırması (proje geneli, şube başına değil):
| Senaryo | F1 okuma | Spark 50.000 içinde? |
|---|---|---|
| 1 şube | ~15.600 | Evet (+ mevcut dinleyiciler [Tahmin] 5–15 bin) |
| 3 şube | ~47.000 | **Hayır, mevcut yükle birlikte aşar** |
| Dinleyici "bugünün tümü" (createdAt ≥ bugün) ile açılırsa | her açılışta 450 doküman × 20 × 10 cihaz ≈ 90.000 | **Tek şubede bile aşar** |

Öneriler: (1) Dinleyiciler yalnızca aktif durumla; geçmiş sayfalı tek seferlik sorgu. (2) Garsonda "hazır" dinleyicisi
yalnızca kendi fişleri (`olusturanUid==uid, durum=='hazir'`) seçeneği: 6.300 → ~2.000. (3) Çok şubede Blaze'e geçiş
(okuma başına ücret düşük) ayrı karar.

---

## 8. Riskler

| Risk | Etki | Azaltma |
|---|---|---|
| **Çevrimdışı yazma kuyruğu** | Bağlantısız garsonun siparişi saatler sonra gönderilir; mutfakta "yeni" görünür. Çevrimdışı geçiş (ör. hazir) sonradan sunucu durumu değiştiyse kural reddeder, yerel değişiklik sessizce geri alınır. | Gönder düğmesi bağlantı yokken devre dışı + "bekliyor (gönderilmedi)" durumu; `istemciZamani` ile mutfakta ">2 dk gecikmeli" etiketi; yazma görevi hatasında kullanıcıya bildirim. |
| **Çift gönderim** | Aynı sipariş iki kez mutfağa düşer. | orderId sepet açılırken üretilir; yeniden denemede aynı id; ikinci create kural tarafından reddedilir [Kesin: test]. Ağ hatasından sonra kullanıcı sepeti değiştirirse: önceki gönderimin akıbeti (`getDoc(orders/id)`) kontrol edilmeden yeni id üretilmez. |
| **Saat kayması** | Bekleme süreleri yanlış. | Tüm zaman alanları serverTimestamp, kural `request.time` zorunlu [Kesin: test]. UI'da süre, sunucu zamanı tahminine göre (yerel `null` → `ServerTimestampBehavior.ESTIMATE`). |
| **40 kalem sınırı** | Kalabalık masada 40+ kalem tek fişe sığmaz. | İstemci istasyon başına 40'lık parçalara böler → ek sipariş(ler) (`orderId`, `orderId-2`), kullanıcıya "2 fiş olarak gönderildi". |
| **Kalem içeriği sunucuda doğrulanmıyor** | Adet 0/999, ek alan yazılabilir (kötü niyetli personel). | İstemci saf doğrulama (`OrderValidation`) + mutfak ekranında aralık dışı adet için kırmızı uyarı. Kabul edilen bilinen boşluk (§0.1). |
| **İstasyonsuz ürün** | Ürün uygulamada hiç görünmez, garson sipariş alamaz. | WP kategori varsayılanı; senkron raporu ve müdür uyarısı; uygulamada "menüde olmayan ürün" serbest metin YOK (karar gerekirse açık soru). |
| **Menü senkron gecikmesi / silinen ürün** | Eski ad/ürün. | Fiş `ad` anlık kopyası tutar; silinmiş ürün fişte okunur kalır. |
| **WP 503 ve kullanıcı oluşturma** | Mutfak/bar/komi hesabı WP kapalıyken açılamaz. Sipariş akışı WP'ye bağlı DEĞİL (yalnız Firestore) [Kesin: tasarım gereği]. | Mevcut 502/503 yeniden deneme (2 deneme) yeterli; menü senkronu WP'ye bağlı ama Firestore önbelleğinden okunmaya devam eder. |
| **Android 15 FGS 6 saat** | Mutfak/bar/komi arka plan dinleyicisi 6 saatte durur. | Mutfak/bar: ön plan ekranı (`keepScreenOn`). Garson/komi: bugünkü çağrılarla aynı sorun → FCM planı (Spark'ta WP gönderimi). |
| **Eski uygulama sürümü** | Yeni rollü kullanıcı eski sürümde yetkisiz görünür. | Önce uygulama sürümü, sonra WP rol listesi. |
| **Kurallarda 1000 ifade sınırı** | Kural büyüdükçe beklenmedik red. | Her kural değişikliğinde en ağır batch testi (çağrı onayı + sipariş + 2×40 kalem) zorunlu; test mevcut. |

---

## 9. WP tarafında gereken değişiklikler (yalnızca liste; kod yok)

1. **create-user** rol beyaz listesi: `mutfak`, `bar`, `komi` eklenir. Müdür yalnızca kendi `branchId`'sinde ve yalnızca
   `garson|mutfak|bar|komi` oluşturabilir (müdür oluşturamaz); admin tümünü. Bilinmeyen rol → 400, net hata metni.
2. **update-password / kullanıcı listeleri / silme** uçlarında aynı rol listesi ve şube sınırı.
3. **Menü senkronu** (qr-menu-suite restoran-menu → Firestore): kaydet/içe aktar olayında
   `menus/{branchId}/items/{itemId}` yazımı (ad, kategori, fiyat, istasyon, tukendi, aktif, sira, updatedAt);
   kaldırılan ürün → `aktif=false` (silme yerine, fişlerdeki referans için); toplu "tam senkron" düğmesi; idempotent.
4. **İstasyon alanı:** kategori düzeyinde varsayılan istasyon + ürün düzeyinde geçersiz kılma; istasyonu çözülemeyen
   ürün senkronlanmaz ve yönetim panelinde liste halinde uyarı.
5. **Şube ↔ menü eşlemesi:** hangi menünün hangi `branchId`'ye yazılacağı (bugün belirsiz — açık soru).
6. **(F5) QR sipariş çağrısı kalemleri:** `itemId` (menü id) ve mümkünse `istasyon` eklenmeli; bugün yalnızca `urunAdi` var [Kesin].
7. **(F5) Sipariş paneli:** şube bayrağına göre 4 aşamalı akışın sipariş çağrıları için kapatılması (§10).
8. Senkron yazımları Spark 20.000 yazma/gün kotasına dahil (200 ürünlük tam senkron = 200 yazma).

---

## 10. QR siparişi ve WP 4 aşamalı akış çakışması (F5'te uygulanacak)

Bugün [Kesin: `CallStatus.kt`, kurallar]: WP `calls(tip=siparis)` oluşturur; uygulama `bekliyor→onaylandi` yazar;
WP paneli `bekliyor→hazirlaniyor→serviste→tamamlandi` (+ geri dönüşler) yazar.

Fişlerle birlikte çakışmalar:
1. **İki durum makinesi:** mutfak fişi ilerletirken WP paneli de çağrıyı "hazırlanıyor/serviste" yapar → çift iş, tutarsız durum.
2. **Onay yarışı:** WP paneli çağrıyı önce `hazirlaniyor` yaparsa çağrı artık `bekliyor` değildir → uygulama onaylayamaz
   → taslak kurala göre QR siparişi (`durum=='onaylandi' && onaylayanUid==uid` şartı) **hiç oluşturulamaz**.
3. **Müşteriye gösterilen durum** (WP QR sayfası) `calls.durum`'dan okunuyorsa fiş ilerlemesini görmez.

Önerilen çözüm:
- Şube bayrağı `branches/{id}.siparisAkisi: 'wp' | 'uygulama'` (varsayılan `wp`, geçiş şube şube).
- `uygulama` modunda: WP paneli sipariş çağrılarında ilerletme düğmelerini gizler, fiş durumlarını salt okunur gösterir;
  çağrı onayı yalnızca uygulamadan (onay + sipariş + fişler tek batch).
- Müşteri durumu: WP, fişlerden türetip **yalnızca çağrıya** yansıtır (en yavaş fiş belirler: herhangi biri hazırlanıyor → `hazirlaniyor`,
  tümü hazır/teslim → `serviste`, tümü teslim → `tamamlandi`). Yazımı WP yapar (Admin SDK), uygulama kuralı değişmez.
  Maliyet: çağrı dinleyicileri her yansıtmada okuma yapar (fiş başına +2–3 okuma × cihaz) — alternatif olarak WP durumu
  okuma anında fişlerden hesaplar (yazma yok). Karar açık soru.
- F5 kural sıkılaştırması: `uygulama` modunda sipariş çağrısı onayı `existsAfter(orders/qr_{callId})` şartına bağlanır
  (sipariş oluşturmadan onay yok).

---

## 11. Bildirim tasarımı (FCM yok)

| Rol | Dinleyici | Ses tetikleyici |
|---|---|---|
| mutfak / bar | `tickets: branchId, istasyon==rol, durum in [yeni, hazirlaniyor]` | `DocumentChange.ADDED` ve `durum=='yeni'` |
| garson / komi | `tickets: branchId, durum=='hazir'` (garson için seçenek: `olusturanUid==uid`) | `ADDED` (hazır'a giriş) |
| müdür | tüm aktif fişler (ses yok, görsel) | — |

Kurallar: ilk anlık görüntüde ses çalınmaz (yalnızca sonraki değişiklikler); ticketId kümesiyle tekrar engellenir;
`metadata.hasPendingWrites` olan yerel yazımlar ses tetiklemez. Mutfak/bar: ön plan ekranı (FGS'ye bağımlı değil, §0.3).

---

## 12. Aşamalı uygulama planı ve kabul kriterleri

### F1 — Altyapı
- `Roles.kt`: 6 rol; giriş yönlendirmesi (yeni roller için geçici "ekranınız hazırlanıyor" + duyurular).
- Kurallar taslağı + indeksler canlıya (ayrı onayla); WP create-user rol listesi; WP menü senkronu + istasyon.
- **Kabul:** `npm test` ve `npm run test:f1` yeşil; mutfak kullanıcısı giriş yapar, duyuruyu görür, `calls` okuyamaz;
  menü kendi şubesinde okunur, başka şube reddedilir; mevcut garson/müdür akışları değişmez (mevcut testler).

### F2 — Manuel sipariş (garson/müdür)
- Menü listesi (aktif, tükenmemiş), sepet, `OrderValidation` (saf: adet 1..50 tam sayı, istasyon başına ≤40 → bölme, istasyonsuz ürün yok),
  tek batch gönderim, orderId yaşam döngüsü, çevrimdışı koruma, fiş durum görünümü, yeni fişi iptal.
- **Kabul:** `OrderValidation` birim testleri (0/51/1.5 adet red, 41 kalem → 2 gönderim); aynı sepet iki kez gönderilince tek sipariş
  (emülatör testi); çevrimdışıyken gönder düğmesi pasif; fiyat alanı yazılmaz.

### F3 — Mutfak / bar ekranı
- İstasyon dinleyicisi, yeni→hazırlanıyor→hazır, sesli uyarı, `keepScreenOn`, gecikme etiketi, aralık dışı adet uyarısı.
- **Kabul:** yanlış istasyon fişi listede yok (kural + sorgu); geri geçiş düğmesi yok; ilk açılışta ses çalmaz, yeni fişte çalar (birim test);
  6+ saat ön planda dinleyici aktif (cihazda doğrulama).

### F4 — Komi
- "Hazır" listesi, teslim, sesli uyarı; garsona hazır bildirimi.
- **Kabul:** komi yalnız hazir→teslim yapabilir (kural testi mevcut); teslim edilen fiş listeden düşer; ses tekrarı yok.

### F5 — QR
- WP kalemlere `itemId`; şube bayrağı; onay + sipariş + fiş tek batch; WP panel davranışı; kural sıkılaştırma.
- **Kabul:** aynı çağrıdan ikinci sipariş yok (test mevcut); `uygulama` modunda WP paneli ilerletme yapamaz;
  müşteri durumu fişlerden doğru türetilir.

### F6 — Tükendi
- Kim işaretler (öneri: mutfak/bar kendi istasyonu, müdür), kural: menü öğesinde yalnızca `tukendi` (+ `tukendiAt`, `tukendiEdenUid`);
  WP senkronunun `tukendi`'yi ezmemesi.
- **Kabul:** yalnız izinli rol ve alan; WP tam senkronundan sonra işaret korunur.

---

## 13. Testler ve sonuç

Çalıştırma: `cd firestore-tests && npm run test:f1` (taslak kurallar; mevcut `rules.test.mjs` + `queries.test.mjs` + yeni `f1.test.mjs`).
`npm test` asıl `firestore.rules`'a karşı değişmeden çalışır (`RULES_FILE` verilmezse varsayılan).

Sonuç [Kesin, 2026-12-18, emülatör]:
- `npm run test:f1`: **43/43 geçti** (15 mevcut test taslağa karşı + 28 F1 testi).
- `npm test` (asıl kurallar): **15/15 geçti**.

F1 senaryoları (izin ✓ / red ✗):
| Rol | ✓ | ✗ |
|---|---|---|
| garson | sipariş + 2 fiş batch; yeni fişi iptal; hazir→teslim; QR onay+sipariş batch; siparişi kapatma | başka şube siparişi; hazirlaniyor fişi iptal; fiş hazırlama; sipariş iptali; aynı orderId ile ikinci gönderim; fişsiz sipariş; fazladan alan; 41 kalem; boş kalem; istemci saati; yanlış fiş id; başkası adına; onaysız/garson tipli çağrıdan QR sipariş; manuelde callId |
| müdür | kendi şubesine sipariş; hazirlaniyor fişi iptal; garson/mutfak/bar/komi oluşturma; kendi şubesinde fiş okuma | başka şube fişini iptal; müdür/admin oluşturma; başka şubeye kullanıcı; rol değiştirme; başkasının siparişine fiş ekleme; menüye yazma |
| mutfak | kendi istasyon fişini okuma/sorgu; yeni→hazirlaniyor→hazir; duyuru okuma/okundu | bar fişi okuma; başka şube; filtresiz şube sorgusu; sipariş oluşturma; sipariş okuma; çağrı okuma; geri geçiş; atlama; fazladan alan; istemci saati; başkası adına; hazirlaniyor fişi iptal |
| bar | bar fişini okuma | mutfak fişi okuma; mutfak fişini ilerletme; sipariş oluşturma |
| komi | şube fişlerini okuma; hazir→teslim; sipariş okuma; duyuru | fiş hazırlama; iptal; başkası adına teslim; sipariş oluşturma/kapama; çağrı okuma |
| admin | her şubeye sipariş; hazir fişi iptal | menüye yazma; teslim→iptal |
| pasif kullanıcı | — | fiş okuma |

**Bilinen boşluk testi:** "adet 0 / 51" kurallarda **kabul ediliyor** (test bunu sabitliyor). İstenen "reddedilir" davranışı
kurallarla sağlanamaz (§0.1); F2'deki istemci doğrulamasının kabul kriteri olarak taşındı.

---

## 14. Karar gerektiren açık sorular

1. **Vardiya:** mutfak/bar/komi vardiya açıp kapatacak mı (mola dahil)? Evet ise `isShiftUser()` rol listesine genişler; vardiya
   ekranları ve müdürün personel raporu bu rolleri de gösterir.
2. **Müdür istasyon geçişi:** mutfak/bar cihazı çalışmazken müdür fişi `hazirlaniyor/hazir` yapabilsin mi? (Öneri: evet.)
3. **Atlama:** bar içecekleri için `yeni → hazir` tek dokunuşla izinli olsun mu? (Bugün red.)
4. **Fiyat anlık görüntüsü:** kalemde gösterim amaçlı `fiyat` tutulsun mu? (Öneri: evet; §1 itiraz.)
5. **Adet doğrulaması sunucuda zorunlu mu?** Zorunluysa tek yol Cloud Function (Blaze) veya kalemleri ayrı dokümanlara bölmek
   (okuma/yazma maliyeti ~kalem sayısı kadar artar). Öneri: istemci doğrulaması + mutfak uyarısı yeterli.
6. **Sipariş kapanışı:** `kapandi` ne zaman ve kim tarafından (hesap ödendiğinde mi, tüm fişler teslim olunca mı)? Hesap ekranı hangi fazda?
7. **Garson iptal kapsamı:** garson şubedeki tüm `yeni` fişleri mi iptal edebilsin, yalnızca kendi oluşturduklarını mı? (Taslak: tümü.)
8. **Masa değeri:** serbest metin mi, `tables` koleksiyonundan seçim mi? (Öneri: seçim; kural `masa` uzunluğunu sınırlar, varlığını doğrulamaz.)
9. **Şube ↔ menü eşlemesi** WP'de nasıl (restoran-menu şube başına mı)?
10. **QR müşteri durumu:** WP fişlerden türetip çağrıya **yazsın** mı (okuma maliyeti) yoksa okuma anında **hesaplasın** mı?
11. **Garson "hazır" dinleyicisi:** şubenin tüm hazır fişleri mi, yalnızca kendi fişleri mi? (Maliyet: 6.300 → ~2.000 okuma/gün.)
12. **Çok şube ve Spark:** 3+ şubede Blaze'e geçiş kabul edilebilir mi?
13. **Komi siparişi okuyabilsin mi?** (Taslak: evet; gerek yoksa kaldırılır.)
