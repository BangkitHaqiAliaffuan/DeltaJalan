# Rencana Peningkatan UI/UX & Fitur Halaman Tugas Role Petugas (DeltaJalan)

**Status:** DRAF PERENCANAAN — **sudah dicrosscheck terhadap kode 30 Nov 2026 (lihat §7)**  
**Tanggal:** 30 November 2026  
**Penulis:** Tim Pengembang DeltaJalan  
**Target:** `Frontend-stable/src/routes/tugas-saya.tsx`, hook pendukung, dan komponen terkait

---

## 1. Latar Belakang & Masalah

Halaman Tugas Petugas saat ini (`/tugas-saya` di `Frontend-stable`) berada dalam kondisi sangat mentah dan belum mencerminkan kebutuhan riil petugas lapangan Dinas PU Bina Marga. Berdasarkan analisis kode sumber, ditemukan sejumlah kelemahan kritis:

1. **Komponen Kunjungan Inspeksi Pasif & Usang:**
   - Tab "Inspeksi" (sebelumnya `patroli`) memanggil `useSurveyList` dengan query `tanggal_patroli: today` (`GET /api/survei`).
   - Komponen `PatroliSection` hanya menampilkan pesan `"Tidak ada kunjungan inspeksi hari ini"` atau daftar kartu jalan statis tanpa data laporan di dalamnya dan tanpa tombol aksi apapun.
   - Halaman sama sekali tidak terhubung ke alur kerja penugasan pengukuran/verifikasi laporan warga (`/api/inspection-tasks`).
2. **Hard Limit 50 Data & Tanpa Navigasi Halaman (Pagination):**
   - Di `Frontend-stable/src/routes/tugas-saya.tsx:139`, pemanggilan API dibatasi secara kaku:
     `GET /api/reports?limit=50&team_tasks=1&sort_by=pci_score`
   - Backend membatasi `min(limit, 100)` per halaman (`ReportController.php:943`).
   - Frontend tidak mengirimkan parameter `page` dan tidak memiliki tombol pagination. Akibatnya, jika tim memiliki lebih dari 50 tugas (akumulasi tugas selesai + aktif), **tugas ke-51 dan seterusnya hilang dari tampilan**.
3. **Ketiadaan Filter & Pencarian:**
   - Filter hanya berupa tombol prioritas statis lokal (*in-memory*) pada 50 data yang berhasil terunduh.
   - Tidak ada kolom pencarian nama jalan atau kode laporan (`?q=`).
   - Tidak ada filter kecamatan, rentang PCI, tingkat keparahan, maupun status tenggat waktu/deadline, padahal backend sudah menyediakan parameter tersebut.
4. **Minimnya Fitur Penunjang Petugas Lapangan:**
   - Tidak ada tautan navigasi langsung ke Google Maps berdasarkan titik koordinat kerusakan.
   - Tidak ada visualisasi peta sebaran tugas hari itu.
   - Status pengerjaan dan batas waktu penanganan tidak terlihat mencolok (*urgency indicators*).

---

## 2. Keputusan Desain & Perubahan Utama

Sesuai arahan produk:
1. **Hapus total komponen "Kunjungan Inspeksi Hari Ini":**
   - Hapus pemanggilan `useSurveyList` dan komponen `PatroliSection` dari `tugas-saya.tsx`.
   - Tidak ada lagi keterikatan dengan model jadwal lama atau kartu kunjungan kosong.
2. **Halaman Tugas difokuskan pada 2 Pilar Operasional Utama:**
   - **Pilar 1 — Inspeksi Laporan:** Tugas verifikasi lapangan atas laporan warga (pengukuran panjang, lebar, kedalaman, tipe perkerasan, dokumentasi kondisi riil).
   - **Pilar 2 — Perbaikan Aktif:** Tugas pelaksanaan perbaikan fisik jalan yang telah disetujui (mulai pengerjaan dengan estimasi hari, update progres bertahap, dan penyelesaian akhir).
3. **Penerapan Server-Side Pagination & Filter Terpadu:**
   - Mengganti hardcoded `limit=50` dengan pagination dinamis (`page`, `per_page: 10/20`).
   - Menyediakan pencarian teks (`q`), filter kecamatan, filter urgensi/deadline, dan sorting real-time.
