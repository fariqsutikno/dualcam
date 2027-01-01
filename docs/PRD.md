# PRD: DualCam v1

Status: disetujui 2027-01-01, dengan tambahan 50MP dan HP uji. Tanggal: 2027-01-01.
Desain teknis: [specs DualCam v1](superpowers/specs/2027-01-01-dualcam-v1-design.md).

Tanda **[usulan]** berarti keputusan itu diisi penulis dokumen dan belum dikonfirmasi pemilik produk.

## 1. Ringkasan

DualCam adalah aplikasi Android untuk hunting kereta. Sekali tekan menghasilkan dua versi dari momen yang sama: landscape dan portrait. Versi sekarang baru bisa video. V1 menambah foto dan fitur dasar kamera, menaikkan kualitas portrait, memastikan rekaman tidak mudah hilang, dan berjalan di berbagai merek HP.

## 2. Masalah

Kereta lewat sekali dan hanya beberapa detik. Orang yang butuh versi landscape dan portrait harus memilih salah satu, membawa dua HP, atau memotong manual setelahnya.

Aplikasi sekarang sudah menjawab sebagian, tetapi belum pernah dipakai di lapangan. Dari pembacaan kode, kekurangannya:

- Portrait hanya 608x1080.
- Crash saat merekam kemungkinan besar merusak kedua file.
- Gagal mulai atau gagal berhenti tidak dibereskan dengan benar.
- Update APK kemungkinan besar harus didahului uninstall.
- Tidak ada foto dan hampir semua fitur dasar kamera: zoom, grid, fokus, timer, timestamp, flash, galeri, dan pengaturan.
- Kode kamera ditulis langsung ke Camera2 tanpa penanganan perbedaan antarmerek.

## 3. Pengguna

Penggemar kereta yang merekam dengan satu HP Android, sering di luar ruangan dan terburu-buru. Hasilnya dipakai untuk media landscape dan portrait **[usulan: misalnya YouTube dan Reels/Shorts/TikTok]**.

## 4. Tujuan

1. Sekali tekan menghasilkan sepasang video atau sepasang foto.
2. Hasil portrait layak dipakai langsung tanpa diedit.
3. Rekaman yang sudah berjalan tetap selamat walaupun aplikasi bermasalah.
4. Bisa dipakai cepat di lapangan, tanpa menu berlapis.
5. Fitur dasar kamera tersedia.
6. Berjalan di berbagai merek dan tipe HP dengan Android 10 ke atas.

### Yang tidak dikerjakan di v1

- Kamera depan, atau merekam dari dua lensa sekaligus
- Edit, filter, musik, upload, akun, atau cloud
- Video 4K sebagai hasil akhir, 60 fps, HDR, RAW
- Foto beruntun (burst)
- Galeri buatan sendiri di dalam aplikasi; yang dibuka adalah galeri HP
- Play Store, iOS, dan Android 9 ke bawah

### Yang harus dihindari

- Momen terlewat karena harus memilih mode dulu.
- Aplikasi bilang "tersimpan" padahal salah satu file gagal.
- Fitur bertambah, tetapi rekaman jadi tersendat.

## 5. Kebutuhan

P0 wajib untuk v1. P1 masuk v1, tetapi boleh menyusul setelah P0 stabil.

### Keamanan rekaman

| ID | Prioritas | Kebutuhan | Diterima jika |
|---|---|---|---|
| R1 | P0 | Rekaman selamat saat aplikasi mati mendadak | Setelah aplikasi dimatikan paksa di menit ke-2, kedua video muncul di galeri saat aplikasi dibuka lagi dan kehilangan paling banyak 3 detik terakhir |
| R2 | P0 | Kegagalan dibereskan | Setelah gagal mulai atau gagal di tengah jalan, pengguna bisa langsung merekam lagi tanpa menutup aplikasi |
| R3 | P0 | Status simpan jujur | Kalau hanya satu file berhasil, file itu tetap disimpan dan pesannya menyebut mana yang gagal |
| R4 | P0 | Memori penuh tidak merusak file | Rekaman ditolak kalau sisa memori kurang dari 500 MB, dan dihentikan serta disimpan kalau tersisa 200 MB **[usulan]** |
| R5 | P0 | Update tanpa uninstall | Build baru terpasang di atas build sebelumnya |

Batas R1: aplikasi perlu dibuka lagi dalam 7 hari, karena setelah itu Android biasanya menghapus file yang belum selesai. Untuk rekaman panjang (perkiraan di atas 7 menit), bagian yang hilang bisa lebih banyak. Kalau HP mati total karena baterai dicabut atau sistem hang, penyelamatan hanya diusahakan, tidak dijamin. Alasannya ada di specs.

### Video

