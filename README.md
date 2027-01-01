# DualCam

Aplikasi Android untuk hunting kereta: sekali tekan rekam, jadi **dua video** sekaligus.

- `KA_..._landscape.mp4` (1920x1080)
- `KA_..._portrait.mp4` (608x1080, potongan tengah dari gambar yang sama)

Keduanya 30 fps, pakai suara, tersimpan di `Movies/DualCam`.

## Install

1. Buka halaman **Releases** dari HP, download `dualcam.apk`.
2. Tap file-nya, izinkan "instal dari sumber tidak dikenal" kalau diminta.
3. Buka aplikasi, izinkan kamera dan mikrofon.

Kalau memakai versi lama (sebelum kunci rilis tetap), uninstall dulu satu kali. Setelah itu update cukup dipasang di atasnya. Video tetap aman di galeri.

## Cara pakai

Pegang HP landscape. Kotak kuning adalah area video portrait, jadi jaga objek utama di dalamnya. Tekan **REKAM**, lalu **STOP**. Selama merekam, layar menampilkan durasi dan perkiraan sisa waktu dari ruang penyimpanan.

- **Aplikasi mati di tengah rekaman** (baterai habis, dimatikan sistem): buka lagi DualCam, kedua video dipulihkan otomatis ke galeri tanpa beberapa detik terakhir. Pada rekaman lebih dari sekitar 7 menit, bagian yang hilang bisa lebih panjang.
- **Pindah aplikasi** menghentikan rekaman dan menyimpan kedua file.
- **Cek HP** menampilkan kemampuan kamera HP dan bisa dibagikan. Isinya tanpa nomor seri, akun, atau lokasi.
- **Tempat gelap:** sebagian HP menurunkan kamera sendiri ke 24 fps supaya gambar lebih terang.

Catatan: tetap di luar garis aman dan jangan berdiri di area rel.

## Struktur kode (`app/src/main/java/com/fariq/dualcam`)

| File | Tugas |
| --- | --- |
| `MainActivity.kt` | Izin dan penghubung semua bagian |
| `Config.kt` | Resolusi, bitrate, fps |
| `camera/CameraController.kt` | Buka kamera belakang lewat Camera2, pilih ukuran |
| `camera/DeviceReport.kt` | Laporan "Cek HP" |
| `gl/` | Gambar satu frame ke layar dan dua encoder, termasuk crop |
| `record/` | Urutan mulai/berhenti, encode video dan audio, tulis MP4 |
| `storage/` | Simpan ke galeri, pulihkan rekaman yang terputus, hitung sisa ruang |
| `ui/` | Preview, garis bantu, tombol, teks status |

## Build

Di komputer (JDK 17 dan Android SDK):

```
./gradlew testDebugUnitTest assembleDebug
```

Versi debug terpasang berdampingan dengan versi rilis. Jangan menilai kelancaran video dari versi debug, karena lebih lambat.

Setiap push ke `main` membuat rilis lewat GitHub Actions. Ini butuh empat GitHub Secrets: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. Simpan cadangan keystore di luar repo; kalau hilang, pengguna harus uninstall untuk update.

## HP yang sudah diuji

| HP | Android | Hasil video | Catatan |
| --- | --- | --- | --- |
| Redmi 13C | 15 | 1920x1080 + 608x1080 | 30 fps (24 fps di tempat gelap), detik pertama kurang mulus. Mati paksa di menit ke-2: hilang sekitar 2 detik. Rekaman 9 menit: 1,2 GB, baterai 43 °C. [Laporan kamera](docs/perangkat/redmi-13c-android-15.txt) |

## Belum ada

Foto, zoom, tap untuk fokus, flash, grid, timer, timestamp. Urutannya ada di [PRD](docs/PRD.md).
