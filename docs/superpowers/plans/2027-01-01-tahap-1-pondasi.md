# Tahap 1: Pondasi Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** DualCam merekam dua video lewat CameraX dengan aman, dan bisa melaporkan kemampuan kamera HP.

**Architecture:** CameraX mengisi `SurfaceTexture` milik `RenderPipeline`; jalur OpenGL dan dua encoder yang ada dipertahankan. `RecordingSession` mengatur mulai/berhenti di satu thread. `Mp4Writer` memakai Media3 supaya indeks MP4 ditulis selama merekam.

**Tech Stack:** Kotlin 2.2.20, AGP 8.9.1, Gradle 8.11.1, CameraX 1.7.0, Media3 Muxer 1.11.2, JUnit 4.

**Spec:** `docs/superpowers/specs/2027-01-01-dualcam-v1-design.md` bagian 2–4, 8, 9. Kebutuhan: `docs/PRD.md` R1–R5, K1, H1.

## Global Constraints

- `minSdk` 29, `targetSdk` 35, `compileSdk` 36, Java 17.
- CameraX hanya diimpor di `camera/CameraController.kt`; Media3 hanya di `record/Mp4Writer.kt`; MediaStore hanya di `storage/`.
- Landscape 1920x1080 dan portrait 608x1080, 30 fps, pada tahap ini. Bitrate tetap nilai di `Config.kt`.
- `MIN_FREE_TO_START_BYTES` = 500 MB; `MIN_FREE_TO_CONTINUE_BYTES` = 200 MB; 1 MB = 1.000.000 byte.
- Teks untuk pengguna berbahasa Indonesia dan berada di `strings.xml`.
- Tidak ada interface, dependency injection, atau ViewModel.
- Kerjakan di branch `fitur/tahap-1-pondasi`. Push, merge, dan perubahan GitHub Secrets hanya dengan izin pemilik.
- Semua path `kt` di bawah relatif ke `app/src/main/java/com/fariq/dualcam/`; path test relatif ke `app/src/test/java/com/fariq/dualcam/`.

## Review Focus

1. STOP ditekan, atau aplikasi ditutup, saat rekaman masih bersiap: rekaman berhenti rapi dan tombol kembali REKAM. (Task 5)
2. Satu file gagal disimpan: file lain tetap tersimpan dan pesan menyebut yang gagal. (Task 5)
3. Encoder atau kartu memori gagal di tengah rekaman: satu kali stop, tidak crash, bisa merekam lagi. (Task 5)
4. Memori sudah di bawah batas: sisa waktu 0, bukan angka negatif. (Task 4)
5. Aplikasi mati sebelum frame pertama tertulis: file kosong dibuang, file berisi data yang tidak terbaca tidak dihapus. (Task 4)

---

### Task 1: Toolchain dan build tetap

**Files:**
- Modify: `build.gradle.kts`, `app/build.gradle.kts`, `.github/workflows/build.yml`, `.gitignore`
- Create: `gradlew`, `gradlew.bat`, `gradle/wrapper/*`

**Interfaces:**
- Produces: `./gradlew testDebugUnitTest assembleDebug`; APK debug dengan id `com.fariq.dualcam.debug`, sehingga bisa dipasang berdampingan dengan versi release.

- [ ] **Step 1: Siapkan Android SDK lokal**

Pasang command-line tools, `platform-tools`, `platforms;android-36`, dan `build-tools;35.0.0` ke `~/Android/Sdk`. Tulis `sdk.dir` ke `local.properties` (sudah diabaikan git).

Run: `~/Android/Sdk/platform-tools/adb version`
Expected: nomor versi adb tampil.

- [ ] **Step 2: Naikkan versi**

AGP 8.9.1, Kotlin 2.2.20, Gradle wrapper 8.11.1, `compileSdk` 36. Ganti `kotlinOptions` dengan `kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }`, karena bentuk lama tidak diterima Kotlin 2.2. Aktifkan `android.useAndroidX=true` di `gradle.properties`. Tambah `testImplementation("junit:junit:4.13.2")`.

- [ ] **Step 3: Atur tanda tangan dan versi**

- `versionCode` = env `GITHUB_RUN_NUMBER`, atau 1 kalau tidak ada.
- `debug`: `applicationIdSuffix = ".debug"`.
- `release`: tanpa minify; signing dari env `KEYSTORE_PATH`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. Tanpa env itu, `assembleRelease` gagal dengan pesan `Kunci rilis belum diatur`; build debug tetap jalan.
- Tambah `*.jks` ke `.gitignore`.

