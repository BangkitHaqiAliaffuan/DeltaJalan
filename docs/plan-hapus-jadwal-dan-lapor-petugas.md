# Rencana: Hapus Jadwal Patroli + Hapus Upload Laporan Petugas

**Status:** SELESAI DIEKSEKUSI (Fase 1-3). Fase 4 (hapus kolom/tabel) sengaja belum dijalankan.
**Tanggal:** 30 Nov 2026
**Keputusan produk (dari pengguna):**
1. Laporan kerusakan **hanya dari warga** (web, native, Telegram). Petugas tidak lagi membuat laporan sendiri.
2. **Jadwal patroli dihapus** sebagai fitur yang dilihat/diatur pengguna.
3. **Inspeksi tetap ada tanpa jadwal** (kunjungan ad-hoc per kecamatan per hari).

---

## 1. Model target

```
Warga lapor  ──►  Triase  ──►  Kunjungan inspeksi (survey_tasks, tanggal = hari dibuat)
                                   │
                                   ▼
                            Petugas inspeksi (ukur, foto, temuan)
                                   │
                                   ▼
                            Supervisor review ──► Perbaikan
```

- **Satu pintu masuk laporan: warga.** Tidak ada laporan buatan petugas dari luar inspeksi.
- **Tidak ada jadwal mingguan/bulanan.** Pekerjaan tim lahir dari kebutuhan (laporan warga) — bukan dari pola rotasi.
- `survey_tasks` **tetap ada**, tetapi berubah makna menjadi **"kunjungan inspeksi"**: satu baris = satu kunjungan tim ke satu kecamatan pada satu tanggal. Bukan jadwal, bukan pola, bukan rotasi.
- Petugas tetap bisa menghasilkan laporan, tetapi **hanya lewat temuan di dalam sesi inspeksi** (`POST /inspection-sessions/{session}/discovered-reports`) — sudah ada dan tetap dipakai.

---

## 2. Inventaris kode saat ini (bukti)

### 2.1 Penjadwalan

| Lapisan | Berkas / titik | Bukti |
|---|---|---|
| Tabel & model | `patrol_schedules` → `App\Models\PatrolSchedule` | migrasi `2026_06_23_000006_create_patrol_schedules_table.php`, `..._add_jam_to_patrol_schedules...` |
| Kolom penghubung | `survey_tasks.patrol_schedule_id`, `inspection_sessions.patrol_schedule_id` | `SurveyTask.php:30`, `InspectionSession.php:12` |
| API | 8 rute `/patrol-schedules*` (preview, index, store, show, update, destroy, generate, toggle) | `routes/api.php:396-403` |
| Logika | `PatrolScheduleController` (mesin pola: hari, frekuensi, generate) | berkas 1 controller |
| Command | `patrol:generate-tasks` 06:00, `patrol:reminder-morning` 09:00, `patrol:reminder-evening` 16:00 | `routes/console.php:31-38`; `PatrolEveningReminder.php:31` membaca `PatrolSchedule` langsung |
| Web | `supervisor/patrol-schedule*` (3 berkas), `hooks/usePatrolScheduleQueries.ts`, `components/jk/PatrolScheduleCard.tsx`, menu `Sidebar.tsx:27`, `BottomNav.tsx:15` | — |
| Android | `feature/supervisor/PatrolListScreen.kt`, `PatrolDetailScreen.kt`, `PatrolViewModel.kt`, `core/network/PatrolModels.kt`, `PatrolRepository.kt`, `core/util/PatrolRotation.kt`, `feature/home/components/PatrolTeamCalendar.kt`, `feature/home/PatrolSessionScreen.kt` | — |
| Android (lain) | DTO `PatrolScheduleDto` + `DashboardRepository.patrolSchedules()` | `DashboardModels.kt:114`, `DashboardRepository.kt:76-80` |
| Web (lain) | `tugas-saya.tsx:276` meng-invalidate cache `["patrol-schedules"]` | — |
| Endpoint Android | `GET/POST/PUT/DELETE /patrol-schedules*` | `ApiService.kt:380-440` |

