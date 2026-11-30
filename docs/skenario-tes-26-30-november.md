# Skenario Uji — Commit 26 s/d 30 November 2026

Menggantikan `docs/skenario-tes-26-29-november.md` (rentangnya diperpanjang + perubahan
yang belum di-commit ikut dicatat).

## 0. Cakupan

**11 commit** (git, 26–30 Nov 2026):

| Commit | Tanggal | Area | Isi |
|---|---|---|---|
| `0fef914` | 26 Nov | Android | Kamera berstempel GPS + penampil foto layar penuh |
| `ec978c2` | 26 Nov | Android | Semua tanggal/jam ke WIB + stabilitas daftar |
| `ce14bc0` | 26 Nov | Backend | Hentikan error 500 "Mulai Perbaikan" (estimasi kosong) |
| `f45b685` | 26 Nov | Android | CTA "Tinjau Laporan" + grafik tren supervisor |
| `68e1ffd` | 26 Nov | Android | Segmen "Lainnya" grafik + stempel EXIF dipindah ke IO |
| `78ee6c5` | 26 Nov | Android | Kontras, target sentuh 44 dp, routing notifikasi, panel review |
| `62b94a7` | 27 Nov | Web admin | Header/breadcrumb, skeleton/retry, token tipografi |
| `3318927` | 29 Nov | Web admin | Tabel bersama, menu aksi portal, pagination, judul tunggal |
| `a69eb76` | 29 Nov | Android + backend | Tab **Riwayat Inspeksi** petugas (`status=submitted`) |
| `fe33d95` | 29 Nov | Android | Pill status di semua kartu supervisor + filter dropdown |
| `0ca1564` | 30 Nov | Web admin | Logo DeltaJalan di pojok kiri atas, jarak kartu KPI, panel PCI |

**Belum di-commit (working tree, sudah termasuk di APK debug 30 Nov 09:05):**

| Area | Perubahan |
|---|---|
| Android | Aksen warna kiri kartu supervisor **dihapus**; tugas inspeksi tanpa jadwal **disembunyikan** (kecuali `started`); placeholder foto di detail warga; `activeTask` tidak lagi memilih sesi tanpa tanggal |
| Backend | `queue()` menolak 422 `TASK_WITHOUT_SCHEDULE`; sesi inspeksi ditutup saat pekerjaan beres; generator jadwal mengisi `patrol_schedule_id`; `GET /warga/reports/{id}` mengirim `has_photo` + `primary_photo_url`; 2 command baru (`survey-tasks:backfill-schedule`, `inspections:cleanup-unscheduled`) |
| Web | Placeholder "Foto laporan tidak tersedia" + fallback `primary_photo_url` di detail warga |

## 1. Prasyarat

1. **APK**: `android-native/app/build/outputs/apk/debug/app-debug.apk` (build 30 Nov 09:05 — **sudah** memuat perubahan yang belum di-commit). Debug build memakai API produksi.
2. **Backend**: perubahan belum di-commit belum ada di produksi. Untuk menguji A13-C3, deploy dulu (atau arahkan APK ke backend lokal).
3. **Web admin**: `0ca1564` sudah di commit tetapi butuh deploy Vercel; perubahan placeholder foto juga belum live.
4. Akun uji (`password123`): petugas `rizky.firmansyah@…`, supervisor `budi.santoso@…`, admin `admin@…`. Warga harus daftar sendiri (OTP).
5. Siapkan: GPS aktif, izin kamera, saklar data untuk uji offline.

---

# A. Android — prioritas tertinggi

## A1. "Mulai Perbaikan" dengan estimasi kosong (`ce14bc0`) — uji pertama
Supervisor → detail laporan → Mulai Perbaikan → estimasi **"Hari ini"**, lalu **tanggal tertentu**, lalu **dikosongkan**.
- Harapan: ketiganya sukses, status berubah, tidak ada spinner abadi. Gagal → cek deploy backend, bukan app.

## A2. Kamera berstempel GPS (`0fef914`, `68e1ffd`)
1. Petugas → Lapor/form inspeksi → **Kamera** → foto di lokasi → koordinat & jam terisi, UI tidak freeze.
2. Tolak izin kamera → tidak crash, diarahkan ke Galeri.
3. Tolak izin lokasi → tetap bisa foto, tanpa crash.
4. Foto dari Galeri (foto lama) → validasi umur tetap jalan (petugas ≤2 hari, warga ≤7 hari).

