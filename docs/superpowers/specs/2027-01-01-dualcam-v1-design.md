# Specs: DualCam v1

Status: disetujui 2027-01-01, dengan tambahan 50MP dan HP uji Redmi 13C (Android 15). Kebutuhan dan kriteria terima: [PRD](../../PRD.md).

Tahap 2 dan pemakaian CameraX digantikan oleh [spesifikasi tahap 2A](2027-01-01-tahap-2a-kamera.md).

Keputusan di dokumen ini adalah usulan penulis kecuali disebut lain. Pemilik sudah meminta: aplikasi lebih bagus; foto selain video; pengaturan, zoom, grid, galeri, fokus, timer, timestamp, dan flash; library terbuka bila ada; serta berjalan di berbagai merek HP.

## 1. Kondisi sekarang

Camera2 mengirim frame 1920x1080 ke satu `SurfaceTexture`. `RenderPipeline` menggambarnya lewat OpenGL ke layar, encoder landscape, dan encoder portrait. Satu `AudioEncoder` mengisi kedua `Mp4Writer`. File dibuat lewat MediaStore dengan `IS_PENDING=1`.

Masalah yang harus diperbaiki:

| Lokasi | Masalah |
|---|---|
| `MainActivity.toggleRecording` | `recorder` baru terisi setelah `start()` sukses. Kalau `start()` gagal, `stopRecording()` langsung keluar dan mikrofon, encoder, serta file tertinggal |
| `DualRecorder.stop` | Satu langkah gagal membuat langkah berikutnya, termasuk penutupan file, tidak jalan |
| `Mp4Writer` | `MediaMuxer` baru menulis indeks yang dibutuhkan saat `stop()`; crash sebelum itu membuat MP4 tidak bisa diputar |
| Thread audio dan video | Error di thread ini tidak ditangkap, jadi memori penuh bisa membuat aplikasi crash |
| `RenderPipeline.drawFrame` | Waktu frame diambil saat menggambar, bukan saat kamera menangkap, sehingga jeda antarframe bisa tidak rata |
| `MainActivity.stopRecording` | Menunggu encoder di thread utama, jadi tampilan bisa macet |
| CI | APK debug memakai kunci baru per runner dan `versionCode` selalu 1 |

## 2. Pendekatan

| Pilihan | Kelebihan | Kekurangan |
|---|---|---|
| **A. CameraX untuk kamera, jalur dua video yang ada dipertahankan (dipilih)** | Zoom, fokus, flash, foto, dan banyak perbedaan antarmerek ditangani library; bagian yang khas DualCam sudah ada | Dua encoder tetap tanggung jawab sendiri |
| B. Tetap Camera2 langsung | Tanpa dependensi kamera baru | Semua fitur dasar dan keanehan tiap merek ditulis sendiri |
| C. Lanjutkan dari aplikasi Open Camera | Banyak fitur sudah jadi | Lisensi GPLv3 mewajibkan aplikasi turunan yang dibagikan ikut GPL; tetap harus menambah jalur dua video ke kode yang jauh lebih besar |
| D. Rekam satu video 4K, potong setelahnya | Hanya satu encoder | Harus menunggu ekspor; tidak memenuhi "sekali tekan jadi dua" |

Dengan banyak merek sebagai target, CameraX lebih tepat daripada kode Camera2 yang ada.

### Library

| Kebutuhan | Pilihan | Catatan |
|---|---|---|
| Kamera, foto, zoom, fokus, flash | CameraX 1.7.0 | Library resmi Android, versi stabil saat diperiksa. Memuat puluhan penanganan khusus perangkat |
| Tulis MP4 | Media3 Muxer 1.11.2 | Library resmi Android |
| Grid, timer, pengaturan, galeri | API bawaan Android | Terlalu kecil untuk library |
| Dua video dari satu kamera | Kode DualCam yang ada | Pencarian tidak menemukan library untuk ini |

Kandidat lain: RootEncoder (Apache-2.0) aktif, tetapi fokusnya streaming; CameraView (natario1) terakhir diperbarui 2024. Keduanya tidak dipakai. Open Camera boleh menjadi acuan fitur, tetapi kodenya tidak disalin.

CameraX dan Media3 butuh `compileSdk` 36 dan Android Gradle Plugin minimal 8.9.1, sehingga Gradle ikut naik. CameraX 1.7.0 dibangun dengan Kotlin 2.2.20, jadi Kotlin juga naik ke versi itu. `minSdk` tetap 29 (Android 10), karena penyimpanan sekarang bergantung pada `IS_PENDING` yang baru ada di sana.