4. **Fitur Pendukung Lapangan:**
   - Tombol satu-klik "Arahkan Lokasi" menuju Google Maps.
   - Mode beralih tampilan: **Daftar Tugas** atau **Peta Interaktif Sebaran Tugas**.

---

## 3. Arsitektur Data & Integrasi API

```
┌────────────────────────────────────────────────────────────────────────┐
│                      Halaman Tugas Petugas (/tugas-saya)               │
└──────────────────┬──────────────────────────────────┬──────────────────┘
                   │                                  │
                   ▼                                  ▼
      [Tab: Inspeksi Laporan]               [Tab: Perbaikan Aktif]
                   │                                  │
   GET /api/inspection-tasks                 GET /api/reports?team_tasks=1
   (NativeInspectionController)               (ReportController)
   - status: active / submitted              - status: Ditugaskan / Sedang
   - page, per_page                             Diperbaiki / Selesai
                   │                         - q, district, severity, pci, page
                   │                                  │
   Aksi:                                     Aksi:
   - POST /inspection-tasks/{id}/start       - POST /reports/{id}/mulai
   - POST /inspection-tasks/{id}/submit      - POST /reports/{id}/progress
   - Buka Google Maps Navigasi               - GET /complete-report (selesai)
```

### 3.1 Endpoint Tab Inspeksi Laporan
* **Daftar Tugas:** `GET /api/inspection-tasks`
  - Parameter: `status=active` (tugas aktif: assigned/started) atau `status=submitted` (riwayat selesai), `page`, `per_page=20`.
  - Format respon:
    ```json
    {
      "data": {
        "data": [
          {
            "id": "survey-task-report-uuid",
            "status": "assigned",
            "report": {
              "id": "report-uuid",
              "report_code": "LAP-2026-0012",
              "road_name": "Jl. Raya Candi",
              "district": "Candi",
              "latitude": -7.4721,
              "longitude": 112.7154,
              "overall_severity": "Rusak Berat",
              "first_photo_url": "https://..."
            }
          }
        ],
        "current_page": 1,
        "last_page": 3,
        "total": 45
      }
    }
    ```
* **Mulai Inspeksi:** `POST /api/inspection-tasks/{assignmentId}/start`
* **Kirim Hasil Pengukuran:** `POST /api/inspection-tasks/{assignmentId}/submit` (multipart/form-data: `kerusakan_panjang`, `kerusakan_lebar`, `kerusakan_kedalaman`, `jenis_perkerasan`, `kepadatan_lalu_lintas`, `notes`, `photos[]`, `idempotency_key`).

### 3.2 Endpoint Tab Perbaikan Aktif
* **Daftar Tugas Perbaikan:** `GET /api/reports?team_tasks=1`
  - Parameter pendukung:
    - `status`: `Ditugaskan` (baru), `Sedang Diperbaiki` (dalam proses), `Selesai` (tuntas), atau tanpa parameter untuk semua.
    - `q`: Kata kunci pencarian nama jalan/kode laporan.
    - `district`: Filter kecamatan.
    - `pci`: `kritis`, `sedang`, `baik`.
    - `status_deadline`: `terlambat`, `tepat_waktu`.
    - `sort_by`: `pci_score`, `deadline_resolusi`, `created_at`.
    - `order`: `asc`, `desc`.
    - `page`: Nomor halaman.
    - `limit`: Jumlah per halaman (default 10 atau 20).
* **Mulai Pengerjaan:** `POST /api/reports/{id}/mulai` (body: `{ estimasi_selesai_hari }`).
* **Dokumentasi Progres:** `POST /api/reports/{id}/progress` (via modal `ProgressUpdateModal`).

---

## 4. Rancang Bangun Antarmuka (UI/UX)

### 4.1 Header & Tab Utama
* **Header Tim:** Nama Tim Petugas, UPTD penaung, dan tanggal kerja hari ini.
* **Segmented Control Utama:**
  - Tab 1: **Inspeksi Laporan** (dengan badge merah/biru jumlah tugas aktif).
  - Tab 2: **Perbaikan Aktif** (dengan badge jumlah tugas perbaikan berjalan).

