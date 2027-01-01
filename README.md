# DualCam

Aplikasi Android untuk hunting kereta: sekali tekan rekam, jadi **dua video** sekaligus.

- `KA_..._landscape.mp4` (1920x1080)
- `KA_..._portrait.mp4` (608x1080, potongan tengah dari gambar yang sama)

Keduanya 30 fps, pakai suara, tersimpan di `Movies/DualCam`.

## Install

1. Buka halaman **Releases** dari HP, download `dualcam.apk`.
2. Tap file-nya, izinkan "instal dari sumber tidak dikenal" kalau diminta.
3. Buka aplikasi, izinkan kamera dan mikrofon.

Kalau gagal update ("aplikasi tidak terpasang"), uninstall versi lama dulu. Video tetap aman di galeri.

## Cara pakai

Pegang HP landscape. Kotak kuning adalah area video portrait, jadi jaga objek utama di dalamnya. Tekan **REKAM**, lalu **STOP**.

Catatan: tetap di luar garis aman dan jangan berdiri di area rel.

## Struktur kode (`app/src/main/java/com/fariq/dualcam`)

| File | Tugas |
| --- | --- |
| `MainActivity.kt` | Izin dan penghubung semua bagian |
| `Config.kt` | Resolusi, bitrate, fps |
| `camera/CameraController.kt` | Buka kamera belakang |
| `gl/` | Gambar satu frame ke layar dan dua encoder, termasuk crop |
| `record/` | Encode video, audio, dan tulis MP4 |
| `storage/VideoFile.kt` | Simpan ke galeri |
| `ui/` | Preview, garis bantu, tombol |

## Build

Otomatis lewat GitHub Actions setiap push ke `main`. Hasilnya muncul di Releases.

## Belum ada

Kamera depan, zoom, tap untuk fokus.