**Uji awal wajib di tahap 1:** aliran `Preview` CameraX masuk ke `SurfaceTexture` milik `RenderPipeline`, dua video terekam, dan gambar tidak miring atau terbalik. Kalau gagal di HP uji, kembali ke pilihan B sebelum fitur lain dibangun.

### Penulis MP4

Dipakai `Mp4Muxer` dari `androidx.media3:media3-muxer`. Alasannya: selama indeks masih muat di ruang 400 KB di awal file, library ini memperbaruinya kira-kira tiap detik. Hasil akhirnya tetap MP4 biasa.

Konfigurasi: `setSampleBatchingEnabled(true)` dan `setSampleCopyingEnabled(true)`. Batching mengurangi ukuran indeks; copy diperlukan karena buffer `MediaCodec` dipakai ulang.

**Batas yang diterima:** saat indeks melewati 400 KB, library memindahkannya ke akhir file dan tidak lagi memperbaruinya tiap detik. Ruang tambahannya tumbuh 20% dari ukuran file, jadi crash setelah titik itu dapat menghilangkan hingga kira-kira seperenam bagian akhir. Titiknya diperkirakan sekitar menit ke-7 dan harus diukur pada tahap 1. Ini diterima karena klip kereta umumnya pendek. Kalau rekaman panjang ternyata sering, ganti ke `FragmentedMp4Muxer` (indeks per 2 detik) setelah menguji hasilnya di aplikasi edit dan media sosial.

API-nya bertanda `@UnstableApi`, jadi versi dikunci dan hanya `Mp4Writer.kt` yang boleh mengimpornya.

## 3. Susunan kode

```text
MainActivity ── CameraScreen (tombol, gestur, status)
     │
     ├── CameraController (CameraX) ─► SurfaceTexture ──► RenderPipeline ─► layar
     │          │                                      ├─► VideoEncoder landscape ─┐
     │          │                                      └─► VideoEncoder portrait ──┤
     │          └──► JPEG ──► PhotoSaver                AudioEncoder ──────────────┤
     │                            │                                                ▼
     └── RecordingSession ────────┼──────────────────────────────────────► Mp4Writer x2
                                  └──────────────► storage/ ◄──────────────────────┘
```

| File | Status | Tanggung jawab |
|---|---|---|
| `Framing.kt` | baru | Perhitungan murni: posisi portrait dan area crop |
| `camera/CaptureSize.kt` | baru | Menentukan ukuran sumber dan foto dari kemampuan kamera; murni |
| `camera/CameraController.kt` | tulis ulang | Satu-satunya pemakai CameraX: preview, jepret, zoom, fokus, flash |
| `gl/*` | ubah | Ukuran sumber, pusat portrait, dan waktu frame |
| `record/RecordingSession.kt` | baru | Status rekam dan urutan mulai/berhenti di luar thread utama |
| `record/DualRecorder.kt`, encoder | ubah | Pembersihan lengkap dan pelaporan error |
| `record/Mp4Writer.kt` | ubah | Satu-satunya pemakai Media3 |
| `photo/PhotoSaver.kt` | baru | Mengubah satu JPEG menjadi sepasang foto |
| `storage/` | ubah | Satu-satunya pemakai MediaStore: video, foto, pemulihan, sisa memori |
| `settings/CameraSettings.kt` | baru | Satu-satunya pemakai `SharedPreferences` |
| `gl/TimestampOverlay.kt` | baru | Menggambar tanggal dan jam untuk video |
| `ui/*` | ubah | Tombol, kotak portrait, grid, hitung mundur, gestur, status |

Tidak ada interface, dependency injection, atau ViewModel; belum ada kebutuhan untuk itu.

## 4. Tahap 1: Pondasi

### 4.1 Status rekam

```text
Idle ──start──► Starting ──ok──► Recording ──stop/error──► Stopping ──► Idle
                    └────────────── gagal ───────────────────┘
```

- `RecordingSession` menjalankan start dan stop di satu thread khusus. Perubahan status dikirim ke thread utama.
- Start hanya diterima saat `Idle`. Stop saat `Starting` dicatat, lalu dijalankan setelah start selesai. Stop berulang diabaikan.
- Tombol REKAM nonaktif saat `Starting` dan `Stopping`.
- Error pertama dari thread encoder, audio, atau penulis file memicu satu kali stop. Error berikutnya hanya dicatat ke log.

### 4.2 Mulai dan berhenti

