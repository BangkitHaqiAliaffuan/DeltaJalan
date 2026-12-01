# Analisis Alur Android Native — DeltaJalan

**Tanggal:** 30 November 2026
**Cakupan:** `android-native/` (Compose + Hilt) beserta kontrak backend yang dipakainya
**Metode:** pembacaan kode alur (navigasi, state, guard status) lalu dicocokkan dengan
`backend_POSTGRESQL/routes/api.php` dan controller terkait. Semua temuan menyertakan
berkas:baris. Belum ada perubahan kode.

---

## Ringkasan

| # | Temuan | Tingkat | Area |
|---|---|---|---|
| A1 | Laporan **macet permanen** setelah hasil inspeksi diterima (`Disetujui` tanpa tim) | **Tinggi** | inspeksi ⇄ perbaikan |
| A2 | Data akun sebelumnya masih tampil setelah ganti akun (riwayat "Ditangani") | **Tinggi** | sesi & state |
| A3 | Setelah login ulang, aplikasi mendarat di layar dalam dengan id kosong | **Tinggi** | navigasi |
| A4 | Tombol Back di tab **Riwayat** menutup aplikasi (tab lain kembali ke Beranda) | Sedang | navigasi |
| A5 | Back dari detail inspeksi selalu ke tab Tugas, walau dibuka dari Beranda/notifikasi | Sedang | navigasi |
| A6 | Back dari layar Antrean selalu ke Beranda, walau dibuka dari form isian | Sedang | navigasi |
| A7 | Supervisor Android menampilkan info keliru untuk status `Disetujui` | **Tinggi** | supervisor |
| A8 | Buka aplikasi tanpa jaringan = dipaksa layar login walau token masih sah | Sedang | auth |
| A9 | Deep link `assignment_id` / `open_queue` tidak diproses untuk warga & supervisor | Rendah | notifikasi |
| A10 | Alur mati: `MainScreen.PATROL_SESSION` petugas tidak bisa dicapai lagi | Rendah | sisa refactor |
| A11 | Dua tab riwayat berlabel mirip (`Ditangani` vs `Riwayat`) + 5 tab bottom-nav | Rendah | UX |

---

## A1 (Tinggi) — Laporan macet setelah inspeksi diterima — **SUDAH DIPERBAIKI (1 Des 2026)**

> Perbaikan: `NativeInspectionController::accept()` kini menulis `assigned_team_id`
> dari assignment + status `Ditugaskan` (+ `assigned_at`/`ditugaskan_at`), sehingga
> laporan langsung masuk daftar tugas tim dan bisa dimulai petugas. Data lama
> dibereskan lewat `php artisan reports:assign-inspection-team [--dry-run]`.
> Penjaga: `tests/Unit/InspectionAcceptAssignsTeamTest.php`.

**Alur yang terjadi**

1. Supervisor mengantrekan inspeksi: `NativeInspectionController.php:356-363` mengubah
   laporan `Menunggu Review`/`Ditinjau` → **`Ditugaskan`**. Perhatikan: controller ini
   **tidak pernah menulis `reports.assigned_team_id`** (tidak ada satu pun kemunculan
   kolom itu di berkas tersebut) — tim hanya tercatat di baris `survey_task_reports.team_id`.
2. Petugas mengukur → supervisor menerima hasil:
   `NativeInspectionController.php:786-792` menulis **`status = 'Disetujui'`**, tetap tanpa tim.
3. Sekarang laporan berada di `Disetujui` tanpa `assigned_team_id`:
   - Tab "Perbaikan Aktif" petugas menyaring `assigned_team_id = user.team_id`
     (`ReportController.php:833-840`) → laporan **tidak muncul**.
   - Supervisor tidak bisa menugaskan tim: `approve-and-assign` menolak status selain
     `Menunggu Review`/`Ditinjau` (`ReportController.php:2608` dan `2703`) → **422**.
   - Petugas tidak bisa mulai: `mulai` hanya menerima `Ditugaskan`
     (`ReportController.php:2807`) → **422**.
   - `updateTriage` pun mensyaratkan `assigned_team_id === team`
     (`ReportController.php:3504`) → **403**.
   - Sisa jalan satu-satunya `disposisi` sudah `@deprecated` dan justru mengubah status ke
     `Sedang Diperbaiki` **tanpa** tim (`ReportController.php:2755-2780`) → tetap tak terlihat petugas.

**Dampak:** pekerjaan yang sudah diukur di lapangan tidak pernah masuk antrean perbaikan.
Secara data laporan "hidup", tetapi tak ada peran yang bisa melanjutkannya dari aplikasi.

**Usul perbaikan (pilih satu, perlu keputusan produk)**
- (a) Saat `accept`, sekaligus tulis `assigned_team_id = $assignment->team_id` +
  `ditugaskan_at`, dan status akhirnya `Ditugaskan` (bukan `Disetujui`) — paling sedikit
  perubahan klien.
- (b) Biarkan `Disetujui`, tetapi longgarkan `approve-and-assign` agar menerima `Disetujui`
  tanpa tim, lalu sediakan tombol "Tugaskan Tim" di Android untuk status itu.
