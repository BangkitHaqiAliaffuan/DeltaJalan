# Skenario Uji Android Native — Commit 26 November 2026

Acuan commit (semua sudah ada di `origin/main`):

| Commit | Isi |
|---|---|
| `0fef914` | Kamera langsung berstempel GPS + penampil foto layar penuh |
| `ec978c2` | Semua tanggal/jam diseragamkan ke WIB + stabilitas daftar |
| `ce14bc0` | Perbaikan server error "Mulai Perbaikan" (estimasi kosong) |
| `f45b685` | CTA "Tinjau Laporan" + grafik tren di dashboard supervisor |
| `68e1ffd` | Segmen "Lainnya" grafik tren + stempel EXIF pindah ke IO thread |
| `78ee6c5` | Kontras, target sentuh 44 dp, routing notifikasi, panel review |

## Prasyarat

1. APK terpasang dari build terbaru: `android-native/app/build/outputs/apk/debug/app-debug.apk`.
   Build debug memakai API produksi `https://api.deltajalan.web.id/api`.
2. Backend produksi sudah ter-deploy (commit `ce14bc0` menyentuh `backend_POSTGRESQL/` → CI deploy).
   Cek cepat: buka detail laporan sebagai supervisor, lihat apakah "Mulai Perbaikan" berhasil.
3. Akun uji (password `password123`), lihat `docs/akun-testing.md`:
   - petugas: `rizky.firmansyah@dispu.binamarga.go.id`
   - supervisor: `budi.santoso@dispu.binamarga.go.id`
   - warga: daftar baru lewat OTP email (tidak di-seed)
4. Untuk uji antrean offline: siapkan saklar data/WiFi. Untuk uji GPS kamera: GPS aktif + izin lokasi.

---

## A. Risiko tertinggi — uji dulu

### A1. Mulai Perbaikan dengan estimasi "Hari ini" (`ce14bc0`)
1. Login supervisor → buka detail laporan → **Mulai Perbaikan** → pilih estimasi **"Hari ini"**.
   - **Harapan:** permintaan sukses, status laporan berubah, tidak ada spinner berputar terus / pesan error.
2. Ulangi dengan estimasi **tanggal tertentu** (mis. +3 hari).
   - **Harapan:** tetap sukses (jalur lama tidak rusak).
3. Ulangi dengan estimasi **dikosongkan**.
   - **Harapan:** sukses, estimasi kosong tersimpan.

> Ini bug 500 yang diperbaiki: Android tidak mengirim field `estimasi_selesai_hari` saat kosong, server sebelumnya membaca key yang tidak ada.

### A2. Kamera langsung + stempel GPS (`0fef914`, `68e1ffd`)
1. Petugas → Lapor / form inspeksi → **Kamera** → ambil foto di lokasi.
   - **Harapan:** kamera terbuka (bukan galeri), foto tersimpan, tidak ada jeda/freeze UI saat memproses.
   - Cek: buka detail foto → koordinat terisi (stempel GPS berhasil), jam EXIF masuk.
2. Tolak izin kamera saat diminta.
   - **Harapan:** aplikasi tidak crash; penambahan foto dibatalkan (diarahkan ke Galeri).
3. Tolak izin lokasi, lalu ambil foto kamera.
   - **Harapan:** tetap bisa; koordinat memakai lokasi terakhir/perangkat bila tersedia, tanpa crash.
4. Ambil foto dari **Galeri** (foto lama) → unggah.
   - **Harapan:** tetap divalidasi umur foto (petugas ≤2 hari, warga ≤7 hari).

### A3. Kirim hasil inspeksi (foto + pengukuran)
1. Petugas → kartu tugas inspeksi di Beranda → isi pengukuran → tambah foto >1 → **Kirim Hasil Inspeksi**.
   - **Harapan:** benar-benar terkirim (bukan diam saja), semua foto terkirim, muncul status "sedang diperiksa".
2. Coba kirim dengan foto sangat jauh dari titik kerusakan (mis. >1 km).
   - **Harapan:** ditolak dengan pesan jelas (soft warning 300 m, tolak keras 1 km).
3. Coba kirim tanpa mengisi field wajib.
   - **Harapan:** tombol nonaktif (abu-abu), tidak bisa dikirim.

### A4. Antrean kirim saat offline
1. Matikan data/WiFi → buat laporan warga → **Kirim**.
   - **Harapan:** masuk layar **Antrean Kirim**, bukan error mentah.
2. Nyalakan internet → buka Antrean → kirim ulang / tunggu worker.
   - **Harapan:** terkirim sekali saja (idempotency), item hilang dari antrean, notifikasi muncul.
3. Kirim ulang item yang sama dua kali cepat.
   - **Harapan:** tidak ada laporan ganda.

---

## B. Dashboard supervisor (`f45b685`, `68e1ffd`)

### B1. CTA tinjau laporan
1. Login supervisor → tab **Menunggu Review**.
   - **Harapan:** setiap kartu punya tombol biru penuh **"Tinjau Laporan"** + garis aksen kuning di kiri.
   - Kartu berstatus **`Ditinjau`** (tampil sebagai "Menunggu Review") **juga** harus punya tombol itu.
2. Tab lain (Diproses/Selesai) → kartu **tidak** menampilkan tombol penuh itu.