## A3. Kirim hasil inspeksi
1. Kartu tugas inspeksi → isi pengukuran → **>1 foto** → Kirim → semua foto terkirim, status "sedang diperiksa".
2. Foto >1 km dari titik laporan → ditolak dengan pesan jelas; field wajib kosong → tombol nonaktif.

## A4. Antrean kirim (offline)
Matikan internet → kirim laporan warga → masuk **Antrean Kirim**; nyalakan internet → kirim ulang 2× → tidak ada laporan ganda.

## A5. Tab **Riwayat Inspeksi** (`a69eb76`)
1. Petugas → kirim hasil → tab **Riwayat** (ikon jam) → hanya tugas `submitted` yang muncul.
2. Detail: status ulasan + catatan supervisor, tabel pengukuran, foto (layar penuh), peta; **tanpa** tombol kirim.
3. Setelah supervisor menerima/mengembalikan → status di Riwayat ikut berubah.

## A6. Kartu supervisor: status pill tanpa aksen (belum di-commit + `fe33d95`)
1. Dashboard supervisor → **tidak ada garis warna di tepi kiri** kartu mana pun.
2. Status tetap terbaca sebagai **pill di dalam kartu**; `Ditinjau` tampil "Menunggu Review".
3. Kartu "Menunggu Review" tetap punya tombol penuh **"Tinjau Laporan"**.
4. Dropdown **Status** (bukan chip) → pilih **Selesai** → daftar & jumlah ikut.
5. Dropdown **Sumber** di Antrean Review (Semua/Petugas/Warga/Telegram).
6. Kartu jadwal patroli → pill Aktif/Nonaktif; kontras pill di layar 360 dp.

## A7. Tugas inspeksi **tanpa jadwal disembunyikan** (belum di-commit)
1. Petugas tanpa jadwal hari ini → Beranda **tidak** menampilkan kartu tugas inspeksi dari tugas yang tanggal patrolinya kosong.
2. Tugas yang **sudah** dimulai (`started`) tetap tampil dan bisa dilanjutkan/dikirim.
3. Tugas dengan jadwal (termasuk yang tanggalnya sudah lewat) **tetap** tampil.
4. Tab **Riwayat** tidak terpengaruh penyaringan.
5. Supervisor mencoba "Antrekan laporan untuk inspeksi" dari sesi yang **punya tanggal** → sukses; bila sesi tanpa tanggal tidak lagi ditawarkan tombolnya.

## A8. Grafik tren & CTA (`f45b685`, `68e1ffd`)
Kartu "Perlu Review" → tombol Tinjau; kartu statistik Perlu Review → pindah tab; grafik: label "Nov/Okt" utuh, legenda 2 baris, segmen abu "Lainnya", tap batang → rincian.

## A9. Waktu WIB (`ec978c2`)
Ubah zona waktu perangkat (mis. Tokyo) → notifikasi, riwayat, jadwal, detail tetap **WIB**; tanggal jadwal tidak bergeser; daftar panjang scroll+refresh tanpa duplikat.

## A10. Notifikasi & navigasi (`78ee6c5`)
Tap notifikasi bertaut laporan → buka detail laporan; ikon hapus → dialog "Hapus Semua Notifikasi?"; back kembali ke tab asal; FAB (+) tidak muncul di tab Peta/Profil.

## A11. Form, target sentuh, kontras (`78ee6c5`)
Dialog konfirmasi draf (petugas & warga); target 44 dp (hapus foto, panah antrean review); header Lapor/Hasil AI terbaca; foto hasil AI layar penuh.

## A12. Detail laporan (`0fef914`)
Kartu lokasi → Google Maps (`geo:`) / fallback browser; supervisor melihat semua foto hasil inspeksi (>1).

## A13. Placeholder foto laporan warga (belum di-commit)
1. Buka detail laporan warga **normal** → foto tampil seperti biasa (tidak ada placeholder).
2. Buka laporan yang berkas fotonya tidak ada → muncul kartu **"Foto laporan tidak tersedia"** (bukan halaman kosong), sisa informasi tetap tampil.
3. Laporan 3 foto → tetap bisa geser, badge "1/3" benar, toggle Asli/Hasil AI tetap ada.

## A14. Regresi cepat Android
Login 3 role → dashboard masing-masing · warga lapor 3 foto → riwayat → detail · petugas tugas hari ini → jadwal → sesi inspeksi · putar layar/multi-window (inset aman).

---

# B. Web Admin