- Setiap sumber daya yang sudah dibuat didaftarkan untuk dibersihkan. Kegagalan di langkah mana pun melepas semuanya dengan urutan terbalik.
- Stop selalu menjalankan semua langkah walaupun ada yang gagal: lepas tujuan render, hentikan audio, hentikan kedua encoder, tutup kedua file.
- Hasil stop dilaporkan per file, misalnya `SaveReport(landscapeSaved, portraitSaved)`. File yang gagal tidak membatalkan pasangannya.
- Kalau gagal di tengah rekaman, file yang sudah berisi video tetap ditutup dan disimpan.

### 4.3 Aplikasi ke latar belakang

`onPause` memulai stop. `surfaceDestroyed` menunggu sampai tujuan render encoder dilepas, baru melepas `RenderPipeline`; ia tidak menunggu file selesai ditutup. Kalau proses dimatikan sebelum file selesai, pemulihan di 4.4 yang menangani.

### 4.4 Pemulihan

Saat aplikasi dibuka dan belum ada rekaman baru, cari video milik aplikasi di `Movies/DualCam` yang masih `IS_PENDING=1`:

- API 29 memakai `MediaStore.setIncludePending`; API 30 ke atas memakai `QUERY_ARG_MATCH_PENDING`.
- Ada track video dan minimal satu sample terbaca oleh `MediaExtractor`: ubah `IS_PENDING` menjadi 0.
- File 0 byte: hapus.
- File berisi data tetapi tidak terbaca: jangan dihapus oleh aplikasi; catat ke log.
- Tampilkan jumlah video yang diselamatkan.
- Android biasanya menghapus file pending setelah 7 hari, jadi aplikasi harus dibuka lagi sebelum itu.
- Dokumentasi tidak menyebut tegas bahwa aplikasi bisa mencari file pending miliknya sendiri. Ini dibuktikan paling awal di tahap 1, di Android 10 dan 11+ bila perangkatnya ada. Kalau gagal, simpan URI rekaman aktif di penyimpanan pribadi aplikasi dan buka langsung.

Pemulihan berjalan di thread `RecordingSession`, sehingga tidak dapat bertabrakan dengan rekaman baru.

### 4.5 Memori

- `MIN_FREE_TO_START_BYTES` = 500 MB dan `MIN_FREE_TO_CONTINUE_BYTES` = 200 MB, didefinisikan sekali di `storage/`.
- Diperiksa sebelum mulai dan tiap 2 detik selama merekam.
- Sisa waktu rekam = (memori tersedia − 200 MB) ÷ total bitrate kedua video dan audionya.

### 4.6 Pindah ke CameraX

- `MainActivity` menjadi `ComponentActivity`, karena CameraX mengikuti siklus hidup activity.
- `Preview` memberi `SurfaceRequest`; `RenderPipeline` memakai ukuran dari permintaan itu untuk `SurfaceTexture`. Surface baru dilepas setelah CameraX menyatakan selesai memakainya.
- `ImageCapture` diikat bersama `Preview` mulai tahap 2. `VideoCapture` CameraX tidak dipakai, karena rekaman dibuat oleh dua encoder DualCam.
- Kamera yang dipilih adalah kamera belakang bawaan.
- Error dari `CameraInfo.cameraState` diteruskan sebagai pesan yang bisa dipahami; saat merekam, error kamera memicu stop dan simpan.

### 4.7 Laporan kemampuan HP

Layar utama punya tombol "Cek HP" yang menampilkan teks dan bisa dibagikan. Isinya: merek, tipe, versi Android, dan untuk tiap kamera belakang: level perangkat keras, ukuran `SurfaceTexture` dan JPEG beserta fps maksimumnya, ukuran JPEG resolusi tinggi, ukuran JPEG mode resolusi maksimum, dukungan `SENSOR_PIXEL_MODE`, serta batas encoder H.264. Laporan tidak memuat nomor seri, akun, atau lokasi.

Laporan ini menjawab dua hal untuk Redmi 13C sebelum tahap 2 dan 3: apakah 50MP terbuka, dan apakah ada sumber di atas 1080p pada 30 fps.

Hasil [laporan Redmi 13C](../../perangkat/redmi-13c-android-15.txt):

- 50MP tidak terbuka untuk aplikasi lain. Foto terbesar 4080x3072 (12,5 MP), atau 4080x2288 (9,3 MP) untuk 16:9. Jalur `SENSOR_PIXEL_MODE` belum bisa diuji tanpa HP lain yang mendukung.
- Ada sumber 2560x1920 dan 2560x1440 pada 30 fps; 4K tidak ada.

