# Skenario Tes — Setelah Laporan Hanya dari Warga & Jadwal Patroli Dihapus

**Berlaku untuk commit:** `04a1f80` + `c152817`
**Akun:** password semua `password123` (`docs/akun-testing.md`)

---

## 0. Prasyarat

| # | Item | Cara cek |
|---|---|---|
| 0.1 | Backend sudah deploy (rute jadwal hilang) | `curl -s -o /dev/null -w "%{http_code}" https://api.deltajalan.web.id/api/patrol-schedules -H "Authorization: Bearer <token>"` → **404** |
| 0.2 | Config ter-cache memuat `inspection.php` | `php artisan config:show inspection` |
| 0.3 | Worker antrean hidup (notifikasi & job) | `supervisorctl status` / `ps aux \| grep queue:work` |
| 0.4 | APK baru terpasang (tidak ada menu Upload/Jadwal) | Buka Beranda petugas → tidak ada tombol `+`; supervisor tidak punya tab "Jadwal" |
| 0.5 | Web baru ter-deploy | Sidebar petugas tanpa "Upload & Analisis"; Sidebar supervisor tanpa "Jadwal Patroli" |

Pemetaan wilayah (untuk memilih kecamatan uji):

| UPTD | Kecamatan | Tim |
|---|---|---|
| Utara | Waru, Gedangan, Sedati, Buduran | Tim Satgas Utara |
| Pusat | Sidoarjo, Buduran, Sedati | Tim Satgas Pusat |
| Barat | Taman, Krian, Balongbendo, Wonoayu, Sukodono | Tim Satgas Barat |
| Selatan | Porong, Tanggulangin, Krembung, Jabon, Tulangan | Tim Satgas Selatan |
| Timur | Candi, Tarik, Prambon | Tim Satgas Timur |

Supervisor: **Budi Santoso** → Utara · **Siti Marlina** → Selatan · **Hendra Kusuma** → Barat · **Fajar Nugroho** → Pusat/Timur.

---

## A. Tes otomatis (jalankan dulu, cepat)

```bash
# Backend (Unit; Feature butuh pdo_sqlite di mesin Anda)
cd backend_POSTGRESQL && php vendor/bin/phpunit tests/Unit
php vendor/bin/pint --test app/ routes/ tests/

# Android
cd android-native && ./gradlew testDebugUnitTest assembleDebug

# Web
cd Frontend-stable && npm run build && npm run lint   # lint repo sudah kotor sebelumnya; fokus pada file yang diubah
```

Harapan: Unit **115 tes OK**, Android **201 tes 0 gagal**, build web EXIT=0.

---

## B. Alur inti (wajib lulus)

### B1. Warga lapor → kunjungan inspeksi otomatis hari ini
1. Login warga (daftar baru via OTP, atau akun warga yang ada).
2. Lapor kerusakan **berat** di **Kec. Porong** (selatan), foto EXIF hari ini.
3. **Harapan:** respons 200; laporan `Menunggu Review`; **muncul 1 baris `survey_tasks`** hari ini untuk Tim Satgas Selatan, Kec. Porong; assignment `assigned` untuk laporan itu.
4. Buka APK petugas **Siti Marlina/Siti Marlina team**: tab **Tugas** → kartu "Kunjungan Inspeksi Tim" menampilkan Porong; buka → laporan terlihat.
5. **Harapan notifikasi:** petugas Tim Selatan menerima "Tugas Baru — laporan <kode> di Porong".

Bukti SQL:
```sql
select id, team_id, kecamatan, tanggal_patroli, status, alasan_tugas
from survey_tasks where kecamatan='Porong' and tanggal_patroli=current_date;
select status, count(*) from survey_task_reports where survey_task_id='<id tugas>' group by status;
```

### B2. Dua laporan berbeda di kecamatan sama → SATU kunjungan
1. Lapor lagi di **Kec. Porong** (foto/lokasi berbeda, hash berbeda).
2. **Harapan:** `survey_tasks` untuk (Tim Selatan, Porong, hari ini) tetap **1 baris**; assignment bertambah 2; **tidak** ada kunjungan kedua.
3. Harapan tambahan: laporan kedua **tidak** membuat notifikasi "Tugas Baru" duplikat untuk tim yang sama (boleh ada, tapi pastikan bukan dua kunjungan).

### B3. Petugas menyelesaikan inspeksi
1. Login petugas **Siti Marlina** di APK → tab Tugas → buka tugas inspeksi → **Mulai** → isi pengukuran → **Kirim**.
2. **Harapan:** status assignment `submitted`; tugas hilang dari daftar aktif; muncul di riwayat.
3. Login supervisor **Siti Marlina** → Review → lihat hasil → **Setujui**.
4. **Harapan:** laporan `Approved`/`Disetujui`; riwayat petugas menampilkan hasil.

### B4. Petugas TIDAK bisa membuat laporan sendiri
1. Di APK petugas: pastikan tidak ada tombol/aksi Upload laporan (Beranda tanpa FAB, tanpa kartu Upload).
2. Coba paksa lewat API (Postman/curl) sebagai petugas:
```bash
curl -X POST https://api.deltajalan.web.id/api/reports -H "Authorization: Bearer <token petugas>" -F image=@foto.jpg ...
```
3. **Harapan:** `403` dengan `error_code: REPORT_PETUGAS_DINONAKTIF` dan pesan menyebut laporan hanya untuk warga.
4. Ulangi untuk `POST /api/reports/batch` → 403 sama.

### B5. Petugas tetap bisa mencatat temuan di dalam inspeksi
1. Saat mengerjakan tugas inspeksi, gunakan aksi **Temuan baru** (`discovered`).
2. **Harapan:** laporan baru dibuat dengan `source=petugas`, `status=Ditinjau`, terikat `survey_task_id` sesi; foto + koordinat tervalidasi.

