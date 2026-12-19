# F1 Tasarım: Manuel sipariş + mutfak / bar / komi

Durum: **TASLAK + F1 altyapı uygulaması**. Canlıya hiçbir şey gönderilmedi (deploy yok). Asıl `firestore.rules` değişmedi.
Çıktılar: bu doküman, `firestore.rules.f1-taslak`, `firestore-tests/f1.test.mjs` (+ `npm run test:f1`), `functions/` (createStaffUser + emülatör testleri).

> **Okuma sırası:** önce en alttaki **F2** bölümü (menü, createOrder, setItemSoldOut — K.1/K.2/K.5'i ezer), sonra aşağıdaki **Kararlar** bölümü. §0–§14 ilk tasarım turundan kalmadır; Kararlar ile çelişen yerler (menü yolu, istemciden sipariş oluşturma, `kapandi`, açık sorular) **eski**dir ve Kararlar'a göre okunmalıdır.

Etiketler: **[Kesin]** kodla/emülatörle doğrulandı · **[Muhtemel]** güçlü çıkarım · **[Tahmin]** varsayım.

---

## Kararlar (F1 altyapı — KESİNLEŞTİ; aşağıdaki bölümlerle çelişirse bu bölüm geçerlidir)

| # | Karar | Etkisi |
|---|---|---|
| 1 | Proje **Blaze** planına geçiyor. Kurallarla yapılamayan doğrulamalar (adet 1..50, fiyat, kalem sayısı) ve kullanıcı oluşturma **Cloud Functions**'a taşınır. | İstemci `orders`/`tickets` **oluşturamaz** (kurallar `create: false`); F2'de `createOrder` callable'ı. §0.1'deki "kurallarda yapılamaz" sorunu bu sayede kapanır. Kullanıcı oluşturma: `createStaffUser` (F1). |
| 2 | Yeni roller: `mutfak`, `bar`, `komi`. Hepsi **vardiya ve mola** kullanır (mevcut shifts/breaks akışı, aynı ekran). | Kurallarda `isShiftUser()` 4 rol; uygulamada `Roles.SHIFT_ROLES`, `WaiterShiftTab` yeniden kullanılır. Alan adları (`garsonUid`, `garsonAd`) DEĞİŞMEZ. |
| 3 | Sipariş, garson **"hesap ödendi"** deyince kapanır. **F7**'de yapılacak; F1'de yalnızca alan tasarımı. | `kapandi` geçişi F1 kurallarında YOK (kapalı). Alanlar aşağıda. |
| 4 | Kalemde **fiyat kopyası** tutulur. | `kalemler[].fiyat` (**kuruş, int**; F1.1 kararı 4) — `createOrder` menüden alır, istemcinin gönderdiği fiyat YOK SAYILIR. |
| 5 | **Müdür ve admin** fişi istasyon adına ilerletebilir; işlemi yapanın uid'si kayda geçer. | Kural: `isStationOf` = admin ∨ müdür(kendi şubesi) ∨ istasyon rolü. `hazirlayanUid/hazirEdenUid == auth.uid` zorunlu. |
| 6 | **Bar** `yeni→hazir`'a doğrudan geçebilir; **mutfakta `hazirlaniyor` zorunlu**. | Kural: `yeni→hazir` yalnızca `istasyon=='bar'`. |
| 7 | **Garson şubedeki her "yeni" fişi** iptal edebilir; iptal edenin uid'si kaydedilir. | Kural: `iptalEdenUid == auth.uid`. |
| 8 | **Masa yalnızca `tables` koleksiyonundan** seçilir. | `createOrder` `tables`'ta (aynı şube) doğrular; siparişe `masaId` + `masaAd` yazılır. |
| 9 | Müşteriye görünen durum **okuma anında hesaplanır**; çağrıya ek yazma yok. | WP, fişlerden türetir; `calls.durum`'a yansıtma YOK (§10 öneri 2 seçildi). |
| 10 | Garson **yalnızca kendi fişlerini dinler**; komi ve müdür şubenin tamamını dinler. | Kurallar garsonun şube fişlerini okumasına izin verir (KARAR 7'deki iptal için gerekli); *dinleyici* `olusturanUid == uid` ile açılır. |
| 11 | Komi **orders okuyamaz**. | Kural: orders okuma = admin ∨ garson ∨ müdür. Komi yalnızca `tickets`. |
| 12 | Mutfak/bar ekranı **açık kalan tam ekran**; FCM sonraki aşamada. | Foreground servis YOK; ekran açık (keepScreenOn) Activity. |
| 13 | QR siparişlerinin fişe dönüşmesi (**F5**) WP'de `itemId` gerektirir; F1'de yapılmaz. | F1 kurallarında QR create yolu YOK. |

**Ek zorunluluklar (uygulandı):** (a) `createStaffUser`'ın yazdığı `users/{uid}` dokümanı uygulamanın okuduğu alanlarla birebir (tablo aşağıda, functions testiyle doğrulanır). (b) Kullanıcı adı karşılaştırması `trim + küçük harf` (girişteki gibi). (c) Oran sınırı `rate_limits/{uid}` altında, kurallarda istemciye tamamen kapalı (test var). (d) Müdür, `aktif=false` kullanıcının adıyla yeni hesap açamaz → `already-exists`.

### K.1 Güncellenmiş veri modeli (öncekini ezer; menü ve kalem alanları için **F2.1/F2.2** geçerlidir)

**Menü:** `branches/{branchId}/menu/{itemId}` (önceki `menus/{branchId}/items` yolu terk edildi). Alanlar aynı: `ad, kategori, fiyat, istasyon('mutfak'|'bar'), tukendi, aktif, sira, updatedAt`. İstemci YAZAMAZ (admin dahil); şubenin 6 rolü okur.

**Kalem** (`tickets.kalemler[]`, createOrder üretir): `{itemId: string, ad: string, adet: int 1..50, fiyat: int (kuruş), not?: string ≤200}`. Fiyat = sipariş anındaki menü fiyatı (hesapta referans; sonradan menü fiyatı değişse de fiş değişmez).

**Sipariş** ek alanlar: `masaId` (tables doc id), `masaAd` (gösterim; `tables.masaNo` kopyası). Önceki `masa` alanının yerini alır.

**F7 — kapanış alanları (yalnızca tasarım; kural ve kod YOK):**

| Alan | Tip | Not |
|---|---|---|
| durum | string | `acik` → `kapandi` (F7'de kural eklenecek; şimdilik `acik → iptal` var) |
| odendiAt | timestamp | `request.time` |
| odemeAlanUid / odemeAlanAd | string | "hesap ödendi" diyen garson (yalnızca garson; müdür/admin de olabilir mi → F7 sorusu) |
| odemeYontemi | string? | `nakit` \| `kart` \| ... (çağrılardaki `odemeYontemi` ile aynı küme) |
| toplam | int (kuruş) | `createOrder`/kapanış fonksiyonu fişlerdeki `adet × fiyat` toplamından hesaplar; istemci yazmaz |

F7'de kapanışın da fonksiyonla (`closeOrder`) yapılması önerilir (toplam sunucuda hesaplanır, tüm fişler `teslim`/`iptal` değilse uyarı).

### K.2 `createOrder` (F2) fonksiyon sözleşmesi — **ESKİ, F2.2 geçerlidir**

Girdi: `{orderId (istemci, 8..64, [A-Za-z0-9_-]), masaId, notlar?, kalemler: [{itemId, adet, not?}], istemciZamani?}`. Yetki: garson/müdür (kendi şubesi), admin.
Sunucu: şube = çağıranın şubesi (admin için istek); `tables/{masaId}` aynı şubede; her `itemId` `branches/{b}/menu`'de `aktif && !tukendi`; adet tamsayı 1..50; kalem ≤ 40/istasyon (aşan → `invalid-argument`, istemci böler); fiyat/ad/istasyon menüden; kalemler istasyona bölünür → `orders/{orderId}` + `tickets/{orderId}_{istasyon}` tek batch; **idempotent**: `orders/{orderId}` varsa aynı sonucu döner (çift gönderim), farklı içerik/kullanıcıyla ise `already-exists`. Önceki taslağın kural testleri (adet 0/51, 41 kalem, fazladan alan, yanlış istasyon, başkası adına, QR) **F2 fonksiyon testleri** olarak taşınacaktır; F1 kural testleri yalnızca "istemci oluşturamaz" der.

### K.3 `createStaffUser` (F1, `functions/`)

Callable, `europe-west1`, Node 20, firebase-functions v2 API, `maxInstances: 5`. Deploy EDİLMEDİ; yalnızca Auth + Firestore emülatöründe test edildi.

| Kural | Davranış |
|---|---|
| Çağıran | Giriş şart (`unauthenticated`); `users/{uid}` var, `aktif != false`, rol `admin`/`mudur` (aksi `permission-denied`) |
| Müdür | Yalnızca kendi şubesi (`branchId` farklıysa `permission-denied`); rol ∈ {garson, mutfak, bar, komi}; mudur/admin → `permission-denied` |
| Admin | rol ∈ {mudur, garson, mutfak, bar, komi}; `admin` → `invalid-argument`; şube yoksa `not-found` |
| Doğrulama | kullanıcı adı `trim+lowercase`, `^[a-z0-9._-]{3,32}$`; şifre 6..128; ad 1..80 |
| Ad çakışması | `users.kullaniciAdi == ad` (pasif dahil) **veya** Auth e-postası mevcut → `already-exists` |
| Oran sınırı | `rate_limits/{callerUid}` = `{pencereBaslangic, sayac}`; 10 dk pencerede 10 deneme; aşılırsa `resource-exhausted` |
| Şubesiz müdür | `branchId` yok/boşsa `failed-precondition` (F1.1) |
| Yazma | Auth kullanıcısı (`kullaniciAdi@qrservis.local`) → tek batch: `users/{uid}` + `audit_logs`; batch hata verirse Auth kullanıcısı **silinir** (geri alma) |
| Audit | `audit_logs`: `branchId, actorUid, actorName, action:"Personel Eklendi", details, createdAt` (`logAuditEvent` ile aynı alanlar) |

**`users/{uid}` alan eşlemesi (uygulama beklentisi ↔ createStaffUser):**

| Alan | Tip | Uygulama okuması (AppViewModel / Models.kt) | createStaffUser yazar | Not |
|---|---|---|---|---|
| kullaniciAdi | string (küçük harf, trim) | `getString("kullaniciAdi") ?: ""` | Evet | giriş e-postası `kullaniciAdi@qrservis.local` |
| rol | string (küçük harf) | `Roles.normalize(getString("rol"))` | Evet | tam eşleşme, 6 rol |
| branchId | string | `getString("branchId") ?: ""` | Evet | müdür: kendi şubesi |
| ad | string | `getString("ad") ?: ""` | Evet | trim |
| aktif | boolean | `getBoolean("aktif") ?: true` | Evet (`true`) | |
| createdAt | timestamp | `getTimestamp("createdAt")` | Evet (sunucu zamanı) | |
| fcmToken | string | `getString("fcmToken") ?: ""` | Hayır | uygulama girişte kendisi yazar (kural izin verir) |
| passwordUpdatedAt | timestamp | — | Hayır | şifre güncelleme akışı yazar |
| uid | — | `doc.id` | Hayır (doküman kimliği) | |

> **Doğrulanamadı:** WP `create-user` uç noktasının yazdığı gerçek alan listesi bu depoda yok (WP eklentisi kapsam dışı); yukarıdaki tablo uygulamanın OKUDUĞU alanlara göre. `firebase-blueprint.json` `User` varlığı `uid` ve `fcmToken` alanlarını da sayıyor; uygulama bunlara bağımlı değil (`uid` = doküman kimliği, `fcmToken` varsayılan ""). WP dokümanındaki fazladan alan varsa farkı canlıda bir örnek kullanıcı dokümanıyla karşılaştırmak gerekir.

### K.4 Kural taslağı farkları (F1)

| Konu | Taslak (final) |
|---|---|
| orders/tickets create | `false` (hiçbir rol, admin dahil) |
| orders okuma | admin, garson, müdür (komi/mutfak/bar YOK) |
| orders güncelleme | yalnızca `acik→iptal` (müdür/admin); kapanış F7 |
| tickets okuma | admin; garson/müdür/komi: şube; mutfak/bar: şube ∧ `istasyon == rol` |
| yeni→hazirlaniyor | mutfak/bar (kendi istasyonu), müdür (şube), admin |
| yeni→hazir | **yalnızca bar** fişleri (bar, müdür, admin) |
| hazirlaniyor→hazir | istasyon rolü, müdür, admin |
| hazir→teslim | komi, garson, müdür, admin |
| iptal | `yeni`: garson/müdür/admin (şubedeki herhangi fiş); `hazirlaniyor/hazir`: müdür/admin |
| shifts / molalar | garson, mutfak, bar, komi (kendi vardiyası, kendi şubesi) |
| menü | `branches/{b}/menu/{i}`: şubenin 6 rolü okur, kimse yazamaz |
| `rate_limits/{uid}` | okuma/yazma `false` (admin dahil) |
| calls, audit_logs, users okuma | DEĞİŞMEDİ (admin/müdür/garson); mutfak/bar/komi çağrıları göremez |

### K.5 Menü senkronu karşılaştırması (yalnızca tasarım — **karar F2.1: yalnızca WP push, zamanlanmış uzlaştırma YOK**)

Hedef: WP `restoran-menu` → `branches/{branchId}/menu/{itemId}`. İki seçenek ve birleşik öneri:

| Ölçüt | A) WP push (WP kaydedince fonksiyonu çağırır) | B) Zamanlanmış function (WP'yi çeker) |
|---|---|---|
| Gecikme | Saniyeler | Aralık kadar (ör. 5–15 dk) |
| Yazma/okuma maliyeti | Yalnızca değişen ürünler | Her turda tüm menü çekilir; fark hesaplanmazsa gereksiz yazma (Blaze'de ücretli) |
| WP bağımlılığı | WP'nin sürekli güvenilir çıkış yapması; WP 503/ağ hatasında senkron kaybı (yeniden deneme WP'de) | WP kapalıyken bir sonraki turda kendini onarır; WP'ye yük/yetki: genel okuma ucu gerekir |
| Güvenlik | WP → fonksiyon çağrısını **HMAC imzalı** (paylaşılan sır, Secret Manager) yapar; Firebase servis hesabı JSON'u WP'ye KONMAZ | Fonksiyon WP'ye çıkış yapar; WP ucu salt-okunur ve imzalı/anahtarlı olmalı |
| Silme/değişiklik tespiti | WP olay verir (kaydet/sil) | Karşılaştırma gerekir (hash/updatedAt) |
| Operasyonel risk | Olay kaçarsa tutarsızlık sessiz kalır | Gecikme öngörülebilir, tutarsızlık kendini düzeltir |
| Yeni WP kodu | Evet (kanca + imza + yeniden deneme) | Evet (okuma ucu) ama basit |

**Öneri:** A + gece tam uzlaştırma (B'nin hafif sürümü): WP kaydedince `syncMenu` HTTPS fonksiyonu (HMAC) yalnızca değişen ürünleri yazar; günde bir zamanlanmış fonksiyon WP'den tam menüyü çekip `updatedAt`/hash farkıyla uzlaştırır. İstasyonsuz ürün senkronlanmaz; WP müdüre uyarı gösterir. Alan sahipliği: `tukendi` F6'da istemci/fonksiyon tarafından yazılır → senkron `tukendi`'yi **ezmemeli** (merge, bu alan hariç). Şube↔menü eşlemesi hâlâ açık soru (§14). **F1'de uygulanmaz.**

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

## 14. İlk turdaki açık sorular (ÇOĞU KARARLARLA KAPANDI — güncel liste: §15)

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

---

## 15. Açık sorular — F1.1 cevapları

| # | Soru | Durum | Cevap / sonuç |
|---|---|---|---|
| 1 | Şube ↔ menü eşlemesi | **Cevaplandı** | Her WP sitesi tek şube (`qmo_branch_id`). Menü senkronu o siteden `branches/{qmo_branch_id}/menu` yoluna yazar; çoklu şube = çoklu WP sitesi (her biri kendi `branchId`'siyle). |
| 2 | Dağıtım sırası | **Cevaplandı** | Onaylı sıra: uygulama sürümü yayını → `firestore.rules` birleştirme + deploy → `createStaffUser`/`updateStaffPassword` deploy → `USE_CLOUD_USER_CREATE=true`. |
| 3 | F7 "hesap ödendi" | **Cevaplandı** | Garson + müdür + admin "ödendi" diyebilir. Teslim olmamış (`teslim`/`iptal` dışı) fiş varsa **uyarı** (engel değil). Kapanış `closeOrder` fonksiyonuyla (toplam sunucuda hesaplanır). F7'de uygulanacak. |
| 4 | Fiyat tipi | **Cevaplandı** | **Kuruş, int** (`fiyat`, `toplam`). K.1'deki "TL ondalık" notu bu kararla değişti. |
| 5 | Garson "hazır" bildirimi (başka garsonun masası) | **Cevaplandı** | Hayır. Garson yalnızca kendi fişlerini dinler. |
| 6 | Blaze bütçe uyarısı | **Cevaplandı** | Kullanıcıda (Console'da kullanıcı kendisi ayarlar). |
| 7 | `EditUserDialog` rol değiştirme | **Sonraki aşama** | Yalnızca saha rolleri (garson/mutfak/bar/komi) arası, fonksiyonla (`updateStaffRole`, henüz yok). F1'de yalnızca etiket. |
| 8 | WP create-user akışı | **Cevaplandı** | Bir sürüm yedek olarak kalır, sonraki sürümde kaldırılır. |
| 9 | Şifre güncelleme | **Cevaplandı — F1.1'de yapıldı** | `updateStaffPassword` callable'ı (K.6); `PASSWORD_UPDATE_ENABLED` = `USE_CLOUD_USER_CREATE` (ayrı bayrak yok). |
| 10 | Mutfak/bar kiosk modu | **Cevaplandı** | Hayır. Ekran açık tutma (keepScreenOn) yeterli. |

### K.6 `updateStaffPassword` (F1.1, `functions/`)

Callable, `europe-west1`, `maxInstances: 5`. Deploy EDİLMEDİ; emülatörde test edildi. Girdi `{targetUid, sifre}`.

| Kural | Davranış |
|---|---|
| Çağıran | `createStaffUser` ile aynı denetim (`loadCaller`): `users/{uid}` var, `aktif != false` (alan yoksa aktif), `rol` ∈ {admin, mudur} (yalnızca `rol`; eski `role` alanı tanınmaz) |
| Müdür şubesi yok | `branchId` yok/boş/boşluk/string değil → `failed-precondition` "Hesabınıza şube atanmamış. Yöneticinize başvurun." (aynısı `createStaffUser`'da) |
| Admin | Herkesin şifresi (müdür dahil); kendi şifresi hariç |
| Müdür | Yalnızca kendi şubesindeki garson/mutfak/bar/komi; başka şube, müdür, admin → `permission-denied` |
| Kendi şifresi | Reddedilir (`permission-denied`); istemci akışı kullanılır |
| Doğrulama | Şifre 6..128 (`invalid-argument`); hedef yoksa `not-found` |
| Oran sınırı | `rate_limits/pwd_{callerUid}` = `{pencereBaslangic, sayac}`; 10 dk'da 10; `createStaffUser` sayacından AYRI belge, aynı yapı; kurallarda istemciye kapalı |
| Yazma | Auth şifresi → tek batch: `users/{target}.passwordUpdatedAt` (sunucu zamanı) + `audit_logs` ("Şifre Güncellendi"; şifre kayda GİRMEZ) |
| Kısmi hata | Şifre değiştikten sonra Firestore yazımı başarısız olursa şifre geri alınamaz → `success: true, kayitYazildi: false` döner, hata günlüğe düşer |

**Canlı veri notu (F1.1-a):** canlıdaki 8 `users` dokümanından 7'sinde `aktif`, 2'sinde `branchId` yok; 1'inde eski `role`/`uid` alanları var. Fonksiyonlar `aktif` yoksa aktif sayar; yalnızca `aktif == false` pasiftir. Şubesiz müdür işlem yapamaz (yukarıdaki mesaj). Yalnızca `role` alanı olan hesap yetkisizdir (`rol` zorunlu). Dokümanlar bu veriye göre elle düzeltilmedi (canlı yazma yasak).

---

## F2 — Garson elle sipariş + WP menü senkronu (uygulandı; deploy YOK)

Dal `claude/f2-siparis`. Fonksiyonlar yalnızca emülatörde test edildi; uygulamada `FeatureFlags.ORDERS_ENABLED = false` (hiçbir F2 ekranı görünmez). Asıl `firestore.rules`, WP eklentisi, workflow değişmedi.

**F2 kararları:** sipariş için `audit_logs` YAZILMAZ (sık); sorgu/sahiplik alanı `olusturanUid`; para alanları `fiyatKurus` / `araToplamKurus` (int kuruş). Menünün **tek kaynağı WP**: uygulamada menü düzenleme ve `upsertMenuItem` YOK.

### F2.1 Menü: `syncMenu` (HTTPS, europe-west1) — WP → Firestore sözleşmesi

**Çağrı:** WP, ürün/kategori kaydedildiğinde (ve elle "Menüyü eşitle" ile) **tam menüyü** POST eder.

```
POST https://europe-west1-<projectId>.cloudfunctions.net/syncMenu
Content-Type: application/json
X-QRS-Signature: t=<unix saniye>,v1=<hex HMAC-SHA256(MENU_SYNC_SECRET, "<t>.<ham gövde>")>
```

- Gizli anahtar: Secret Manager `MENU_SYNC_SECRET` (WP'de yalnızca aynı anahtar; Firebase servis hesabı JSON'u WP'ye konmaz).
- İmza **ham gövde baytları** üzerinden hesaplanır (yeniden JSON'a çevirmeden). `t`, sunucu saatinden en fazla **±5 dk** farklı olabilir (tekrar saldırısı). Karşılaştırma sabit zamanlı.
- Hatalar: imza yok/yanlış/biçimsiz/eski → **401**; POST dışı → **405**; JSON değil / `branchId` yok / `items` dizi değil / >2000 ürün → **400**; `branches/{branchId}` yok → **404**.

**Gövde:**

```json
{
  "branchId": "<qmo_branch_id>",
  "items": [
    {
      "id": 101,                     // WP ürün kimliği (sayı veya string) → Firestore itemId (string)
      "ad": "Izgara Köfte",          // 1..120
      "fiyatKurus": 25000,           // int, 0..10.000.000 (₺250,00)
      "istasyon": "mutfak",          // "mutfak" | "bar" — WP'de KATEGORİ düzeyinde atanır
      "kategori": "Ana Yemekler",    // 1..60
      "aktif": true,                 // isteğe bağlı, varsayılan true
      "sira": 3,                     // isteğe bağlı int, varsayılan 0
      "wpUpdatedAt": "2026-12-18T10:00:00Z"  // isteğe bağlı: ISO-8601 veya unix saniye
    }
  ]
}
```

**Eşitleme kuralları:** `branches/{branchId}/menu` gövdeyle **tam eşitlenir**: yeni ürün eklenir; `ad, fiyatKurus, istasyon, kategori, aktif, sira` (ve `wpUpdatedAt`) değişen güncellenir; listede olmayan → `aktif=false` (**silme yok**; eski fişler adı zaten kopyalar). Geçersiz satır (istasyonsuz, fiyatı tamsayı değil, adsız, yinelenen id) **atlanır** ve yanıtta raporlanır; atlanan mevcut ürün de pasifleşir ("istasyonsuz ürün satılmaz"). `syncMenu` **`tukendi` / `tukendiAt` / `tukendiUid` alanlarına dokunmaz** (merge yazımı). Başarılı her senkron `audit_logs`'a **tek** kayıt yazar (`actorUid: "wp-sync"`, `action: "Menü Senkronlandı"`, `details: "eklenen: X, güncellenen: Y, pasifleşen: Z[, atlanan: N]"`). 450 yazımlık parçalar halinde yazılır: yarıda kesilirse aynı gövdeyi tekrar göndermek güvenlidir (idempotent).

**Yanıt (200):** `{"ok": true, "branchId", "eklenen", "guncellenen", "pasiflesen", "degismeyen", "atlanan": [{"sira": <gövdedeki index>, "id", "neden"}]}` — WP, `atlanan` doluysa yöneticiye uyarı göstermeli.

**WP tarafı (yapılacak; bu dalda WP kodu değişmedi):** kategoriye `istasyon` alanı; kaydetme kancası + imza + yeniden deneme (5xx/ağ hatasında üstel bekleme; 4xx'te deneme yok); `MENU_SYNC_SECRET` ayarı; `atlanan` uyarısı.

### F2.2 `createOrder` (callable, europe-west1)

Girdi: `{orderId, branchId, tableId, items: [{itemId, adet, not?}]}`.

| Kural | Davranış |
|---|---|
| Çağıran | `users/{uid}` aktif, `rol` ∈ {garson, mudur, admin}; garson/müdür yalnızca kendi şubesi (başka → `permission-denied`), admin `branchId` vermek zorunda |
| `orderId` | İstemci üretir, `^[A-Za-z0-9_-]{8,64}$`; uygulama 20 karakter base62 (SecureRandom) |
| Kalemler | 1..40 kalem; `adet` tamsayı 1..50; `not` ≤140 → aksi `invalid-argument` (kalem sırası mesajda) |
| Masa | `tables/{tableId}` var ve aynı şubede, yoksa `failed-precondition` "Masa bulunamadı."; `masaAd = masaNo` |
| Menü | Ad/fiyat/istasyon **sunucuda** `branches/{b}/menu/{itemId}`'den; istemcinin gönderdiği fiyat yok sayılır. Yok/pasif → "Menüde olmayan ürün: X", tükendi → "Tükendi: X", bozuk tanım → "Ürün menüde eksik tanımlı: X" (`failed-precondition`) |
| Yazım | Tek transaction: `orders/{orderId}` + `tickets/{orderId}_mutfak` / `_bar` (boş istasyona fiş yok) |
| İdempotens | Aynı `orderId` + aynı içerik (`istekOzeti` = sha256(uid, şube, masa, kalemler)) → mevcut sonuç `tekrar: true`; farklı içerik/kullanıcı → `already-exists` |
| Oran sınırı | `rate_limits/ord_{uid}`, dakikada 30 (idempotent tekrar sayaç tüketmez) |
| Audit | YOK |

`orders/{orderId}`: `{branchId, tableId, masaAd, kaynak: "garson", olusturanUid, olusturanAd, createdAt, durum: "acik", araToplamKurus, fisler: [ticketId], istekOzeti}`.
`tickets/{id}`: `{orderId, branchId, tableId, masaAd, istasyon, kalemler: [{itemId, ad, adet, fiyatKurus, not?}], durum: "yeni", createdAt, olusturanUid, olusturanAd}`.
Yanıt: `{success, orderId, tekrar, fisler, araToplamKurus}`.

**Sorunlu kalemler (F2.1):** menü kaynaklı `failed-precondition` hatasında (yok/pasif/tükendi/bozuk) TÜM sorunlu kalemler tek hatada toplanır: `HttpsError.details = {unavailableItemIds: [itemId...]}` (HTTP gövdesinde `error.details`). Tek sorun → eski mesaj ("Tükendi: X"); birden çok → "Sipariş verilemeyen ürünler var (N): …". `invalid-argument` hatalarında liste yoktur.

**orderId yaşam döngüsü (F2.1, `PendingOrder`):** (1) **Kesin red** (yanıt geldi, ya da bağlantı HİÇ kurulamadı — connect aşaması, 3 deneme sonunda; `invalid-argument`, `failed-precondition`, `permission-denied`, `unauthenticated`, `resource-exhausted`, `not-found`) → hiçbir şey yazılmadı; sepet değişince yeni `orderId`. (2) **Belirsiz** (bağlantı kurulduktan sonra kopma/okuma hatası/yanıt zaman aşımı, 5xx, `internal`, `unavailable`, `deadline-exceeded`, `aborted`, anlaşılmaz 2xx) → `orderId` korunur; sepet DEĞİŞMEDEN tekrar gönderilir; değişirse gönderim engellenir ("Siparişlerim'i kontrol edin" + Sepeti temizle). (3) `already-exists` → belirsiz gibi. Sepet kimliği: masa + sıra bağımsız (itemId, adet, not). **Menü tazeliği:** sorunlu kalem listesi gelince menü otomatik tek seferlik yeniden okunur; sepette menüde olmayan/tükenen kalemler kırmızı işaretlenir, "Tükenenleri çıkar" tek dokunuşla çıkarır, işaretli kalem varken Gönder pasif; aşağı çekince menü yeniden okunur.

**Uygulama yeniden deneme:** yalnızca bağlantı KURULAMADIĞINDA (en fazla 2, 1 sn/2 sn). Yanıt alındıysa (5xx dahil) ya da yazma/okuma hatasında tekrar yok; kullanıcı "Tekrar gönder" derse **aynı `orderId`** kullanılır (başarıya ya da "Sepeti temizle"ye kadar korunur) → çift sipariş oluşmaz. `already-exists` → "Bu sipariş farklı içerikle gönderilmiş olabilir, Siparişlerim'i kontrol edin."

### F2.3 `setItemSoldOut` (callable, europe-west1)

Girdi `{branchId, itemId, tukendi: bool}`. Müdür yalnızca kendi şubesi, admin her şube (`branchId` zorunlu). Ürün yoksa `not-found`. Yazım: `tukendi, tukendiAt (sunucu), tukendiUid`. **Audit yok** (sık değişir). Oran sınırı `rate_limits/menu_{uid}` dakikada 60.

### F2.4 Uygulama (bayrak `ORDERS_ENABLED`)

- Garson: 2. sekme **"Siparişler"** (Siparişlerim + Yeni Sipariş); "Geçmiş" → Profilim > **İşlem Geçmişim** satırı. Bayrak kapalıyken eski düzen aynen.
- Yeni Sipariş: masa (tables, tek seferlik okuma) → kategori sekmeli menü (+/− 48 dp, not ≤140) → sepet özeti (₺ kuruştan) → Gönder / Sepeti temizle.
- Siparişlerim: `tickets where branchId==b && olusturanUid==uid orderBy createdAt desc limit 50`; dinleyici yalnızca sekme açıkken. Garson `yeni` fişi iptal eder (istemci geçişi: `durum, iptalAt, iptalEdenUid, iptalEdenAd`).
- Menü ekranı (yalnızca okuma + tükendi anahtarı): müdürde üst çubuk "Menü" simgesi, adminde BranchDetailScreen "Menü" düğmesi. Menü boşsa "Menü henüz WP'den aktarılmadı".
- İndeks (`firestore.indexes.json`, deploy YOK): `tickets (branchId ASC, olusturanUid ASC, createdAt DESC)`.

### F2.5 Emülatör tohumu: `scripts/seed-menu`

```
cd functions && npx firebase emulators:exec --only firestore --project demo-qrservis \
  "node ../scripts/seed-menu/seed-menu.mjs --project demo-qrservis --branch b1"
```

Proje kimliği `demo-` ile başlamıyorsa ya da `FIRESTORE_EMULATOR_HOST` yoksa **çıkış kodu 2** ile reddeder (canlıya yazamaz; testle doğrulandı). 7 ürün (101–104 mutfak, 201–203 bar) + 4 masa yazar.

### F2.6 Günlük okuma tahmini (şube başına) [Tahmin]

| Kaynak | Varsayım | Okuma/gün |
|---|---|---|
| Menü (dinleyicisiz, oturum başına önbellek) | 80 ürün × 3 açılış × 5 garson | ~1.200 |
| Masalar (tek seferlik) | 20 masa × 3 × 5 | ~300 |
| Siparişlerim dinleyicisi | açılışta ≤50 + her fiş değişikliğinde 1; 5 garson × 4 açılış × 50 + ~300 değişiklik | ~1.300 |
| Müdür/admin menü ekranı | 80 × 3 | ~240 |
| Fonksiyonlar (createOrder başına masa + ≤40 menü + sipariş + oran) | 150 sipariş × ~8 | ~1.200 |
| **Toplam** | | **~3–5 bin** (Firestore günlük ücretsiz kotası 50 bin okuma; Blaze'de de geçerli) |

Not: önbellek uygulama süreci boyunca tutulur; garsonun "menüyü yenile" ihtiyacı (tükendi değişince) Yeni Sipariş'te yoktur — tükenen ürünü sunucu reddeder ve mesajda adını verir.


---

## F3 — Mutfak / bar istasyon ekranı (uygulandı; deploy YOK)

Dal `claude/f3-istasyon`. Hepsi `FeatureFlags.ORDERS_ENABLED` arkasında; kapalıyken mutfak/bar/komi "Yakında" görür. Asıl `firestore.rules`, WP, workflow değişmedi.

### F3.1 Ekran ve dinleyiciler

| Dinleyici | Sorgu | İndeks (`firestore.indexes.json`, deploy YOK) |
|---|---|---|
| Aktif | `branchId==b, istasyon==x, durum in [yeni, hazirlaniyor], orderBy createdAt asc, limit 60` | `tickets(branchId, istasyon, durum, createdAt ↑)` |
| Hazır | `branchId==b, istasyon==x, durum==hazir, hazirAt >= şimdi−30dk, orderBy hazirAt desc, limit 30` | `tickets(branchId, istasyon, durum, hazirAt ↓)` |

**Neden iki sorgu:** tek sorguya `hazir` eklemek sınırsız büyür (garson teslim işaretlemezse hazır fişler birikir ve her açılışta okunur). Hazır sorgusu 30 dk ve 30 doküman ile sınırlıdır.

- **Hazır penceresi:** sorgu sınırı ekran açılışında hesaplanır; görüntüde istemci süzgeci `hazirAt > şimdi−30 dk` (tam sınırda gizli, `HazirWindow`) mevcut tek zamanlayıcıyla uygulanır. Sorgu **her 15 dk'da** ve **ön plana dönüşte** yeni sınırla yeniden kurulur.
- **Yaşam döngüsü:** dinleyiciler yalnızca ekran ÖN PLANDAYKEN açıktır (ON_START açar, ON_STOP kapatır). `FLAG_KEEP_SCREEN_ON` eşdeğeri `View.keepScreenOn` yalnızca bu bileşen kompozisyondayken.
- **Kart:** büyük masa adı, `adet × ad`, not vurgulu, bekleme rozeti (`createdAt`'ten; "Hazırlanıyor" sütununda da toplam bekleme), oluşturan, bekleyen yazma varsa "Gönderiliyor…". Ekran başına TEK zamanlayıcı; `LazyColumn` key = ticketId.
- **Gecikme eşikleri** (`StationUrgency`, tek yer, testli; alt uç dahil): mutfak 10/20 dk, bar 3/6 dk (normal / dikkat-amber / gecikti-kırmızı; renge ek olarak metin ve semantics).
- **Düzen:** ≥600 dp üç sütun (Yeni | Hazırlanıyor | Hazır); dar ekranda sayaçlı üç sekme.
- **Eylemler (KARAR 6):** mutfak yeni→"Onayla"→hazirlaniyor→"Hazır"; bar yeni→"Hazır" doğrudan (isterse "Onayla"). Alan adları kural taslağıyla birebir (`hazirlaniyorAt/hazirlayanUid/Ad`, `hazirAt/hazirEdenUid/Ad`); yapan adı boşsa kullanıcı adına/rol etiketine düşer (kural boş adı reddeder).
- **Geri al:** "Hazır"dan sonra 5 sn snackbar → `hazir→hazirlaniyor` `{durum, geriAlmaAt, geriAlanUid}`. **Kural (yeni):** yalnızca `hazirEdenUid == auth.uid`, `request.time < hazirAt + 60 sn`, teslim edilmemiş (durum hâlâ `hazir`), istasyon yetkisi. Bar'ın doğrudan `yeni→hazir` yaptığı fiş de `hazirlaniyor`'a döner. `hazirAt/hazirEden*` eski değerinde kalır; sonraki "Hazır" üzerine yazar.
- **Çevrimdışı:** yazmalar Firestore önbelleğine gider; bekleyen yazmada (`hasPendingWrites`) kartta "Gönderiliyor…" ve düğmeler pasif. İki cihaz aynı fişe dokunursa ikincisi sunucuda reddedilir (çevrimdışıysa sonradan); uyarı: **"Bu fiş başka bir cihazda güncellenmiş."** (transaction kullanılmaz: çevrimdışı çalışmaz).

### F3.2 Kaçan fişler (kalıcı taban)

- **Yeni fiş (`NewTicketDetector`):** taban `lastSeenCreatedAt` (SharedPreferences, şube+istasyon anahtarlı). Her anlık görüntüde `durum==yeni && createdAt > lastSeen` olanlar TEK ses + "N yeni fiş" bandı üretir; sonra `lastSeen` = en büyük `createdAt` (tüm durumlar, başka cihazda hazırlanmaya alınanlar dahil). İlk kurulumda (değer yok) sessiz taban. Arka planda gelenler dönüşte tek uyarıyla bildirilir; canlı gelenler aynı yoldan geçer (ilk-snapshot/önbellek ayrımına bağlı değil).
- **Garson (`ReadyTicketDetector`):** taban `lastSeenHazirAt` (şube+uid anahtarlı); `durum==hazir && hazirAt > lastSeen` → tek ses + snackbar ("Masa 5 · Mutfak hazır" / "N fiş hazır"). İlk kurulumda sessiz.
- **Garson dinleyicisi `WaiterMainScreen`'e taşındı:** ön plandayken (ON_START/ON_STOP) sekmeden bağımsız çalışır; "Çağrılar" sekmesindeyken de hazır sesi duyulur. Okuma: ilk yükleme ≤50, oturum başına bir kez (F2'deki sekme başına açılıştan daha az).
- **Ses anahtarı:** Ayarlar > "Sipariş fişi sesleri" (yeni fiş + hazır fiş için ortak, varsayılan açık; yalnızca `ORDERS_ENABLED` iken görünür). Ses/hacim/titreşim ayarları "sipariş" çağrı sesinden gelir.

### F3.3 Müdür / admin

Aynı `StationBoardScreen` bileşeni; `branchId` ve `istasyon` açıkça verilir (F4 panosu da buradan kullanır). Müdür: üst çubukta "İstasyonlar" simgesi → mutfak/bar seçici. Admin: `BranchDetailScreen`'de "İstasyonlar" düğmesi (seçili şube). Eylemler kendi uid'leriyle kaydedilir; geri al yalnızca kendi "hazır"ını alır.

### F3.4 BİLİNEN SINIR — arka plan bildirimi yok

**Uygulama ön planda değilken (ekran kilitli, başka uygulamada, süreç öldürülmüş) hiçbir anlık uyarı gelmez.** Kaçan fişler yalnızca uygulama ön plana dönünce (tek ses + "N yeni fiş" / "N fiş hazır") bildirilir; tarama gecikmesi kadar geç. Mutfak/bar tabletinin şarjda ve ekranının açık (uygulama ön planda) olması operasyonel şarttır. FCM ile arka plan bildirimi **Blaze'e geçişten sonra ayrı aşamadır** (F3 kapsamında değil). Komi ekranı F4'tür.

### F3.5 Günlük okuma tahmini (istasyon başına) [Tahmin]

| Kaynak | Varsayım | Okuma/gün |
|---|---|---|
| Aktif sorgu: fiş oluşumu + her durum değişikliği | ~100–150 fiş × ~3 olay (yeni, hazırlanıyor, hazır) | ~300–450 |
| Hazır sorgu: hazır olan + her 15 dk yeniden kurulum + ön plana dönüş | ~100–150 + (12 saat × 4 kurulum × ≤~10 fiş) | ~300–600 |
| İlk yüklemeler (ön plana dönüş, ≤60 aktif fiş; çoğu önbellekten) | günde ~5 dönüş × ~10–20 fiş | ~50–100 |
| **Toplam** | | **~700–1.200** (istasyon başına; müdür panosu açıkken ek aynı miktar) |

Zayıf nokta: yeniden kurulan dinleyicinin değişmemiş dokümanları yeniden faturalandırıp faturalandırmadığı (önbellek/resume token) ölçülmedi; kötü durum "her kurulumda tüm sonuç" ≈ +%50.

---

## F5a — QR siparişleri onay-bağlı fişe dönüşür (sunucu; uygulandı; deploy YOK)

### Bugünkü giriş yolu (doğrulanamadı)
WP, `calls/siparis` belgesini yazar (muhtemelen Firestore REST + servis hesabı JWT; `docs/FCM_PLAN.md`: `QMO_Firestore`). WP kodu bu depoda yok → **bilinmiyor/doğrulanamadı**. Çağrı kalemleri `[{urunAdi, adet, notOrijinal, notTr}]`; `itemId` yok, yalnızca `masaNo`. Garson çağrıyı uygulamada onaylar (`onaylayanUid`, `onaylayanAd`, `onaylandiAt`, `durum:"onaylandi"`).

### Akış (onay açığı kapalı)
1. WP önce `calls/siparis` yazar, dönen belge kimliğini (`callId`) alır.
2. WP `createQrOrder`'ı çağırır. Sunucu doğrular, `orders/qr_{branchId}_{wpOrderId}` yazar: `durum:"onay_bekliyor"`, `kaynak:"qr"`, `callId`, `kalemler` (menüden çözülmüş anlık görüntü), `olusturanAd:"QR Menü"`. **FİŞ YAZMAZ.** `calls`'a dokunmaz.
3. Garson çağrıyı onaylar → `onQrCallUpdated` (Firestore tetikleyici, europe-west1) `bekliyor→onaylandi` görür, bağlı `onay_bekliyor` siparişi bulur (`orders where callId==`), **tek transaction'da** fişleri yazar (mutfak/bar; `olusturanUid/Ad` = onaylayan garson; `kaynak:"qr"`, `musteriNotu`, uyarılı kalemler), sipariş `durum:"acik"`.
4. Çağrı iptal → `bekliyor→iptal`: sipariş `durum:"iptal"`, fiş yok.
5. Tetikleyici idempotent (sipariş `onay_bekliyor` değilse işlem yok). Bağlı sipariş yoksa (eski WP / `createQrOrder` başarısız) sessiz geçer; bugünkü davranış sürer. Yalnızca `tip=="siparis"` ve `bekliyor→onaylandi|iptal`; diğer geçişler/tipler işlem yok.

Garsonun mevcut Siparişlerim + hazır sesi QR siparişlerini de kapsar (fiş `olusturanUid` = onaylayan). Menü anlık görüntüsü **sipariş anındadır** (onay anında yeniden okunmaz): ürün müşteri sipariş verirken tükendiyse uyarı onayda da korunur.

### WP sözleşmesi
`POST https://europe-west1-<proje>.cloudfunctions.net/createQrOrder`, `Content-Type: application/json`, başlık `X-QRS-Signature`.

```json
{
  "branchId": "b1",
  "tableId": "abc123",
  "masaNo": "5",
  "wpOrderId": "10452",
  "callId": "<calls/siparis belge kimliği>",
  "items": [ {"itemId": "201", "adet": 2, "not": "az pişmiş"}, {"itemId": "305", "adet": 1} ],
  "musteriNotu": "Acısız lütfen"
}
```
- `tableId` **veya** `masaNo` (tableId öncelikli; masaNo şubede tek masayla eşleşmeli, metin/sayı denenir).
- `wpOrderId`: 1-64, yalnızca harf/rakam/tire (**alt çizgi yok**). Sipariş kimliği = `qr_{branchId}_{wpOrderId}`.
- `callId` zorunlu. `items` 1-40, `adet` 1-50, `not` ≤140. `musteriNotu` ≤300. İstemci fiyat/ad/istasyonu yok sayılır.
- Şubede `siparisAkisi == 'uygulama'` değilse 409.

**Başarı (200):** `{"ok":true,"orderId":"qr_b1_10452","tekrar":false,"durum":"onay_bekliyor","araToplamKurus":67000,"uyarilar":[{"itemId":"305","ad":"Sufle","neden":"tukendi"}]}` — `neden`: `tukendi` | `pasif`. Bu ürünler reddedilmez; fiş/Siparişlerim kartında kırmızı "TÜKENDİ/PASİF" satırı olarak görünür.

### İmza (şube başına anahtar)
`siteKey = HMAC-SHA256(QR_ORDER_SECRET, "qr:" + branchId)` (hex). Her WP sitesi yalnızca KENDİ şubesinin `siteKey`'ini alır; ana sır WP'ye verilmez, eşleme tablosu yoktur. Sunucu anahtarı gövdedeki `branchId`'den türetir. syncMenu aynı şemayı `"menu:" + branchId` ve `MENU_SYNC_SECRET` ile kullanır (**BU DEĞİŞİKLİK syncMenu'yü kıran bir değişikliktir: deploy'da WP sitelerine yeni siteKey'ler verilmeden açılmamalı**).

Başlık: `X-QRS-Signature: t=<unix saniye>,v1=<hex HMAC-SHA256(siteKey, "<t>.<ham gövde>")>`, saat ±5 dk.

```php
$raw  = wp_json_encode($payload);          // GÖNDERİLEN ham dizgi ile imzalanan AYNI olmalı
$t    = time();
$sig  = hash_hmac('sha256', $t . '.' . $raw, $site_key);   // $site_key: bu şubenin siteKey'i
$resp = wp_remote_post($url, [
  'headers' => ['Content-Type' => 'application/json', 'X-QRS-Signature' => "t=$t,v1=$sig"],
  'body'    => $raw,                        // yeniden kodlama yok
  'timeout' => 15,
]);
```
Anahtar üretimi (tek seferlik, ekrana yazar, dosya yazmaz, sır argüman değil ortam değişkeni):
`read -rs QR_ORDER_SECRET && export QR_ORDER_SECRET; node scripts/derive-site-key/derive-site-key.mjs qr <branchId>` (menü için `menu` ve `MENU_SYNC_SECRET`).

### Hata kodları ve yeniden deneme kuralı
| HTTP | Durum | WP |
|---|---|---|
| 200 | oluştu / `tekrar:true` | tamam |
| 400 | gövde/alan geçersiz | **yeniden deneme yok**; düzelt |
| 401 | imza/saat/anahtar | yeniden deneme yok; anahtarı ve saati kontrol et |
| 404 | şube veya masa yok / masaNo belirsiz | yeniden deneme yok |
| 405 | POST değil | — |
| 409 | `kod: akis-kapali` (şube bayrağı) veya `kod: farkli-icerik` (aynı wpOrderId, farklı içerik) | yeniden deneme yok |
| 422 | `kod: yonlendirilemeyen-urun`, `itemIdler`: menüde belge yok / istasyon-fiyat bozuk | yeniden deneme yok; menü senkronunu kontrol et |
| 429 | şube başına 60/dk | **dk sonra yeniden dene** (aynı wpOrderId) |
| 5xx / ağ hatası | sunucu | **aynı `wpOrderId` ile yeniden dene** (idempotent) |

Kural: yalnızca 5xx, ağ hatası ve 429'da, **aynı `wpOrderId` ve aynı içerikle** yeniden denenir; 4xx (429 hariç) denenmez. Yinelenen çağrı yeni sipariş üretmez.

### Kurallar (`firestore.rules.f1-taslak`)
Değişiklik gerekmedi: geçişler `olusturanUid`'e bağlı değil. `f1.test.mjs` yeni test: QR fişi (kaynak/musteriNotu/uyarılı kalem) mutfak akışı, garson teslim/yeni iptal, hazirlaniyor iptali yalnız müdür, istemci QR fişi oluşturamaz. Gerçek `firestore.rules` DEĞİŞMEDİ.

### Uygulama
İstasyon kartında "QR" rozeti, müşteri notu vurgusu, uyarılı kalem kırmızı zeminde "⚠ TÜKENDİ/PASİF" metniyle (yalnız renk değil) + TalkBack açıklaması. Siparişlerim kartında aynı uyarı ve QR etiketi.

### F4 notu
Masa bazlı garson görünümü (masadaki tüm fişler/QR dahil) F4'te; F5a yalnız "benim onayladığım fişler" listesini besler.

### Bilinen sınırlar
- WP kodu doğrulanamadı: çağrı → `createQrOrder` sırası WP tarafında uygulanmalı; `createQrOrder` yazılmadan çağrı onaylanırsa o sipariş fişsiz kalır (bugünkü davranış).
- Tetikleyici at-least-once; idempotency sipariş durumuyla sağlanır. Tetikleyici gecikmesi fişin birkaç saniye geç düşmesine yol açabilir (cihazda ölçülmedi).
- Çağrıda `onaylayanUid` WP kullanıcı kimliği tipinde olabilir; metne çevrilir. Boşsa fiş `olusturanUid` boş kalır ve garsonun listesinde görünmez, istasyonda görünür.
- Emülatör testleri tetikleyici çekirdeğini doğrudan çağırır; gerçek `onDocumentUpdated` dağıtımı doğrulanamadı.
- `firestore.rules` (gerçek) hâlâ F1 kuralları değil; QR akışı F1 taslağının dağıtımına bağlı.

---

## F4 — Komi ekranı, teslim, masa görünümü, müdür panosu (uygulandı; deploy YOK; `ORDERS_ENABLED` arkasında)

### Okuma yolu: şube geneli TEK fiş dinleyicisi
`tickets where branchId==b, durum in [yeni, hazirlaniyor, hazir], createdAt >= şimdi−12 sa, orderBy createdAt desc, limit 200`. Komi, masa görünümü ve pano aynı akışı kullanır (`AppViewModel.openBranchTickets`); ekran yalnızca ön plandayken açık (ON_START/ON_STOP), 15 dk'da bir pencere sınırı yenilenir. Liste 200'e ulaşırsa ekranda "Liste kısaldı" uyarısı çıkar. **`olusturanUid`'e bakılmaz**: WP panelinden onaylanan QR fişleri (olusturanUid = WP numarası) masa görünümünde ve komide görünür. İndeks: `tickets (branchId, durum, createdAt desc)`.

### A) Komi ("Ekranım")
Şubenin `hazir` fişleri (iki istasyon), `hazirAt` artan (en eski üstte), masa büyük, QR rozeti, müşteri notu, uyarılı kalem. **"Teslim edildi"** (≥56dp): `{durum:'teslim', teslimAt, teslimEdenUid, teslimEdenAd}` — taslak kural alanlarıyla birebir (kural F1'de vardı; F4'te yalnız test eklendi). Yeni hazır fişte tek ses + "N fiş hazır": `ReadyTicketDetector`, kalıcı taban `lastSeenHazirAt_{şube}_komi_{uid}` (garsonun tabanıyla çakışmaz). Garson ve müdür de masa görünümünden teslim edebilir.

### Teslimi geri al (karar)
Kural: `teslim → hazir`, yalnızca `resource.teslimEdenUid == auth.uid`, `request.time < teslimAt + 60 sn`, `changedKeys ⊂ [durum, teslimGeriAlmaAt, teslimGeriAlanUid]`, `teslimGeriAlmaAt == request.time`, `teslimGeriAlanUid == auth.uid`. Başkasının teslimini müdür/admin de geri alamaz. Arayüz: teslimden sonra 5 sn "Geri al" snackbar'ı. Geri alınan fiş `hazir`'a eski `hazirAt` ile döner (komi sırası ve 5/10 dk sayacı özgün hazır zamanından sürer; ses tabanı geçildiği için yeniden ses çalmaz).

### B) Masa görünümü (garson "Siparişler → Masalar", müdür panosu)
Masa başına açık fişler: yeni/hazırlanıyor/hazır sayıları, en eski bekleme, QR rozeti; masa açılınca fişler ve hazırda "Teslim edildi". Sıra: hazır fişi olan masalar, sonra en uzun bekleyen. Dinleyici yalnızca bölüm görünürken.

### C) Müdür panosu (üst çubukta "Pano")
İki istasyon sayaçları + "Gecikti" sayısı; dikkat/gecikmiş fişler (mevcut `StationTicketCard`, salt okunur + aciliyet rengi); **onay bekleyen QR siparişleri** (yalnızca gösterim: `orders where branchId==b, durum=='onay_bekliyor', createdAt >= şimdi−12 sa, limit 50`; müdür bunu kurallarda okuyabilir, iptal/onay yapamaz; onay garson çağrısındadır); masa özeti. İndeks: `orders (branchId, durum, createdAt desc)`. İstasyon seçiciye geçiş korunur.

### Eşikler
Yeni/hazırlanıyor: F3 (mutfak 10/20 dk, bar 3/6 dk, oluşturulmadan beri). **Hazır (teslim bekleme): 5 dk dikkat, 10 dk acil**, `hazirAt`'tan beri (`StationUrgency.HAZIR_*`). "Dikkat/gecikmiş" listesi dikkat eşiği ve üstünü içerir.

### Okuma maliyeti (tahmin; konsoldan ölçülmedi)
Dinleyici açılışı ≈ aktif fiş sayısı (tipik 20–60). Her durum geçişi, dinleyen cihaz başına 1 okuma; sonuç kümesinden çıkan (teslim/iptal) fiş için ek okuma varsayılmıyor. Örnek: 150 fiş/gün × 3 geçiş × 8 dinleyen cihaz ≈ 3.600 okuma/gün + ön plana dönüşlerde yeniden kurulumlar (açılış başına ≈ aktif fiş sayısı). Pano ek olarak onay bekleyen QR sorgusunu (genelde 0–5 belge) açar. 15 dk'lık pencere yenilemesi her ekranda açılış maliyetini bir kez daha öder (≈ 4 × aktif fiş/sa).

### Bilinen sınırlar
- WP numaralı `olusturanUid`'li fişlerde garsonun "Siparişlerim" hazır sesi çalmaz (o dinleyici `olusturanUid == uid`); bu fişlerin sesi komi ekranında, görünürlüğü masa görünümünde.
- 12 saatten eski takılı (teslim/iptal edilmemiş) fişler masa/komi/pano listesinden düşer; temizlik F7 (sipariş kapatma).
- Onay bekleyen QR siparişi 12 saatten eskiyse panoda görünmez (yalnız gösterim; otomatik temizlik yok).
- Teslimi geri alma yalnızca 60 sn ve yalnızca teslim eden içindir; çevrimdışı/gecikmeli yazmada sunucu saati penceresi aşılırsa reddedilir (yarış mesajı gösterilir).
- Gerçek `firestore.rules` F1 kurallarını içermiyor; F4 taslağın dağıtımına bağlı (deploy yasak, yapılmadı). Cihazda davranış (ses, snackbar, kaydırma) doğrulanamadı.

---

## F5c — Porsiyon/ekstra ve tükendi bilgisinin WP'ye ulaşması (uygulandı; deploy YOK)

WP kaynağı (qr-menu-suite main 1c199c7, kullanıcı incelemesi): porsiyon `RMA_Porsiyon` / `_rma_porsiyonlar` `{ad, fark}` (fark taban fiyata eklenen TL, negatif olabilir, kimlik yok, en çok 10); ekstra `RMA_Ekstra` yeniden kullanılan listeler `{ad, fiyat}` (kimlik yok), azami seçim site geneli `RMA_Ekstra::AZAMI_SECIM`; WP sipariş anında birim fiyatı kendisi hesaplar (`qmo_siparis_kalem_unit_price`: kampanya + kombin taban + porsiyon farkı + ekstralar); WP'nin kendi tükendisi `_rma_tukendi`.

### syncMenu — ürün satırına eklenen alanlar (hepsi isteğe bağlı; yoksa bugünkü davranış)
```json
{
  "id": "201", "ad": "Lahmacun", "fiyatKurus": 10000, "istasyon": "mutfak", "kategori": "Ana", "aktif": true,
  "wpTukendi": false,
  "porsiyonlar": [ {"id": "Normal", "ad": "Normal", "fiyatKurus": 10000}, {"id": "Duble", "ad": "Duble", "fiyatKurus": 16000} ],
  "ekstralar":   [ {"id": "Ekstra peynir", "ad": "Ekstra peynir", "fiyatKurus": 2500}, {"id": "Acı", "ad": "Acı", "fiyatKurus": 0} ],
  "ekstraMaks": 3
}
```
- **WP porsiyonda FARK DEĞİL MUTLAK fiyat gönderir**: `fiyatKurus = (taban + fark) × 100`. Fark negatifse sonuç yine ≥ 0 olmalı.
- Kimlik = ad (WP'de kimlik yok). `id` gönderilmezse `ad` kullanılır. Metin, ≤60 karakter, ürün içinde benzersiz; karşılaştırma **büyük/küçük harf duyarsız + trim** (Türkçe yerel ayar).
- `porsiyonlar` 1–10 (boş liste = porsiyonsuz ürün), `ekstralar` 1–30, fiyat 0–10.000.000 kuruş tam sayı. Porsiyon varsa **seçim zorunlu**, taban fiyat kullanılmaz.
- `ekstraMaks`: WP her ürüne `AZAMI_SECIM`'i yazar; sunucu üründeki ekstra sayısıyla sınırlar (yoksa = ekstra sayısı).
- `wpTukendi`: `_rma_tukendi`. Uygulamanın `tukendi` alanına DOKUNULMAZ.
- Tam eşitleme: alan gönderilmezse veya boşsa belgeden silinir. **Geçersiz porsiyon/ekstra satırı → ürün atlanır** (`atlanan` içinde neden).
- Cevaba `menuSurum` eklendi.

### Sipariş kalemi
`{itemId, porsiyonId?, ekstraIdler?[], adet, not?}` (+ QR'da `birimFiyatKurus`). `ekstraIdler` ≤10, tekrarsız (harf duyarsız).
- **Garson (createOrder):** birim fiyat menüden = porsiyon (mutlak; yoksa taban) + ekstralar. Bilinmeyen/eksik porsiyon, bilinmeyen ekstra, porsiyonsuz üründe porsiyon, `ekstraMaks` aşımı → `failed-precondition` + `unavailableItemIds` ("Porsiyon seçilmeli: X", "Porsiyon menüde yok: X (p)", "Ekstra menüde yok: X (e)", "En fazla N ekstra: X"); uygulama menüyü otomatik yeniler. **Bilinen sınır: garson siparişinde kampanya/kombin fiyatı yok (menü fiyatı); F7'de ele alınacak.**
- **QR (createQrOrder):** fiyat kaynağı **WP**: her kalemde `birimFiyatKurus` ZORUNLU (WP'nin imzalı sunucu hesabı; müşteri girdisi değil). Sunucu porsiyon/ekstra adlarının menüde var olduğunu yine doğrular (mutfak için); yoksa **422** (`itemIdler`). WP fiyatı menü hesabından **%50'den fazla** saparsa sipariş reddedilmez: `orders.fiyatFarkUyari = true`, yanıtta `fiyatFarkUyari`, sunucu logu. Anlık görüntüde `menuFiyatKurus` denetim için tutulur (fişe taşınmaz).
- İdempotency özeti: `[itemId, porsiyon, sıralı ekstralar (harf duyarsız), adet, not, (QR) birimFiyatKurus]`.
- Fiş kalemi: `fiyatKurus` = BİRİM fiyat, `porsiyonAd`, `ekstraAdlar[]`. İstasyon kartında porsiyon başlıkta "(Duble)", ekstralar ayrı vurgulu satırda "+ Ekstra peynir, + Acı"; Siparişlerim, komi ve masa kartlarında aynı.

createQrOrder örnek gövde:
```json
{
  "branchId": "b1", "tableId": "abc123", "wpOrderId": "10452", "callId": "<calls/siparis id>",
  "items": [
    {"itemId": "201", "porsiyonId": "Duble", "ekstraIdler": ["Ekstra peynir", "Acı"], "adet": 2, "birimFiyatKurus": 17500, "not": "az pişmiş"},
    {"itemId": "305", "adet": 1, "birimFiyatKurus": 3000}
  ],
  "musteriNotu": "Acısız lütfen"
}
```

### Tükendi: iki kaynak
Etkin tükendi = `tukendi || wpTukendi`; createOrder (red), createQrOrder (`uyari: "tukendi"`), uygulama menü/sipariş ekranı ve menuStatus bunu kullanır. Uygulamadaki anahtar yalnızca `tukendi`'yi değiştirir; `wpTukendi` true ise anahtar pasif + "WP'de tükendi".

### menuStatus — WP etkin tükendi listesini ÇEKER
WP hosting'i gelen POST'larda aralıklı 503 verdiği için itme yok.
`GET https://europe-west1-<proje>.cloudfunctions.net/menuStatus?branchId=b1`
Başlık: `X-QRS-Signature: t=<unix saniye>,v1=<hex HMAC-SHA256(siteKey, "<t>.menuStatus:<branchId>")>`, `siteKey = HMAC-SHA256(MENU_SYNC_SECRET, "menu:" + branchId)` (syncMenu ile aynı anahtar), saat ±5 dk.

```php
$t   = time();
$sig = hash_hmac('sha256', $t . '.menuStatus:' . $branch_id, $site_key);
$res = wp_remote_get(add_query_arg('branchId', rawurlencode($branch_id), $url), [
  'headers' => ['X-QRS-Signature' => "t=$t,v1=$sig"], 'timeout' => 5,
]);
```
Yanıt 200: `{"ok":true,"branchId":"b1","tukendiItemIds":["201","305"],"surum":42,"guncellendiAt":"2026-12-19T10:00:00.000Z"}`.
Hatalar: 400 branchId, 401 imza/saat, 404 şube yok, 405 GET değil, 429 oran sınırı.

- **Önerilen WP önbelleği: 60 sn transient** (`set_transient("qrs_menu_status_$branch", $body, 60)`); `surum` değişmediyse menü yeniden işlenmez. menuStatus erişilemezse **menüyü açık bırak** (fail-open): createQrOrder tükendi ürünü yine `uyari` ile işaretler.
- Okuma: **tek doküman** (`branches/{b}/meta/menuStatus`). Meta yoksa (syncMenu henüz çalışmadı) şube varlığı için ikinci okuma. İmza hatası ve 429'da okuma yok.
- Meta belgesi `{tukendiItemIds (sıralı), surum, guncellendiAt}`; istemci kuralı yok (sunucuya özel). `setItemSoldOut` ürün + meta'yı TEK transaction'da günceller, küme değişince `surum` +1 (aynı küme → sabit). `syncMenu` sonunda uzlaştırır: meta yoksa oluşturur (**geri doldurma**: F2'den kalan `tukendi:true` ürünler), küme farklıysa yazar ve `surum` +1. **Deploy sonrası her şube için bir kez syncMenu çalıştırılmalı.** `surum` şube belgesinde DEĞİL: şube belgesini her personel cihazı canlı dinliyor.
- Oran sınırı: **bellek içi**, şube başına instance başına 30/dk (maxInstances 5 → kaba tavan ≈150/dk). Firestore'a sayaç yazmaz (tek okuma korunur); soğuk başlatmada sıfırlanır.
- Okuma tahmini [tahmin]: şube başına en çok 1 istek/60 sn (transient) → ≤1.440 okuma/gün, yalnızca menü trafiği varken.

### Bilinen sınırlar
- Porsiyon/ekstra düzeyinde tükendi YOK (ürün düzeyinde); WP biten ekstrayı senkrondan çıkararak kapatır.
- Garson siparişinde kampanya/kombin fiyatı yok (F7).
- QR fiyatı WP'ye güvenir; %50+ sapma yalnızca işaretlenir (pano/rapor gösterimi sonraki aşamada).
- Pasif (aktif=false) ürünün `porsiyonlar` alanı son başarılı senkronda kalır; QR'da "pasif" uyarısıyla kabul edilir (fiyat WP'den geldiği için tutar etkilenmez).
- Bir ekstradaki geçersiz veri (ör. tekrarlanan ad) ürünün tamamını atlatır ve pasifleştirir.

## F5d — Masaların WP'den senkronu (uygulandı; deploy YOK)

Canlıda `tables` koleksiyonu boştur [Kesin, okuma]; WP çağrılarında `masaNo` WP slug'ıdır ("bahce-6", "masa-2", "31"). Masa kaynağı WP olur; uygulamada elle masa eklenmez.

### syncMenu — opsiyonel `masalar`
```json
{ "branchId": "b1", "items": [ ... ],
  "masalar": [ {"slug": "bahce-6", "ad": "Bahçe 6"}, {"slug": "31", "ad": "Masa 31"} ] }
```
- `slug`: `^[a-z0-9-]{1,64}$` (alt çizgi yok). `ad`: ≤60 karakter, kırpılır; yoksa/boşsa slug. En çok **300** masa; fazlası, `masalar` liste değilse (null dahil) → **400** ve hiçbir şey yazılmaz (ürünler dahil).
- Belge: `tables/{branchId}__{slug}` — `branchId`, `masaNo = slug`, `ad`, `aktif`, `kaynak: "wp"`, `wpUpdatedAt` (senkron zamanı; yalnızca değişimde yazılır), `createdAt` (ilk yazım).
- **Tam eşitleme:** listede olan eklenir/güncellenir (`aktif: true`); listede **olmayan `kaynak:"wp"` masa silinmez, `aktif: false` olur**; geri gelince tekrar `aktif: true`. **`kaynak`'ı olmayan (elle eklenmiş) masalara dokunulmaz.** Elle eklenmiş belgenin kimliği WP kimliğiyle çakışırsa o satır atlanır ve bildirilir.
- **`masalar` alanı hiç gönderilmezse masalara dokunulmaz** (eski WP sürümleri etkilenmez). `"masalar": []` gönderilirse o şubenin tüm WP masaları pasifleşir — WP boş listeyi yalnızca gerçekten masa kalmadığında göndermelidir.
- Geçersiz satır (slug deseni, ad tipi/uzunluğu, tekrarlanan slug) atlanır; listede yok sayıldığı için o masa pasifleşir. Cevap: `"masalar": {"eklenen":2,"guncellenen":0,"pasiflesen":1,"degismeyen":5,"atlanan":[{"sira":3,"slug":"…","neden":"…"}]}` (yalnızca `masalar` gönderildiyse). Audit kaydı aynı tek satıra masa sayılarını ekler.
- Aynı gövde ikinci kez gönderilirse hiçbir masa yazılmaz (idempotent; `degismeyen`).

### createQrOrder — masa çözümü
1. `tableId` verilmişse o belge (şube eşleşmeli).
2. Yoksa `masaNo` **önce belge kimliğiyle**: `tables/{branchId}__{masaNo}` (tek okuma; `masaNo` sayı gelirse metne çevrilir; yalnızca slug desenine uyuyorsa denenir). Bulunursa sorgu yapılmaz — aynı `masaNo`'lu elle masalar belirsizlik yaratmaz.
3. Bulunamazsa eski sorgu yolu (elle eklenmiş masalar): `branchId` + `masaNo` (metin, sonra sayı), şubede tek eşleşme; 0 → 404, 2+ → 404 "tableId gönderin".
- `masaAd` = `ad` (yoksa `masaNo`); fişte/sipariş kaydında bu görünür.
- **Pasif masa** (`aktif == false`): yeni sipariş **404 "Masa pasif"**; aynı siparişin (aynı `wpOrderId` + içerik) tekrarı yine 200 `tekrar:true` döner (WP yeniden deneme güvenli).

### createOrder (garson)
Pasif masa → `failed-precondition` "Masa pasif". `masaAd` = `ad` (yoksa `masaNo`).

### Uygulama
- Garson masa seçicisi yalnızca **aktif** masaları gösterir (`aktif` alanı olmayan elle masa aktiftir), etiket = `ad` (yoksa "Masa <masaNo>"), doğal sıralı ("Masa 2" < "Masa 10").
- `FeatureFlags.ORDERS_ENABLED` açıkken elle masa ekleme/silme kapalı (uygulamada zaten düğme yoktur; ViewModel işlevleri de reddeder).
- **Masa görünümü** (garson "Masalar", müdür panosu) açık **fişlerden** kurulur ve fişteki `masaAd` anlık görüntüsünü gösterir (artık `ad`). Pasif bir masanın açık fişi **gizlenmez**: yarım kalan sipariş görünmez olursa mutfakta çıkan yemek teslim edilmez.

### Porsiyon sınırı
`porsiyonlar` 1–**10** (F5c'deki 8 yükseltildi; boş liste = porsiyonsuz ürün). 11 satır ürünü atlatır.

### Kurallar taslağı (`firestore.rules.f1-taslak`) — öneri uygulandı, gerçek `firestore.rules`'a dokunulmadı
Mevcut kural: admin/müdür (kendi şubesi) masa **ekleyebilir ve silebilir**, güncelleme kapalı. Sipariş dünyasında masa kaynağı WP olduğundan taslak şöyle sıkılaştırıldı: `kaynak` alanıyla **oluşturma yok** (sahte `kaynak:"wp"` yazılamaz), `kaynak == "wp"` belge **silinemez** (admin dahil), güncelleme yine herkese kapalı (`aktif` yalnızca senkronla değişir). `kaynak`'sız elle masa: eskisi gibi. Alternatif (daha katı): istemci masa yazımını tümden kapatmak (`create, delete: if false`); uygulamada masa yazan hiçbir ekran olmadığından zararı yok, ama elle masayı yalnızca Admin SDK/konsolla eklenebilir kılar — karar sizde.
Deploy sırası: taslak kurallar ORDERS_ENABLED ile birlikte yayınlanır; öncesinde gerçek kurallar eski davranışta kalır.

### Bilinen sınırlar
- Slug yeniden adlandırılırsa (WP'de masa slug'ı değişirse) eski masa pasifleşir, yenisi eklenir; eski slug'lı basılı QR kodlar "Masa pasif" ile reddedilir.
- Garson seçicisinde arama yok; 300 masalı şubede liste uzundur.
- Garson seçicisi `loadTablesOnce` ile tek seferlik okur: seçici açıkken pasifleşen masa sunucuda "Masa pasif" ile reddedilir.
- Deploy sonrası her şube için syncMenu'yü `masalar` ile bir kez çalıştırmak gerekir (aksi halde `tables` boş kalır ve QR siparişi 404 döner).

## F6 + F7 — İstasyondan tükendi, hesap ve kapanış (uygulandı; deploy YOK; `ORDERS_ENABLED` arkasında)

### 0) `masalar: []` koruması (F5d eki)
Şubede en az bir `aktif == true` ve `kaynak == "wp"` masa varken `"masalar": []` gelirse ve gövdede **`"masalarBosOnay": true` yoksa** masa eşitlemesi **atlanır**, ürünler işlenir. Yanıt: `"masalar": {"atlandi": "bos-liste-onaysiz"}`; audit satırına "masalar: boş liste onaysız, atlandı". Gerçekten tüm masaları kapatmak için: `{"masalar": [], "masalarBosOnay": true}`. Aktif WP masası yoksa boş liste onaysız işlenir (zarar yok).

### F6 — İstasyondan tükendi
- `setItemSoldOut`: roller `admin`, `mudur`, **`mutfak`, `bar`**. Mutfak/bar kendi şubesinde, yalnızca `istasyon` alanı kendi rolüne eşit ürünlerde (transaction içinde denetlenir; aksi `permission-denied`). `tukendiUid` / `tukendiAt` yazılır; meta/menuStatus aynı transaction'da güncellenir (F5c).
- Uygulama: istasyon ekranında "Fişler / Menü" düğmeleri. Menü: kendi istasyonunun ürünleri, ad/kategori araması (Türkçe, harf duyarsız), tükendi anahtarı; `wpTukendi` ise anahtar pasif + "WP'de tükendi". Fiş dinleyicileri Menü açıkken de çalışır (yeni fiş sesi kaçmaz).

### F7 — Hesap ve kapanış
**`tableBill` (callable, salt okuma)** — hesap SUNUCUDA hesaplanır, istemci yalnızca gösterir (iki ayrı fiyat mantığı olmaz).
- Kim: garson, müdür (kendi şubesi), admin (`branchId` vererek).
- Okuma: masa belgesi + `orders where branchId, tableId, durum == "acik"` (en çok 50; fazlası `failed-precondition`) + `durum == "onay_bekliyor"` (≤10) + her siparişin fişleri (`fisler`, ≤2/sipariş).
- **Toplam = iptal OLMAYAN fişlerin kalemleri** (`orders.araToplamKurus` fiş iptalini yansıtmaz). İptal fişinin istasyonundaki kalemler `iptal: true`, tutar 0.
- Kalem kaynağı `orders.kalemler` (F7'den itibaren garson siparişinde de yazılır); F7 öncesi kalemsiz siparişte fişlerdeki kalemler.
- Yanıt: `{branchId, tableId, masaAd, masaNo, siparisler:[{orderId, kaynak, olusturanAd, createdAt, fiyatFarkUyari, kampanyaUygulanmadi, kalemler:[{ad, adet, birimKurus, tutarKurus, istasyon, porsiyonAd?, ekstraAdlar?, not?, iptal}], toplamKurus, iptalFisler, acikFisler}], toplamKurus, uyarilar:[{tip:"teslim-edilmedi"|"onay-bekleyen-qr", orderId, fisId?, istasyon?, durum?}], hesapOzeti}`.
- `hesapOzeti`: sipariş kimlikleri + sipariş toplamları + iptal/açık fiş listeleri + onay bekleyen QR + genel toplamın SHA-256 özeti (32 hane). Ekran açıldıktan sonra değişen her şey özeti değiştirir.
- Fiyat: QR siparişinde WP'nin `birimFiyatKurus`'u; garson siparişinde menü fiyatı ve **"kampanya uygulanmadı"** notu (bilinen sınır, F5c). `fiyatFarkUyari` olan sipariş işaretli.

**`closeTable({branchId?, tableId, closeId, hesapOzeti, odemeler, force?})` (callable)**
- Kim: garson, müdür (kendi şubesi), admin.
- `closeId`: istemci üretir (`^[A-Za-z0-9_-]{8,64}$`), hesap ekranı başına sabit. `table_closes/{closeId}` varsa önceki sonuç `tekrar: true` döner; başka masa/şube/kişi aynı kimlikle → `already-exists`.
- `odemeler: [{yontem: "nakit"|"kart"|"diger", tutarKurus}]` (1–10). **Σ tutarKurus == toplamKurus** sunucuda doğrulanır (`invalid-argument`). Tek alan `odemeYontemi` YAZILMAZ. Bu aşamada arayüz tek eleman gönderir (tutar = toplam); bölünmüş ödeme yalnızca arayüz işidir, veri göçü gerekmez.
- Sıra (tek transaction): `table_closes` yeniden kontrol → hesap yeniden okunur → masada açık sipariş yoksa `failed-precondition` → **özet farklıysa** `{ok:false, kod:"hesap-degisti", hesap}` (yazma yok; müşteriye gösterilmemiş sipariş için para alınmaz) → **uyarı var ve `force` yoksa** `{ok:false, kod:"onay-gerekli", onayGerekli:true, uyarilar, hesap}` (hata değil; istemci onay sorar, `force:true` ile tekrar) → Σ ödeme kontrolü → bekleyen hesap çağrıları okunur → yazma.
- **Force'ta açık fişler (yeni/hazırlanıyor/hazır) OLDUĞU GİBİ kalır** (karar): tipik durum müşterinin tatlı hazırlanırken ödemesi; iptal etmek parası alınmış yemeği durdurur. Müşteri yemeği almadan gittiyse garson fişi mevcut iptal akışıyla iptal eder (tutar hesaptan düşer). Ödenen tutar açık fişleri kapsar; siparişe `acikFislerleKapandi[]` yazılır.
- Yazılanlar, sipariş başına: `durum:"kapandi"`, `odendiAt`, `odemeAlanUid`, `odemeAlanAd`, `odemeler` (kapanışın ödemeleri siparişlere sırayla dağıtılır; her siparişte Σ = kendi `toplamKurus`'u; tek ödemede `[{yontem, tutarKurus: siparişToplamı}]`), `toplamKurus` (iptal fişler hariç), `iptalFisler[]`, `acikFislerleKapandi[]`, `kapanisId`.
- `table_closes/{closeId}`: `branchId, tableId, masaAd, siparisIdler, toplamKurus, odemeler, kapatanUid, kapatanAd, kapandiAt, hesapCagrilari, acikFisler, force` — tahsilat bazlı gün sonu için tek belge.
- **Hesap çağrısı:** aynı şubede `tip == "hesap"`, `durum == "bekliyor"`, `masaNo == tables.masaNo` (metin; rakamsa sayı da denenir) çağrılar transaction içinde `onaylandi` (`onaylayanUid/Ad` = kapatan, `onaylandiAt`) yapılır.
- Gün sonu (rapor ekranı sonraki aşama): ürün satışları = `orders(kapandi).kalemler` − `iptalFisler`'in istasyonundaki kalemler; tahsilat = `table_closes.odemeler`; personel = `odemeAlanUid`.

**Zamanlanmış temizlik `cleanupOrders` (her 60 dk, europe-west1, maxInstances 1)**
1. `durum == "onay_bekliyor"` ve `createdAt` 12 sa'ten eski → `durum:"zaman_asimi"`, `zamanAsimiAt`. Bağlı `calls/{callId}` **yalnızca hâlâ `bekliyor` ise** (ve `tip == "siparis"`) `durum:"iptal"`, `iptalNedeni:"zaman aşımı"`, `iptalAt` — sipariş başına transaction, durum kontrolüyle; başka durumdaki çağrıya dokunulmaz. Geç gelen onay tetikleyicide `islem-yok` olur (sipariş artık onay_bekliyor değil).
2. `durum == "acik"`, `acikKaldi == false`, `createdAt` 24 sa'ten eski → `acikKaldi: true`, `acikKaldiAt`. **Kapatılmaz.** createOrder ve QR onayı `acikKaldi:false` yazar; böylece işaretlenmişler sorguya girmez, parti hep yeni kayıtlarla dolar.
- Parti: çalışma başına toplam en çok 400 belge.
- Maliyet [tahmin]: ayda ~720 çalışma × 2 sorgu (boş sorgu da 1 okuma) ≈ 1.440 okuma + eşleşen belge başına 1 okuma/1–2 yazma. Önemsiz.
- Uygulama: müdür panosunda "Unutulmuş masalar (24 sa+)" kartı; masa kartında "⚠ 24 saatten uzun açık sipariş".

**İndeksler (eklendi):** `orders (branchId, tableId, durum)`, `orders (durum, createdAt)`, `orders (durum, acikKaldi, createdAt)`, `calls (branchId, tip, durum, masaNo)`. Açık siparişler dinleyicisi mevcut `orders (branchId, durum, createdAt desc)` indeksini kullanır.

**Uygulama — masa görünümü:** fişler + açık siparişler birleşimi (yeni dinleyici: `orders where branchId, durum == "acik", orderBy createdAt desc, limit 200`, pencere YOK, yalnızca masa görünümü/pano ön plandayken). Her şey teslim edilmiş ama hesabı kapanmamış masa da listede kalır ve "Hesap (N sipariş)" düğmesi gösterir. Hesap ekranı: sipariş kartları, kalem kalem (porsiyon/ekstra/not, iptal satırı üstü çizili), ara toplamlar, genel toplam, ödeme yöntemi (Nakit/Kart/Diğer), "Ödendi". Okuma tahmini [tahmin]: açık sipariş dinleyicisi masa görünümü açıkken değişen sipariş başına 1 okuma; hesap ekranı açılışı 1 çağrı (sunucuda ~1 + sipariş + fiş okuması).

**Kurallar taslağı:** `orders` kapanış/zaman aşımı/`acikKaldi` istemciden yazılamaz (tek istemci geçişi mevcut `acik → iptal`, müdür/admin); kapanmış sipariş garson/müdür/admin tarafından okunur. `table_closes` için kural yok → istemciye tamamen kapalı. test:f1 ile kanıtlandı.

### Bilinen sınırlar
- **Hesap çağrısı ↔ masa eşleşmesi `masaNo` ile:** çağrılarda `tableId` yok; `calls.masaNo == tables.masaNo` (WP slug'ı). Elle eklenmiş eski masalarda (`masaNo` "5", çağrıda "masa-5" gibi) eşleşmeyebilir; o çağrı bekliyor kalır, garson elle onaylar.
- Bölünmüş ödeme arayüzü yok (veri biçimi hazır).
- Garson siparişinde kampanya/kombin fiyatı yok (F5c'den).
- Masada 50'den fazla açık sipariş → kapanış reddedilir (elle müdahale).
- Açık sipariş dinleyicisi 200 ile sınırlı; aşılırsa en eski siparişler masa görünümünde eksik kalabilir (pano "unutulmuş" kartı da).
- Hesap ekranı, ödeme alındıktan sonra bağlantı koparsa "kaydedilmiş olabilir" der; aynı ekranda tekrar "Ödendi" aynı `closeId` ile güvenlidir, ekran kapatılıp yeniden açılırsa yeni kimlik üretilir (o durumda masa zaten kapanmışsa "açık sipariş yok" döner).
- Cihazda doğrulanamadı: hesap ekranı, onay iletişim kutusu, istasyon menü paneli.