- [ ] **Step 4: Atur CI**

- Semua push dan pull request: `./gradlew testDebugUnitTest assembleDebug`, lalu unggah APK debug sebagai artifact.
- Hanya push ke `main`: tulis `KEYSTORE_BASE64` ke file di `$RUNNER_TEMP`, jalankan `assembleRelease`, lalu buat release seperti sekarang.
- Izin `contents: write` hanya untuk job release.

- [ ] **Step 5: Verifikasi**

Run: `./gradlew testDebugUnitTest assembleDebug`
Expected: `BUILD SUCCESSFUL`.

Run: `./gradlew assembleRelease`
Expected: gagal dengan `Kunci rilis belum diatur`.

- [ ] **Step 6: Commit** `Naikkan toolchain dan pakai tanda tangan tetap`

### Task 2: Laporan kemampuan HP

**Files:**
- Create: `camera/DeviceReport.kt`
- Modify: `ui/CameraScreen.kt`, `MainActivity.kt`, `app/src/main/res/values/strings.xml`
- Test: `camera/DeviceReportTest.kt`

**Interfaces:**
- Produces:
  - `data class SizeCapability(val width: Int, val height: Int, val minFrameDurationNs: Long)`
  - `data class CameraCapability(val id: String, val hardwareLevel: String, val previewSizes: List<SizeCapability>, val jpegSizes: List<SizeCapability>, val highResolutionJpegSizes: List<SizeCapability>, val maximumResolutionJpegSizes: List<SizeCapability>, val supportsPixelMode: Boolean)`
  - `fun readBackCameras(context: Context): List<CameraCapability>`
  - `fun formatSize(size: SizeCapability): String`
  - `fun buildDeviceReport(context: Context): String`

- [ ] **Step 1: Tulis test yang gagal**

```kotlin
@Test fun `ukuran menampilkan megapiksel dan fps`() =
    assertEquals("3840x2160 (8.3 MP, 30 fps)", formatSize(SizeCapability(3840, 2160, 33_333_333)))

@Test fun `durasi nol berarti fps tidak diketahui`() =
    assertEquals("8160x6120 (49.9 MP, fps ?)", formatSize(SizeCapability(8160, 6120, 0)))
```

- [ ] **Step 2: Jalankan** `./gradlew testDebugUnitTest --tests '*DeviceReportTest'`. Expected: gagal karena `formatSize` belum ada.

- [ ] **Step 3: Implementasi**

File ini membaca `CameraManager` langsung, karena hanya membaca kemampuan dan tidak membuka kamera. Format angka memakai `Locale.US`. Ukuran resolusi maksimum hanya dibaca di API 31 ke atas. Bagian encoder memuat nama codec H.264, ukuran maksimum, dukungan 1920x1080 dan 1080x1920 pada 30 fps, dan `maxSupportedInstances`. Kamera yang gagal dibaca ditulis sebagai satu baris error, lalu lanjut ke kamera berikutnya.

- [ ] **Step 4: Tampilan**

Tombol `Cek HP` membuka `AlertDialog` berisi laporan yang bisa digulir, dengan tombol `Bagikan` (`ACTION_SEND`, `text/plain`) dan `Tutup`. Tombol disembunyikan selama merekam.

- [ ] **Step 5: Jalankan** `./gradlew testDebugUnitTest assembleDebug`. Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 6: Commit** `Tambah laporan kemampuan HP`

- [ ] **Step 7: Jalankan di Redmi 13C** dan simpan laporannya di `docs/perangkat/redmi-13c-android-15.txt`. Catat apakah 50MP terbuka dan ukuran preview tertinggi pada 30 fps.

### Task 3: Kamera lewat CameraX

**Files:**
- Modify: `camera/CameraController.kt` (tulis ulang), `gl/RenderPipeline.kt`, `MainActivity.kt`, `app/build.gradle.kts`

**Interfaces:**
- Produces:
  - `class CameraController(activity: ComponentActivity, onError: (String) -> Unit)` dengan `fun start(pipeline: RenderPipeline)` dan `fun stop()`
  - `RenderPipeline.openCameraInput(width: Int, height: Int): Surface` dan `RenderPipeline.closeCameraInput()`
  - `RenderPipeline.startOutputs(landscape: Surface, portrait: Surface)`, `stopOutputs()`, `release()` tetap ada

