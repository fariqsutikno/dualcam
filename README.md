# DualCam

Aplikasi Android untuk hunting kereta: sekali tekan rekam, jadi **dua video** sekaligus. Bisa juga mengambil **dua foto** sekaligus.

Video:
- `KA_..._landscape.mp4` (1920x1080)
- `KA_..._portrait.mp4` (1080x1920, atau 608x1080 kalau kamera atau encoder HP tidak sanggup)

Foto:
- `KA_..._landscape.jpg` dan `KA_..._portrait.jpg`, potongan dari gambar yang sama

Video sampai 30 fps (bisa dikunci ke 24, 25, 30, atau 60 kalau HP mendukung), pakai suara, tersimpan di `Movies/DualCam`. Foto tersimpan di `Pictures/DualCam`.

## Install

1. Buka halaman **Releases** dari HP, download `dualcam.apk`.
2. Tap file-nya, izinkan "instal dari sumber tidak dikenal" kalau diminta.
3. Buka aplikasi, izinkan kamera dan mikrofon.

Kalau memakai versi lama (sebelum kunci rilis tetap), uninstall dulu satu kali. Setelah itu update cukup dipasang di atasnya. Video tetap aman di galeri.

## Cara pakai

Pegang HP tidur (landscape) atau berdiri (portrait). Ikon dan tulisan ikut berputar mengikuti cara HP dipegang. Kotak panduan menunjukkan dua area video, jadi jaga objek utama di dalam keduanya. Pilih mode **FOTO** atau **VIDEO**: tombol besar di tengah mengikuti mode, tombol kecil di kanan untuk yang satunya. Selama merekam, tombol besar selalu menjadi **STOP**.

Ikon di kanan atas menunjukkan memori dan baterai. Kalau sisa waktu rekam di bawah 30 menit, atau baterai tinggal 15% dan tidak dicas, muncul peringatan merah.

- **Geser kotak:** geser satu jari untuk memindahkan area landscape atau portrait, juga saat merekam. Tombol Tengahkan ada di **Atur**.
- **Jeda:** tombol di tempat gambar kecil selama merekam. Hasilnya tetap satu pasang video yang menyambung.
- **Mikrofon** terbuka selama mode VIDEO tampil supaya awal rekaman tidak patah. Suaranya dibuang sampai REKAM ditekan.
- **Rekam mundur** (Pengaturan): kalau dinyalakan, video dimulai sekitar 4-5 detik sebelum REKAM ditekan. Awalnya mati karena menambah pemakaian baterai.
- **ISO, shutter, white balance, dan Mode Kereta** (shutter 1/500, turun sampai 1/250 kalau gelap, fokus ditahan): dari Atur, mengikuti kemampuan HP.
- **FPS** (Pengaturan): Auto boleh turun sampai 15 fps di tempat gelap supaya gambar lebih terang. Pilih angka kalau ingin laju tetap.
- **Tanggal dan watermark** (Pengaturan): mencetak tanggal dan jam, atau teks buatan sendiri, di foto dan video. Pojok watermark bisa dipilih dan tanggal ikut ke pojok itu. Awalnya mati.
- **Kualitas Hemat** (Pengaturan): memakai sumber 1080p supaya file lebih kecil. Video portrait menjadi 608x1080 (atau landscape 1080x608 kalau HP berdiri).
- **Tombol volume:** atas untuk foto, bawah untuk mulai atau berhenti merekam.
- **HP panas:** muncul keterangan kalau HP kepanasan; rekaman tidak dihentikan.
- **Foto beruntun:** tahan tombol foto, paling banyak 20 pasang. Diambil dari frame video, jadi lebih kecil daripada foto biasa.
- **Foto:** kalau tidak sedang merekam, foto diambil dari sensor penuh. Kalau sedang merekam, foto diambil dari frame video yang sedang berjalan.
- **Zoom:** cubit layar, atau pakai tombol 1x, 2, 5, 10 sesuai batas HP.
- **Fokus:** ketuk layar untuk fokus dan ukur cahaya di titik itu, kembali otomatis setelah 5 detik. Tahan untuk mengunci fokus dan cahaya sampai diketuk lagi.
- **EV:** kecerahan diatur dari Atur. Kembali ke 0 saat aplikasi dibuka ulang.
- **Flash:** mati, otomatis, atau nyala. Saat merekam, tombolnya menjadi lampu. Selalu mati saat aplikasi dibuka. Peringatan untuk tidak mengarahkan flash ke kereta atau masinis muncul saat pertama kali dinyalakan.
- **Garis bantu** 3x3 dan **timer** (mati, 3, atau 10 detik) untuk foto dan rekaman. Mode, timer, dan isi Pengaturan tersimpan.
- **Pratinjau terakhir:** gambar kecil hasil terakhir dari DualCam. Ketuk untuk membukanya, lalu geser ke hasil lain atau pilih dari deretan di bawah. Pasangan landscape dan portrait ada di satu halaman; dari sana bisa dibagikan atau dibuka di galeri.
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
| `Framing.kt` | Area video di sumber kamera beserta geserannya, dan ukuran video |
| `HoldOrientation.kt` | Arah HP dipegang (empat posisi) |
| `camera/` | Camera2: buka kamera, pilih ukuran, kemampuan HP, zoom, fokus, flash, EV, kontrol manual, laporan Cek HP |
| `photo/` | Potong dua area foto, putar tegak, simpan JPEG |
| `gl/` | Gambar satu frame ke layar dan dua encoder, termasuk crop |
| `record/` | Urutan mulai/jeda/berhenti, rekam mundur, encode video dan audio, tulis MP4 |
| `settings/` | Setelan yang tersimpan |
| `storage/` | Simpan ke galeri, pulihkan rekaman yang terputus, sisa ruang, pratinjau terakhir |
| `viewer/` | Penampil foto dan video hasil |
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

Mode 50MP (menunggu HP uji yang mendukung). Urutannya ada di [PRD](docs/PRD.md).