## B1. Logo & dashboard (`0ca1564`) — uji pertama untuk web
1. Pojok kiri atas sidebar admin menampilkan **logo DeltaJalan** (bukan inisial "DJ"), terlihat jelas di atas biru.
2. Dashboard: kartu statistik **tidak menimpa** hero sapaan ("Selamat Pagi, …") pada lebar 360 px maupun desktop.
3. Panel **Indeks Kondisi Jalan (PCI)** menampilkan angka (rata-rata PCI, kritis, total). Buka juga menu PCI lalu balik ke dashboard → panel tetap berisi angka (bug cache lama).
4. Bila data PCI kosong → tertulis "Belum ada data PCI", bukan kotak kosong.

## B2. Menu aksi baris tabel (`3318927`)
Tabel dengan **1 baris**: klik ⋮ → menu penuh, klik lagi menutup, Escape/klik luar/scroll menutup, keyboard Tab→Enter→↑/↓, viewport 360 px tidak keluar layar, baris terakhir flip ke atas.

## B3. State tabel & pagination (`3318927`)
Empty state vs "Tidak ada hasil" + Reset filter; 1 halaman tanpa tombol mati; offline → Coba Lagi; ganti filter → baris lama meredup tanpa layout shift; gradien horizontal hanya saat overflow; bulk bar di 360 px + seleksi ter-reset.

## B4. Judul & sidebar (`62b94a7`, `3318927`)
Satu judul per halaman (User, Tim, Laporan, PCI, Export, Aktivitas, Pengaturan); sidebar item aktif punya bar aksen + `aria-current`; tombol Keluar dengan dialog konfirmasi.

## B5. Tabel laporan (`62b94a7` + `3318927`)
Kecamatan jadi subteks di bawah nama jalan; kolom PCI hilang < lg; tanggal terformat; header tabel uppercase.

## B6. Users / Teams / PCI / Activity / Export / Config
Skeleton 5 baris + error Coba Lagi + paginasi + filter role **Warga**; Teams "Buat Tim Baru"; PCI kode laporan bisa diklik; Activity filter rentang tanggal + avatar 2 huruf; Export banner merah (bukan `alert()`), daftar tahun −2…+2; Config "Versi APK Android" terisi dari API.

## B7. Aksesibilitas
Zoom 200 % tidak terpotong; select filter punya `aria-label`; tombol ikon ≥40 px; focus ring terlihat.

---

# C. Backend / data (butuh deploy atau uji lokal)

## C1. Antrean tanpa jadwal ditolak
`POST /api/inspection-queues` dengan `survey_task_id` yang `tanggal_patroli` NULL / status bukan `aktif` → **422 `TASK_WITHOUT_SCHEDULE`**, bukan 500.

## C2. Sesi inspeksi ditutup saat beres
Sesi dengan 2 laporan: setujui 1 → sesi masih aktif, tugas lain tetap tampil; setujui yang terakhir → sesi `submitted` dan tugas hilang dari daftar. Sesi dengan 1 laporan dikembalikan (`return`) → tetap aktif.

## C3. Command baru
- `php artisan survey-tasks:backfill-schedule` (pratinjau) → daftar tugas yang cocok/tidak; `--apply` mengisi `patrol_schedule_id`. Ulangi → "tidak ada yang perlu dirapikan".
- `php artisan inspections:cleanup-unscheduled` (pratinjau) → jumlah tugas yang akan dibatalkan; `--apply` → laporan kembali `Menunggu Review`.

## C4. API detail warga
`GET /api/warga/reports/{id}` mengembalikan `has_photo` dan `primary_photo_url`; laporan tanpa foto memicu baris `Log::warning('Warga report tanpa foto…')` di `storage/logs/laravel.log`.

## C5. Audit khusus admin
`GET /api/inspection-tasks?status=tanpa-jadwal` → 200 untuk **admin**, **403** untuk supervisor & petugas.

---

# D. Lintas lapisan
`GET /api/app/version` sehat · laporan warga yang diinspeksi petugas muncul benar di web admin dan sebaliknya · hasil inspeksi di tab Riwayat sesuai dengan keputusan supervisor.

---

## Catatan
- Urutan disarankan: **A1 → A6 → A7 → A13 → B1 → C5 → sisanya**.
- Yang tidak bisa dibuktikan dari kode dan wajib mata Anda: tata letak 360 dp, hasil zoom foto, GPS benar-benar ter-stempel, posisi menu aksi di browser nyata.
- Bila A1 masih 500 → backend produksi belum ter-deploy, bukan bug aplikasi.
- Notifikasi FCM **tidak** termasuk daftar ini (analisisnya terpisah di `docs/analisis-fcm-tidak-berfungsi.md`).
