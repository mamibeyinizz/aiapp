# QR Servis — Denetim Kaydı (AUDIT)

> ## ⚠️ KRİTİK — firestore.rules (repodaki dosya; canlıda deploy edilmiş sürüm doğrulanmadı)
> 1. **Yetki yükseltme:** `users/{userId}` yazma kuralında `request.resource.data.rol != null || request.resource.data.role != null` var. Giriş yapmış **herhangi bir** kullanıcı, **herhangi bir** kullanıcı belgesini (kendisininki dahil) `rol: "admin"` ile yazabilir → tam admin.
> 2. **E-posta ile admin:** `isAdmin()` e-postada `admin` veya `yonetici` geçen her hesabı admin sayıyor (`.matches('(?i).*admin.*')`). Firebase Auth'ta e-posta/şifre ile kayıt açıksa (varsayılan açık), APK'daki API key ile `xadmin@…` hesabı açan herkes admin olur.
> 3. **Kişisel e-posta kuralda sabit:** Admin listesinde kişisel bir Gmail adresi açık metin olarak var (public repo).
> 4. **Şube API anahtarları sızıyor:** `branches` her giriş yapmış kullanıcıya okunur; belgede `apiKey` alanı var → her garson tüm şubelerin anahtarını okuyabilir.
> 5. **Vardiya/çağrı verisi korunmasız:** `shifts`, `shifts/*/breaks`, `calls`, `tables`, `daily_tasks` için tek koşul "giriş yapmış olmak": herkes her şubenin kaydını okur, değiştirir, **siler** (mesai/puantaj manipülasyonu).
> 6. **`molalar` alt koleksiyonu için kural yok:** Uygulama molaları `shifts/{id}/molalar`'a yazıp okuyor, kurallar sadece `breaks`'i tanımlıyor → canlı kurallar bu dosyaysa mola başlat/bitir ve aktif mola listesi **permission-denied** alır (hata sessizce yutuluyor). [Muhtemel — canlı kurallar farklı olabilir]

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

## firestore.rules raporu (okundu, DEĞİŞTİRİLMEDİ, DEPLOY EDİLMEDİ)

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
| Ölçüt | Başlangıç | Aşama 2 sonu |
|---|---|---|
| Kotlin derleme uyarısı | 43 | **9** |
| Lint (kod kaynaklı) | 59 | **38** |
| Lint (bağımlılık sürümü, ağa bağlı) | 31 | ~22 |
| Lint toplam | 90 | 60 |
| Unit test | 40 / 40 | 40 / 40 |
| Debug APK | 70.92 MB | 66.82 MB |
| Release APK (imzasız) | 62.62 MB | 59.46 MB |
| Release AAB | 34.03 MB | 30.86 MB |
| Screens.kt | 10.209 satır, tek dosya | 12 dosya, en büyüğü 1.894 satır |

## Aşama 3 bug adayları (henüz düzeltilmedi)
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