- [ ] **Step 1: Tambah dependensi** `camera-core`, `camera-camera2`, `camera-lifecycle` 1.7.0 dan `androidx.activity:activity:1.13.1`. Kalau versi activity ini menuntut `compileSdk` di atas 36, pakai versi stabil terbaru yang tidak menuntutnya.

- [ ] **Step 2: Ubah `RenderPipeline`**

- `SurfaceTexture` dibuat saat `openCameraInput`, dengan ukuran dari CameraX.
- `release()` langsung melepas layar dan semua encoder. Thread dan context EGL baru ditutup setelah `closeCameraInput()` juga terjadi, karena CameraX masih boleh memakai Surface sampai menyatakan selesai.
- Setelah `release()`, `stopOutputs()` tidak melakukan apa-apa dan `startOutputs()` melempar `IllegalStateException`. Keduanya tidak boleh menggantung.

- [ ] **Step 3: Tulis ulang `CameraController`**

Ikat `Preview` ke `DEFAULT_BACK_CAMERA` dengan strategi 1920x1080 rasio 16:9 dan `setTargetFrameRate(Range(30, 30))` kalau didukung kamera. `SurfaceProvider` memanggil `openCameraInput`; callback `provideSurface` memanggil `closeCameraInput`. Error `CameraState` diteruskan ke `onError`. HP tanpa kamera belakang menghasilkan pesan, bukan crash.

- [ ] **Step 4: Sesuaikan `MainActivity`**

Turunan `ComponentActivity`. Kamera dimulai setelah izin diberikan dan pipeline siap. Kalau izin ditolak permanen, tampilkan pesan dengan tombol `Buka Pengaturan`.

- [ ] **Step 5: Jalankan** `./gradlew testDebugUnitTest assembleDebug`. Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 6: Uji penentu di Redmi 13C**

Preview tegak di kedua arah landscape; dua video terekam, tegak, tidak gepeng, dan bersuara; pindah aplikasi lalu kembali 10 kali tanpa crash.
Kalau gambar atau rekaman gagal karena CameraX dan tidak bisa diperbaiki, **berhenti dan laporkan**; spec kembali ke pilihan B.

- [ ] **Step 7: Commit** `Pindahkan kamera ke CameraX`

### Task 4: Penyimpanan yang bisa dipulihkan

**Files:**
- Modify: `record/Mp4Writer.kt`, `record/CodecDrain.kt`, `storage/VideoFile.kt`, `app/build.gradle.kts`
- Create: `storage/RecordingSpace.kt`, `storage/VideoRecovery.kt`
- Test: `storage/RecordingSpaceTest.kt`, `storage/VideoRecoveryTest.kt`

**Interfaces:**
- Produces:
  - `const val MIN_FREE_TO_START_BYTES = 500_000_000L`, `const val MIN_FREE_TO_CONTINUE_BYTES = 200_000_000L`
  - `fun remainingRecordingSeconds(freeBytes: Long, totalBitrate: Int): Long`
  - `fun freeVideoBytes(): Long`
  - `enum class PendingVideoAction { PUBLISH, DELETE, KEEP }`
  - `fun choosePendingVideoAction(sizeBytes: Long, hasReadableVideo: Boolean): PendingVideoAction`
  - `fun recoverPendingVideos(context: Context): Int` mengembalikan jumlah yang diselamatkan
  - `Mp4Writer.addTrack`, `write`, dan `close(): Boolean` tetap dengan tanda tangan sekarang

- [ ] **Step 1: Tulis test yang gagal**

```kotlin
@Test fun `sisa waktu dihitung setelah cadangan`() =
    assertEquals(80, remainingRecordingSeconds(freeBytes = 400_000_000, totalBitrate = 20_000_000))

@Test fun `sisa waktu tidak pernah negatif`() =
    assertEquals(0, remainingRecordingSeconds(freeBytes = 100_000_000, totalBitrate = 20_000_000))

@Test fun `video terbaca diterbitkan`() =
    assertEquals(PendingVideoAction.PUBLISH, choosePendingVideoAction(5_000, hasReadableVideo = true))

@Test fun `file kosong dihapus`() =
    assertEquals(PendingVideoAction.DELETE, choosePendingVideoAction(0, hasReadableVideo = false))

@Test fun `file berisi data tetapi tidak terbaca dipertahankan`() =
    assertEquals(PendingVideoAction.KEEP, choosePendingVideoAction(5_000, hasReadableVideo = false))
```

- [ ] **Step 2: Jalankan** `./gradlew testDebugUnitTest --tests '*storage*'`. Expected: gagal karena fungsi belum ada.

- [ ] **Step 3: Implementasi penyimpanan**