### 2.2 Upload laporan petugas

| Lapisan | Berkas / titik | Bukti |
|---|---|---|
| API laporan | `POST /reports`, `POST /reports/batch`, `POST /analyze`, `POST /analyze-batch` | `routes/api.php:38-47` (hanya `auth:sanctum`, **tanpa** middleware peran), `:153-157`, `:139-143` |
| Controller | `ReportController::store()` + `storeBatch()` (`survey_task_id` nullable) | `ReportController.php:475`, `:660-706` |
| Pengirim sebenarnya (web) | Bukan `upload.tsx`: `upload.tsx` hanya memanggil `/analyze` (`:499`) dan `/analyze-batch` (`:591`). Yang membuat laporan adalah `routes/ai-result.tsx:791` (`/reports/batch`) dan `:852` (`/reports`) | — |
| Antrean kirim web | `components/jk/SubmissionQueue.tsx:27` — dipasang global di `routes/__root.tsx:161` | — |
| Web | `routes/upload.tsx` — guard `user?.role !== "petugas"` (`:861-863`), `ai-result.tsx`, `detail-survei.tsx`; `tugas-survei.tsx` hanya stub redirect ke `/tugas-saya` (`:8`) | — |
| Android | `feature/lapor/LaporScreen.kt`, `LaporViewModel.kt`, `AiResultScreen.kt`, layar `MainScreen.LAPOR`/`AI_RESULT`, aksi `onLapor` di Beranda | `MainActivity.kt:766-776`, `Tabs.kt` |
| Masih dipakai | `NativeInspectionController::discovered()` (temuan dalam sesi inspeksi) | `routes/api.php:383`; `:667` mewajibkan sesi `active` + tim sendiri; laporan dibuat `source='petugas'`, `status='Ditinjau'` (`:695`) |
| Masih dipakai | `POST /reports/{id}/mulai`, `/complete`, `/mulai-edit`, `/batal-edit` (pengerjaan & pelengkapan laporan oleh petugas) | web `tugas-saya.tsx:165`, `complete-report.tsx:54,100`, `edit-report.tsx:63,100,160,184` |

### 2.3 Ketergantungan yang harus diselamatkan

| Komponen | Alasan |
|---|---|
| `survey_tasks` (+ `tanggal_patroli`) | Unit kerja inspeksi & sesi; `AdHocVisitPlanner` membuatnya just-in-time |
| `inspection_sessions`, `survey_task_reports` | Alur inspeksi petugas |
| `POST /inspection-queues` (baru: `survey_task_id` opsional) | Antrean inspeksi tanpa jadwal |
| `POST /inspection-sessions/{session}/discovered-reports` | Satu-satunya jalur petugas menghasilkan laporan |
| Laporan warga (`WargaReportController`), Telegram, `ReportTriageHook`, `AdHocVisitPlanner` | Inti alur baru |
| `GET /survei` (petugas: tugas tim hari ini) | Daftar kunjungan; dipakai Android & web `tugas-saya` |

---

## 3. Fase eksekusi

### Fase 0 — Prasyarat (sudah dikerjakan, belum commit)

Inspeksi tanpa jadwal: `config/inspection.php`, `AdHocVisitPlanner`, `NativeInspectionController::queue()` tanpa `survey_task_id`, `ReportTriageHook` fallback, `PatrolMorningReminder` loop ad-hoc, filter `?needs_inspection=1`, tombol "Antrekan inspeksi sekarang" (Android), notifikasi petugas, retry balapan.

**Aksi:** commit dulu sebelum Fase 1-2 agar rollback tetap bersih.
Commit: `feat: inspeksi tanpa jadwal via kunjungan otomatis`

---

### Fase 1 — Hapus upload laporan petugas

