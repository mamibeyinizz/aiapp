# QR Servis — Denetim Kaydı (AUDIT)

> ## ⚠️ Güncel durum (firestore.rules)
> Repodaki eski kurallar canlıyla eşitlendi (commit "canlı kurallarla eşitle"). Aşağıdaki
> "firestore.rules raporu" bölümü **eski repo dosyasına** aitti; canlı kurallarda bu açıkların çoğu
> zaten kapalıydı. Canlı kurallar üzerine yapılan sıkılaştırma ve kalan riskler için
> "Aşama 4a — Kurallar" bölümüne bakın. **Deploy edilmedi.** Yayın sırası: RELEASE_NOTES.md.


Branch: `claude/android-cleanup` · Ortam: JDK 21 (CI: 17), Gradle 9.3.1 (wrapper), AGP 9.1.1, Kotlin 2.2.10, Android SDK 36 / build-tools 36.0.0

## İlerleme
- [x] Aşama 0 — Kurulum ve temel durum
- [x] Aşama 1 — Derleme, lint, statik analiz
- [x] Aşama 2 — Ölü kod / temizlik / Screens.kt bölme
- [ ] Aşama 3 — Mantık bugları
- [ ] Aşama 4 — Güvenlik
- [ ] Aşama 5 — Performans
- [ ] Aşama 6 — Bağımlılıklar

## Başlangıç durumu (Aşama 0, değişiklik öncesi)

Komut: `./gradlew assembleDebug lintDebug testDebugUnitTest --continue --warning-mode all`, ardından `assembleRelease bundleRelease`.

| Ölçüt | Değer |
|---|---|
| assembleDebug | ✅ geçti |
| assembleRelease / bundleRelease (imzasız) | ✅ geçti |
| Kotlin derleme uyarısı (`w:`) | **43** (hepsi deprecation) |
| Kotlin derleme hatası | 0 |
| Lint (debug) | **90 uyarı, 0 hata** |
| Unit test | **40 test, 40 geçti** (6 sınıf) |
| Debug APK | 70.921.885 B (~67,6 MB) |
| Release APK (imzasız, minify kapalı) | 62.621.608 B (~59,7 MB) |
| Release AAB | 34.029.561 B (~32,5 MB) |

### Kotlin uyarıları (43)
| Dosya | Adet | Tür |
|---|---|---|
| ui/Screens.kt | 24 | `Locale(String)` ctor deprecated (12), `Icons.Filled.*` → AutoMirrored (12) |
| ui/LocationComponents.kt | 10 | MapLibre `Marker`/`MarkerOptions`/`addMarker` deprecated (9), `Divider` → `HorizontalDivider` (1) |
| ui/SettingsScreen.kt | 4 | Icons AutoMirrored |
| service/MyFirebaseMessagingService.kt | 2 | `onNewToken(p0)` override deprecation imzası |
| utils/LocationUtils.kt | 2 | `requestSingleUpdate` deprecated, `Locale(String,String)` |
| viewmodel/AppViewModel.kt | 1 | `FirebaseInstallations/…token` deprecated `Task` API (satır 1023) |

### Lint (90 uyarı)
| ID | Adet |
|---|---|
| LogNotTimber | 32 |
| GradleDependency | 24 |
| UseKtx | 10 |
| UnusedResources | 9 |
| NewerVersionAvailable | 5 |
| ObsoleteSdkInt | 4 |
| AndroidGradlePluginVersion | 2 |
| BatteryLife | 1 |
| RedundantLabel | 1 |
| StaticFieldLeak | 1 |
| VectorPath | 1 |

Not: İstenen kritik kontroller (`NewApi`, `MissingPermission`, `UnspecifiedRegisterReceiverFlag`, `ForegroundServiceType`, `ScheduleExactAlarm`, `NotificationPermission`) başlangıçta **hiç tetiklenmedi**. Bu, o konuların temiz olduğunu kanıtlamaz (lint suppress / reflection / dinamik izin kontrolü olabilir) — Aşama 1 ve 3'te elle doğrulanacak.