| ID | Prioritas | Kebutuhan | Diterima jika |
|---|---|---|---|
| V1 | P0 | Portrait setajam yang HP sanggup, sampai 1080x1920 | Di HP 4K, file portrait 1080x1920 dan bukan hasil pembesaran; di HP lain memakai sumber tertinggi yang stabil di 30 fps |
| V2 | P0 | Tetap jalan di HP yang tidak mendukung | Aplikasi otomatis memakai kualitas lama, 608x1080 |
| V3 | P0 | Gerakan mulus dan suara sinkron | Rekaman 3 menit tidak tersendat secara kasatmata; tepuk tangan di awal dan akhir tetap sinkron |

### Foto

| ID | Prioritas | Kebutuhan | Diterima jika |
|---|---|---|---|
| F1 | P0 | Sekali jepret jadi dua foto | Foto landscape dan portrait muncul di `Pictures/DualCam` dengan isi dari momen yang sama |
| F2 | P0 | Tidak perlu pindah mode | Tombol FOTO dan REKAM tampil bersamaan |
| F4 | P0 | Mode 50MP | Kalau HP membuka resolusi penuhnya untuk aplikasi lain, tombol 50MP muncul; landscape tersimpan sebesar resolusi penuh sensor dan portrait dipotong darinya. Kalau tidak, tombolnya tidak ditampilkan |
| F3 | P1 | Bisa foto saat merekam | Sepasang foto tersimpan dan video tetap mulus; kalau HP tidak mendukung, tombol FOTO nonaktif selama merekam |

Mode biasa menargetkan foto sekitar 8 MP atau lebih dan selalu siap bersama REKAM. Mode 50MP dipisah karena kamera harus berpindah mode, jepretan lebih lambat, dan tidak bisa dipakai saat merekam. Foto landscape 50MP mengikuti bentuk sensor (biasanya 4:3).

Punya sensor 50MP belum berarti 50MP bisa dipakai aplikasi lain; sebagian produsen hanya membukanya untuk kamera bawaan. Laporan kemampuan HP di tahap 1 akan memastikannya.

### Fitur dasar kamera

Semua diminta pemilik. Rincian perilakunya **[usulan]**.

| ID | Prioritas | Fitur | Diterima jika |
|---|---|---|---|
| D1 | P0 | Zoom | Cubitan berlaku sama untuk preview, video, dan foto; angka zoom terlihat |
| D2 | P0 | Fokus | Ketuk untuk fokus dan ukur cahaya di titik itu; tahan untuk mengunci fokus sampai diketuk lagi |
| D3 | P0 | Flash | Foto: mati, otomatis, nyala. Video: lampu menyala terus atau mati. Awalnya selalu mati |
| D4 | P0 | Grid | Garis 3x3 bisa dinyalakan; hanya di layar, tidak ikut ke hasil |
| D5 | P0 | Timer | Hitung mundur 3 atau 10 detik untuk foto dan video; bisa dibatalkan |
| D6 | P0 | Lihat galeri | Gambar kecil hasil terakhir tampil di layar; ketuk untuk membukanya di galeri HP |
| D7 | P0 | Pengaturan dasar | Grid, timer, timestamp, dan kualitas (otomatis atau hemat 1080p) tetap tersimpan setelah aplikasi ditutup |
| D8 | P0 | Timestamp | Kalau dinyalakan, tanggal dan jam tercetak di kedua foto dan kedua video, dan tidak terpotong di portrait. Awalnya mati |
| D9 | P1 | Kecerahan | Terang gambar bisa dinaikkan atau diturunkan |

Flash awalnya mati dan pengaturannya memuat peringatan: **jangan arahkan flash ke kereta atau masinis.** Cahaya mendadak bisa mengganggu masinis.

### Kontrol lapangan

