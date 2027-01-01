# Spesifikasi tahap 2A: kamera dua posisi

Status: cakupan disetujui pemilik 2027-01-01. Dokumen ini menggantikan bagian 2, 3, 5, 6.1, 6.2, dan 7.3 dari [spesifikasi v1](2027-01-01-dualcam-v1-design.md) kalau isinya berbeda. Gambaran layar: [tidur](../../desain/tampilan-tidur.html), [posisi HP](../../desain/posisi-hp.html).

## 1. Aturan wajib: ikut kemampuan HP

Kemampuan dibaca dari kamera saat dibuka. Ukuran, zoom, EV, flash, fokus, dan kunci cahaya hanya ditawarkan kalau HP melaporkannya; selain itu kontrolnya disembunyikan. Tidak ada nama merek atau angka khusus satu HP di kode. Kalau sesi kamera ditolak, aplikasi mencoba kombinasi berikutnya sampai yang paling dasar.

## 2. Camera2, bukan CameraX

Uji di Redmi 13C: `isSessionConfigurationSupported` menerima `SurfaceTexture` 2560x1920 + JPEG 4080x3072, dan aliran nyatanya 30,0 fps tanpa jeda. CameraX 1.7.0 menolak semua kombinasi foto besar dengan "No supported surface combination", termasuk dengan sumber 1080p. Tanpa foto besar, target foto 8 MP tidak tercapai tanpa pindah mode. Kontrol manual di tahap 2B juga milik Camera2.

Akibatnya penanganan kelainan tiap merek yang dulu dibantu CameraX menjadi tanggungan kita, jadi uji di HP merek lain makin penting. Dependensi CameraX dihapus. Camera2 hanya dipakai di `camera/`.

## 3. Posisi HP

- Activity dikunci portrait. Tata letak tidak pernah disusun ulang; ikon dan teks yang berputar mengikuti gravitasi. Preview tidak dibuat ulang saat HP diputar.
- `HoldOrientation` dari `OrientationEventListener`, dengan histeresis supaya tidak bolak-balik di sekitar 45 derajat. Saat HP telentang, posisi terakhir dipertahankan.
- Arah dibekukan sejak REKAM ditekan (status `STARTING`) sampai `IDLE`.
- Kedua hasil selalu tegak terhadap langit.

Sumber panjang L (sepanjang badan HP) dan pendek S. Dua area 16:9 di tengah:

| Area | Ukuran | HP tidur | HP berdiri |
|---|---|---|---|
| Memanjang | sepanjang `min(L, S*16/9)` | landscape | portrait |
| Melintang | selebar S, setebal `S*9/16` | portrait | landscape |

Area fisiknya sama di kedua posisi, jadi kotak panduan tidak berpindah; hanya labelnya bertukar.

## 4. Ukuran

- Sumber: dari ukuran `SurfaceTexture` berasio 4:3 atau 16:9 yang sanggup 30 fps, sisi pendek minimal 1920, paling besar 3840x2160; pilih yang terkecil dulu. Cadangan: 1920x1080, lalu ukuran 30 fps terbesar di bawahnya.
- Foto: JPEG terbesar berasio sama dengan sumber, paling besar 16 MP. Ukuran di atas itu milik mode 50MP, yang menunggu HP uji pendukung.
- Urutan percobaan: tiap sumber dengan foto, lalu sumber 1080p dengan foto, lalu sumber pertama tanpa foto besar.
- Video memanjang 1920x1080 16 Mbps. Video melintang 1920x1080 10 Mbps kalau S >= 1920, selain itu 1080x608 5 Mbps. Lebar dan tinggi bertukar untuk portrait.

## 5. Foto

- Tidak merekam: JPEG besar dari sensor tanpa rotasi, dipotong dua memakai rumus yang sama dengan video, diputar tegak, JPEG 95. Waktu ambil ditulis ke EXIF. Tanpa GPS.
- Merekam, atau HP menolak aliran foto: kedua area diambil dari satu frame sumber di `RenderPipeline`. Foto besar saat merekam menghentikan aliran 0,23 detik di HP uji, jadi tidak dipakai.
- Nama `KA_yyyyMMdd_HHmmss_SSS_landscape.jpg` dan `_portrait.jpg` di `Pictures/DualCam`. Satu gagal, yang lain tetap disimpan dan dilaporkan.

## 6. Kontrol

- Zoom: cubit, dan tombol 1x/2/5/10 sebatas maksimum HP. Android 10 memakai `SCALER_CROP_REGION`, di atasnya `CONTROL_ZOOM_RATIO`.
- Ketuk: fokus dan ukur cahaya di titik itu, kembali otomatis setelah 5 detik. Tahan: kunci fokus dan cahaya sampai diketuk lagi, dengan keterangan "Terkunci".
- EV: penggaris di balik tombol Atur, kembali ke 0 saat aplikasi dibuka ulang.
- Flash foto: mati, otomatis, nyala. Saat merekam, tombol yang sama menjadi lampu. Selalu mati saat aplikasi dibuka. Pertama kali dinyalakan tampil peringatan untuk tidak mengarahkannya ke kereta atau masinis.
- Grid 3x3 mengikuti area memanjang. Timer mati/3/10 detik untuk foto dan rekam; ketuk lagi atau keluar membatalkan; STOP tidak pernah ditunda.
- Galeri: gambar kecil hasil terakhir milik DualCam; ketuk membuka galeri HP.
- Grid dan timer tersimpan. Pesan tampil di dalam layar dan ikut berputar; toast hanya dipakai kalau activity sudah tidak terlihat.
- Area sentuh minimal 48 dp, semua tombol punya label pembaca layar.

## 7. Diterima kalau (Redmi 13C)

1. Empat kombinasi posisi x hasil: isi file sama dengan kotaknya dan tegak, termasuk HP tidur ke kanan dan ke kiri.
2. Rekaman 3 menit di posisi tidur dan berdiri: setelah 3 detik pertama minimal 29 fps di tempat terang, tanpa jeda di atas 200 ms; 1920x1080 dan 1080x1920.
3. Foto biasa: landscape minimal 8 MP saat HP tidur. Lima foto saat merekam tidak menambah jeda di atas 100 ms.
4. Mati paksa, Home, dan rekam 10 menit tetap lolos seperti tahap 1.
5. Zoom, fokus, kunci, EV, flash, lampu, grid, timer, dan galeri bekerja satu per satu.