### Aşama 0'da tespit edilen, henüz dokunulmayan konular
| Önem | Yer | Konu | Durum |
|---|---|---|---|
| Yüksek | `.github/workflows/keygen.yml` | Üretilen upload keystore'u (`.jks` + base64) **workflow artifact olarak yüklüyor**. Repo okuma yetkisi olan herkes 90 gün boyunca indirebilir. Workflow bir kez çalıştırıldıysa anahtar sızmış sayılmalı. | Önerildi (Aşama 4) |
| Orta | `.github/workflows/build-release.yml` (zip'ten geldi) | `if:` ifadesinde `secrets.*` kullanıyor; GitHub Actions bunu `if` içinde kabul etmez → workflow geçersiz. Ayrıca `gradle` çağırıyor (wrapper değil), `build.yml` ile aynı işi yapıyor. | ŞÜPHELİ / karar sizde |
| Orta | `app/google-services.json`, `firebase-applet-config.json` (kök + app) | Firebase Web/Android API key'i repoda. Firebase key'leri gizli değildir ama **Google Cloud Console'da paket adı + SHA-1 kısıtlaması** yoksa kötüye kullanılabilir. | Önerildi (Aşama 4) |
| Düşük | `.env.example` | Sadece placeholder `GEMINI_API_KEY` — gerçek anahtar yok. | Bilgi |
| Düşük | `README.md` | AI Studio şablon metni; "signingConfig debugConfig satırını sil" adımı artık geçersiz (build.gradle.kts'de yok). | Bilgi |
| Bilgi | Test ortamı | Robolectric testleri ilk çalıştırmada Maven Central'dan ~213 MB `android-all-instrumented` indiriyor; CI'da test adımı eklenirse cache gerekir. | Bilgi |

### Aşama 0 değişiklikleri
- `project-source.zip` içeriği repo köküne açıldı ve commit'lendi. Zip yerinde duruyor, artık kaynak değil (silinmesi önerilir — ayrı commit, onayınızla).
- `firestore-debug.log` commit'lenmedi, `.gitignore`'a eklendi.
- `.gitignore`: `build/`, `.gradle/`, `*.jks`, `*.keystore`, `firestore-debug.log` eklendi (`local.properties`, `.env` zaten vardı).
- Gradle wrapper 9.3.1 eklendi (`gradlew`, `gradle/wrapper/*`).
- `.github/workflows/build.yml`: unzip adımı ve `working-directory: work` kaldırıldı, `./gradlew bundleRelease` kullanılıyor, AAB yolu `app/build/...` oldu.

## firestore.rules raporu — ESKİ repo dosyası (artık geçersiz, tarihçe için)

"Auth" = `request.auth != null`. Kurallar dosyasında eşleşmeyen yollar varsayılan olarak reddedilir.

| Koleksiyon | Okuma | Oluşturma/Güncelleme | Silme | Auth kontrolü | Başkasının verisine erişim |
|---|---|---|---|---|---|
| `users/{uid}` | Her auth kullanıcı, tüm kullanıcılar (ad, rol, şube, fcmToken) | Kendi belgesi **veya** admin **veya payload'da `rol`/`role` alanı olan herkes** | Aynı (write) | Var | **EVET — herkes herkesin belgesini yazıp rolünü admin yapabilir** (Kritik) |
| `branches/{id}` | Her auth kullanıcı (apiKey dahil) | Admin veya **herhangi bir** müdür (kendi şubesi şartı yok) | Admin/müdür | Var | Okuma: evet (apiKey sızar). Yazma: müdür başka şubeyi değiştirebilir (Yüksek) |
| `tables/{id}` | Her auth | Her auth | Her auth | Var | Evet, şube sınırı yok (Yüksek) |
| `calls/{id}` | Her auth | Her auth | Her auth | Var | Evet, şube sınırı yok (Yüksek) |
| `shifts/{id}` | Her auth | Her auth | Her auth | Var | Evet — başkasının vardiyasını değiştirme/silme (Yüksek) |
| `shifts/{id}/breaks/{id}` | Her auth | Her auth | Her auth | Var | Evet (Yüksek) |
| `shifts/{id}/molalar/{id}` | **Kural yok → red** | **Red** | **Red** | — | Uygulama bu yolu kullanıyor → özellik bozuk olabilir |
| `announcements/{id}` get | Admin; şubesi eşleşen müdür/garson; gönderen; hedef kişi | — | — | Var | Garson için `targetType in ['all','all_staff','branch']` şube kontrolü olmadan okunur (Orta) |
| `announcements` list | Admin, gönderen, hedef **veya `branchId is string && active == true`** | — | — | Var | Evet — tüm şubelerin aktif duyuruları listelenebilir (Orta) |
| `announcements` create | — | Admin; müdür yalnızca kendi şubesine | — | Var | Hayır (iyi) |
| `announcements` update/delete | — | Admin, gönderen; diğerleri sadece `readUids` | Admin/gönderen | Var | `readUids` listesine başka uid de eklenebilir (kendi uid'i şartı var ama diğerlerini silme/ekleme serbest) (Düşük) |
| `announcements/{id}/reads/{uid}` | Her auth | Sadece kendi uid'i | Sadece kendi | Var | Okuma: evet (Düşük) |
| `audit_logs/{id}` | Her auth | **Her auth create** (update yok) | Yok (iyi) | Var | Sahte log yazılabilir, tüm loglar okunabilir (Orta) |
| `daily_tasks/{id}` | Her auth | Her auth | Her auth | Var | Evet (Orta) |

Genel:
- `if true` yok; anonim (giriş yapmamış) erişim **yok**. Ama uygulama `signInWithEmailAndPassword` kullanıyor ve kurallar "giriş yapmış = güvenilir" varsayıyor. Firebase Console'da *Authentication → Settings → User actions → Enable create (sign-up)* kapalı değilse herkes hesap açıp yukarıdaki "Her auth" haklarının tamamını alır. [Muhtemel — konsol ayarı görülemedi]
- Roller büyük/küçük harf varyantlarıyla 3 farklı alanda (`rol`, `role`, `kullaniciAdi`) aranıyor; her `get()` ayrı belge okuması sayılır (maliyet + 10 get() limiti riski).
- Önerilen yeni kurallar Aşama 4'te ayrı dosyada (`firestore.rules.proposed`) sunulacak.

## Aşama 1 sonuçları
- Kotlin uyarısı **43 → 9**. Kalan 9: MapLibre `Marker`/`MarkerOptions`/`addMarker` (LocationComponents.kt). Yerine Annotation plugin'i veya SymbolLayer gerekiyor = yeni bağımlılık + haritadaki işaretçinin görünümü değişir → **karar sizde** (Önerildi).
- Lint (kod kaynaklı) **90 → 38**: kalanlar
  - `LogNotTimber` (32): Timber projede yok; lint kuralı dışarıdan gelen bir lint jar'ından. Timber eklemek yeni bağımlılık; yerine Aşama 4'te PII içeren logları temizleyeceğim. Düzeltilmedi (gerekçeli).
  - `UnusedResources` (2): `firebase_applet_config.xml` (`firebase_project_id`, `firestore_database_id`). AI Studio aracı bu dosyayı yeniden üretiyor olabilir → ŞÜPHELİ, silinmedi.
  - `BatteryLife` (1, MainActivity.kt `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`): Play politikası bu izni sadece belirli uygulama türlerine veriyor; kaldırmak UI/davranış değişikliği → **karar sizde**.
  - `StaticFieldLeak` (1, AppViewModel.kt:50): `application.applicationContext` tutuluyor → yanlış pozitif (Activity değil). Düzeltilmedi.
  - `VectorPath` (1, ic_launcher_foreground.xml): uygulama ikonu; görsel değişiklik gerektirir. Düzeltilmedi.
- Lint bağımlılık sürüm uyarıları (`GradleDependency`, `NewerVersionAvailable`, `AndroidGradlePluginVersion`, ~23): ağdan anlık sürüm sorgusu yaptığı için sayı çalıştırmadan çalıştırmaya değişiyor; Aşama 6'ya bırakıldı.
- Detekt 1.23.8 (CLI, build'e EKLENMEDİ) — 856 bulgu: MaxLineLength 327, MagicNumber 272, LongMethod 45, FunctionNaming 45 (Composable isimleri, yanlış pozitif), CyclomaticComplexMethod 37, TooGenericExceptionCaught 35, WildcardImport 30, **SwallowedException 23**, ReturnCount 13, ComplexCondition 9, LongParameterList 6, EmptyFunctionBlock 3, EmptyCatchBlock 2, PrintStackTrace 1, LargeClass 1. Anlamlı olanlar (yutulan exception'lar) Aşama 3 listesine alındı.
  - **Öneri:** Detekt'i kalıcı eklerseniz `detekt-formatting` olmadan, `buildUponDefaultConfig` + Compose kural seti (`io.nlopez.compose.rules:detekt`) + mevcut bulgular için `baseline.xml` ile ekleyin; aksi halde 856 bulgu CI'ı kırar.

## Aşama 2 sonuçları
- Kullanılmayan fonksiyon/sabit: 15 tanım silindi (commit mesajında liste).
- Kullanılmayan bağımlılık: room ×3, retrofit, converter-moshi, moshi ×2, okhttp, logging-interceptor, firebase-ai, firebase-appcheck-recaptcha, navigation-compose + KSP plugin'i silindi; yorumlu eski dependency satırları ve karşılıksız catalog girdileri temizlendi.
- Kullanılmayan kaynak: `colors.xml` (7 renk) silindi.
- TODO/FIXME: **0**. Yorum satırına alınmış kod: main'de **yok** (sadece build.gradle.kts'deki yorumlu dependency'ler vardı, silindi).
- `Screens.kt` (10.209 satır) → 11 ekran dosyası `ui/screens/` + `ui/components/CommonComponents.kt`. Paket adı `com.example.ui` olarak bırakıldı (çağrı yerleri değişmesin diye). Her taşımadan sonra `assembleDebug testDebugUnitTest` çalıştı ve ayrı commit atıldı; taşıma öncesi/sonrası kod satırları sıralı diff ile **birebir aynı**. Sonra 593 kullanılmayan import silindi.
- **Silinmeyen, bağlantısız kod (ŞÜPHELİ — yarım özellik olabilir, karar sizde):**
  - `AnalyticsTab` + 4 alt bileşeni (`ui/screens/AnalyticsTab.kt`, ~1000 satır) — hiçbir ekrandan çağrılmıyor.
  - `ManagerPasswordDialog` (AdminMainScreen.kt) ve `AppViewModel.updateManagerPassword` — UI'dan erişilemiyor.
  - `AppViewModel.addTable`/`deleteTable` — masa ekleme/silme UI'ı yok.
  - `AppViewModel.auditLogs`/`startAuditLogsListener`/`stopAuditLogsListener` — audit log ekranı yok (loglar yazılıyor ama okunmuyor).
  - `Models.kt`: `AnnouncementRead`, `DailyTask`, `ShiftPlan` sınıfları kullanılmıyor (Firestore şemasını belgeledikleri için silinmedi).
- **Kopyala-yapıştır tekrarları (birleştirilmedi, Aşama 3'te ele alınabilir):** özel tarih aralığı biçimlendirmesi 3 ekranda aynı (`startFormatted/endFormatted`), `FirebaseAuth.getInstance().currentUser?.uid` 6 composable'da ayrı ayrı, rol normalizasyonu (`admin/yonetici/...` listesi) AppViewModel'de 2 yerde + MyFirebaseMessagingService'te 1 yerde.

## Önce / sonra
| Ölçüt | Başlangıç | Aşama 2 sonu | Aşama 3 sonu |
|---|---|---|---|
| Kotlin derleme uyarısı | 43 | 9 | **9** (hepsi MapLibre Marker deprecation) |
| Lint (kod kaynaklı) | 59 | 38 | **40** (+2 LogNotTimber: yeni hata logları) |
| Lint toplam (ağa bağlı sürüm uyarıları dahil) | 90 | 60 | 63 |
| Unit test | 40 / 40 | 40 / 40 | **56 / 56** |
| Emülatör kural + sorgu testleri | yok | — | **13 / 13** |
| Debug APK | 70.92 MB | 66.82 MB | 64.5 MB |
| Release APK (imzasız) | 62.62 MB | 59.46 MB | 56.7 MB |
| Release AAB | 34.03 MB | 30.86 MB | 29.5 MB |
| Screens.kt | 10.209 satır, tek dosya | 12 dosya, en büyüğü 1.894 satır | aynı |
| calls okuma (canlı) | şubenin tüm geçmişi (ekran + servis, 2×) | aynı | son 24 saat |

## Aşama 3 bug adayları (ilk liste; durumlar için "Aşama 3 — ilerleme")
| Tahmini önem | Dosya:satır | Sorun | Etiket |
|---|---|---|---|
| Kritik | service/CallsForegroundService.kt + Manifest | `foregroundServiceType="dataSync"`: targetSdk 35+ cihazlarda (Android 15) dataSync FGS 24 saatte toplam **6 saat** ile sınırlı; `onTimeout()` implement edilmemiş → 6 saati aşan vardiyada sistem servisi durdurur/çökertir; çağrı bildirimleri kesilir. | [Muhtemel] |
| Kritik | service/BootReceiver.kt:17 | Android 15+'ta BOOT_COMPLETED'dan dataSync FGS başlatılamaz (`ForegroundServiceStartNotAllowedException`); catch'te sadece log → cihaz yeniden başlayınca servis sessizce gelmez. | [Muhtemel] |
| Yüksek | viewmodel/AppViewModel.kt:~419 `startForegroundService()` | Android 12+'da arka plandan FGS başlatma yasak; boş `catch (e: Exception) {}` hatayı tamamen yutuyor. Snapshot listener'dan (≈1843) tetiklenen başlatmalar arka planda sessizce başarısız olur. | [Muhtemel] |
| Yüksek | viewmodel/AppViewModel.kt:289, 1778, 1809 | `shifts/{id}/molalar` kullanılıyor, kurallarda yalnızca `breaks` var → mola özelliği permission-denied (bkz. kritik not 6). Listener hatası `return` ile yutuluyor, kullanıcı boş liste görür. | [Muhtemel] |
| Yüksek | viewmodel/AppViewModel.kt:577, service/CallsForegroundService.kt:~75 | `calls` sorgusu sadece `branchId` ile, **limit ve tarih filtresi yok** → şubenin tüm çağrı geçmişi her başlatmada okunur (maliyet + bellek, zamanla büyür). | [Kesin] |
| Yüksek | Tüm listener'lar (AppViewModel ~20 yer) | `if (error != null ...) return@addSnapshotListener` — izin/ağ hataları kullanıcıya gösterilmiyor, ekran "veri yok" gibi görünür. | [Kesin] |
| Orta | utils/LocationUtils.kt:~218 | API<30 dalında `requestSingleUpdate` için timeout yok; konum hiç gelmezse callback hiç çağrılmaz → "konum alınıyor" sonsuza kadar döner. | [Muhtemel] |
| Orta | ui/LocationComponents.kt:480, utils/LocationUtils.kt:269/286 | Suspend çağrı etrafında `catch (e: Exception)` → `CancellationException` yutuluyor; iptal edilen coroutine state yazmaya devam eder. | [Kesin] |
| Orta | ui/LocationComponents.kt:~449-470 | MapView `onDestroy` hem lifecycle ON_DESTROY'da hem `onDispose`'da çağrılıyor (çift destroy, try/catch ile maskelenmiş). | [Kesin] |
| Orta | service/MyFirebaseMessagingService.kt:97 | Bildirim ID'si `currentTimeMillis % 100000` → ~100 sn'de bir döngü, çakışan duyuru bildirimi öncekini ezer. | [Kesin] |
| Orta | MainActivity.kt:~59-90 | POST_NOTIFICATIONS kalıcı reddedilirse tekrar isteme/ayarlar yönlendirmesi yok; her girişte sessizce başarısız `launch`. | [Muhtemel] |
| Orta | 23 yer (detekt SwallowedException), AppViewModel `startForegroundService/stopForegroundService` | Boş/sessiz catch blokları. | [Kesin] |
| Düşük | ui/screens/PersonelTab.kt:338-339 | `baslangic!!`/`bitis!!` — üstteki filtre null'ları elediği için şu an güvenli, ama filtre değişirse crash. | [Kesin] |
| Düşük | ui/screens/AnalyticsTab.kt:401/421, NotificationsTab.kt:771, BranchDetailScreen.kt:1598, MainActivity.kt:139 | `!!` kullanımı; state recomposition arasında null'a dönerse NPE. Tek tek doğrulanacak. | [Tahmin] |
| Düşük | AppViewModel.kt:252 | `snapshot.documents[0]` — öncesinde `isEmpty` kontrolü var mı doğrulanacak. | [Tahmin] |
| Bilgi | utils/ShiftDateTimeUtils.kt | `SimpleDateFormat` her çağrıda yeni oluşturuluyor (thread-safe ama pahalı); saat dilimi `Europe/Istanbul` sabit. Gece yarısı/DST testleri Aşama 3'te yazılacak. | — |
| Güvenlik (Aşama 4) | MyFirebaseMessagingService.kt:26, LocationUtils.kt:114/121/172/200 | FCM token ve konum (lat/lng) `Log.d` ile loglanıyor. | [Kesin] |
| Güvenlik (Aşama 4) | AndroidManifest.xml `allowBackup="true"` | SharedPreferences (rol, şube, fcm_token) yedeklemeye giriyor. | [Kesin] |
| Güvenlik (Aşama 4) | app/build.gradle.kts `isMinifyEnabled = false` | Release'de küçültme/obfuscation yok (APK 59 MB'ın ana nedeni MapLibre native + icons-extended). | [Kesin] |
| Bilgi | build.gradle.kts `buildConfig = true` + secrets plugin | `GEMINI_API_KEY` BuildConfig'e gömülüyor ama kodda hiç okunmuyor; gerçek anahtar `.env`'e konursa APK'ya sızar. | [Kesin] |

## Aşama 4a — Kurallar (canlı kurallar üzerine, DEPLOY EDİLMEDİ)
| Önem | Yer | Sorun (canlı kurallarda) | Durum |
|---|---|---|---|
| Yüksek | shifts update | Garson kendi vardiyasının başlangıç/bitiş saatini ve kapalı vardiyayı değiştirebiliyordu; pasif kullanıcı kontrolü yoktu | Düzeltildi |
| Yüksek | shifts read | Müdür tüm şubelerin vardiyalarını okuyabiliyordu | Düzeltildi (+ uygulama sorgusuna branchId) |
| Yüksek | molalar/breaks | Her personel tüm molaları okuyabiliyor, garson mola saatini istemci saatiyle yazabiliyordu | Düzeltildi |
| Yüksek | announcements update | Gönderen duyuruyu başka şubeye/hedefe taşıyabiliyordu | Düzeltildi |
| Yüksek | announcements get/list | Garson 'all'/'branch' tipli her şubenin duyurusunu okuyabiliyordu; list şube sınırı yoktu | Düzeltildi |
| Orta | announcements readUids | Başkasının uid'i eklenip çıkarılabiliyordu | Düzeltildi |
| Orta | reads alt koleksiyonu | Tüm personele açıktı | Düzeltildi |
| Orta | audit_logs create | Başka şube adına log | Düzeltildi |
| Orta | calls | Zaman alanları istemci saatiyle | Düzeltildi |
| Orta | calls teslimDurumu/odemeYontemi | Bu alanları kimse yazmıyor (WP + Android doğrulandı). Teslim/ödeme dalları ve değer listesi fonksiyonları kuraldan kaldırıldı; istemci yalnızca `bekliyor`dan onay/iptal yapabilir | Düzeltildi (emülatör testi #10) |
| Orta | branches.apiKey | Şubenin tüm personeli okuyabiliyor; WP kullanmıyor | ŞÜPHELİ — license-server doğrulaması bekleniyor |
| Bilgi | users | E-posta tabanlı admin tespiti canlı kurallarda YOK (iyi); uygulamadan da kaldırıldı | Düzeltildi |

Emülatör testleri: `firestore-tests/` (9 test, 9/9 geçti; istenen 4 senaryo + readUids, audit_logs, çağrı onay/iptal ve
uygulamanın vardiya→mola→batch kapanış akışı). Çalıştırma: `cd firestore-tests && npm install && npm test`.

### apiKey → branch_secrets taşıması: DURDURULDU (revert edildi)
WordPress `branches`'ı hiç okumuyor, `branches.apiKey`'i kullanmıyor. Taşıma commit'i revert edildi; `branch_secrets` kuralı,
testi ve migrasyondaki `--backfill-secrets` kaldırıldı. Android'deki apiKey üretme/gösterme/yenileme kodu
"kullanılmıyor olabilir" diye işaretlendi; 3 public depoda kullanılmıyor; private depolar doğrulanınca silinecek. Not: revert ile `SecureRandom` de geri alındı.

## Canlı bug düzeltmeleri
| Önem | Dosya | Sorun | Durum |
|---|---|---|---|
| **Kritik** | NotificationsTab, CallHistoryTab, WaiterMainScreen, AnalyticsTab, CallsForegroundService, AppViewModel | WordPress servis paneli `calls.durum`'u `bekliyor → hazirlaniyor → serviste → tamamlandi` olarak yazıyor; Android yalnızca `onaylandi`'yi "işlenmiş" sayıyordu. Sonuç: (1) WP'den işlenen çağrılar garson/müdür ekranında **sonsuza kadar bekliyor** görünüyor, onay/iptal butonu aktif kalıyor ve basınca kural reddediyor; (2) çağrı geçmişinde ve garson geçmişinde **hiç görünmüyor**; (3) telefondaki çağrı bildirimi **kalkmıyor** (iptal'de de kalkmıyordu); (4) "X onayladı" banner'ı çıkmıyor. | Düzeltildi — `utils/CallStatus.kt` |
| Yüksek | AppViewModel çağrı parse'ı, CallsForegroundService | `getString()`/`getTimestamp()` yanlış tipte exception fırlatır; WP `onaylayanUid`'e WP kullanıcı ID'si yazıyor (sayı olabilir) → snapshot listener'da **uygulama/servis çökmesi** riski. | Düzeltildi — `safeString`/`safeTimestamp` (yanlış tipte boş değer) [Muhtemel: WP'nin alan tipini görmedim] |

## Aşama 3 — ilerleme
| Önem | Konu | Durum |
|---|---|---|
| Yüksek | Android 15 dataSync 6 saat sınırı, onTimeout yok, yeniden başlatmada çökme | Ara çözüm uygulandı (onTimeout + güvenli startForeground). Kalıcı çözüm: docs/FCM_PLAN.md (onay bekliyor) |
| Yüksek | FCM onMessageReceived her mesajı duyuru sayıyor | FCM planında; uygulanmadı |
| Kritik→Ertelendi | BootReceiver Android 15 dataSync başlatma | Zaten catch'li (çökme yok); gerçek çözüm FCM. Kullanıcıya uyarı UI metni gerektirir → onay |
| Yüksek | AppViewModel start/stopForegroundService boş catch | Düzeltildi (Log.w) |
| Yüksek | molalar kuralı | Geçersiz: canlı kurallarda molalar var |
| Orta | requestSingleUpdate zaman aşımı yok (API<30) | Düzeltildi (30 sn) |
| Orta | CancellationException yutuluyor (LocationUtils x2, LocationComponents) | Düzeltildi |
| Orta | MapView çift onDestroy | Düzeltildi |
| Orta | FCM bildirim id çakışması | Düzeltildi (messageId hash) |
| Düşük | `!!` kullanımları (6 yer) | Hepsi aynı kompozisyonda null kontrolünden sonra; güvenli [Muhtemel]. Dokunulmadı |
| Düşük | AppViewModel `documents[0]` | `isEmpty` kontrolü var; güvenli [Kesin] |
| Bilgi | ShiftDateTimeUtils | 8 kenar testi eklendi, hepsi geçti. Tutarsızlık: saat kaymasında açık vardiya "Vardiya açık", açık mola "(0 saniye)" gösteriyor — UI metni, dokunulmadı |
| Yüksek | calls sorgusu limitsiz + take(200) ile eksik geçmiş/analiz | Düzeltildi: canlı 24 saat, geçmiş 50'şer sayfalı, analiz kendi aralığı + count(). 3 indeks firestore.indexes.json'da (deploy edilmedi). Emülatörde ≤200 çağrıda eskiyle birebir |
| Yüksek | Dinleyici hataları gösterilmiyor | Düzeltildi: UiError (izin/ağ/diğer) + şerit; eksik indeks logda linkle |
| Orta | POST_NOTIFICATIONS kalıcı red | Düzeltildi: kapatılabilir şerit, 24 saat erteleme |
| Bilgi | Saat kaymasında mola "(0 saniye)" tutarsızlığı | Düzeltildi |
| Bilinen fark | createdAt'siz çağrılar | Artık hiçbir listede görünmez (WP her zaman yazıyor) |
| Bilinen fark | Geçmiş aralık süzmesi | İşlem zamanı yerine createdAt'e göre |
| Bilinen fark | Canlı pencere | Dinleyici başlarken sabitlenir; uygulama >24 saat açık kalırsa pencere kayar ama eski çağrılar listeden düşmez |
| Ertelendi | Telefon açılışında servis (Android 15) | FCM çözecek (docs/FCM_PLAN.md) |

**Aşama 3 KAPANDI.**


## Aşama 4 — Güvenlik
| Önem | Konu | Durum |
|---|---|---|
| Yüksek | allowBackup=true (rol, şube, FCM token yedeğe giriyordu) | Düzeltildi: allowBackup=false + backup/data_extraction kuralları tüm alanları hariç tutuyor |
| Yüksek | Log: FCM token tam değer, UID, lat/lng logcat'te; release'de de basılıyordu | Düzeltildi: Timber, release'de Tree yok; hassas değerler mesajlardan çıkarıldı (debug'da da) |
| Orta | R8 kapalı | Düzeltildi: minify + shrinkResources; mapping.txt CI artifact (14 gün). APK 56.7→44.7 MB, AAB 29.5→21.9 MB |
| Orta | BootReceiver exported=true (sahte BOOT_COMPLETED ile servis başlatılabiliyordu) | Düzeltildi: exported=false |
| Bilgi | Cleartext | Kapalı (targetSdk varsayılanı + açıkça usesCleartextTraffic=false); tüm adresler https |
| Bilgi | REQUEST_IGNORE_BATTERY_OPTIMIZATIONS (MainActivity, lint BatteryLife: Play politikası riski) | DOKUNULMADI — FCM geçişinde kalkacak |
| Bilgi | WAKE_LOCK | Uygulama kodu kullanmıyor; firebase-messaging birleşik manifestte zaten ekliyor → kaldırmak etkisiz |
| ŞÜPHELİ | Firebase Auth'un dışa açık GenericIdpActivity / RecaptchaActivity | Uygulama yalnızca e-posta/şifre kullanıyor; kaldırmak reCAPTCHA doğrulamasını kırabilir → dokunulmadı |
| Bilgi | Diğer dışa açık bileşenler | MainActivity (launcher), FirebaseInstanceIdReceiver (c2dm.SEND izinli), RevocationBoundService, ProfileInstallReceiver (DUMP izinli) — kütüphane, beklenen |

### Sır taraması (gitleaks 8.21.2, tüm branch'ler + geçmişteki zip içerikleri; değerler yazılmadı)
| Dosya:satır | Tür | Not |
|---|---|---|
| app/google-services.json:18 (güncel ağaç + geçmiş) | Google/Firebase API anahtarı | İstemci anahtarı (APK'da zaten var), gizli değil ama **kısıtlanmalı** (paket + SHA-1) |
| geçmişteki zip'lerde google-services.json:18 ve :37 | Google/Firebase API anahtarı | Aynı proje, ikinci istemci girdisi |
| .github/workflows/keygen.yml (silindi; f278b39) | Keystore üretimi | Şifreler secrets'tan; ama **upload keystore'u base64 olarak workflow artifact'ına yüklüyordu** → public repoda indirilebilir durumdaydı. Upload key sıfırlanmalı |
| .env.example:5 | Yer tutucu | Gerçek değer değil |
Sabit şifre, .jks/.keystore/.p12/.env dosyası geçmişte bulunmadı.

### Smoke testi (CI, run 49543629267)
Release APK (R8 açık), API 34 emülatör: kurulum OK, açılış OK, 30 sn sonra crash=0 anr=0 fatal=0, giriş ekranı doğrulandı, ekran görüntüsü artifact `login-screen`. **Aşama 4 kapandı.**

### Sahibin yapacakları (sırayla)
1. GitHub → repo Settings → General → Danger Zone → Change visibility → Private.
2. GitHub → Actions → eski run'lar → keygen artifact'ı olan run'ları sil (süresi dolmuş olabilir).
3. Play Console → Uygulama → Test ve yayınla → Uygulama bütünlüğü → Uygulama imzalama → "Yükleme anahtarı sıfırlama isteği"; yeni .jks üret, `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_PASSWORD` GitHub secrets'ını güncelle.
4. Google Cloud Console → API'ler ve Hizmetler → Kimlik bilgileri → Android anahtarı → Uygulama kısıtlaması: Android uygulamaları → paket `com.aistudio.qrservis.pqwtzm` + Play Console'daki **uygulama imzalama** SHA-1'i (+ debug SHA-1 gerekiyorsa); API kısıtlaması: yalnızca Firebase'in kullandıkları.
5. Firebase Console → Authentication → Ayarlar → Kullanıcı işlemleri → "Kayıt olmayı etkinleştir" KAPALI (hesapları yalnızca admin/WP açıyor).
6. Migrasyon: `node migrate.mjs` (kuru) → `--apply` → tekrar kuru (0 / 0).
7. `firebase deploy --only firestore:indexes` → konsolda 3 indeks "Etkin" olana kadar bekle.
8. `firebase deploy --only firestore:rules`.
9. Uygulamayı yayınla; mapping.txt'yi (CI artifact `r8-mapping`) Play Console → Uygulama paketi gezgini → ilgili sürüm → Deobfuscation file'a yükle.

## Aşama 5 — Performans
| Konu | Durum |
|---|---|
| MapLibre her açılışta başlatılıyordu (harita yalnızca şube konumu ekranında) | Harita ekranına taşındı; ayrıca oradaki başlatma MapView'den SONRA çalışıyordu (sıra hatası) — düzeltildi |
| Ekran + servis aynı calls sorgusunu ms farkıyla iki ayrı hedef olarak açıyordu (çift okuma) | Pencere saat başına yuvarlandı → tek hedef [Muhtemel: SDK aynı Query'yi tek hedefte birleştirir] |
| SimpleDateFormat her çağrıda yaratılıyordu | ThreadLocal önbellek |
| Ölçülmedi | Cihaz/emülatörde açılış süresi ve okuma sayısı ölçülmedi; Firebase Console → Firestore → Kullanım'dan yayın sonrası okuma düşüşü izlenmeli |
| Bilinçli bırakılan | NotificationsTab/WaiterMainScreen'de 1 sn'lik saat, tüm ekranı her saniye recompose ediyor; liste artık 24 saatle sınırlı olduğu için maliyet küçük. Baseline profile: cihaz gerektirir |

## Aşama 6 — Bağımlılıklar
| Konu | Durum |
|---|---|
| secrets-gradle-plugin (kullanılmayan GEMINI_API_KEY'i BuildConfig'e gömüyordu) | Kaldırıldı, .env.example silindi |
| lifecycle 2.8.7→2.10.0, activity-compose 1.10.1→1.13.0, coroutines 1.10.2→1.11.0, play-services-location 21.3→21.4, google-services 4.5→4.6 | Güncellendi; build + test + lint geçti |
| core-ktx 1.19, lifecycle 2.11 | compileSdk 37 istiyor → ERTELENDİ (karar) |
| Firebase BOM 34.15→35.3 | Kotlin 2.4 metadata istiyor (proje 2.2.10) → ERTELENDİ; Kotlin 2.5 + AGP 9.5 + Gradle 9.9 ile birlikte yapılmalı |
| Compose BOM 2024.09→2026.12 | Material3 görünümünü değiştirebilir (kural 6) → ONAY gerekiyor; Roborazzi ekran görüntüsü testleriyle karşılaştırmalı yapılmalı |
| MapLibre 11.5→13.8 | Majör API değişikliği (Marker API zaten deprecated) → ayrı iş |
| Robolectric 4.18, androidx.test 1.7, Roborazzi 1.82 | Maven Central 429 (bu ortam) → denenemedi; CI'da denenebilir |

| Ölçüt | Aşama 4 sonu | Aşama 6 sonu |
|---|---|---|
| Release APK | 44.7 MB | 44.8 MB |
| AAB | 21.9 MB | 22.0 MB |
| Unit test | 56 | 57 |

## Yol haritası (karar: sahibi, 2026-12-15)
1. **Bu sürümün yayını** (docs/YAYIN_ADIMLARI.md: migrasyon → indeksler → kurallar → AAB).
2. **FCM geçişi** (docs/FCM_PLAN.md; Android tarafı bu repoda, WP tarafı qr-menu-suite'te ayrı branch).
3. **Kotlin 2.5 + AGP 9.5 + Gradle 9.9 + Firebase BOM 35** (+ compileSdk 37 → core-ktx 1.19, lifecycle 2.11) tek iş.
4. **Compose BOM 2026.12** — Roborazzi ekran görüntüsü karşılaştırmasıyla, görsel değişiklikler onaya sunularak.
Bu sıra değişmeden yeni bağımlılık güncellemesi yapılmaz. Elle test listesi: docs/TEST_LISTESI.md.

## Yayın sonrası karar: AnalyticsTab
`ui/screens/AnalyticsTab.kt` hiçbir yerden çağrılmıyor; orijinal zip'te de (Screens.kt:9337 yalnızca tanım) çağrılmıyordu. Bu sürümde kullanıcıya görünmüyor. Ne bağlandı ne silindi; karar yayından sonra.
