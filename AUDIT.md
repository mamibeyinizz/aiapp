# QR Servis — Denetim Kaydı (AUDIT)

Branch: `claude/android-cleanup` · Ortam: JDK 21 (CI: 17), Gradle 9.3.1 (wrapper), AGP 9.1.1, Kotlin 2.2.10, Android SDK 36 / build-tools 36.0.0

## İlerleme
- [x] Aşama 0 — Kurulum ve temel durum
- [ ] Aşama 1 — Derleme, lint, statik analiz
- [ ] Aşama 2 — Ölü kod / temizlik / Screens.kt bölme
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

## Bulgular tablosu
| Önem | Dosya:satır | Sorun | Durum | Commit |
|---|---|---|---|---|
| | | (Aşama 1+ ile doldurulacak) | | |