Prinsip: **hanya menutup pintu**, data lama tidak dihapus.

1. **Backend — tutup rute petugas**
   - `ReportController::store()` dan `storeBatch()`: tolak `role=petugas` dengan `403 REPORT_PETUGAS_DINONAKTIF` (pesan: "Laporan dibuat lewat inspeksi"). Cek harus di **dalam controller**: rute `/reports` dan `/reports/batch` hanya memakai `auth:sanctum`, tanpa middleware peran (`routes/api.php:38-47`, `:153-157`).
   - `POST /analyze`, `POST /analyze-batch`: biarkan untuk warga; petugas tidak punya klien lagi setelah Fase 1 Android.
   - **Jangan tutup**: `/reports/{id}/mulai`, `/complete`, `/mulai-edit`, `/batal-edit` (itu pengerjaan laporan, bukan pembuatan laporan baru).
   - Warga memakai jalur terpisah (`/warga/reports`, `/public/reports`) → penutupan ini **tidak** menyentuh warga.
   - **Pertahankan** `discovered()` (temuan dalam sesi) — jangan ikut ditutup.
2. **Android — hapus alur Lapor petugas**
   - Hapus `feature/lapor/LaporScreen.kt`, `LaporViewModel.kt`, `AiResultScreen.kt`, `components/KecamatanDropdown.kt` (dipakai hanya di alur ini — cek ulang sebelum hapus).
   - `MainActivity.kt`: hapus cabang `MainScreen.LAPOR`, `AI_RESULT`, `laporVm`, `onLapor` di Beranda, `LaunchedEffect(laporVm.sessionExpired)`.
   - `ApiService.kt`: hapus `createReport`, `createReportBatch` (petugas) — **jangan** hapus varian warga (`WargaLaporViewModel`).
   - `feature/queue/*` (antrean offline) **dipertahankan** — dipakai `WargaScaffold`/`MainActivity` untuk laporan warga **dan** `InspectionUploadWorker` untuk unggahan inspeksi (`InspectionUploadWorker.kt:11,29`). Banner antrean di Beranda petugas juga **tetap** karena menampilkan unggahan inspeksi yang tertunda.
3. **Web — hapus halaman upload petugas**
   - Hapus `routes/upload.tsx` (1398 baris), `routes/ai-result.tsx` (yang benar-benar mem-POST `/reports` & `/reports/batch`), `routes/detail-survei.tsx`, `routes/tugas-survei.tsx` (stub redirect).
   - Hapus `components/jk/SubmissionQueue.tsx` + pemasangannya di `routes/__root.tsx:161` (antrean kirim khusus petugas web).
   - **Dipertahankan**: `routes/tugas-saya.tsx` (`GET /reports?team_tasks=1` + `POST /reports/{id}/mulai`), `complete-report.tsx`, `edit-report.tsx`.
   - `routeTree.gen.ts` digenerate ulang oleh TanStack; jangan edit manual.
4. **Tes**
   - `CameraLangsungTest.kt:51` dan `TargetSentuhTest.kt:70` membaca `feature/lapor/LaporScreen.kt` → **diedit**, bukan dihapus seluruh kelas tesnya. `UxAlurTest.kt` juga memuat penjaga form lapor petugas.
   - **Jangan** hapus `OfflineQueueWiringTest`, `QueueFormatTest`, `QueueNavigationTest`, `WargaIdempotencyTest` — semuanya milik alur warga.
   - Tambah 1 tes: `POST /reports` sebagai petugas → 403 `REPORT_PETUGAS_DINONAKTIF`.
5. **Efek samping yang harus diperiksa**
   - `reports.source = 'petugas'` dari `discovered()` → tetap sah. Kartu riwayat laporan petugas **tidak** menjadi kosong (temuan inspeksi tetap tercatat), jadi kartu jangan dihapus.
   - `system_notes`/`dasar_laporan` (rencana A kemarin) **batal** — tidak perlu kolom baru.

