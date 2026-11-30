# Rencana v3 — Foto Laporan Warga, Tugas Inspeksi Tanpa Jadwal, dan Kartu Supervisor

Status: **rencana (belum ada perubahan kode)** · Revisi 3 (setelah crosscheck mendalam) · 29 Nov 2026

## 0. Riwayat keputusan

| Versi | Keputusan |
|---|---|
| v1 | Tugas pending tetap tampil walau tanggal lewat |
| v2 | Tugas **tanpa jadwal disembunyikan**; aksen kiri kartu supervisor dihapus, status lewat pill |
| **v3** | Sama dengan v2, tetapi **definisi "punya jadwal" dikoreksi** setelah crosscheck: memakai `survey_tasks.tanggal_patroli`, **bukan** `patrol_schedule_id` |

### 0.1 Dua koreksi besar hasil crosscheck (bukti di §2.1a)

1. **`survey_tasks.patrol_schedule_id` tidak pernah diisi oleh kode mana pun.** Aturan
   v2 (`whereNotNull('patrol_schedule_id')`) akan **menyembunyikan seluruh tugas
   inspeksi**, termasuk yang sah. Definisi yang benar: tugas punya jadwal pekerjaan bila
   `survey_tasks.tanggal_patroli IS NOT NULL`.
2. **Penyebab tugas tanpa jadwal sudah ditemukan end-to-end.** `PatrolDetailScreen.kt:131-143`
   memilih `activeTask` dari `team.surveyTasks` dengan urutan
   `taskDate(it)?.isBefore(today) ?: true` → tugas **tanpa tanggal** (baris "ruas jalan"
   dari `TeamController::assignRoads`) selalu terurut **paling awal**, sehingga tombol
   "Antrekan laporan untuk inspeksi" (`:261`) mengantrekan laporan ke tugas tanpa jadwal.

---

## 1. Isu A — Detail laporan warga tidak menampilkan foto

### 1.1 Fakta terverifikasi
| Titik | Bukti |
|---|---|
| API detail | `WargaReportController::show:349`, foto = `report_photos` + foto utama via `Report::ensurePrimaryPhotoInPhotos()` (`Report.php:461`, dipanggil `:381`) |
| Bila kosong | helper `return $photos` saat `image_original_url` null (`Report.php:463-465`) → `photos: []` |
| Web | `src/routes/warga/laporan/$id.tsx:114` `allPhotos = report?.photos ?? []`; `:214` seluruh blok foto dibungkus `{currentPhoto?.image_original_url && (...)}` → **tanpa placeholder** |
| Native | `WargaDetailScreen.kt:189-191` sudah fallback `imageOriginalUrl ?: firstPhotoUrl`, tetapi tanpa placeholder |
| `first_photo_url` | **hanya** dikirim di endpoint daftar (`WargaReportController:257,319,516`), **tidak** di `show` → fallback web harus memakai `image_original_url`/`image_result_url` yang sudah ada |
| Alur simpan wajib foto | warga `WargaReportController:137`; Telegram `TelegramService:590-609` |

### 1.2 Rencana
| # | Langkah | File |
|---|---|---|
| A1 | Kueri bukti (izin SSH): jumlah laporan dengan `image_original_path` NULL/kosong; cek 5 berkas terbaru ada/tidak di `storage/app/public` | — |
| A2 | Web: placeholder "Foto laporan tidak tersedia" + fallback `image_original_url` saat `photos` kosong | `warga/laporan/$id.tsx:114,214` |
| A3 | Native: placeholder serupa | `WargaDetailScreen.kt:184-230` |
| A4 | API: kirim `has_photo` (bool) + `Log::warning` saat laporan warga tampil tanpa foto | `WargaReportController::show` |
| A5 | Opsional (setelah A1): command `reports:audit-photos` | command baru |

---

## 2. Isu B — Tugas inspeksi muncul walau tidak ada jadwal pekerjaan

### 2.1 Akar masalah (semua terverifikasi)

**a) `patrol_schedule_id` tidak pernah diisi.**
`grep -rn "patrol_schedule_id" app/` → hanya `SurveyTask::$fillable` dan relasi
(`SurveyTask.php:30,52`). `PatrolScheduleController::generateTasks()` (`:18-98`)
meng-`insert` kolom `id, team_id, kecamatan, tanggal_patroli, jam_mulai, jam_selesai,
alasan_tugas, status, created_at, updated_at` — **tanpa** `patrol_schedule_id`.
`git log -S "patrol_schedule_id" -- PatrolScheduleController.php` kosong; tidak ada
observer/seeder yang mengisi. Konsekuensi sampingan: tes
`NativeInspectionWorkflowTest.php:108` (`where('patrol_schedule_id', $scheduleId)->firstOrFail()`)
adalah **tes yang tidak mungkin lulus** — perlu dibereskan bersama perbaikan ini.