`recoverPendingVideos` mencari `OWNER_PACKAGE_NAME` aplikasi ini di `Movies/DualCam`: `setIncludePending` di API 29, `QUERY_ARG_MATCH_PENDING` dengan `MATCH_ONLY` di API 30 ke atas. Keterbacaan diperiksa dengan `MediaExtractor`: ada track `video/` dan satu sample berukuran lebih dari 0. Satu file yang gagal diperiksa tidak menghentikan file lain.

- [ ] **Step 4: Ganti isi `Mp4Writer` dengan `Mp4Muxer`**

Aktifkan `setSampleBatchingEnabled(true)` dan `setSampleCopyingEnabled(true)`. Ubah format lewat `MediaFormatUtil.createFormatFromMediaFormat`. Sample tetap ditahan sampai kedua track ada, seperti sekarang, dan waktunya dikurangi waktu sample paling awal supaya file mulai dekat 0. Flag codec dipetakan ke flag Media3; sample kosong penanda akhir tidak ditulis. Kalau gagal setelah ada sample video, file ditutup dan dicoba dibaca sebelum diputuskan gagal; file berisi data yang tidak terbaca tetap pending.

- [ ] **Step 5: Jalankan** `./gradlew testDebugUnitTest assembleDebug`. Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 6: Uji di HP**

Rekam 2 menit, lalu `adb shell am force-stop com.fariq.dualcam.debug`. Panggil pemulihan dari `onCreate` di thread terpisah, sebelum tombol REKAM aktif. Expected: kedua video ada di galeri dan kehilangan maksimal 3 detik. Kalau file pending tidak ditemukan, pakai URI tersimpan seperti di spec 4.4.

- [ ] **Step 7: Commit** `Selamatkan rekaman saat aplikasi mati`

### Task 5: Sesi rekam yang tahan gagal

**Files:**
- Create: `record/RecordingSession.kt`
- Modify: `record/DualRecorder.kt`, `record/AudioEncoder.kt`, `record/VideoEncoder.kt`, `gl/RenderPipeline.kt`, `MainActivity.kt`
- Test: `record/RecordingSessionTest.kt`

**Interfaces:**
- Consumes: `RenderPipeline` dari Task 3, `Mp4Writer` dari Task 4
- Produces:
  - `enum class RecordingState { IDLE, STARTING, RECORDING, STOPPING }`
  - `data class SaveReport(val landscapeSaved: Boolean, val portraitSaved: Boolean)`
  - `typealias StopRecording = () -> SaveReport`
  - `class RecordingSession(worker: Executor, main: Executor, startRecording: (onFailure: (Throwable) -> Unit) -> StopRecording, onStateChanged: (RecordingState) -> Unit, onFinished: (SaveReport?, Throwable?) -> Unit)` dengan `val state`, `fun start()`, `fun stop()`. Laporan `null` berarti gagal sebelum rekaman dimulai.
  - `DualRecorder(context, pipeline, onFailure).start()` dan `stop(): SaveReport`

`start()` dan `stop()` dipanggil dari thread utama; `onFailure` boleh dari thread mana pun.

- [ ] **Step 1: Tulis test yang gagal**

Pakai antrean manual sebagai `worker` dan `main`. Nama dan pernyataannya:

```kotlin
// stop saat STARTING: setelah antrean habis, StopRecording dipanggil 1 kali dan state == IDLE
@Test fun `stop saat bersiap menghentikan rekaman setelah mulai`()
// dua kali stop(): StopRecording dipanggil 1 kali, onFinished 1 kali
@Test fun `stop ganda diabaikan`()
// onFailure dipanggil 3 kali: StopRecording 1 kali; onFinished menerima error pertama
@Test fun `error beruntun hanya menghentikan sekali`()
// startRecording melempar: onFinished(null, error), state == IDLE, start() berikutnya jalan
@Test fun `gagal mulai bisa dicoba lagi`()
// StopRecording mengembalikan SaveReport(true, false): laporan itu diteruskan apa adanya
@Test fun `laporan sebagian diteruskan`()
// onFailure dari rekaman pertama yang datang setelah rekaman kedua mulai: rekaman kedua tetap RECORDING
@Test fun `error dari rekaman lama diabaikan`()
```

- [ ] **Step 2: Jalankan** `./gradlew testDebugUnitTest --tests '*RecordingSessionTest'`. Expected: gagal karena `RecordingSession` belum ada.

- [ ] **Step 3: Implementasi `RecordingSession`**, lalu jalankan test yang sama. Expected: semua lolos.