| ID | Prioritas | Kebutuhan | Diterima jika |
|---|---|---|---|
| K1 | P0 | Durasi rekam dan sisa waktu rekam terlihat | Keduanya tampil dan diperbarui selama merekam |
| K2 | P1 | Kotak landscape dan portrait bisa digeser masing-masing | Posisi kotak di layar sama dengan hasil video dan foto, termasuk saat digeser sambil merekam; ada cara cepat kembali ke tengah **(tahap 2B)** |
| K3 | P1 | Tombol volume sebagai tombol rana | Volume atas untuk foto, volume bawah untuk mulai/berhenti rekam **[usulan]** |
| K4 | P1 | Peringatan HP panas | Peringatan muncul tanpa menghentikan rekaman |
| K5 | P0 | HP tidur dan berdiri | Kedua hasil tegak di semua posisi; arah terkunci selama merekam |
| K6 | P0 | Kunci fokus dan cahaya | Tahan di layar; gambar tidak berubah terang saat lampu lokomotif masuk |
| K7 | P1 | Jeda rekam | Satu pasang video yang menyambung **(tahap 2B)** |
| K8 | P1 | Rekam mundur | Sekitar 5 detik sebelum REKAM ikut tersimpan, bisa dimatikan **(tahap 2B)** |
| K9 | P1 | ISO, shutter, white balance, fps, Mode Kereta | Mulai dari Auto; hanya pilihan yang didukung HP yang tampil **(tahap 2B)** |
| K11 | P1 | Lihat hasil dengan digeser | Ketuk gambar kecil, lalu geser ke foto dan video DualCam lain **(tahap 2B)** |
| K12 | P1 | Foto cepat saat merekam | Beberapa ketukan berturut-turut semuanya tersimpan; jeda video per foto paling lama 100 ms **(tahap 2B)** |
| K10 | P2 | Foto beruntun, kunci layar sentuh, garis level, catatan kereta, peredam angin | Setelah 2B |

### Dukungan HP

| ID | Prioritas | Kebutuhan | Diterima jika |
|---|---|---|---|
| H1 | P0 | Fitur mengikuti kemampuan HP | Fitur yang tidak didukung HP disembunyikan atau dinonaktifkan, dan aplikasi tidak crash |
| H2 | P0 | Turun kualitas otomatis | Kalau 4K tidak didukung, aplikasi tetap menghasilkan dua video |
| H3 | P0 | Terbukti di beberapa HP | Uji dasar lolos di minimal 3 HP dari merek dan chip berbeda |

"Semua HP" tidak bisa dijanjikan. Yang dijanjikan: Android 10 ke atas dengan kamera belakang, dan daftar HP yang sudah diuji ditulis di README.

## 6. Alur utama

1. Buka aplikasi dengan HP tidur atau berdiri. Kamera langsung siap.
2. Atur zoom, ketuk untuk fokus, dan geser kotak portrait ke arah datangnya kereta kalau perlu.
3. Tekan REKAM atau FOTO. Kalau timer aktif, hitung mundur berjalan dulu.
4. Tekan STOP. Pesan menyebutkan apa saja yang tersimpan.
5. Ketuk gambar kecil di layar untuk melihat hasilnya di galeri.

## 7. Ukuran keberhasilan

Diukur lewat satu sesi uji lapangan di HP pemilik:

- 20 kali rekam dan 20 kali foto menghasilkan 40 pasang file yang semuanya bisa dibuka.
- Lolos uji dimatikan paksa (R1) 5 dari 5 kali.
- Merekam 10 menit tanpa berhenti sendiri.
- Video portrait bisa diunggah ke aplikasi tujuan tanpa diedit.

## 8. Tahapan

| Tahap | Isi | Hasil |
|---|---|---|
| 1. Pondasi | R1–R5, K1, H1, laporan kemampuan HP, pindah ke CameraX | Rekaman aman; layak diuji lapangan |
| 2. Kamera dasar | F1–F4, D1–D7 | Foto dan fitur dasar lengkap |
| 3. Jernih | V1–V3, H2, D8, pengaturan kualitas (D7) | Portrait Full HD dan timestamp |
| 4. Lincah | D9, K2–K4, H3 | Kontrol cepat; teruji di beberapa HP |

Setiap tahap menghasilkan APK yang bisa dipakai. Setelah tahap 1, uji lapangan boleh mengubah urutan tahap berikutnya.

## 9. Risiko

| Risiko | Penanganan |
|---|---|
| HP tidak sanggup 4K 30 fps | Turun otomatis ke 1080p (V2) |
| 4K membuat HP panas dan boros baterai | Peringatan panas; diukur di uji 10 menit |
| Perilaku kamera berbeda antarmerek | CameraX menangani banyak perbedaan; kemampuan tetap dicek saat aplikasi berjalan |
| HP tertentu tidak kuat menjalankan dua encoder video | Portrait turun ke 608x1080; kalau tetap gagal, pesan jelas dan HP dicatat tidak didukung |
| Kunci tanda tangan hilang | Pemilik menyimpan cadangan di luar GitHub |

## 10. Jawaban pemilik dan sisanya

- HP uji pertama: **Redmi 13C, Android 15**. Spesifikasi resminya merekam maksimal 1080p 30 fps, jadi portrait di HP ini kemungkinan 608x1080, kecuali laporan kemampuan menunjukkan sumber yang lebih tinggi.
- Foto 8 MP disetujui, ditambah 50MP di HP yang mendukung.
- Belum dikonfirmasi: "timestamp" dianggap tanggal dan jam yang tercetak di hasil.
- Masih dibutuhkan untuk H3: dua HP lain dari merek atau chip berbeda.
