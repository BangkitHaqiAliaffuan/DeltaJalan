# Analisis — Perlukah Fungsi Jadwal Harian untuk Inspeksi & Perbaikan?

Tanggal: 30 Nov 2026 · Lingkup: `backend_POSTGRESQL/`, `android-native/`, `Frontend-stable/`
Sifat: analisis desain (belum ada perubahan kode)

---

## 1. Jawaban singkat

**Ya, jadwal harian tetap perlu — tetapi bukan sebagai prasyarat pekerjaan.** Yang salah
sekarang adalah **urutan konsepnya**: pekerjaan (inspeksi/perbaikan) tidak bisa ada tanpa
jadwal, padahal di lapangan pekerjaan lahir lebih dulu (laporan warga, temuan patroli,
prioritas PCI), baru kemudian *dijadwalkan* ke hari dan tim.

Yang hilang bukan "layar jadwal", melainkan **lapisan work order + backlog** di antara
laporan dan jadwal:

```
Sekarang:   Laporan → triase → WAJIB pilih survey_task (jadwal) → sesi inspeksi
Usulan:     Laporan → triase → WORK ORDER (backlog, punya SLA) → PLANNER → jadwal harian tim
```

Jadi rekomendasi saya: **pertahankan fungsi jadwal harian, tetapi turunkan statusnya
menjadi output perencanaan kapasitas**, dan tambahkan work order/backlog sebagai tulang
punggung.

---

## 2. Kondisi sistem sekarang (hasil pembacaan kode)

### 2.1 Satu tabel memikul tiga peran berbeda

`survey_tasks` saat ini dipakai untuk **tiga** hal sekaligus:

| Peran | Bukti |
|---|---|
| **Inventaris ruas jalan** | `TeamController::assignRoads:196-207` membuat baris `survey_tasks` tanpa `tanggal_patroli` |
| **Shift/jadwal harian** | `PatrolScheduleController::generateTasks:18-98` mengisi `tanggal_patroli`, `jam_mulai`, `jam_selesai` |
| **Penambat inspeksi** | `inspection_sessions.survey_task_id` wajib; `queue()` menuntut `survey_task_id` |

Akibatnya muncul bug yang kita perbaiki kemarin: tugas "tanpa jadwal" (baris inventaris)
ikut terpilih sebagai sesi kerja, dan penyaringan daftar tugas jadi rumit (harus
membedakan baris inventaris vs shift).

Bukti tambahan bahwa model jadwal **belum benar-benar dipakai**:
`survey_tasks.patrol_schedule_id` **tidak pernah diisi** kode mana pun sampai perbaikan
30 Nov (grep `app/` kosong; `git log -S` kosong), dan `inspection_sessions.status` tidak
pernah keluar dari `active`.

### 2.2 Pekerjaan reaktif dipaksa menunggu perencanaan

`NativeInspectionController::queue()` mewajibkan `survey_task_id`. Artinya laporan warga
yang butuh inspeksi **tidak bisa** masuk antrean bila belum ada shift patroli yang cocok.
`PatrolAssignmentResolver` menambal ini dengan mencari tugas `tanggal_patroli >= hari ini`,
dan bila tidak ada, laporan hanya ditandai `[PERLU INSPEKSI]` dan menunggu supervisor.

Ini kebalikan dari praktik kerja lapangan: pekerjaan reaktif justru yang paling butuh SLA
dan penjadwalan cepat, bukan yang paling butuh perencanaan jangka panjang.

### 2.3 Kapasitas & beban kerja tidak dimodelkan

Tidak ada konsep "berapa pekerjaan yang bisa diselesaikan tim per hari". `patrol_schedules`
mengatur *hari* dan *kecamatan*, bukan **jumlah pekerjaan** atau **estimasi durasi**.
Perbaikan (repair) punya `estimasi_selesai_hari` dan `progress_updates` harian, tetapi tidak
ada papan penugasan harian untuk regu perbaikan.

### 2.4 Yang sudah bagus dan jangan dibuang

- `reports.priority` + `sla_deadline_review` / `sla_deadline_resolution` (`2026_06_05_044432`)
  → sudah ada fondasi SLA untuk memprioritaskan backlog.