**b) Sesi inspeksi tidak pernah ditutup.** `inspection_sessions.status` hanya pernah
ditulis `'active'` (`NativeInspectionController.php:265,667`); `index()` memfilter
`whereHas('session', status='active')` (`:74-75`) → tugas lama tampil selamanya.

**c) Antrean bisa menunjuk tugas tanpa jadwal.** `PatrolDetailScreen.kt:131-143` memilih
`activeTask` dengan `compareBy({ taskDate(it)?.isBefore(today) ?: true }, { taskDate(it) ?: LocalDate.MAX })`
→ tugas `tanggal_patroli = NULL` menang urutan; tombol `:261` lalu memanggil
`onQueueInspection(activeTask.id)` → `POST /api/inspection-queues` →
`queue()` (`NativeInspectionController:207-236`) hanya memvalidasi `exists:survey_tasks,id`.
Baris tanpa tanggal itu berasal dari `TeamController::assignRoads:196-207`
(validasi hanya road_name/kecamatan/geometry/length/catatan, **tanpa** `tanggal_patroli`;
migrasi `2026_06_23_000004:12` membuat kolomnya nullable).

**d) Daftar tugas tidak dibatasi apa pun.** Android memanggil `getTasks()` tanpa `date`
(`DashboardViewModel.kt:137,198`), server tidak memfilter tanggal/status tugas.

### 2.2 Aturan penyembunyian (v3)

> Assignment **disembunyikan dari daftar tugas petugas** bila tugas patrolinya
> **tidak punya jadwal pekerjaan**, yaitu `survey_tasks.tanggal_patroli IS NULL`
> (atau `survey_tasks.status = 'dibatalkan'`). Riwayat (`status=submitted`) **tidak**
> disaring. Assignment berstatus `started` **tetap tampil** (pekerjaan berjalan).

Implementasi (`NativeInspectionController::index`):

```php
$punyaJadwal = fn ($q) => $q->whereNotNull('tanggal_patroli')
                            ->where('status', '!=', 'dibatalkan');

$query = SurveyTaskReport::with([...])
    ->whereIn('status', $statuses)
    ->whereHas('session', fn ($s) => $s->where('status', 'active'))
    ->when($scope !== 'submitted', fn ($q) => $q
        ->whereHas('session.task', $punyaJadwal)
        ->where(fn ($w) => $w->where('status', 'started')   // pengecualian
                            ->orWhereHas('session.task', $punyaJadwal)));
```

Catatan: `survey_tasks.status` berisi `aktif|selesai|dibatalkan`
(`SurveyTaskController::stats:70-75`). Bila Anda memilih "nonaktif jadwal = tidak ada
jadwal", tambahkan `whereHas('session.task.patrolSchedule', status='aktif')` — tetapi
**tidak berguna sekarang** karena FK-nya kosong untuk semua baris (§2.1a).

### 2.3 Konsekuensi yang wajib ditangani bersamaan

| Akibat | Bukti | Penanganan |
|---|---|---|
| Laporan tersangkut `Ditugaskan`: tugasnya disembunyikan, dan `candidates()` mengecualikan laporan ber-assignment `BLOCKING` (`:118-129`) | `queueReportIds` set status `Ditugaskan` (`:307`) | **B4.1** endpoint + layar supervisor "Tugas tanpa jadwal" memakai `DELETE /inspection-tasks/{id}` (sudah ada, `:339-372`). **B4.3** command `inspections:cleanup-unscheduled --dry-run` untuk data lama |
| Assignment `started` tanpa jadwal | status `started` di `ACTIVE` (`:22`) | tetap tampil (pengecualian di §2.2) |
| Reinspection mewarisi `patrol_schedule_id` induk (`:667`) yang NULL | — | B2.1 mencegah pembuatan baru |
| Sesi `active` abadi | §2.1b | **B1.1** tutup sesi bila tak ada assignment `assigned/started/submitted` |
| Tes `NativeInspectionWorkflowTest:108` mustahil lulus | §2.1a | ikut diperbaiki: `generateTasks()` mengisi `patrol_schedule_id`, lalu tes valid kembali |

### 2.4 Rencana kerja Isu B (urut eksekusi)