### B6. Supervisor mengantrekan laporan tanpa memilih jadwal
1. Login supervisor (web atau APK) → buka detail laporan warga yang belum punya antrean.
2. Tekan **Antrekan inspeksi sekarang / Antrekan laporan untuk inspeksi**.
3. **Harapan:** 201; kunjungan hari itu dibuat/dipakai; tombol + kotak `[PERLU INSPEKSI]` **hilang** setelah detail dimuat ulang (APK).
4. Tekan lagi (jika masih bisa): **tidak** membuat duplikat (idempoten / 409 ditangani).

---

## C. Kasus tepi (yang paling mungkin gagal)

| # | Skenario | Harapan |
|---|---|---|
| C1 | Laporan di kecamatan **Buduran** (terpetakan di 2 UPTD: Utara & Pusat) | Hanya **satu** tim yang dipilih, satu kunjungan; tidak ada error 500; catat tim mana yang dipilih (risiko ambigu) |
| C2 | Laporan di kecamatan **di luar Sidoarjo** | Ditolak di validasi koordinat (bukan jalur kunjungan) |
| C3 | UPTD kecamatan laporan **belum punya tim** | Tidak ada kunjungan; laporan tetap tersimpan; `system_notes` berisi `[PERLU INSPEKSI]` + "Supervisor perlu menugaskan kunjungan manual" |
| C4 | Kuota otomatis habis (set `INSPECTION_AUTO_VISIT_MAX_PER_DAY=1` lalu kirim 2 laporan sekecamatan) | Laporan ke-2 **tidak** diantrekan, ditandai `[PERLU INSPEKSI]` dengan alasan kuota; tidak ada error 500 |
| C5 | `INSPECTION_AUTO_QUEUE=false` | Semua laporan hanya ditandai `[PERLU INSPEKSI]`; tidak ada kunjungan otomatis (uji rollback) |
| C6 | Kirim ulang laporan yang sama (dedup SHA-256) | Dilewati sebagai duplikat; tidak menambah assignment |
| C7 | Laporan lintas kecamatan diantrekan sekaligus oleh supervisor | `422 MIXED_DISTRICTS` dengan pesan memisahkan per kecamatan |
| C8 | Petugas membuka baris "ruas jalan" lama (tanpa tanggal) lewat API `POST /inspection-queues` | `422 TASK_WITHOUT_SCHEDULE`; tidak crash |
| C9 | APK lama (belum update) memanggil `GET /patrol-schedules` | `404` (bukan 500); aplikasi menampilkan error wajar |
| C10 | APK lama mengunggah laporan petugas | `403 REPORT_PETUGAS_DINONAKTIF` |
| C11 | Inspeksi tanpa jaringan (offline) lalu sinkron | Unggahan tertunda masuk antrean, terkirim otomatis setelah online |
| C12 | Foto EXIF lebih tua dari batas (petugas 2 hari / warga 7 hari) | Ditolak dengan pesan EXIF; tidak membuat kunjungan |
| C13 | Supervisor memanggil `GET /api/reports?needs_inspection=1` | Hanya laporan bertanda `[PERLU INSPEKSI]` yang muncul (backend sudah ada; **belum ada tombol di UI**) |

---

## D. Regresi yang harus tetap normal

| Area | Cek |
|---|---|
| Warga web (`/lapor`, `/warga/lapor`) | Lapor + OTP/Google + riwayat + rating |
| Telegram | Kirim foto ke bot → laporan masuk + balasan |
| Pengerjaan perbaikan | `mulai` → `progress` → `complete` (foto sesudah) + edit/batal edit |
| Peta & statistik | Tab Peta petugas/warga, `/stats`, dashboard admin (PCI) |
| Riwayat inspeksi | Tugas `submitted` tetap muncul di riwayat; filter status lain tetap jalan |
| Notifikasi | Bell + push: "Tugas Baru", "Pengingat Patroli Hari Ini" (09:00), review |
| Admin | Menu admin tanpa tautan jadwal; audit laporan tetap bisa |

---

## E. Pemeriksaan data (setelah semua tes)

```sql
-- 1) Tidak ada kunjungan ganda hari ini per tim+kecamatan
select team_id, kecamatan, tanggal_patroli, count(*)
from survey_tasks
where tanggal_patroli = current_date and status='aktif'
group by 1,2,3 having count(*) > 1;          -- harus kosong

-- 2) Laporan yang diantrekan punya assignment
select r.report_code, str.status, t.kecamatan, t.tanggal_patroli
from reports r
join survey_task_reports str on str.report_id = r.id
join survey_tasks t on t.id = str.survey_task_id
order by r.created_at desc limit 10;

-- 3) Laporan tertunda (perlu tindakan supervisor)
select report_code, district, system_notes
from reports where system_notes like '%[PERLU INSPEKSI]%'
order by created_at desc limit 20;

-- 4) Penanda penjadwalan sudah tidak ditulis lagi
select count(*) from inspection_sessions
where patrol_schedule_id is not null and created_at > now() - interval '1 day';
```

---

## F. Rollback cepat bila ada masalah

1. Set `INSPECTION_AUTO_QUEUE=false` di `.env` produksi → `php artisan config:cache` → laporan kembali hanya ditandai `[PERLU INSPEKSI]` (perilaku lama), tanpa deploy ulang.
2. Bila masalah ada di klien: pasang APK versi sebelumnya; endpoint lama `/patrol-schedules` sudah tidak ada, jadi menu jadwal pada APK lama **tidak** berfungsi (diharapkan).