- `patrol:generate-tasks --days=3` + reminder pagi/sore (`routes/console.php:31-38`)
  → mekanisme pembentukan jadwal otomatis sudah ada; tinggal diubah masukannya.
- PCI (`pci_score`) → bahan untuk lapisan strategis (memilih ruas yang perlu ditangani).

---

## 3. Apa kata referensi

### 3.1 Backlog adalah konsep kelas satu, terpisah dari jadwal

Fiix mendefinisikan backlog sebagai **pekerjaan yang sudah disetujui tetapi belum
dijadwalkan**, dan menyebut ukuran sehat **2–4 minggu** kerja; backlog yang membengkak
adalah gejala kapasitas/prioritisasi, bukan penyakit tersendiri
(<https://fiixsoftware.com/blog/maintenance-backlog/>).

Konsekuensi desain: kalau backlog tidak punya wadah eksplisit, pekerjaan yang belum
terjadwal akan "menempel" pada entitas lain (di sistem kita: `system_notes [PERLU INSPEKSI]`
atau tugas inventaris) dan menjadi tidak terlacak.

### 3.2 Rasio pekerjaan terencana vs reaktif adalah KPI utama

Praktik umum menargetkan **60–75% pekerjaan terencana** dan 25–40% reaktif; perbaikan
reaktif berbiaya **2–4×** lebih mahal daripada pekerjaan setara yang direncanakan
(<https://task360.app/blog/the-perfect-guide-to-cmms-for-budget-managers-how-to-track-maintenance-costs-effectively/>,
<https://www.fsiservices.com/blog/webinar-recap-3-ways-to-leverage-your-cmms-data>).

Implikasi: jadwal harian sebaiknya **diisi** oleh backlog, bukan dibuat dari kalender
kosong. Tanpa mengukur rasio ini, kita tidak tahu apakah jadwal patroli sudah tepat sasaran.

### 3.3 Perencanaan dan penjadwalan adalah dua peran berbeda

Reliabilityweb menekankan pemisahan **planner** (menyiapkan lingkup, material, urutan) dan
**scheduler** (menempatkan pekerjaan ke waktu), dengan cadence mingguan dan SLA sebagai
dasar kapasitas (<https://reliabilityweb.com/en/articles/maintaining-a-healthy-backlog-through-planning-and-scheduling>).

Di sistem kita keduanya menyatu di satu form "buat jadwal patroli", sehingga tidak ada
tempat untuk "antrean kerja yang belum dijadwalkan".

### 3.4 Tangga kematangan penjadwalan (field service)

ServiceNow mendokumentasikan pilihan bertahap: **manual → dynamic (task-by-task) →
batch optimization (satu periode ke depan) → intraday optimization (susun ulang saat ada
gangguan) → route optimization**, dengan kualifikasi berdasarkan **territory/keahlian/SLA**
(<https://www.servicenow.com/docs/r/xanadu/field-service-management/field-service-scheduling/setting-up-scheduling-methods.html>,
<https://www.servicenow.com/docs/r/zurich/field-service-management/optimizing-scheduling-and-dispatching-operations.html>).
Penyedia lain menambahkan **dispatch board** dengan *bulk assign* memakai wilayah, jarak
tempuh, dan *nearest-neighbor* untuk urutan rute
(<https://help.fieldax.com/docs/smart-dispatch-optimization/>). Kualifikasi berbasis
teritori/keahlian juga dibahas di
<https://www.asperii.com/blog/territory-planning-work-rules-scheduling-policy-and-match-territory-best-practices/>.

Implikasi: **jangan langsung** membangun optimasi rute/VRP. Mulai dari *batch planner* per
hari per tim (kecamatan sebagai batch), baru nanti tambahkan urutan rute.

### 3.5 Manajemen perkerasan (PCI) adalah lapisan strategis, bukan penjadwalan harian

FHWA menempatkan *pavement management* sebagai proses memilih **strategi penanganan dan
program investasi** memakai data kondisi per segmen
(<https://www.fhwa.dot.gov/infrastructure/asstmgmt/pmprimer.pdf>). Panduan serupa untuk
pemerintah daerah menekankan inventaris ruas + data kondisi + prioritisasi program
(<https://www.intrans.iastate.edu/wp-content/uploads/2018/03/misra_rms_2000.pdf>).

Implikasi penting: **PCI tidak boleh dipakai untuk menentukan pekerjaan hari ini.**
PCI memilih *ruas* yang masuk program; jadwal harian memilih *pekerjaan* yang dieksekusi
minggu ini berdasarkan SLA dan kapasitas.

---

## 4. Tiga opsi implementasi

| Opsi | Inti | Pro | Kontra |
|---|---|---|---|
| **A. Pertahankan "jadwal harian wajib"** (status quo, ditambal) | Inspeksi hanya bisa lewat shift patroli | Perubahan paling kecil, sesuai kebiasaan petugas | Pekerjaan reaktif tetap tertahan; tabel `survey_tasks` tetap memikul 3 peran; bug sejenis akan muncul lagi |
| **B. Work order/backlog + planner harian** *(rekomendasi)* | Pekerjaan lahir mandiri (ada SLA), jadwal harian menjadi output kapasitas | Menutup masalah hari ini & besok; terukur (backlog, SLA, planned ratio); tetap sederhana untuk 1 kabupaten | Perlu 1 migrasi utama + ubah `queue()` agar tidak wajib jadwal; perlu command planner |
| **C. Optimasi penuh (VRP/ServiceNow-like)** | Penugasan otomatis lintas tim, rute optimal, re-optimasi harian | Efisiensi maksimum bila tim banyak (>10) & volume tinggi | Terlalu berat: data lokasi/durasi belum akurat, tidak ada devops untuk tuning; manfaat kecil pada ~3–5 tim |

---

## 5. Rancangan yang saya usulkan (opsi B)

### 5.1 Tiga lapisan, tiga tabel

```
Lapisan strategis     road_segments   (inventaris ruas + pci_score + riwayat kondisi)
                      ── dari sini keluar "kandidat program", bukan pekerjaan harian

Lapisan backlog       work_orders     (unit kerja: jenis, prioritas, SLA, lokasi, status)
                      ── lahir dari laporan warga, temuan patroli, atau program PCI
                      ── BOLEH belum punya jadwal (inilah backlog)

Lapisan operasional   field_visits    (rencana kunjungan tim per hari: tanggal, tim,
                      kecamatan, jam) ── hasil planner / dibuat supervisor
                      work_order_assignments (work order ↔ field visit, urutan, status)
```

Pemetaan ke kode sekarang:

| Sekarang | Menjadi |
|---|---|
| `survey_tasks` (3 peran) | dipecah: `road_segments` (inventaris) + `field_visits` (jadwal harian) |
| `survey_task_reports` | `work_orders` + `work_order_assignments` |
| `inspection_sessions` | tetap ada, tetapi **menempel pada field_visit**, bukan syarat pembuatan pekerjaan |
| `reports` | tetap; work order inspeksi menunjuk `report_id` (nullable untuk inspeksi temuan) |

### 5.2 Alur baru

1. **Laporan masuk** (warga/telegram/petugas) → triase AI → **work order inspeksi** dibuat
   dengan `priority` + `sla_due_at` (memakai kolom SLA yang sudah ada). Tidak butuh jadwal.
2. **Planner harian** (command, tiap 06:00):
   - ambil backlog `status=open` per kecamatan,
   - urutkan: SLA terdekat → prioritas → PCI terburuk → usia,
   - isi kapasitas tim per hari (mis. 4 inspeksi + 2 perbaikan/hari, dapat dikonfigurasi),
   - buat `field_visits` + assignment, kirim notifikasi (mekanisme reminder yang sudah ada).
3. **Petugas** melihat `field_visits` hari ini (bukan lagi "tugas yatim"), mulai kerja,
   kirim hasil. Sisa backlog yang tidak tertampung tetap terlihat oleh supervisor sebagai
   **daftar backlog + umur** (bukan tersembunyi).
4. **Supervisor** bisa menimpa hasil planner (tarik-lepas pekerjaan ke hari lain) dan
   melihat KPI: backlog, SLA terlanggar, planned vs reactive.
5. **Perbaikan**: work order `repair` memakai `estimasi_selesai_hari` yang sudah ada, dan
   masuk kapasitas harian tim perbaikan.

### 5.3 Perubahan teknis minimum (bertahap)

| Fase | Isi | Perkiraan |
|---|---|---|
| **F0** (sekarang) | Pertahankan perbaikan 30 Nov: tugas tanpa jadwal disembunyikan, `queue()` menolak tugas tanpa tanggal, sesi ditutup | selesai |
| **F1** | Migrasi `road_segments`; pindahkan baris `assignRoads` keluar dari `survey_tasks`; `assignRoads` berhenti menulis ke tabel jadwal | 1–2 hari |
| **F2** | Tabel `work_orders` + `work_order_assignments`; `queue()` dibuat **opsional jadwal** (work order tetap lahir, `assigned_at` null); UI supervisor: daftar backlog + "Jadwalkan ke hari ini" | 3–4 hari |
| **F3** | Command `plan:visits` (planner kapasitas, `--dry-run`), konfigurasi kapasitas per tim di `settings`; pengganti `patrol:generate-tasks` | 2–3 hari |
| **F4** | KPI dashboard: backlog (jumlah & umur), SLA compliance, planned vs reactive, pekerjaan/tim/hari | 1–2 hari |
| **F5** (opsional) | Urutan rute *nearest-neighbor* dalam satu hari (tanpa layanan eksternal, cukup lat/lng) | 1–2 hari |

F1–F3 bisa berjalan tanpa menghentikan operasi: `survey_tasks` tetap dipakai sampai
cutover, dengan view kompatibilitas.

### 5.4 KPI & ambang yang dipakai untuk menilai

| KPI | Definisi | Target awal (rujukan) |
|---|---|---|
| Backlog | work order `open` yang belum dijadwalkan ÷ kapasitas harian tim | ≤ 2–4 minggu setara kerja (Fiix) |
| Planned ratio | pekerjaan yang dijadwalkan ≥1 hari sebelumnya ÷ total | ≥ 60% (FSI/Enstoa, Task360) |
| SLA compliance | selesai sebelum `sla_due_at` | ≥ 90% untuk prioritas Tinggi |
| Usia backlog | median hari sejak work order dibuat | ≤ 7 hari (inspeksi), ≤ 30 hari (perbaikan) |
| Utilisasi harian | pekerjaan selesai ÷ kapasitas terjadwal | 70–90% (di atas itu backlog menipis, di bawah itu kapasitas menganggur) |

---

## 6. Yang **tidak** saya sarankan

1. **Mewajibkan jadwal untuk membuat pekerjaan** — sudah terbukti menahan pekerjaan reaktif
   dan memicu bug "tugas tanpa jadwal".
2. **Memakai PCI untuk menjadwalkan pekerjaan hari ini** — PCI adalah alat prioritisasi
   program (FHWA), bukan dispatch harian.
3. **Membangun optimasi rute/VRP sekarang** — ServiceNow sendiri menempatkannya di tangga
   paling atas; dengan tim sedikit, manfaatnya tidak sebanding.
4. **Menambah tabel keempat tanpa memisahkan peran `survey_tasks`** — masalahnya bukan
   jumlah tabel, tetapi satu tabel yang dipakai untuk tiga maksud.

---

## 7. Kesimpulan

- **Perlu jadwal harian?** Perlu, karena tim benar-benar keluar rumah setiap hari.
- **Perlu jadwal harian sebagai prasyarat?** Tidak — dan itulah kesalahan desain saat ini.
- **Implementasi paling efektif untuk skala Kab. Sidoarjo:** tambahkan **work order +
  backlog** sebagai tulang punggung, lalu jadwal harian dihasilkan **planner kapasitas**
  (batch per kecamatan, SLA-first), dengan supervisor bisa menimpa. Optimasi rute menyusul
  setelah data durasi/lokasi akurat.

Kalau Anda setuju, langkah pertama yang paling murah dan berdampak adalah **F1 + F2**
(memisahkan inventaris ruas dari jadwal, lalu membuat work order yang boleh belum
terjadwal), karena keduanya menghapus akar bug yang kita tambal hari ini.