| # | Langkah | Detail | Sifat |
|---|---|---|---|
| **B2.1** | Tolak antrean tanpa jadwal | `queue()` → 422 bila `survey_tasks.tanggal_patroli` NULL atau `status != 'aktif'`; `PatrolAssignmentResolver` sudah aman (memakai `whereDate >= today`, NULL otomatis gugur) | wajib |
| **B2.2** | Perbaiki pemilihan sesi di UI supervisor | `PatrolDetailScreen.kt:131-143`: hanya pertimbangkan tugas dengan `taskDate != null` (dan status `aktif`), pilih hari ini lalu yang terdekat | wajib |
| **B2.3** | Isi `patrol_schedule_id` saat generate | `PatrolScheduleController::generateTasks()` menambahkan kolom itu ke `$batch` + `FixPatrolKecamatan` juga; backfill data lama lewat command (`survey_tasks:backfill-schedule`, hanya baris NULL) | wajib (memulihkan model data & tes) |
| **B2.4** | Sembunyikan di daftar tugas | §2.2 (scope selain `submitted`) | wajib |
| **B1.1** | Tutup sesi yang sudah beres | setelah `submit`/`review`/`cancel`, bila tak ada assignment aktif → `status='submitted'`, `submitted_at=now()` | wajib |
| **B4.1** | Audit tugas tanpa jadwal | endpoint `GET /inspection-tasks?status=tanpa-jadwal` — **khusus admin**, tanpa layar baru. Supervisor tidak diberi akses: pertanyaan "untuk apa supervisor melihat tugas tanpa jadwal" dijawab dengan menutup sumbernya di hulu (B2.1+B2.2), bukan dengan menambah layar | selesai (revisi) |
| **B4.3** | Pembersihan data lama | command dengan `--dry-run` default + log ringkasan | wajib sebelum rilis |
| ~~B3.x~~ | Filter tanggal & label "Tanpa jadwal" | **dibatalkan** sesuai keputusan v2 | — |

### 2.5 Crosscheck teknis (yang sudah dijalankan)
- Relasi & model: `InspectionSession::task()` (`InspectionSession.php:26`),
  `SurveyTask::patrolSchedule()` (`SurveyTask.php:52`), FK `nullOnDelete`
  (`2026_11_09_000001:19`), `tanggal_patroli` nullable (`2026_06_23_000004:12`).
- Konsumen `GET /inspection-tasks`: hanya Android (`DashboardViewModel.kt:137,198`;
  riwayat di `InspectionHistoryViewModel`) — web tidak memakainya (grep kosong).
- Supervisor monitoring (`InspectionProgressService`) tidak difilter → supervisor tetap
  melihat status inspeksi laporan.
- `PatrolScheduleController::destroy:260-282` menghapus tugas tim `whereDoesntHave('reports')`
  lalu menghapus jadwal — **bukan** penyebab utama di sini (FK sudah NULL), tetapi tetap
  perlu dirapikan setelah B2.3: batasi penghapusan pada `where('patrol_schedule_id', $schedule->id)`.
- Tes terdampak: `tests/Feature/NativeInspectionWorkflowTest.php:108` (mustahil lulus),
  `:335-340` (daftar tugas), dan `tests/Unit/InspectionHistoryScopeTest.php` (uji teks
  sumber) — perlu assertion aturan baru.
- Catatan lingkungan: `php artisan test` di mesin ini gagal karena `pdo_sqlite` tidak
  terpasang (`could not find driver`) → verifikasi suite harus dijalankan di mesin/CI
  yang punya driver.

### 2.6 Kriteria terima Isu B
1. Antrean inspeksi ke tugas tanpa tanggal ditolak 422 dan tombolnya tidak lagi
   menawarkan sesi tanpa tanggal.
2. Tugas tanpa `tanggal_patroli` tidak tampil di daftar tugas petugas (kecuali `started`).
3. Tugas dengan jadwal yang tanggalnya sudah lewat tetap tampil.
4. Riwayat inspeksi (`submitted`) tidak berubah.
5. Setiap laporan yang tugasnya disembunyikan muncul di daftar "Tugas tanpa jadwal"
   supervisor dan bisa dibatalkan/dibersihkan → tidak ada laporan tersangkut.
6. `survey_tasks.patrol_schedule_id` terisi untuk tugas hasil generate, dan
   `NativeInspectionWorkflowTest:108` lulus.

---

## 3. Isu C — Kartu laporan dashboard supervisor