Rollback Fase 1: kembalikan rute + flag `REPORT_PETUGAS_ENABLED=true` bila ingin jeda sementara.

---

### Fase 2 — Hapus penjadwalan

1. **Backend**
   - Hapus `PatrolScheduleController` dan 8 rute `/patrol-schedules*` (`routes/api.php:396-403`).
   - Hapus command `patrol:generate-tasks`, dan hapus 3 baris `Schedule::command(...)` di `routes/console.php:31-38`.
   - `patrol:reminder-morning` **dipertahankan** (ingatkan kunjungan hari ini): hapus loop pertama (jadwal), sisakan loop ad-hoc.
   - `patrol:reminder-evening` **harus ditulis ulang atau dihapus**: saat ini membaca `PatrolSchedule::where('status','aktif')` langsung (`PatrolEveningReminder.php:31`) sehingga akan error bila model/tabel penyokong dilepas.
   - Hapus `BackfillSurveyTaskSchedule`, `FixPatrolKecamatan` (keduanya alat migrasi jadwal; jalankan sekali di prod sebelum dihapus).
   - `PatrolSchedule` model: hapus setelah tidak ada referensi.
2. **Android**
   - Hapus `PatrolListScreen`, `PatrolDetailScreen`, `PatrolViewModel`, `PatrolModels`, `PatrolRepository`, `PatrolRotation`, `PatrolTeamCalendar`, DTO `PatrolScheduleDto` (`DashboardModels.kt:114`) + `DashboardRepository.patrolSchedules()` (`:76-80`).
   - `ApiService.kt:380-440`: hapus semua endpoint `patrol-schedules`.
   - `PatrolSessionScreen` **dipertahankan** (itu sesi inspeksi di lapangan, bukan jadwal) — rename opsional menjadi `InspectionSessionScreen` agar tidak menyesatkan.
   - `PatrolScheduleController` mengizinkan petugas membaca jadwal (`:92`) → setelah ini petugas tidak punya layar jadwal sama sekali.
   - Supervisor: tab/menu jadwal dihapus; masuk ke antrean inspeksi (`InspectionQueueSheet`) dari detail laporan.
3. **Web**
   - Hapus `routes/supervisor/patrol-schedule*` (3 berkas), `hooks/usePatrolScheduleQueries.ts`, `components/jk/PatrolScheduleCard.tsx`.
   - Hapus entri menu `Sidebar.tsx:27`, `BottomNav.tsx:15`.
   - `routes/tugas-saya.tsx:276`: hapus `invalidateQueries({ queryKey: ["patrol-schedules"] })`.
   - `routes/detail-patroli.tsx`: dihapus atau diubah menjadi detail kunjungan inspeksi (pilih satu; jangan dua-duanya).
4. **Tes**
   - `PatrolContractTest.kt` (Android) dihapus.
   - `DashboardReviewCtaTest`/`InspectionHistoryScopeTest`: perbarui bila menyebut "jadwal".
   - Tes baru: memastikan tidak ada rute `/patrol-schedules` (404) dan menu web tidak memuat "Jadwal".

---

### Fase 3 — Konsolidasi "kunjungan inspeksi"

1. **Backend**
   - `NativeInspectionController::queue()`: `survey_task_id` menjadi **satu-satunya** opsi (hapus dukungan sesi jadwal).
   - Hapus guard `TASK_WITHOUT_SCHEDULE` dan penyaringan "tugas tanpa tanggal" (`NativeInspectionController.php:94-100`, guard di `:285`).
   - Hapus scope `status=tanpa-jadwal` (`NativeInspectionController.php:65-83`) — tidak relevan lagi.
   - Hentikan penulisan `patrol_schedule_id` di sesi inspeksi: `NativeInspectionController.php:338` (sesi baru) dan `:766` (reinspection).
   - `PatrolMorningReminder`: satu loop (kunjungan hari ini), tanpa `$timSudahDikirimi`.
   - `GET /survei` tetap: daftar kunjungan tim (`SurveyTaskController::store` sudah default `tanggal_patroli = hari ini` di `:110-112` → inilah pengganti pembuatan jadwal manual). Label UI: "Kunjungan Inspeksi", bukan "Patroli".
   - Putuskan `TeamController::assignRoads` (`:205`) yang membuat `survey_tasks` **tanpa** `tanggal_patroli` (baris "ruas jalan"): pertahankan sebagai daftar ruas (tetap tersembunyi dari petugas) atau wajibkan tanggal.
