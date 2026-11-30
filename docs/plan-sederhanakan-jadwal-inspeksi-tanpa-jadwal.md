# Rencana — Sederhanakan Penjadwalan & Inspeksi Tanpa Jadwal

Status: **SELESAI dieksekusi** · 30 Nov 2026 · Lingkup: backend + Android

## 0. Hasil eksekusi

| Butir | Status | Bukti |
|---|---|---|
| B1 config `inspection.php` | ✅ | `auto_queue`, `auto_visit_max_per_day`, jam default |
| B2 `AdHocVisitPlanner` | ✅ | `resolveTeamId` (assigned → beban terendah), `firstOrCreate` + tangkap `QueryException`, kuota harian |
| B3 `queue()` menerima `survey_task_id` null | ✅ | 422 `TEAM_NOT_RESOLVED` / `MIXED_DISTRICTS` |
| B4 `ReportTriageHook` membuat kunjungan otomatis | ✅ | penanda `[PERLU INSPEKSI]` tinggal jalur cadangan + alasan |
| B5 reminder pagi menyasar kunjungan ad-hoc | ✅ | loop kedua + `$timSudahDikirimi` |
| B6 filter `needs_inspection` | ✅ | `ReportController::index` (belum ada tombol di UI — sengaja, lihat §8) |
| A1-A4 tombol "Antrekan inspeksi sekarang" | ✅ | detail supervisor + scaffold + repository nullable |

Verifikasi: **114 tes PHPUnit Unit lulus** (7 baru di `InspectionWithoutScheduleTest`),
**206 tes Android lulus** (5 baru di `SupervisorDetailQueueTest`), `assembleDebug` sukses,
`pint` bersih untuk file yang disentuh.

## 8. Yang belum (disengaja)
- Tombol/filter `needs_inspection` di UI supervisor (backend sudah siap).
- F1 `road_segments`, F3 planner kapasitas.

Dasar keputusan: pengguna memilih **opsi "sederhanakan"** dan **inspeksi harus tetap bisa tanpa jadwal**.

---

## 1. Prinsip yang dipakai

| Prinsip | Alasan |
|---|---|
| **Jadwal = artefak, bukan prasyarat** | Pekerjaan lahir dari laporan/temuan; kunjungan dibuat *just-in-time* saat pekerjaan masuk |
| **Tanpa migrasi destruktif** | Repo melarang `DROP`/ubah kolom lama; semua perubahan aditif atau nol skema |
| **Pakai jalur yang sudah teruji** | `queueReportIds()` sudah idempoten + `lockForUpdate`; jangan menulis jalur kedua |
| **Idempoten by data, bukan by kode** | `idx_survey_tasks_team_kecamatan_tgl` (unique parsial `status='aktif'`) sudah menjamin satu kunjungan per tim·kecamatan·tanggal |
| **Tidak ada kegagalan senyap** | Setiap jalur gagal mengembalikan kode error atau menulis penanda audit |

---

## 2. Model yang dipakai (tanpa tabel baru)

```
Laporan butuh inspeksi
        │
        ├─ 1. Ada shift patroli hari ini (kecamatan cocok)   → pakai (jalur lama, PatrolAssignmentResolver)
        ├─ 2. Tidak ada → BUAT kunjungan hari ini            → survey_tasks (tanggal=hari ini)
        │      team_id  = assigned_team_id ?? tim UPTD dengan beban terendah hari ini
        │      kecamatan = district laporan
        │      alasan_tugas = 'pengaduan'
        │      catatan = 'Kunjungan otomatis dari antrean inspeksi'
        │      → firstOrCreate (aman terhadap balapan berkat unique index)
        │
        └─ 3. Tim tidak bisa ditentukan / kapasitas penuh → tandai `[PERLU INSPEKSI]` (audit) + log
```

Konsekuensi: petugas **selalu** menerima tugas (tidak menunggu supervisor menyusun jadwal), sedangkan
supervisor tetap bisa membuat jadwal mingguan bila ingin merencanakan lebih awal.

---

## 3. Perubahan backend

| # | File | Perubahan |
|---|---|---|
| B1 | `config/inspection.php` *(baru)* | `auto_queue` (env `INSPECTION_AUTO_QUEUE`, default `true`), `auto_visit_max_per_day` (env, default `6`), `default_jam_mulai/selesai` (`08:00`/`16:00`) |
| B2 | `app/Services/AdHocVisitPlanner.php` *(baru)* | `resolveTeamId(Report)`: `assigned_team_id` → tim UPTD dengan beban terendah hari ini. `bebanHariIni(teamId, date)`: hitung `survey_task_reports` `assigned/started/submitted` untuk tugas bertanggal hari itu. `visitForToday(Report, actorId)`: `firstOrCreate` + tangkap `QueryException` unik → ambil baris yang menang. `queue(Report, actorId)`: cek konfigurasi + kapasitas → buat kunjungan → `NativeInspectionController::enqueueForReport()` |
| B3 | `NativeInspectionController::queue()` | `survey_task_id` menjadi **opsional**. Bila kosong: ambil laporan pertama, tolak `422 MIXED_DISTRICTS` bila `report_ids` beda kecamatan, lalu `AdHocVisitPlanner::visitForToday()`. Bila tim tak ketemu → `422 TEAM_NOT_RESOLVED` |
| B4 | `ReportTriageHook::handle()` | Cabang "tidak ada jadwal" tidak lagi langsung menandai tertunda: coba `planner->queue()`. Sukses → log + `'diantrekan'`. Gagal → `markPending()` seperti sekarang |
| B5 | `PatrolMorningReminder` | Loop kedua: tim yang punya `survey_tasks` bertanggal hari ini **tanpa** jadwal (`patrol_schedule_id`/pola) juga dikirimi pengingat; tim yang sudah ditangani loop pertama dilewati agar tidak dobel |
| B6 | `ReportController::index` | Filter baru `needs_inspection=1` → `where('system_notes','like','%[PERLU INSPEKSI]%')` agar supervisor bisa melihat semua laporan tertunda |