### 4.2 Mini KPI Dashboard (Ringkasan Cepat)
Empat kartu ringkasan visual di bagian atas untuk memberi gambaran beban kerja instan:
1. 🚨 **Kerusakan Berat / Kritis** (perlu prioritas penanganan).
2. ⏳ **Sedang Dikerjakan** (pekerjaan berjalan saat ini).
3. ⏰ **Mendekati / Lewat Deadline** (tenggat waktu kritis).
4. ✅ **Selesai Hari Ini** (pencapaian kerja tim).

### 4.3 Toolbar Pencarian, Filter & Mode Tampilan
* **Pencarian Cepat:** Input teks dengan debounce untuk mencari nama ruas jalan atau kode laporan.
* **Filter Chips:**
  - Status: Semua, Baru/Ditugaskan, Sedang Dikerjakan, Selesai.
  - Prioritas / PCI: Kritis (PCI ≤40), Sedang, Rendah.
  - Kecamatan / Wilayah.
* **Pengurutan (Sort):**
  - Prioritas PCI (Paling Parah).
  - Paling Mendesak (Deadline terdekat).
  - Terdekat (Berdasarkan GPS perangkat).
  - Terbaru.
* **Toggle Tampilan:** Tombol alih antara **[📋 Daftar]** dan **[🗺️ Peta Sebaran]**.

### 4.4 Kartu Tugas Lapangan (Field Action Card)
Setiap kartu didesain dengan hierarki visual yang jelas:
* Header kartu: Kode laporan, badge status, badge urgensi deadline (merah menyala jika terlambat).
* Badan kartu:
  - Foto kondisi awal warga (thumbnail interaktif).
  - Nama jalan & kecamatan (teks tebal dan jelas).
  - Detail teknis ringkas: Estimasi AI / Jenis kerusakan, dimensi, estimasi target penyelesaian.
* Tombol Aksi Lapangan (Touch-Friendly):
  - **📍 Rute GPS:** Membuka Google Maps secara langsung (`https://www.google.com/maps/dir/?api=1&destination=${lat},${lng}`).
  - **▶️ Mulai Pengerjaan / Mulai Inspeksi:** Memicu konfirmasi awal.
  - **📷 Update Progres:** Untuk laporan dalam perbaikan.
  - **✔️ Selesai:** Menuju halaman dokumentasi penyelesaian.
  - **ℹ️ Detail:** Menuju detail lengkap laporan.

### 4.5 Komponen Modal Baru
1. **Modal Input Hasil Pengukuran Lapangan (`InspectionSubmitModal`):**
   - Panjang (m), Lebar (m), Kedalaman (cm).
   - Dropdown tipe perkerasan (Aspal, Beton, Penetrasi Makadam, dll.).
   - Unggah foto kondisi riil dari kamera/galeri petugas.
   - Catatan kondisi teknis lapangan.
2. **Modal Navigasi / Konfirmasi Mulai:**
   - Menyederhanakan alur kerja agar petugas cukup 2 ketukan untuk mulai bekerja di lokasi.

---

## 5. Rencana Tahapan Eksekusi (Implementation Steps)

### Fase 1: Pembersihan Komponen Usang & Pembentukan Hook Baru
- [ ] Bersihkan import dan penggunaan `useSurveyList` serta fungsi `PatroliSection` dari `tugas-saya.tsx`.
- [ ] Buat hook `useInspectionTasks.ts` di `Frontend-stable/src/hooks/` untuk menangani API `GET /api/inspection-tasks`, `POST /inspection-tasks/{id}/start`, dan `POST /inspection-tasks/{id}/submit`.

### Fase 2: Implementasi Server-Side Query & Pagination Tab Perbaikan
- [ ] Ubah `loadReports()` di `tugas-saya.tsx` agar menerima parameter dinamis: `page`, `limit`, `q`, `priority`, `pci`, `sort_by`.
- [ ] Tambahkan komponen pagination bar (Halaman X dari Y, tombol Sebelumnya, Selanjutnya, dan pemilih ukuran halaman).
- [ ] Sinkronkan filter pencarian dengan state lokal dan URL Search Params.

### Fase 3: Pembangunan Tab & Modal Inspeksi Laporan
- [ ] Bangun komponen `InspectionSection` yang merender daftar tugas inspeksi aktif dan riwayat.
- [ ] Implementasikan modal pengisian pengukuran teknis dan pengiriman multipart foto inspeksi.
- [ ] Tambahkan tombol navigasi GPS eksternal ke Google Maps.