2. **Android**
   - `InspectionRepository.queue(surveyTaskId)` → wajib.
   - Teks UI: "Patroli" → "Inspeksi" (cek `InspectionLabelTest`).
3. **Web**
   - Ganti istilah "Jadwal Patroli"/"Patroli" → "Kunjungan Inspeksi" di label yang tersisa.

---

### Fase 4 — Pembersihan basis data (hati-hati, tanpa DROP)

Sesuai `AGENTS.md`: **tidak ada DROP/alter kolom lama** tanpa persetujuan eksplisit.

| Langkah | Isi |
|---|---|
| 4a | Hentikan penulisan `patrol_schedule_id` (kode Fase 3 sudah tidak mengisinya) |
| 4b | Verifikasi `SELECT COUNT(*) FROM survey_tasks WHERE tanggal_patroli IS NULL` = 0 (jalankan `survey-tasks:backfill-schedule` lebih dulu bila ada) |
| 4c | Verifikasi `SELECT COUNT(*) FROM inspection_sessions WHERE patrol_schedule_id IS NOT NULL` → data historis, biarkan |
| 4d | Baru setelah 1 siklus rilis stabil: migrasi terpisah untuk menghapus kolom `patrol_schedule_id` + tabel `patrol_schedules` — **butuh persetujuan pengguna**, tidak termasuk rencana ini |

Catatan: unique parsial `idx_survey_tasks_team_kecamatan_tgl` **dipertahankan** — itulah yang menjamin idempotensi kunjungan harian.

---

## 4. Dampak & mitigasi

| Dampak | Mitigasi |
|---|---|
| Supervisor kehilangan alat perencanaan mingguan | Antrean inspeksi + filter `?needs_inspection=1`; laporan warga jadi sumber kerja |
| Petugas kehilangan tombol lapor | Tetap bisa lapor via "temuan" di sesi inspeksi (`discovered`) |
| Laporan warga menumpuk bila tim tidak tersedia | `AdHocVisitPlanner` (`TEAM_NOT_RESOLVED`/`capacity`) → `[PERLU INSPEKSI]` + filter khusus supervisor |
| APK lama masih punya menu Lapor/Jadwal | Server menolak dengan pesan jelas (403 `REPORT_PETUGAS_DINONAKTIF`; 404 rute jadwal). Rilis APK baru bersama deploy backend |
| Data historis jadwal | Tidak dihapus; hanya tidak dibaca lagi |
| `routeTree.gen.ts` | Digenerate ulang oleh TanStack; jangan edit manual |

---

## 5. Rencana uji

**Backend (PHPUnit Unit — Feature tidak jalan lokal karena `pdo_sqlite` absen):**
- Petugas `POST /reports` → 403 `REPORT_PETUGAS_DINONAKTIF`
- Warga `POST /reports` tetap 200
- `/patrol-schedules*` tidak terdaftar (assert rute tidak ada)
- `AdHocVisitPlanner` tetap membuat satu kunjungan untuk dua laporan kecamatan sama
- `discovered()` tetap membuat laporan `source=petugas`

**Android:** `./gradlew testDebugUnitTest assembleDebug` — 206 tes (akan turun setelah alur lapor/jadwal dihapus), 0 gagal, APK terbangun.

