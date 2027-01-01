# Spek tampilan baru

Disetujui pemilik 2027-01-02. Gambar acuan: docs/desain/2027-01-02-tampilan-baru.html dan 2027-01-02-status.html. Kalau gambar dan teks ini beda, teks ini yang berlaku.

## U1. Pencahayaan

- **FPS Auto**, bawaan baru: rentang AE berlaju tetap diganti rentang yang dilaporkan HP dengan batas atas 30 dan batas bawah terkecil yang masih >= 15. Tidak ada rentang seperti itu: Auto = 30 tetap. Encoder tetap disiapkan untuk 30. Pilihan angka tetap ada.
- Bukti di Redmi 13C, ruangan redup: [30,30] tertahan di ISO 1393 1/33 (terang 76), EV tidak menolong; [15,30] naik ke ISO ~3300 1/20 (terang 140) dan kembali ke 30 fps begitu ada cahaya.
- Setelan fps tersimpan dari versi lama (angka) tetap terbaca. Belum pernah disetel = Auto.
- **Mode Kereta**: 1/500. Kalau ISO yang dibutuhkan melebihi batas HP, shutter dilonggarkan seperlunya sampai paling lambat 1/250. Pesan gelap hanya kalau 1/250 pun kurang. Mode baru ditinggalkan kalau pengguna memilih shutter lebih lambat dari 1/250.

## U2. Layar kamera

- Mode **FOTO** dan **VIDEO** di atas baris rana, tersimpan, awalnya VIDEO. Tombol besar di tengah mengikuti mode; tombol kecil kanan adalah aksi yang satunya, langsung jalan sekali tekan.
- Begitu rekaman mulai dari tombol mana pun, susunannya VIDEO: STOP selalu di tengah, foto di kanan, jeda di tempat gambar kecil, pilihan mode disembunyikan. Setelah selesai kembali ke mode yang dipilih.
- Baris atas: flash, timer, Atur, Pengaturan. Tombol grid pindah ke Pengaturan. Selama merekam Pengaturan disembunyikan.
- **Baris status** tipis di bawah baris atas: ikon memori dan ikon baterai dengan persennya; berputar di tempat. Aman: memori bercentang. Sisa rekam < 30 menit (dihitung dengan bitrate setelan sekarang): ikon memori merah dan keterangan "Memori cukup 25 menit". Baterai <= 15% dan tidak dicas: ikon merah dan keterangan "Baterai 14%". Keterangan merah ditaruh di blok `Notices` yang sudah ikut berputar, dengan warna merah gelap (#3A1210, tulisan #FF8078) supaya beda dari pil durasi. "Sisa 13:22:10" dihapus.
- **Lembar** (sheet): satu wadah untuk Atur dan Pengaturan, menempel di tepi bawah menurut pengguna, diputar utuh sebagai satu blok mengikuti cara HP dipegang, bisa digulir kalau tidak muat. Hanya satu lembar terbuka. Ketuk di luar, tombol Kembali, atau tombolnya lagi menutup lembar.
- **Atur**: nilai terpilih dan "Auto", chip EV/ISO/Shutter/WB, satu penggaris (WB: deretan pilihan), sakelar Mode Kereta dengan satu baris penjelasan, dan baris "Tengahkan kotak" hanya kalau kotaknya digeser. Tetap bisa dipakai saat merekam.
- **Pengaturan**: daftar berlabel dengan sakelar/segmen: FPS, Kualitas (Auto/Hemat), Rekam mundur ("Simpan 5 detik sebelum REKAM"), Garis bantu, Tanggal dan jam, Watermark, Cek HP. Yang tidak didukung HP disembunyikan.
- Target sentuh >= 48 dp, contentDescription dan keadaan sakelar terbaca TalkBack, kontras teks >= 4,5:1. Muat di lebar 360 dp dan huruf sistem 1,3x.

## U3. Watermark

- Satu baris teks bebas paling panjang 40 karakter dan pilihan empat pojok, diisi lewat dialog dari Pengaturan; tersimpan. Kosong = mati.
- Dicetak bersama tanggal dengan gaya yang sama: di kiri/kanan atas/bawah, watermark di atas tanggal. Tanggal ikut pojok watermark; tanpa watermark tetap kiri bawah. Hurufnya mengecil kalau lebih lebar dari hasil dikurangi jarak tepi, jadi selalu utuh di portrait.
- Berlaku untuk foto penuh, foto frame, dan video, lewat jalur tanggal yang sudah ada.

## U4. Lihat hasil

- Satu halaman = satu momen: pasangan `_landscape` dan `_portrait` dengan nama dasar sama. Segmen Landscape/Portrait mengganti versi; disembunyikan kalau pasangannya tidak ada. Halaman lain mengikuti pilihan terakhir.
- Atas: kembali, tanggal dan jam, bagikan (versi yang tampil). Bawah: segmen, deretan gambar kecil yang mengikuti geseran dan bisa diketuk, "Buka di galeri". Ketuk gambar menyembunyikan/menampilkan semua kontrol.
- Video: tombol putar besar; kontrol putar tidak menutupi tombol lain.
- Deretan gambar kecil dimuat seperlunya, bukan semua sekaligus.

## U5. Foto beruntun

- Tahan tombol foto: pasangan foto dari frame terus diambil sampai dilepas, paling banyak 20 pasang, dengan hitungan di layar. Ketuk biasa tetap satu foto penuh. Timer nyala: tahan berlaku seperti ketuk.
- Secepat antrean simpan sanggup; batas foto di memori tetap berlaku. Di luar rekaman boleh menyimpan dengan dua thread. Selama merekam tetap satu thread latar, supaya video tidak tersendat.
- Dilepas, HP dikunci, pindah aplikasi, atau memori penuh: berhenti, dan yang sudah diambil tetap disimpan.