- [ ] **Step 4: Rapikan `DualRecorder` dan encoder**

- Sumber daya dibuat di `start()`, bukan di constructor, dan dicatat untuk dilepas dengan urutan terbalik kalau gagal. File yang belum berisi sample dihapus.
- `stop()` menjalankan semua langkah walaupun salah satunya melempar.
- Thread audio, video, dan render meneruskan error ke `onFailure`. Thread encoder tetap menguras keluaran sampai diminta berhenti, supaya penghentian tidak menggantung.
- Waktu frame memakai `texture.timestamp + offset` seperti spec 6.3, karena `drawFrame` sudah diubah di tahap ini.

- [ ] **Step 5: Sambungkan ke `MainActivity`**

Pemulihan dari Task 4 pindah ke thread `worker`. Tombol nonaktif saat `STARTING` dan `STOPPING`. `onPause` memanggil `stop()`. Error kamera saat merekam juga memanggil `stop()`. Pesan hasil: `Landscape dan portrait tersimpan`, `Hanya landscape tersimpan. Portrait gagal`, `Hanya portrait tersimpan. Landscape gagal`, atau `Rekaman gagal disimpan`.

- [ ] **Step 6: Jalankan** `./gradlew testDebugUnitTest assembleDebug`. Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 7: Commit** `Tangani kegagalan rekaman tanpa kehilangan file`

### Task 6: Durasi dan sisa memori

**Files:**
- Create: `ui/DurationText.kt`
- Modify: `ui/CameraScreen.kt`, `MainActivity.kt`, `app/src/main/res/values/strings.xml`
- Test: `ui/DurationTextTest.kt`

**Interfaces:**
- Consumes: `remainingRecordingSeconds`, `freeVideoBytes`, kedua batas memori, `RecordingSession`
- Produces: `fun formatDuration(seconds: Long): String`

- [ ] **Step 1: Tulis test yang gagal**

```kotlin
@Test fun `di bawah satu jam`() = assertEquals("02:05", formatDuration(125))
@Test fun `di atas satu jam`() = assertEquals("1:01:01", formatDuration(3661))
```

- [ ] **Step 2: Jalankan** `./gradlew testDebugUnitTest --tests '*DurationTextTest'`. Expected: gagal karena fungsi belum ada.

- [ ] **Step 3: Implementasi**

Selama merekam, tampilkan titik merah, durasi, dan `Sisa <durasi>`. Durasi memakai `SystemClock.elapsedRealtime()` sejak `RECORDING`. Memori diperiksa tiap 2 detik. Di bawah batas mulai: REKAM ditolak dengan `Memori kurang dari 500 MB`. Di bawah batas lanjut: panggil `stop()` dan tampilkan `Memori hampir penuh, rekaman dihentikan`.

- [ ] **Step 4: Jalankan** `./gradlew testDebugUnitTest assembleDebug`. Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 5: Commit** `Tampilkan durasi dan sisa waktu rekam`

### Task 7: Uji perangkat dan rilis

**Files:**
- Modify: `README.md`

- [ ] **Step 1: Uji di Redmi 13C**

| Uji | Lolos jika |
|---|---|
| Matikan paksa di menit ke-2, 5 kali | 5 pasang video selamat, hilang maksimal 3 detik |
| Matikan paksa di menit ke-10 | Bagian yang hilang dicatat |
| Home, kunci layar, telepon masuk | Kedua file tersimpan |
| REKAM/STOP cepat 20 kali | Tidak crash; tiap file yang dilaporkan tersimpan bisa diputar |
| Tepuk tangan di awal dan akhir 3 menit | Suara sinkron secara kasatmata |
| Rekam 10 menit | Tidak berhenti sendiri; ukuran file dan panas dicatat |

- [ ] **Step 2: Perbarui README**: fitur, struktur file, cara build, tabel HP teruji, batas rekaman panjang, dan satu kali uninstall terakhir.

- [ ] **Step 3: Siapkan kunci rilis bersama pemilik**

Pemilik membuat keystore dengan `keytool`, menyimpan cadangan di luar repo, dan memberi izin mengisi empat GitHub Secrets. Kata sandi tidak ditulis di chat atau repo.

- [ ] **Step 4: Commit** `Catat hasil uji tahap 1`

- [ ] **Step 5: Setelah pemilik setuju**, push dan buka pull request. Setelah merge, pasang release pertama, lalu release berikutnya di atasnya. Expected: pemasangan kedua tidak meminta uninstall.
