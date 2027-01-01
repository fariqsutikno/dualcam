# Tahap 2A: Rencana

> Pelaksana: satu task per agen, berurutan. Spesifikasi adalah acuan utama.

**Goal:** DualCam dipakai tidur atau berdiri, tajam di kedua hasil, dengan foto dan kontrol dasar.
**Spec:** [tahap 2A](../specs/2027-01-01-tahap-2a-kamera.md)

## Global Constraints
- minSdk 29, targetSdk 35, compileSdk 36, Java 17. Camera2 hanya di `camera/`; Media3 hanya di `record/Mp4Writer.kt`; MediaStore hanya di `storage/`; SharedPreferences hanya di `settings/CameraSettings.kt`.
- Tidak ada nama merek atau ukuran khusus satu HP. Kemampuan yang tidak dilaporkan HP disembunyikan.
- Teks pengguna Bahasa Indonesia di `strings.xml`. Tanpa dependency baru.
- Jaminan tahap 1 tidak boleh rusak: pemulihan, satu hasil gagal tidak menjatuhkan yang lain, penutupan tidak di thread utama.

### Task 1: Dua posisi dan sumber tajam
**Files:** baru `Framing.kt`, `HoldOrientation.kt`, `camera/CaptureSize.kt` + tes; tulis ulang `camera/CameraController.kt` (Camera2); ubah `gl/RenderPipeline.kt`, `gl/CameraShader.kt`, `record/DualRecorder.kt`, `record/VideoEncoder.kt`, `Config.kt`, `MainActivity.kt`, `ui/CameraScreen.kt`, `ui/GuideView.kt`, manifest, `app/build.gradle.kts` (hapus CameraX).
**Produces:**
- `enum class HoldOrientation(val viewRotationDegrees: Int, val isSideways: Boolean)`: `UPRIGHT(0,false)`, `TOP_LEFT(90,true)` (listener 270), `UPSIDE_DOWN(180,false)`, `TOP_RIGHT(270,true)` (listener 90); `fun nextHoldOrientation(current: HoldOrientation, listenerDegrees: Int): HoldOrientation` (pindah hanya jika dalam 30 derajat dari arah baru; `ORIENTATION_UNKNOWN` mempertahankan).
- `data class PixelSize(val width: Int, val height: Int)`; `data class CenterCrop(val across: Float, val along: Float)` (bagian sumber, sumbu pendek dan panjang HP); `fun lengthwiseCrop(source: PixelSize): CenterCrop`; `fun crosswiseCrop(source: PixelSize): CenterCrop`; `fun landscapeCrop(source, hold)`, `fun portraitCrop(source, hold)`; `fun videoSize(...)` sesuai spec bagian 4.
- `fun rankStreamSizes(available: List<StreamSize>): List<PixelSize>`, `fun choosePhotoSize(available: List<PixelSize>, stream: PixelSize): PixelSize?`.
- Shader: putar dulu mengikuti `HoldOrientation`, lalu kalikan `CenterCrop` di sumbu HP. UPRIGHT `st=uv`; TOP_LEFT `st=(uv.y,1-uv.x)`; TOP_RIGHT `st=(1-uv.y,uv.x)`; UPSIDE_DOWN `st=1-uv`. Layar selalu UPRIGHT dan menampilkan seluruh sumber.
- `CameraController(context, onError, onReadyChanged)`, `start(pipeline)`, `stop()`; aliran foto sudah ikut dikonfigurasi. Template `TEMPLATE_RECORD`, AE 30-30 kalau dilaporkan.
- `GuideView`: kotak memanjang dan melintang, luar keduanya digelapkan, label ikut berputar dan bertukar.

**Tes:** histeresis di 44/46/60 derajat dan UNKNOWN; crop 2560x1920 (memanjang 1440x2560, melintang 1920x1080), 1920x1080 (1080x1920, 1080x608); pilihan ukuran untuk HP dengan 4:3 besar, hanya 4K, hanya 1080p, dan tanpa 1080p30; foto berasio sama dan batas 16 MP.

### Task 2: Foto berpasangan
**Files:** baru `photo/PhotoSaver.kt`, `photo/PhotoPair.kt` bila perlu, `storage/PhotoFile.kt` + tes; ubah `CameraController`, `RenderPipeline`, `MainActivity`, `SaveMessage`, `CameraScreen` (tombol foto).
**Produces:** `CameraController.takePhoto(onJpeg: (ByteArray) -> Unit, onFailure: (Throwable) -> Unit)` dan `val canTakeFullPhoto`; `RenderPipeline.captureFrame(hold, onCaptured)` menghasilkan dua Bitmap; `PhotoSaver.save(...)` di worker sendiri, bukan `recordingWorker`.
**Tes:** persegi potong foto untuk sensor 90 dan 270 derajat x empat posisi, termasuk batas gambar; nama file; pesan hasil simpan. Memori: satu Bitmap hidup per hasil.

### Task 3: Zoom, fokus, kunci, EV, flash
**Files:** baru `camera/MeteringPoint.kt` (murni) + tes; ubah `CameraController`.
**Produces:** `data class CameraFeatures(zoomRange: ClosedFloatingPointRange<Float>, exposureSteps: IntRange, exposureStepEv: Float, hasFlash: Boolean, canFocusOnPoint: Boolean, canLockExposure: Boolean)` lewat callback saat siap; `setZoom(ratio)`, `focusAt(x, y)`, `lockFocusAt(x, y)`, `releaseFocus()`, `setExposureStep(step)`, `var flashMode: FlashMode` (OFF/AUTO/ON), `setTorch(isOn)`. Foto berflash menjalankan precapture dulu, dengan batas waktu. Semua nilai dipasang ulang setelah kamera dibuka kembali, kecuali lampu dan kunci.
**Tes:** pemetaan titik layar ke area sensor untuk sensor 90/270, pojok, dan zoom lewat crop region.

### Task 4: Tampilan
**Files:** ubah `ui/*`, `MainActivity.kt`; baru `settings/CameraSettings.kt`, `storage/LastCapture.kt`, `ui/CountdownTimer` bila perlu, ikon vektor + tes.
Mengikuti gambar di `docs/desain`. Atas: flash, timer, grid, Atur. Bawah: galeri, REKAM (merah), FOTO (putih). Zoom melayang di tepi preview. Atur membuka penggaris EV dan tautan Cek HP. Merekam: durasi merah dan sisa waktu, kontrol lain disembunyikan kecuali FOTO, lampu, dan Atur. Warna aksen `#FFD60A`, rekam `#FF3B30`, latar hitam.
**Tes:** pilihan zoom dari rentang HP; pengaturan tersimpan yang tidak dikenal; pembatalan hitung mundur.

### Task 5: Uji HP, README, review akhir, PR