**Manual (setelah deploy):**
1. Warga lapor → muncul sebagai kunjungan hari ini di akun petugas + notifikasi.
2. Petugas buka tugas → inspeksi → submit → supervisor review.
3. Petugas tidak menemukan tombol/menu Lapor maupun Jadwal.
4. Supervisor tidak menemukan menu Jadwal; antrean inspeksi dari detail laporan tetap bisa.

---

## 6. Urutan commit yang disarankan

1. `feat: inspeksi tanpa jadwal via kunjungan otomatis` (Fase 0 — sudah siap)
2. `refactor: tutup unggah laporan petugas` (Fase 1 backend + web + android)
3. `refactor: hapus fitur jadwal patroli` (Fase 2)
4. `refactor: konsolidasi kunjungan inspeksi` (Fase 3)
5. (terpisah, butuh persetujuan) `chore: hapus kolom dan tabel jadwal`

Setiap commit harus lulus: `php vendor/bin/phpunit tests/Unit`, `./gradlew testDebugUnitTest assembleDebug`, `npm run lint`, `php vendor/bin/pint --test`.

---

## 7. Yang TIDAK dilakukan

- Tidak menjalankan `migrate:fresh`/`DROP` (aturan repo).
- Tidak menghapus data historis `patrol_schedules`.
- Tidak menyentuh alur warga (OTP, Google, Telegram).
- Tidak mengubah aturan EXIF/koordinat/jarak laporan warga.
- Tidak mengubah FCM (tetap seperti kondisi sekarang; perbaikan terpisah di `docs/analisis-fcm-tidak-berfungsi.md`).

---

## 8. Perkiraan usaha

| Fase | Perkiraan |
|---|---|
| 0 | selesai |
| 1 | ± 1 hari (backend 0,5 + Android 0,3 + web 0,2) |
| 2 | ± 1 hari |
| 3 | ± 0,5 hari |
| 4 | ± 0,5 hari + waktu tunggu siklus rilis |

---

## 9. Log crosscheck rencana (30 Nov 2026)

Verifikasi klaim per klaim terhadap kode. **Koreksi yang sudah diterapkan ke dokumen ini:**

| # | Klaim awal | Temuan |
|---|---|---|
| 1 | `upload.tsx` membuat laporan | **Salah.** `upload.tsx` hanya `/analyze` (`:499`) + `/analyze-batch` (`:591`). Pembuatan laporan ada di `routes/ai-result.tsx:791,852` |
| 2 | `tugas-saya.tsx` boleh dihapus | **Salah.** Dipakai untuk pengerjaan laporan tim (`GET /reports?team_tasks=1`, `POST /reports/{id}/mulai`) → dipertahankan |
| 3 | Kartu laporan petugas jadi 0 | **Salah.** `discovered()` tetap membuat laporan `source='petugas'` |
| 4 | `patrol:reminder-evening` opsional | **Salah.** Membaca `PatrolSchedule` langsung (`:31`) → wajib ditulis ulang/dihapus |
| 5 | Cukup hapus `PatrolModels` | **Kurang.** DTO + repository juga ada di `DashboardModels.kt:114`, `DashboardRepository.kt:76-80`; cache web di `tugas-saya.tsx:276` |
| 6 | Fase 4 saja yang menyentuh `patrol_schedule_id` | **Kurang.** Penulisan aktif ada di `NativeInspectionController.php:338,766` (Fase 3) |
| 7 | Tes lapor petugas bisa dihapus | **Kurang tepat.** `CameraLangsungTest:51` & `TargetSentuhTest:70` membaca `LaporScreen.kt` → edit, bukan hapus kelas |

**Temuan tambahan (bug lama, di luar cakupan tapi relevan):**