### Fase 4: Mode Peta Sebaran Tugas Lapangan
- [ ] Integrasikan komponen peta Leaflet mini untuk memplot marker tugas inspeksi dan perbaikan aktif.
- [ ] Beri pembeda warna marker: Merah (Kritis/Terlambat), Kuning (Sedang Dikerjakan), Biru (Inspeksi Baru).
- [ ] Klik marker membuka pop-up kartu ringkas tugas dengan tombol rute.

### Fase 5: Pengujian Kualitas & Validasi Pengguna
- [ ] Uji responsivitas UI pada resolusi mobile (Android viewport).
- [ ] Verifikasi alur transisi status: Inspeksi (Assigned -> Started -> Submitted) dan Perbaikan (Ditugaskan -> Sedang Diperbaiki -> Selesai).
- [ ] Jalankan linter dan format kode: `npm run lint` dan `npm run format`.

---

## 6. Skenario Pengujian

| ID | Skenario | Langkah Pengujian | Hasil yang Diharapkan |
|---|---|---|---|
| TC-01 | Penghapusan Kunjungan Hari Ini | Buka halaman Tugas role Petugas | Teks "Tidak ada kunjungan inspeksi hari ini" tidak lagi muncul; tab beralih ke "Inspeksi Laporan" dan "Perbaikan Aktif". |
| TC-02 | Pagination Server-Side | Masuk ke tab Perbaikan pada tim dengan >50 tugas | Tugas tampil per halaman (mis. 10/20 per halaman); tombol Selanjutnya memuat data halaman berikutnya tanpa memotong data. |
| TC-03 | Pencarian & Filter | Ketik nama jalan di kolom cari dan pilih filter PCI Kritis | Daftar tugas otomatis menyaring sesuai parameter tanpa perlu reload seluruh halaman. |
| TC-04 | Navigasi Google Maps | Klik tombol "Arahkan Rute" pada kartu tugas | Tab/aplikasi baru terbuka mengarah ke rute Google Maps dengan koordinat yang tepat. |
| TC-05 | Submit Hasil Ukur Inspeksi | Klik Mulai Inspeksi -> Input dimensi & foto -> Kirim | Respon 200/201; tugas berpindah ke tab Riwayat Inspeksi (status `submitted`). |

---

## 7. Catatan Crosscheck (30 November 2026)

Crosscheck dilakukan langsung ke kode sebelum eksekusi. Hasil: **8 klaim plan perlu dikoreksi** dan **2 bug nyata ditemukan**.

### 7.1 Koreksi klaim plan

| # | Klaim di plan | Kenyataan di kode | Tindakan |
|---|---|---|---|
| C1 | `GET /reports` punya filter `district` | **Tidak ada.** `filled('district')` hanya di endpoint `/reports/map-data` (`ReportController.php:1285`), bukan `index()` | Tambah filter `district` di `index()` (aditif) |
| C2 | Payload `/inspection-tasks` memuat `first_photo_url` | `getFirstPhotoUrlAttribute()` (`Report.php:439`) adalah accessor tanpa `$appends`, jadi **tidak ikut** serialisasi model | Pakai `image_original_url` / `image_original_path` |
| C3 | Aksi selesai = `GET /complete-report` | Rute sebenarnya `POST /reports/{id}/complete` (`routes/api.php:257`) | Pakai rute yang benar |
| C4 | Sort "Terdekat (GPS)" sebagai opsi server | `allowedSortBy` hanya `created_at, deadline_review, deadline_resolusi, priority, pci_score` | Sort jarak dihitung **client-side** atas baris halaman aktif |
| C5 | KPI "Selesai Hari Ini" | `/reports/stats` hanya memberi total `selesai` (bukan per hari) | Tambah parameter `selesai_hari_ini=1` di `index()` lalu hitung `total` |
| C6 | Submit inspeksi cukup dimensi + foto | Validasi: `photos` **wajib min 1**, `idempotency_key` **wajib**, ada `condition` opsional, `kerusakan_kedalaman` maks 100 | Modal wajib foto + kunci idempotensi; satuannya cm (max 100) |
| C7 | Tab Inspeksi punya pencarian/filter | `/inspection-tasks` hanya menerima `status`, `date`, `per_page` — **tanpa `q`** | Pencarian inspeksi dilakukan di sisi klien |
| C8 | `POST /reports/{id}/mulai` body `{ estimasi_selesai_hari }` | Benar, tapi **keduanya opsional** (`nullable`), `estimasi_selesai_hari` 1..90 hari | Modal estimasi tetap dipakai apa adanya |