### 3.1 Fakta terverifikasi
| Bagian | Lokasi |
|---|---|
| Aksen kiri 4 dp | `ReportCard.kt:97-98` (param `accentColor`) + `:122-134` (`drawWithContent` + `drawRect`) + import `:25` & `androidx.compose.ui.geometry.Size` |
| Satu-satunya pemakai | `SupervisorDashboardScreen.kt:297` (`accentColor = if (perluReview) WarningAmber else null`) |
| Status di kartu | `ReportCard.kt:222-232` → `StatusBadge(raw = report.status, ukuran = KECIL)`; `statusLabel()` memetakan `Ditinjau`/`Diedit` → "Menunggu Review" (`StatusBadge.kt:83-88`) |
| CTA | `primaryAction = CardAction("Tinjau Laporan", ...)` (`SupervisorDashboardScreen.kt:298-302`) — dipertahankan |
| `WarningAmber` | tetap dipakai `StatCard` (`SupervisorDashboardScreen.kt:175`) → import aman |
| Web | tidak punya aksen kiri pada kartu laporan (grep `border-l-`/`borderLeft` kosong) → khusus Android |
| Tes pengunci perilaku lama | `app/src/test/.../DashboardReviewCtaTest.kt:42-47` dan `:70-77` |

### 3.2 Rencana
| # | Langkah | File |
|---|---|---|
| C1 | Hapus param `accentColor` + blok `drawWithContent`/`drawRect`; hapus import `drawWithContent` & `Size` | `ReportCard.kt:25,97-98,122-134` |
| C2 | Hapus argumen `accentColor` di pemanggil | `SupervisorDashboardScreen.kt:297` |
| C3 | Status tetap lewat pill; label inspeksi tetap menggantikan status saat laporan sedang diinspeksi | `ReportCard.kt:200-232` |
| C4 | Ganti tes: "status menunggu review memakai aksen" → "status tampil sebagai pill di kartu"; hapus assertion `accentColor` | `DashboardReviewCtaTest.kt:42-47,70-77` |
| C5 | Verifikasi 360 dp: CTA penuh tetap menonjol tanpa aksen | manual |

### 3.3 Kriteria terima Isu C
1. Tidak ada garis warna di tepi kiri kartu pada tab mana pun di dashboard supervisor.
2. Status terbaca di dalam kartu (pill), `Ditinjau` tampil sebagai "Menunggu Review".
3. Tombol "Tinjau Laporan" tetap penuh untuk kartu yang menunggu review.
4. `./gradlew testDebugUnitTest` lulus setelah C4.

---

## 4. Urutan eksekusi gabungan
1. **A1** diagnosis foto (izin SSH) → **A2 + A4** (web + API) → **A3** (native).
2. **C1-C4** (hapus aksen + tes) — kecil, tanpa risiko data.
3. **B2.3** (isi `patrol_schedule_id` + backfill) — prasyarat data sehat & tes.
4. **B2.1 + B2.2** (tolak antrean tanpa tanggal; perbaiki pemilihan sesi di UI).
5. **B4.1 + B4.3** (daftar & pembersihan tugas tanpa jadwal).
6. **B2.4 + B1.1** (sembunyikan tugas tanpa jadwal, kecuali `started`; tutup sesi).
7. Regresi: riwayat inspeksi, pembatalan supervisor, reinspection, alur petugas hari ini.

## 5. Verifikasi
- Laravel: `composer run test` (butuh `pdo_sqlite`; di mesin ini belum ada), `php vendor/bin/pint`;
  tes baru: "tugas tanpa tanggal tidak tampil", "antrean tanpa tanggal ditolak 422",
  "sesi ditutup saat semua assignment selesai", `generateTasks` mengisi `patrol_schedule_id`.
- Android: `./gradlew testDebugUnitTest` lalu `./gradlew assembleDebug`.
- Web: `npx tsc --noEmit` (file tersentuh), `npx eslint`, `npm run build`.

## 6. Risiko & rollback
| Risiko | Mitigasi |
|---|---|
| Penyembunyian menyisakan laporan `Ditugaskan` | B4.1/B4.3 rilis lebih dulu + dry-run |
| Backfill `patrol_schedule_id` salah pasang | Cocokkan `team_id` + `tanggal_patroli` + rentang jadwal; `--dry-run`; hanya isi baris NULL |
| Pengecualian `started` tidak diinginkan | satu kondisi, mudah dihapus |
| Tes lama `NativeInspectionWorkflowTest:108` gagal sebelum B2.3 | dikerjakan dalam satu rangkaian |

## 7. Keputusan yang masih saya butuh
1. Pengecualian assignment **`started`** tanpa jadwal: tetap tampil (rekomendasi) atau ikut disembunyikan?
2. Izin SSH produksi untuk A1 + `inspections:cleanup-unscheduled --dry-run` (keduanya hanya membaca)?
