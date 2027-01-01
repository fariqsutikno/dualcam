# DualCam

Aplikasi Android untuk hunting kereta: sekali tekan rekam, jadi **dua video** sekaligus. Bisa juga mengambil **dua foto** sekaligus.

Video:
- `KA_..._landscape.mp4` (1920x1080)
- `KA_..._portrait.mp4` (1080x1920, atau 608x1080 kalau kamera atau encoder HP tidak sanggup)

Foto:
- `KA_..._landscape.jpg` dan `KA_..._portrait.jpg`, potongan dari gambar yang sama

Video 30 fps, pakai suara, tersimpan di `Movies/DualCam`. Foto tersimpan di `Pictures/DualCam`.

## Install

1. Buka halaman **Releases** dari HP, download `dualcam.apk`.
2. Tap file-nya, izinkan "instal dari sumber tidak dikenal" kalau diminta.
3. Buka aplikasi, izinkan kamera dan mikrofon.

Kalau memakai versi lama (sebelum kunci rilis tetap), uninstall dulu satu kali. Setelah itu update cukup dipasang di atasnya. Video tetap aman di galeri.

## Cara pakai

Pegang HP tidur (landscape) atau berdiri (portrait). Ikon dan tulisan ikut berputar mengikuti cara HP dipegang. Kotak panduan menunjukkan dua area video di tengah, jadi jaga objek utama di dalam keduanya. Tekan **REKAM**, lalu **STOP**. Selama merekam, layar menampilkan durasi dan perkiraan sisa waktu dari ruang penyimpanan.

- **Foto:** kalau tidak sedang merekam, foto diambil dari sensor penuh. Kalau sedang merekam, foto diambil dari frame video yang sedang berjalan.
- **Zoom:** cubit layar, atau pakai tombol 1x, 2, 5, 10 sesuai batas HP.
- **Fokus:** ketuk layar untuk fokus dan ukur cahaya di titik itu, kembali otomatis setelah 5 detik. Tahan untuk mengunci fokus dan cahaya sampai diketuk lagi.
- **EV:** kecerahan diatur dari panel Atur. Kembali ke 0 saat aplikasi dibuka ulang.
- **Flash:** mati, otomatis, atau nyala. Saat merekam, tombolnya menjadi lampu. Selalu mati saat aplikasi dibuka. Peringatan untuk tidak mengarahkan flash ke kereta atau masinis muncul saat pertama kali dinyalakan.
- **Grid** 3x3 dan **timer** (mati, 3, atau 10 detik) untuk foto dan rekaman. Grid dan timer tersimpan.
- **Pratinjau terakhir:** gambar kecil hasil terakhir dari DualCam. Ketuk untuk membuka hasil itu di galeri.
- Zoom, EV, flash, fokus, dan kunci hanya muncul kalau HP mendukungnya.

- **Aplikasi mati di tengah rekaman** (baterai habis, dimatikan sistem): buka lagi DualCam, kedua video dipulihkan otomatis ke galeri tanpa beberapa detik terakhir.
- **Pindah aplikasi** menghentikan rekaman dan menyimpan kedua file.
- **Cek HP** menampilkan kemampuan kamera HP dan bisa dibagikan. Isinya tanpa nomor seri, akun, atau lokasi.
- **Tempat gelap:** sebagian HP menurunkan kamera sendiri ke 24 fps supaya gambar lebih terang.

Catatan: tetap di luar garis aman dan jangan berdiri di area rel.

## Struktur kode (`app/src/main/java/com/fariq/dualcam`)

Kamera memakai Camera2 langsung. CameraX sudah dihapus.

| File / folder | Tugas |
| --- | --- |
| `MainActivity.kt` | Izin, tombol, dan penghubung semua bagian |
| `Config.kt` | Ukuran video, bitrate, fps, batas waktu foto |
| `Framing.kt` | Area video di tengah sumber kamera, dan ukuran video |
| `HoldOrientation.kt` | Arah HP dipegang (empat posisi) |
| `camera/` | Camera2: buka kamera, pilih ukuran, kemampuan HP, zoom, fokus, flash, EV, laporan Cek HP |
| `photo/` | Potong dua area foto, putar tegak, simpan JPEG |
| `gl/` | Gambar satu frame ke layar dan dua encoder, termasuk crop |
| `record/` | Urutan mulai/berhenti, encode video dan audio, tulis MP4 |
| `settings/` | Grid dan timer yang tersimpan |
| `storage/` | Simpan ke galeri, pulihkan rekaman yang terputus, sisa ruang, pratinjau terakhir |
| `ui/` | Preview, garis bantu, tombol, ikon yang berputar, sentuhan di preview |

## Build

Di komputer (JDK 17 dan Android SDK):

```
./gradlew testDebugUnitTest assembleDebug
```

Versi debug terpasang berdampingan dengan versi rilis. Jangan menilai kelancaran video dari versi debug, karena lebih lambat.

Setiap push ke `main` membuat rilis lewat GitHub Actions. Ini butuh empat GitHub Secrets: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. Simpan cadangan keystore di luar repo; kalau hilang, pengguna harus uninstall untuk update.

## HP yang sudah diuji

Baru satu HP yang diuji. Hasil di HP lain belum diketahui.

| HP | Android | Hasil | Catatan |
| --- | --- | --- | --- |
| Redmi 13C | 15 | Sumber 4:3 2560x1920. 30 fps stabil di tempat terang, turun ke 24 fps di tempat gelap | Foto penuh: landscape 4080x2295, portrait 1728x3072. Rekaman 10 menit yang dimatikan paksa hanya kehilangan 2,3 detik terakhir. [Laporan kamera](docs/perangkat/redmi-13c-android-15.txt) |

## Belum ada

Mode 50MP (menunggu HP uji yang mendukung). Timestamp di gambar: waktu hanya tersimpan di EXIF. Urutannya ada di [PRD](docs/PRD.md).