### 4.8 Build dan tanda tangan

- CI membangun `release` tanpa minify, ditandatangani satu keystore tetap dari GitHub Secrets: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.
- `versionCode` memakai nomor run GitHub Actions. Build lokal memakai 1.
- Build publikasi gagal dengan pesan jelas kalau secret belum ada; tidak boleh diam-diam memakai kunci debug.
- CI menjalankan unit test sebelum membuat APK.
- Keystore tidak pernah masuk repo. Pemilik membuatnya sekali dan menyimpan cadangan.
- Peralihan ini membutuhkan **satu kali uninstall terakhir**. Video di galeri tidak terhapus.

## 5. Tahap 2: Kamera dasar

### 5.1 Pengambilan foto

- `ImageCapture` dan `Preview` diikat bersamaan, sehingga FOTO dan REKAM siap tanpa pindah mode.
- Foto memakai rasio 16:9. Saat sumber video 1080p, minta ukuran 16:9 terbesar; saat 4K, minta 3840x2160. Kalau CameraX menolak kombinasinya, minta ukuran foto di bawahnya. Pilihan terakhir adalah `Preview` saja dengan FOTO nonaktif dan keterangan.
- Mode yang dipakai adalah `CAPTURE_MODE_MINIMIZE_LATENCY`, karena objeknya bergerak cepat.
- Foto saat merekam nonaktif di HP berlevel `LEGACY`. Di HP lain diuji kelancarannya; kalau mengganggu video, nonaktifkan berdasarkan kemampuan, bukan nama merek.
- Satu foto diproses dalam satu waktu. Posisi portrait dan arah HP dicatat saat foto dijepret.

### 5.2 Penyimpanan foto

- Landscape tanpa timestamp: byte JPEG asli dari kamera disimpan tanpa kompresi ulang.
- Portrait: `BitmapRegionDecoder` mengambil area dari `Framing`, hasilnya diputar bila perlu, lalu disimpan sebagai JPEG kualitas 95.
- Kalau timestamp aktif, kedua foto digambar lalu disimpan sebagai JPEG kualitas 95; EXIF waktu dan orientasi ditulis ulang.
- EXIF orientasi dibaca sebelum crop, karena kamera boleh memutar piksel atau hanya menandai EXIF.
- Waktu pengambilan disalin ke foto portrait. Lokasi GPS tidak ditambahkan.
- Nama: `KA_yyyyMMdd_HHmmss_SSS_landscape.jpg` dan `..._portrait.jpg`, di `Pictures/DualCam`.
- Kalau portrait gagal, landscape tetap disimpan dan pengguna diberi tahu.

### 5.3 Zoom, fokus, dan flash

- Zoom memakai `CameraControl.setZoomRatio`, dibatasi `minZoomRatio` dan `maxZoomRatio` dari CameraX.
- Ketuk memakai `startFocusAndMetering`; titiknya dipetakan CameraX lewat `DisplayOrientedMeteringPointFactory`. Kembali ke autofokus setelah 5 detik.
- Tahan memakai aksi yang sama dengan `disableAutoCancel()`. Ketuk berikutnya memanggil `cancelFocusAndMetering()`.
- Flash foto memakai `ImageCapture.flashMode`. Saat merekam, flash foto dimatikan dan tombolnya mengatur lampu lewat `enableTorch`. Lampu dimatikan saat rekaman selesai.
- Flash selalu kembali mati saat aplikasi dibuka. Kontrolnya disembunyikan kalau HP tidak punya flash.

### 5.4 Mode 50MP

- Ukuran besar yang ada di `getOutputSizes` atau `getHighResolutionOutputSizes` diambil lewat CameraX dengan `PREFER_HIGHER_RESOLUTION_OVER_CAPTURE_RATE`.
- Ukuran yang hanya ada di `SCALER_STREAM_CONFIGURATION_MAP_MAXIMUM_RESOLUTION` tidak bisa dipilih lewat CameraX. Untuk ini `camera/FullResolutionCamera.kt` memakai Camera2 langsung dengan `SENSOR_PIXEL_MODE_MAXIMUM_RESOLUTION` (Android 12 ke atas). File ini hanya dibuat kalau laporan dari HP uji menunjukkan jalur tersebut ada.
- Kalau tidak ada ukuran yang lebih besar daripada mode biasa di kedua jalur, tombolnya tidak ditampilkan. Angka di tombol mengikuti ukuran nyata, tidak ditulis "50MP" kalau hasilnya lebih kecil.
- Landscape disimpan sebagai JPEG asli tanpa decode, mengikuti rasio sensor. Portrait di-decode hanya pada areanya untuk menghemat memori. Dengan timestamp aktif, landscape harus di-decode penuh; kalau memori tidak cukup, simpan tanpa timestamp dan beri tahu pengguna.
- Mode ini nonaktif selama merekam.