- `useCancelSurvey()` memanggil `POST /survei/{id}/batalkan` (`useSurveyQueries.ts:127`), tetapi **rute itu tidak terdaftar** di `routes/api.php` (controller `SurveyTaskController::batalkan()` ada di `:247`). Akibatnya tombol "Batalkan shift" di web selalu 404. Putuskan: daftarkan rutenya atau hapus hook-nya saat Fase 2.
- `routes/tugas-survei.tsx` hanya stub redirect ke `/tugas-saya` (`:8`) — aman dihapus.
- Server menerima `POST /reports` tanpa middleware peran, jadi penutupan untuk petugas **harus** di controller (sudah dicatat di Fase 1).

---

## 10. Catatan eksekusi (30 Nov 2026)

**Fase 1 — upload laporan petugas ditutup**
- `ReportController::tolakPetugas()` → `403 REPORT_PETUGAS_DINONAKTIF` untuk `store()` dan `storeBatch()`.
- Android: `feature/lapor/{LaporScreen,LaporViewModel,AiResultScreen}.kt` dihapus; `KecamatanDropdown.kt` + `FraudModal.kt` dipindah ke `ui/components/` (dipakai warga). `MainScreen.LAPOR`/`AI_RESULT`, FAB, dan tombol "Tambah Laporan Patroli" dihapus. `ApiService`/`ReportRepository` hanya menyisakan alur pengerjaan (`mulai`/`progress`/`complete`/`edit`).
- Web: `upload.tsx`, `ai-result.tsx`, `detail-survei.tsx`, `tugas-survei.tsx`, `SubmissionQueue.tsx` dihapus; menu "Upload & Analisis" dan FAB petugas dihapus. `tugas-saya.tsx`, `complete-report.tsx`, `edit-report.tsx` dipertahankan.
- Tes: `CameraLangsungTest`, `TargetSentuhTest`, `UxAlurTest` disesuaikan (hanya bagian petugas yang dibuang).

**Fase 2 — penjadwalan dihapus**
- Backend: 8 rute `/patrol-schedules*`, `PatrolScheduleController`, `patrol:generate-tasks`, `patrol:reminder-evening` dihapus. `patrol:reminder-morning` ditulis ulang: satu loop kunjungan hari ini.
- Android: `PatrolListScreen`, `PatrolDetailScreen`, `PatrolViewModel`, `PatrolModels`, `PatrolRepository`, `PatrolRotation`, `PatrolTeamCalendar`, `PatrolCompactCard` + tab "Jadwal" supervisor dihapus; DTO `PatrolScheduleDto` & endpoint `patrol-schedules` dibuang.
- Web: `supervisor/patrol-schedule*`, `usePatrolScheduleQueries`, `PatrolScheduleCard`, `detail-patroli` dihapus; menu Sidebar & BottomNav "Jadwal" dibuang; `home.tsx` tidak lagi merender kartu jadwal.

**Fase 3 — konsolidasi kunjungan inspeksi**
- `NativeInspectionController`: scope `tanpa-jadwal` dihapus, penanda kunjungan dinamai `$kunjunganSah`, penulisan `patrol_schedule_id` dihentikan (sesi baru & reinspection), pesan guard diperjelas.
- Label: "Jadwal Patroli Tim" → "Kunjungan Inspeksi Tim".

**Verifikasi:** PHPUnit Unit 115 tes OK · Android 202 tes OK + `assembleDebug` sukses · `npm run build` EXIT=0 · pint bersih untuk file yang disentuh. Feature test (`tests/Feature`) tidak dapat dijalankan lokal (tanpa `pdo_sqlite`); `NativeInspectionWorkflowTest` sudah disesuaikan agar tidak memakai rute jadwal.

**Sisa (Fase 4, butuh persetujuan):** kolom `survey_tasks.patrol_schedule_id`, `inspection_sessions.patrol_schedule_id`, tabel `patrol_schedules`, dan dua command sekali-pakai (`survey-tasks:backfill-schedule`, `patrol:fix-kecamatan`) masih ada. Jalankan backfill di prod lebih dulu, lalu migrasi penghapusan terpisah.