### 7.2 Bug nyata yang ditemukan

1. **B1 — kebocoran data (severity tinggi).** `ReportController::index()`: blok `team_tasks` hanya menambahkan filter di dalam `if ($user->team_id)`. Petugas **tanpa tim** yang memanggil `GET /reports?team_tasks=1` menerima **seluruh laporan aplikasi**. Perbaikan: bila petugas tidak punya tim, hasil harus kosong.
2. **B2 — pagination diabaikan.** `tugas-saya.tsx:139` memakai `limit=50` dan tidak membaca `total`/`last_page` yang sudah dikirim server, sehingga tugas ke-51+ tidak pernah tampil.

### 7.3 Dampak ke rencana fase

- Fase 1 tetap: hapus `useSurveyList`/`PatroliSection` (hanya `tugas-saya.tsx` yang memakainya; `hooks/useSurveyQueries.ts` jadi yatim dan dihapus).
- Fase 2 disesuaikan: filter `district` perlu ditambah di backend (C1); sort GPS client-side (C4); KPI "Selesai Hari Ini" butuh `selesai_hari_ini` (C5).
- Fase 3 disesuaikan: field foto memakai `image_original_url` (C2), submit wajib foto + idempotency key (C6).
- Fase 4 (peta) tetap bisa memakai Leaflet yang sudah ada (`ReportMap.tsx`), wajib `fitBounds(..., { animate: false })`.
- Fase 5: `npm run lint`, `npm run build`, `php vendor/bin/pint`, `phpunit tests/Unit`.

### 7.4 Keputusan eksekusi (revisi 30 Nov 2026)

Arahan produk berubah saat eksekusi: **fokus Android native saja**. Pekerjaan web
(`Frontend-stable/src/routes/tugas-saya.tsx`) yang sudah dirancang pada §5 dibatalkan
dan dikembalikan ke kondisi sebelumnya (`git checkout`), termasuk hook
`useInspectionTasks.ts` dan komponen `components/petugas/*`. Bagian yang tetap
dikerjakan adalah perbaikan backend yang dipakai kedua klien dan padanan fiturnya
di Android native.

## 8. Eksekusi di Android Native

| Bagian plan | Padanan Android | Berkas |
|---|---|---|
| §2.1 hapus "Kunjungan Inspeksi Hari Ini" | Section "Kunjungan Inspeksi Tim" (`GET /survei`) + `PatrolSessionRow` + `vm.loadSurveys()` dibuang dari tab Tugas | `feature/home/TugasScreen.kt`, `feature/home/Tabs.kt`, `MainActivity.kt` |
| §4.1 segmented control | `TugasTab.INSPEKSI / PERBAIKAN` di `TugasScreen` | `feature/home/TugasScreen.kt` |
| §4.2 KPI | `KpiStrip` 4 sel (rusak berat, dikerjakan, lewat tenggat, selesai hari ini) dari `vm.teamTaskKpi` | `TugasScreen.kt`, `DashboardViewModel.kt` |
| §4.3 pencarian & filter | `OutlinedTextField` + pill status/PCI/urutan; semua dikirim ke server | `TugasScreen.kt` |
| §3.2 pagination server-side | `repo.teamTaskPage(page, limit, status, q, pci, sort_by, order)` + tombol "Muat lebih banyak" | `DashboardRepository.kt`, `DashboardViewModel.kt` |
| §4.5 modal hasil ukur | tidak perlu: alur ukur sudah ada di layar `InspectionResultScreen` | — |
| §4.6 mode peta | sudah ada lebih dulu: tab `PETA` (`PetugasPetaScreen` → `ReportMapScreen`) | — |

Backend pendukung (berlaku untuk web & Android):
- `team_tasks=1` untuk petugas tanpa tim kini mengembalikan himpunan kosong (B1),
- filter `district`,
- filter `selesai_hari_ini` (KPI "Selesai Hari Ini").

Tes: `TugasPetugasTabTest` (Android, 4 kasus) dan `TeamTaskScopeGuardTest`
(PHPUnit, 3 kasus).