### 5.5 Grid, timer, galeri, dan pengaturan

- Grid digambar di `GuideView`, sehingga tidak mungkin ikut ke hasil.
- Timer: mati, 3, atau 10 detik. Tombol yang sama membatalkan hitung mundur, begitu juga `onPause`. Tombol volume mengikuti timer. STOP tidak pernah memakai timer.
- Gambar kecil dibuat dengan `ContentResolver.loadThumbnail` dari file terakhir DualCam. Ketuk mengirim `ACTION_VIEW` dengan izin baca ke galeri HP. Kalau tidak ada aplikasi yang bisa membuka, tampilkan pesan.
- Gambar kecil disembunyikan kalau file sudah dihapus dari galeri.
- `CameraSettings` menyimpan grid dan timer; timestamp dan kualitas menyusul di tahap 3. Nilai tersimpan yang tidak dikenal kembali ke nilai awal. Perubahan kualitas dan timestamp dikunci selama merekam.

## 6. Tahap 3: Jernih

### 6.1 Ukuran sumber

- Kualitas otomatis meminta 3840x2160 untuk `Preview` memakai `ResolutionSelector` dengan `ResolutionStrategy` eksplisit. Tanpa strategi eksplisit, CameraX membatasi `Preview` ke 1080p.
- Kalau 4K tidak tersedia, coba 2560x1920 (4:3) yang dilaporkan sanggup 30 fps. Portrait memakai tinggi penuh, jadi 1080x1920 tanpa pembesaran; landscape memakai 2560x1440 bagian tengahnya. Akibatnya portrait melihat lebih banyak ke atas dan bawah daripada landscape, dan kotak panduan harus menunjukkannya. Pilihan berikutnya 2560x1440, dengan portrait 810x1440. Keduanya dipakai hanya setelah lolos uji kelancaran dan panas, dimulai dari Redmi 13C.
- 4K hanya dicoba kalau `CamcorderProfile` kamera punya `QUALITY_2160P` dan CameraX melaporkan 30 fps untuk ukuran itu. Selain itu pakai 1920x1080.
- Kalau CameraX menolak kombinasi 4K, ikat ulang sekali dengan 1080p.
- Ukuran yang dipakai adalah ukuran dari `SurfaceRequest`, bukan ukuran yang diminta. Kalau rasionya bukan 16:9, pipeline memotong bagian tengahnya.
- Kualitas hemat selalu memakai 1080p.

### 6.2 Ukuran hasil

| Sumber | Landscape | Portrait |
|---|---|---|
| 3840x2160 | 1920x1080, 16 Mbps | 1080x1920, 10 Mbps |
| 2560x1920 | 1920x1080, 16 Mbps | 1080x1920, 10 Mbps |
| 2560x1440 | 1920x1080, 16 Mbps | 810x1440, 7 Mbps |
| 1920x1080 | 1920x1080, 16 Mbps | 608x1080, 5 Mbps |

Kedua video tetap H.264 30 fps; audio tetap AAC mono 44,1 kHz 128 kbps. Dari sumber 4K, kedua file memakai sekitar 197 MB per menit.

Kalau encoder portrait 1080x1920 gagal disiapkan, coba sekali dengan 608x1080. Resolusi yang terpakai ditampilkan di layar.

### 6.3 Waktu frame

Pakai selisih antarframe dari `SurfaceTexture.timestamp`. Pada frame pertama tiap rekaman, hitung sekali `offset = System.nanoTime() - texture.timestamp`, lalu pakai `texture.timestamp + offset` untuk kedua encoder. Audio tetap di basis `System.nanoTime()`. Dengan begitu gerakan mengikuti waktu kamera, dan perbedaan jam kamera antar-HP tidak berpengaruh.

Jeda pemrosesan kamera tetap bisa menggeser sinkronisasi. Kalau uji tepuk tangan menunjukkan selisih yang terlihat, tambahkan satu konstanta koreksi di `Config`.

### 6.4 Timestamp