### B2. Kartu "Perlu Review"
1. Tap kartu statistik **Perlu Review**.
   - **Harapan:** langsung berpindah ke tab Menunggu Review.

### B3. Grafik tren bulanan
1. Lihat grafik di dashboard supervisor dan di halaman Statistik.
   - **Harapan:** label bulan **"Nov", "Okt"** (bukan terpotong jadi "202"), legenda **2 baris** tidak meluber di layar sempit (360 dp).
   - Tinggi tiap batang = total laporan bulan itu (termasuk segmen abu **"Lainnya"**), tidak ada batang "bolong".
2. Tap salah satu batang.
   - **Harapan:** muncul rincian angka per status.

---

## C. Tanggal & jam WIB (`ec978c2`)

1. Ubah zona waktu perangkat ke non-WIB (mis. Tokyo +9), lalu buka notifikasi, riwayat laporan, detail laporan.
   - **Harapan:** jam tetap **WIB**, sama seperti di web.
2. Jadwal patroli (`PatrolTeamCalendar`, daftar jadwal).
   - **Harapan:** tanggal **tidak bergeser sehari** ke belakang.
3. Daftar panjang (laporan/notifikasi/jadwal): scroll ke bawah, tarik refresh.
   - **Harapan:** tidak ada item ganda, posisi tidak melompat, tidak ada baris "berkedip".

---

## D. Notifikasi & navigasi (`78ee6c5`)

1. Tap notifikasi yang bertaut laporan.
   - **Harapan:** langsung membuka **detail laporan**; ikon chevron tampil; notifikasi jadi terbaca.
2. Tap notifikasi sistem (tanpa laporan).
   - **Harapan:** hanya ditandai terbaca, tidak navigasi.
3. Tekan **ikon hapus** di header notifikasi.
   - **Harapan:** muncul dialog **"Hapus Semua Notifikasi?"**; setelah setuju semua hilang; tombol bisa ditutup.
4. Dari notifikasi → detail → tombol back.
   - **Harapan:** kembali ke tab sebelumnya (bukan layar kosong/muter).
5. Buka tab **Peta** dan **Profil**.
   - **Harapan:** tombol FAB (+) tidak muncul di dua tab itu; di Beranda jalan buat laporan tetap tersedia.

---

## E. Form lapor, target sentuh, kontras (`78ee6c5`)

1. **Petugas** Lapor: pilih 1 foto → tekan back (tombol atau gesture).
   - **Harapan:** dialog konfirmasi "buang draf?"; memilih Batal tetap di form.
2. **Warga** Lapor: ketik catatan saja tanpa foto → tekan back.
   - **Harapan:** tetap muncul dialog (catatan dihitung draf).
3. Target sentuh 44 dp — uji dengan jempol:
   - hapus foto bukti inspeksi (chip di pojok thumbnail),
   - hapus foto di layar Lapor petugas,
   - panah **sebelumnya/berikutnya** di panel review supervisor ("1 dari N antrean").
   - **Harapan:** mudah ditekan, tidak salah tekan.
4. Panel review supervisor:
   - tap foto → **layar penuh** (cubit zoom, geser),
   - tombol **"Detail Lengkap"** membuka detail laporan,
   - chip **PCI** tampil,
   - panah antrean berpindah antar laporan tanpa menutup panel.
5. Detail warga: tap bintang rating.
   - **Harapan:** mudah kena (area 44 dp), nilai tersimpan.
6. Kontras: header layar **Lapor** dan **Hasil Analisis AI**.
   - **Harapan:** judul terbaca (bukan putih di atas putih), tombol back terlihat.
7. Hasil Analisis AI: tap foto.
   - **Harapan:** terbuka layar penuh (catatan: tanpa kotak deteksi/bbox).

---

## F. Detail laporan & foto (`0fef914`)

1. Petugas buka detail laporan → tap kartu lokasi.
   - **Harapan:** terbuka **Google Maps** di titik kerusakan (`geo:`), atau browser bila Maps tidak ada.
2. Supervisor buka detail laporan yang sudah diinspeksi.
   - **Harapan:** hasil inspeksi (pengukuran, catatan petugas, foto) tampil; semua foto bisa dibuka layar penuh.
3. Laporan dengan >1 foto.
   - **Harapan:** semua foto tampil (bukan hanya 1).

---

## G. Regresi cepat (10 menit)

1. Login petugas / supervisor / warga → dashboard masing-masing terbuka tanpa crash.
2. Warga: lapor 3 foto → riwayat → detail.
3. Petugas: buka tugas hari ini → jadwal patroli → sesi inspeksi.
4. Supervisor: statistik → export/rekap (bila ada) → logout.
5. Putar layar / buka multi-window pada layar utama.
   - **Harapan:** konten tidak tertutup status bar/nav bar (inset aman).

---

## Catatan pengujian

- Yang **belum** bisa diverifikasi dari sisi kode dan butuh mata Anda: seluruh tata letak nyata (lebar 360 dp), hasil zoom foto, dan apakah GPS benar-benar ter-stempel pada foto kamera.
- Bila "Mulai Perbaikan" masih error setelah uji A1, kemungkinan backend produksi belum ter-deploy — laporkan, bukan bug aplikasi.