- (c) Tambah perintah penyapu untuk laporan `Disetujui` tanpa tim (data lama).

---

## A2 (Tinggi) — Data akun sebelumnya masih tampil setelah ganti akun

`DashboardViewModel` dibuat dengan `viewModel()` di dalam `MainScaffold`
(`MainActivity.kt:410`), sehingga **activity-scoped** dan hidup terus setelah logout.
Data hanya ditimpa bila ada pemuatan ulang.

- `RiwayatScreen` memuat riwayat hanya **bila kosong**:
  `feature/home/Tabs.kt:74-76` — `if (vm.history.isEmpty() && !vm.historyLoading)`.
  Setelah petugas A keluar dan petugas B masuk, `vm.history` **masih berisi laporan
  petugas A** dan tidak pernah dimuat ulang → B melihat daftar laporan petugas A
  (beserta `historyQuery`/`historyFilter` sisa).
- `InspectionHistoryViewModel.items`, `vm.recent`, `vm.stats`, `vm.mapReports` juga
  bertahan; beberapa dimuat ulang oleh `LaunchedEffect(user.id)`, tetapi yang memakai
  penjaga "kosong dulu" tidak.

**Dampak:** kebocoran data antar akun pada satu perangkat (kasus nyata: satu HP dipakai
bergantian oleh dua petugas, atau warga memakai HP yang sama dengan petugas).

**Usul:** satu `fun resetForUser()` di `DashboardViewModel` + `InspectionHistoryViewModel`
(mengosongkan list/query/filter/paginasi) yang dipanggil dari
`LaunchedEffect(s.user.id)` sebelum muat ulang; hapus penjaga `isEmpty()` pada
`RiwayatScreen`.

---

## A3 (Tinggi) — Login ulang mendarat di layar dalam dengan id kosong

`mainScreen` disimpan di `Root` dengan `remember { mutableStateOf(MainScreen.BERANDA) }`
(`MainActivity.kt:231`) dan **tidak pernah direset saat sesi berganti**.

- Petugas keluar saat berada di `DETAIL` → login lagi → `MainScaffold` tetap dibuka dengan
  `mainScreen = DETAIL`, sedangkan `detailId` (`MainActivity.kt:417`) sudah hilang karena
  `MainScaffold` sempat keluar komposisi → `DetailScreen(reportId = detailId.orEmpty())`
  memanggil `GET /reports/` dengan id kosong → layar galat.
- Sama untuk `INSPECTION_DETAIL`, `RIWAYAT_DETAIL`, `INSPECTION_RESULT`, `PATROL_SESSION`,
  `QUEUE`: semuanya memakai id yang bisa kosong (`...orEmpty()` di
  `MainActivity.kt:566, 588, 596`).

**Usul:** `LaunchedEffect(s.user.id) { mainScreen = MainScreen.BERANDA; detailId = null; ... }`
di `Root`, atau turunkan `mainScreen` ke `remember(s.user.id)`.

---

## A4 (Sedang) — Back di tab Riwayat menutup aplikasi

Daftar handler Back tab (`MainActivity.kt:518-524`) hanya mencakup `TUGAS`, `PETA`,
`LAPORAN`, `PROFIL`. **`RIWAYAT` tidak ada**, padahal ia tab bottom-nav
(`PetugasTab.RIWAYAT`, `Chrome.kt:113`). Akibatnya Back di tab Riwayat keluar dari
aplikasi, sementara di tab lain kembali ke Beranda — perilaku tidak konsisten.

**Usul:** tambahkan `mainScreen == MainScreen.RIWAYAT` ke `enabled`.

---

## A5 (Sedang) — Back dari detail inspeksi selalu ke tab Tugas

`MainActivity.kt:534-537` selalu `onNavigate(MainScreen.TUGAS)`. Padahal
`INSPECTION_DETAIL` juga dibuka dari **Beranda**
(`DashboardScreen` → `onOpenInspection`, `MainActivity.kt:720-726`) dan dari
**notifikasi** (`deepLinkAssignmentId`, `MainActivity.kt:462-469`).
Pengguna yang membuka dari Beranda lalu menekan Back tiba-tiba berada di tab Tugas.

**Usul:** simpan `inspectionReturn` seperti pola `returnTab`/`notifReturn`.

---

## A6 (Sedang) — Back dari Antrean selalu ke Beranda

`MainActivity.kt:553-556` (petugas) dan `WargaScaffold.kt:148-150` (warga) selalu
`BERANDA`. Antrean bisa dibuka dari **form hasil inspeksi** (`onOpenQueue`,
`MainActivity.kt:613`), dari **layar sukses warga** (`WargaScaffold.kt:180`), dan dari
**banner**. Setelah melihat antrean lalu Back, pengguna kehilangan konteks form/layar asal
(form hasil ukur sudah tertutup → isian yang tidak terkirim hilang dari pandangan).

**Usul:** pola sama — simpan `queueReturn`.

---

## A7 (Tinggi) — Supervisor Android memberi info keliru untuk `Disetujui`

`feature/supervisor/SupervisorDetailScreen.kt:883-888`:

```kotlin
status == "Disetujui" -> {
    InfoBox("Tim pelapor telah ditugaskan. Menunggu tim memulai pengerjaan.")
    ...
}
```

Untuk laporan yang menjadi `Disetujui` lewat penerimaan inspeksi (A1), **tidak ada tim
yang ditugaskan**. Pesan ini membuat supervisor mengira pekerjaan sudah menunggu petugas,
padahal laporan diam di tempat. Tidak ada aksi apa pun di cabang ini (hanya "Kembali").

**Usul:** ganti teks menjadi status faktual + tombol "Tugaskan Tim" bila
`assigned_team_id` kosong (perlu endpoint penugasan, lihat A1 opsi b).

---

## A8 (Sedang) — Tanpa jaringan saat membuka aplikasi = dipaksa login

`feature/auth/AuthViewModel.kt:583-590`: `catch (_: Exception) → SessionState.Unauthenticated`
(komentar: "Offline / server down: anggap belum login"). Token lokal tidak dihapus, tetapi
pengguna melihat layar Login dan percobaan login berikutnya gagal dengan pesan koneksi.
Dari sisi pengguna ini terlihat seperti "logout sendiri".

**Usul:** bedakan galat jaringan (tampilkan layar "tidak ada koneksi" + tombol coba lagi,
token tetap dipertahankan) dari 401.

---

## A9 (Rendah) — Deep link tidak diproses untuk warga & supervisor

`pendingAssignmentId` diisi di `Root` (`MainActivity.kt:221`) tetapi hanya dibaca
`MainScaffold` (petugas). `WargaScaffold` hanya menerima `deepLinkReportId`/`openQueue`,
`SupervisorScaffold` hanya `deepLinkReportId`. Bila notifikasi membawa `assignment_id`
untuk peran non-petugas, `consumeDeepLink()` tidak pernah dipanggil sehingga state
`pendingAssignmentId` tertinggal (dan baru "meledak" bila perangkat kemudian dipakai
akun petugas).

**Usul:** bersihkan `pendingAssignmentId`/`pendingQueue` saat scaffold non-petugas aktif,
atau teruskan ke scaffold terkait.

---

## A10 (Rendah) — Alur mati setelah penjadwalan dihapus

`surveyId` (`MainActivity.kt:423`) hanya pernah diisi `null`; satu-satunya penulis
non-null sudah dihapus bersama daftar kunjungan. Akibatnya:

- cabang `MainScreen.PATROL_SESSION` (`MainActivity.kt:565`) tidak bisa dicapai dari petugas,
- `DashboardViewModel.loadSurveyDetail()` + state `surveyDetail*` (`:401-430`) menjadi
  kode mati untuk jalur petugas (masih dipakai supervisor).

Bukan bug yang terlihat pengguna, tetapi menyesatkan saat perawatan dan menyisakan
"layar hantu" di daftar navigasi.

**Usul:** hapus cabang + state petugas, atau jadikan jalur nyata bila sesi inspeksi
memang perlu dibuka dari daftar tugas.

---

## A11 (Rendah) — Dua riwayat berlabel mirip

Bottom-nav petugas memuat 5 tab: Beranda, Tugas, Peta, **Ditangani**, **Riwayat**
(`Chrome.kt:108-114`). "Riwayat" = riwayat **inspeksi**, "Ditangani" = riwayat
**laporan**. Dari sisi pengguna keduanya "riwayat", dan tab Tugas hanya menampilkan
inspeksi **aktif** (tanpa pilihan riwayat) sehingga riwayat inspeksi hanya ada di tab lain.

**Usul:** ganti label menjadi "Riwayat Ukur" / "Inspeksi", atau pindahkan riwayat
inspeksi ke dalam tab Tugas sebagai segmented control.

---

## Yang sudah baik (jangan diubah tanpa alasan)

- Isolasi peran keras di `Root`: warga → `WargaScaffold`, supervisor → `SupervisorScaffold`,
  admin ditolak (`AuthViewModel.kt:574, 603`, `MainActivity.kt:330-331`).
- Antrean offline punya kebijakan tertulis dan teruji: `QueuePolicy.kt` (batas umur foto
  2/7 hari, kuota harian, batas percobaan) + item terikat pemilik (`OutboxRepository.owned()`).
- Draft form inspeksi direset per assignment (`InspectionResultViewModel.prepare/prepareDiscovered`)
  sehingga foto/catatan tidak bocor antar tugas.
- Status inspeksi dihitung server (`inspection_state`), bukan ditebak klien
  (`InspectionProgressService`), dan badge status kini konsisten (`StatusBadge`).

---

## Urutan perbaikan yang disarankan

1. **A1** (keputusan produk dulu) — tanpa ini, pekerjaan lapangan tidak pernah tuntas.
2. **A2 + A3** — kebocoran data antar akun dan layar kosong setelah login ulang.
3. **A7** — pesan status jujur (setelah A1 diputuskan).
4. **A4, A5, A6** — konsistensi Back (kecil, berdampak langsung pada rasa aplikasi).
5. **A8** — mode offline yang jujur.
6. **A9, A10, A11** — kerapian/kode mati.