Catatan penting: **tidak ada migrasi**. `inspection_sessions.survey_task_id` tetap wajib terisi, sehingga
filter daftar tugas, `show()`, review, riwayat, dan `InspectionProgressService` tidak berubah sama sekali.

---

## 4. Perubahan Android

| # | File | Perubahan |
|---|---|---|
| A1 | `InspectionRepository.kt` | `queue(surveyTaskId: String?, ...)` — model `InspectionQueueRequest` sudah nullable, Moshi membuang field null |
| A2 | `InspectionQueueViewModel.kt` | `queue(taskId: String?, ...)`; guard `taskId.isBlank()` dihapus, diganti "minimal 1 laporan" |
| A3 | `SupervisorDetailScreen.kt` | Parameter baru `onQueueInspection: (() -> Unit)? = null`; di kotak `[PERLU INSPEKSI]` tambah tombol **"Antrekan inspeksi sekarang"** |
| A4 | `SupervisorScaffold.kt` | Kirim callback ke detail: `inspectionQueueVm.queue(null, listOf(detailId)) { snackbar }` |

---

## 5. Rencana tes

### 5.1 Tes unit backend (gaya sumber-teks, karena `pdo_sqlite` tidak terpasang)
File baru `tests/Unit/InspectionWithoutScheduleTest.php`:
1. `queue()` menerima `survey_task_id` opsional + punya jalur `AdHocVisitPlanner`.
2. Planner memakai `firstOrCreate` dan menangani `QueryException` unik.
3. Planner memilih tim: `assigned_team_id` dulu, lalu beban terendah.
4. Planner menghormati `config('inspection.auto_visit_max_per_day')` + `auto_queue`.
5. `ReportTriageHook` memanggil planner sebelum `markPending`.
6. Reminder punya loop kedua untuk kunjungan tanpa jadwal.
7. Filter `needs_inspection` ada di `ReportController::index`.
8. Regresi: `InspectionHistoryScopeTest` (aturan sembunyikan tugas tanpa tanggal, scope admin) tetap lulus.

### 5.2 Tes Android
- `./gradlew testDebugUnitTest` → seluruh suite (201+ tes) harus lulus.
- Tes baru `SupervisorDetailQueueTest.kt`: memastikan (a) tombol "Antrekan inspeksi sekarang" ada,
  (b) `InspectionRepository.queue` menerima `String?`, (c) `InspectionQueueRequest` mengirim `survey_task_id` opsional.

### 5.3 Verifikasi manual (setelah deploy)
1. Laporan warga di kecamatan **tanpa** jadwal → otomatis muncul sebagai tugas petugas hari itu (satu kunjungan untuk beberapa laporan sekecamatan).
2. Antrekan 2 laporan sekecamatan berurutan → tetap **satu** kunjungan; laporan kedua tidak membuat baris baru.
3. Kecamatan tanpa pemetaan UPTD → laporan tetap `[PERLU INSPEKSI]`, tidak ada error 500.
4. Tombol manual di detail supervisor mengantrekan tanpa memilih tanggal.
5. Kuota harian tercapai → laporan ditandai tertunda (bukan gagal senyap).

---

## 6. Risiko & mitigasi

| Risiko | Mitigasi |
|---|---|
| Kunjungan otomatis menumpuk di satu tim | Pemilihan tim berbasis beban terendah + batas `auto_visit_max_per_day` |
| Dua permintaan bersamaan membuat dua kunjungan | Unique index parsial + tangkap `QueryException` → pakai baris pemenang |
| Laporan lintas kecamatan dalam satu permintaan | Tolak `422 MIXED_DISTRICTS` (satu kunjungan = satu kecamatan) |
| Petugas kebanjiran tugas tanpa rencana | Kuota harian per tim + supervisor tetap bisa membatalkan (`DELETE /inspection-tasks/{id}`) |
| Reminder ganda | Loop kedua melewati tim yang sudah ditangani loop jadwal |
| Rollback | Semua aditif: matikan lewat `INSPECTION_AUTO_QUEUE=false` → perilaku kembali ke penanda tertunda |

---

## 7. Yang sengaja TIDAK dikerjakan sekarang
- **F1** (`road_segments`): memisahkan inventaris ruas dari tabel kunjungan — pekerjaan terpisah, butuh migrasi data.
- **F3** (planner kapasitas / urutan rute): setelah ada data beban nyata dari kunjungan otomatis.
- **Menghapus mesin pola mingguan** (`preview`/`generate`/`frekuensi`): menunggu 1–2 bulan data pemakaian;
  sekarang cukup diturunkan perannya menjadi opsional.