- Format `yyyy-MM-dd HH:mm:ss`, waktu lokal HP, teks putih bergaris tepi gelap di kiri bawah tiap hasil.
- Video: teks digambar ke satu tekstur yang diperbarui saat detik berganti, lalu digambar terpisah di tiap encoder. Ukuran dan posisinya dihitung dari ukuran tiap hasil, sehingga tidak terpotong di portrait.
- Foto memakai waktu jepret dan gaya yang sama.
- Preview menampilkan tanda bahwa timestamp aktif, tanpa menutupi gambar.

## 7. Tahap 4: Lincah

### 7.1 Posisi portrait

`portraitCenterX` adalah angka 0..1 terhadap lebar landscape, nilai awal 0,5. Nilainya dibatasi supaya seluruh kotak tetap di dalam gambar. Garis bantu, shader, dan crop foto membaca nilai dan rumus yang sama dari `Framing`. Nilai kembali ke tengah saat aplikasi dibuka ulang.

### 7.2 Gestur

| Gestur | Aksi |
|---|---|
| Geser mendatar, mulai dari dalam kotak | Pindahkan kotak portrait |
| Cubit | Zoom |
| Ketuk | Fokus dan ukur cahaya, atau lepas kunci |
| Tahan | Kunci fokus |

Cubit membatalkan geser dan ketuk. Semua tombol punya area sentuh minimal 48 dp dan label untuk pembaca layar.

### 7.3 Kecerahan, tombol fisik, dan panas

- Kecerahan memakai `setExposureCompensationIndex` dalam rentang yang dilaporkan CameraX; disembunyikan kalau tidak didukung.
- Volume atas: foto. Volume bawah: rekam/berhenti. Event berulang saat tombol ditahan diabaikan.
- Peringatan panas tampil mulai `THERMAL_STATUS_SEVERE` lewat `PowerManager.addThermalStatusListener`.

## 8. Penanganan gagal

| Kejadian | Perilaku |
|---|---|
| Izin ditolak permanen | Jelaskan dan sediakan tombol ke Pengaturan |
| Tidak ada kamera belakang | Pesan jelas; tombol nonaktif |
| Kamera diambil aplikasi lain | Simpan rekaman, tampilkan pesan, buka lagi saat aplikasi kembali aktif |
| Mikrofon gagal disiapkan | Rekaman tidak dimulai; semua dibereskan |
| Salah satu file gagal ditulis | Rekaman dihentikan; file yang layak disimpan; pesan menyebut yang gagal |

## 9. Pengujian

Unit test di CI untuk logika murni:

- `Framing`: posisi tengah, batas kiri/kanan, arah HP terbalik, area crop di dalam gambar, sumber selain 16:9
- `CaptureSize`: 4K 30 fps tersedia, 4K terlalu lambat, hanya 1080p, kualitas hemat
- Sisa waktu rekam, termasuk saat memori sudah di bawah batas
- Pengaturan: nilai awal dan nilai tersimpan yang tidak dikenal
- Transisi status: stop saat `Starting`, stop ganda, error saat `Recording`

Di HP sungguhan:

1. Rekam 2 menit, jalankan `adb shell am force-stop com.fariq.dualcam`, buka lagi, lalu cek kedua video. Ulangi 5 kali.
2. Ulangi pada menit ke-10 untuk mengukur batas penulis MP4.
3. Tekan Home, kunci layar, dan terima telepon saat merekam.
4. Rekam dalam kedua arah landscape; cocokkan kotak dengan hasil video dan foto.
5. Tepuk tangan di awal dan akhir rekaman 3 menit.
6. Ambil 10 foto saat merekam, lalu cek kelancaran video.
7. Rekam 10 menit dengan 4K; catat suhu, baterai, dan ukuran file.
8. Pasang build baru di atas build lama.
9. Uji zoom, fokus, flash, grid, timer, galeri, dan timestamp satu per satu; grid tidak boleh muncul di hasil.

Uji dasar antarperangkat (H3): minimal 3 HP dari merek berbeda, mencakup Snapdragon dan MediaTek bila tersedia, serta Android 10 atau 11 dan satu versi terbaru. Tiap HP menjalankan uji 1, 4, 5, 6, dan 9. Hasilnya dicatat di README: tipe HP, versi Android, resolusi yang terpakai, dan masalah.

CI dan emulator tidak cukup untuk membuktikan 4K, sinkronisasi, panas, dan perilaku kamera.

## 10. Diserahkan ke pembuat

Gaya visual tombol, susunan persis status di layar, kata-kata pesan, dan pembagian fungsi kecil di dalam file, selama batas modul di bagian 3 dijaga.
