# Android Compose Template

Template aplikasi Android minimal yang siap dipakai: Kotlin, Jetpack Compose (Material 3),
tema terang/gelap + dynamic color, screenshot test, dan CI untuk build debug/release.

## Isi template

- **AGP 9.2.1 + Gradle 9.4.1 + Kotlin 2.3.21** (built-in Kotlin dari AGP).
- **Compose BOM 2026.09.00**, Material 3, `enableEdgeToEdge()`.
- **Version catalog** di `gradle/libs.versions.toml` — tambah/kurangi dependency di satu tempat.
- **Robolectric + Roborazzi**: unit test dan screenshot test berjalan di JVM (tanpa emulator).
- **Dua build type**:
  - `debug`: `applicationId` `com.example.template.debug`, label "Template (Debug)".
  - `release`: `applicationId` `com.example.template`, minify + shrink resources, signing terpisah.
- **CI GitHub Actions**: build debug otomatis dan build release manual dengan signing.

## Prasyarat

- JDK 21.
- Android SDK dengan platform **37** (compileSdk 37) dan build-tools terbaru.
- Android Studio versi terbaru, atau build lewat CLI.

Buat `local.properties` (file ini di-ignore Git, jangan di-commit):

```properties
sdk.dir=/absolute/path/to/Android/Sdk
```

Jika `sdk.dir` tidak diisi, Gradle juga bisa memakai environment variable `ANDROID_HOME`.

## Perintah umum

```bash
# Build debug
./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
./gradlew installDebug           # install ke device/emulator

# Test
./gradlew testDebugUnitTest      # unit test (screenshot tidak diverifikasi otomatis)
./gradlew verifyRoborazziDebug   # unit test + verifikasi golden screenshot
./gradlew recordRoborazziDebug   # rekam/update golden setelah UI berubah
./gradlew connectedDebugAndroidTest  # instrumented test (butuh device)

# Lainnya
./gradlew lint
./gradlew assembleRelease        # butuh signing release, lihat di bawah
./gradlew bundleRelease          # AAB untuk Play Store
```

Golden screenshot ada di `app/src/test/screenshots/` dan **di-commit** ke Git.
Jangan mengaktifkan mode record di `gradle.properties`; CI harus memverifikasi,
bukan menulis ulang golden.

## Signing release

`assembleRelease`, `bundleRelease`, dan task packaging release lainnya membutuhkan
**empat** nilai berikut (set semua atau tidak sama sekali):

```properties
RELEASE_STORE_FILE=/absolute/path/to/release.jks
RELEASE_STORE_PASSWORD=...
RELEASE_KEY_ALIAS=...
RELEASE_KEY_PASSWORD=...
```

Sumber dibaca berurutan: environment variable → `~/.gradle/gradle.properties` →
`local.properties`. Path relatif diselesaikan dari root repository. Lihat
`local.properties.example`.

Membuat keystore baru:

```bash
keytool -genkeypair -v -keystore release.jks -alias upload \
  -keyalg RSA -keysize 2048 -validity 10000
```

Catatan:

- Jika signing release belum lengkap, build debug/test tetap jalan. Task packaging
  release akan gagal dengan pesan yang jelas supaya tidak menghasilkan APK unsigned.
- Android Studio **Generate Signed Bundle / APK** tetap didukung (signing di-inject
  oleh IDE).
- Jangan pernah commit `local.properties`, `*.jks`, atau password.

Untuk CI release, siapkan repository secrets:
`RELEASE_KEYSTORE_BASE64`, `RELEASE_STORE_PASSWORD`, `RELEASE_KEY_ALIAS`,
`RELEASE_KEY_PASSWORD`. Isi keystore dengan `base64 -w0 release.jks`.

## Membuat proyek baru dari template

Jalankan script pada **salinan** repo template, bukan repo template aslinya:

```bash
./scripts/init-project.sh "Nama App" com.perusahaan.namaapp
```

Opsi:

```bash
./scripts/init-project.sh \
  --project-name NamaApp \
  --theme-name NamaApp \
  --yes \
  "Nama App" com.perusahaan.namaapp
```

Script akan:

- rename package di `main`, `test`, dan `androidTest`;
- update `namespace` + `applicationId`;
- update label release/debug;
- rename `Theme.Template` dan `TemplateTheme`;
- update `rootProject.name`, README, dan expected string di test;
- menghapus golden screenshot lama (karena path package dan isi UI berubah).

Yang tetap harus dilakukan manual: **icon**, **keystore baru + secrets CI**, dan
**rekam ulang screenshot** (`./gradlew recordRoborazziDebug`) di x86_64/CI.
Gunakan `--keep-screenshots` jika ingin mempertahankan golden lama.

## Ganti identitas template secara manual

Saat memakai template ini untuk proyek nyata:

1. **Nama aplikasi**: ubah `app_name` dan `launcher_name` di
   `app/src/main/res/values/strings.xml`, serta `launcher_name` debug di
   `app/src/debug/res/values/strings.xml`.
2. **Package/applicationId**: ubah `namespace` + `applicationId` di `app/build.gradle.kts`,
   rename folder `app/src/main/java/com/example/template`, lalu update package di file
   Kotlin, test, dan `ExampleInstrumentedTest`.
3. **Icon**: ganti `res/drawable/ic_launcher_foreground.xml` dan
   `ic_launcher_background.xml` (adaptive icon), serta fallback di `res/mipmap-anydpi/`.
4. **Versi dependency**: `gradle/libs.versions.toml`.
5. **SDK**: `compileSdk`, `targetSdk`, `minSdk` di `app/build.gradle.kts`.

## Struktur singkat

```text
app/src/main/java/com/example/template/
  MainActivity.kt          # entry point + layar contoh
  ui/theme/                # Color, Type, Theme (light/dark + dynamic color)
app/src/test/              # unit test, Robolectric, Roborazzi
app/src/androidTest/       # instrumented test
app/src/main/res/          # string, theme, icon
gradle/libs.versions.toml  # version catalog
.github/workflows/         # build-debug.yml, build-release.yml
```

## CI

- `.github/workflows/build-debug.yml` — jalan otomatis saat push ke `main`/`master`
  atau manual. Menjalankan test + verifikasi screenshot, lalu upload APK debug.
- `.github/workflows/build-release.yml` — manual (`workflow_dispatch`). Membutuhkan
  secrets signing, memverifikasi signature APK dengan `apksigner`, dan meng-upload
  APK + `mapping.txt`.

Jika golden screenshot belum ada, kedua workflow akan merekamnya sekali dan
meng-upload sebagai artifact. Download, commit, lalu run berikutnya akan memverifikasi.

## Catatan Robolectric di Termux/ARM

Robolectric 4.16 belum mendukung native runtime di Linux **aarch64** (Termux).
Unit/screenshot test akan gagal dengan pesan `native runtime is not supported` atau
`UnsatisfiedLinkError` di perangkat tersebut. Build APK (`assembleDebug`) tetap jalan.
Jalankan test di CI (Ubuntu x86_64) atau desktop x86_64.
