# Rencana: Status Jelas di Setiap Kartu + Filter Dropdown (Supervisor)

> **Lingkup:** `android-native/` saja (backend tidak perlu diubah).
> **Status:** Rencana — belum dieksekusi.

---

## 1. Masalah yang dilaporkan

1. Belum semua kartu di halaman supervisor menampilkan status yang jelas.
2. Filter status masih berupa deretan tombol chip yang memakan tempat dan harus digeser.
3. **"Selesai" belum ada sebagai filter**, padahal backend sudah mendukung `?status=selesai`.

---

## 2. Temuan audit (bukti di kode)

| Layar | Komponen kartu | Status sekarang |
|---|---|---|
| Beranda (`SupervisorDashboardScreen.kt`) | `ReportCard` | ✅ Ada, tetapi kecil: dot 6 dp + teks 12 sp (`ReportCard.kt:231-236`) |
| Antrean Review (`SupervisorReviewScreen.kt:257-390`) | `ReviewQueueRow` | ❌ **Tidak ada label status sama sekali** — hanya dot tenggat, chip PCI, badge sumber (W/T), dan dot AI |
| Review Hasil Inspeksi (`InspectionReviewScreen.kt:275-310`) | `InspectionReviewCard` | ⚠️ Chip **hardcoded** `"Menunggu Review"` — tidak mengikuti `result.reviewedAt` |
| Patroli (`PatrolListScreen.kt:307-315`) | Kartu jadwal | ✅ Badge "Aktif/Nonaktif" (biru-hijau/abu) |
| Sheet Antrean Inspeksi (`InspectionQueueSheet.kt:179-208`) | `CandidateRow` | ❌ Tanpa status (semua kandidat "Menunggu Review" — informasi sudah implisit) |
| Statistik (`SupervisorStatsScreen.kt`) | Kartu metrik, baris tim | — Tidak menampilkan status per item (tidak relevan) |
| Detail Laporan (`SupervisorDetailScreen.kt`) | Header | ✅ `TrackPill` + riwayat status |

### Filter yang ada sekarang

| Layar | Kontrol | Isi |
|---|---|---|
| Beranda | `StatusTab` (chip, baris bisa digeser) `SupervisorDashboardScreen.kt:241-251` | Perlu Review, Disetujui, Ditugaskan, Diperbaiki, Ditolak, Semua — **tanpa Selesai** |
| Antrean Review | `FilterChip` `SupervisorReviewScreen.kt:126-129` | Semua, Petugas, Warga, Telegram (filter **sumber**, bukan status) |
| Detail Laporan | `PriorityChip` + `ToggleChip` `SupervisorDetailScreen.kt:470,920` | Prioritas & tampilan gambar — **bukan** filter daftar |

### Backend (tidak perlu perubahan)

- `ReportController::index` menerima `?status=selesai` (dipetakan `_`→spasi lalu `LOWER(status::text)`).
- `SupervisorViewModel.selectTab()` (`:247-265`) memetakan kunci tab → nama status. `"selesai"` belum dipetakan.
- `SupervisorStatsDto` sudah punya `selesai` (`SupervisorModels.kt:25`) → angka untuk label dropdown tersedia.

---

## 3. Rencana Bagian A — Komponen status bersama

**Tujuan:** satu sumber label + warna, supaya tidak ada layar yang lupa menampilkan status.

### A1. Komponen baru `StatusBadge` (`ui/components/StatusPills.kt`)

```kotlin
@Composable
fun StatusBadge(
    status: String?,
    modifier: Modifier = Modifier,
    inspectionState: String? = null,   // opsional: "· sedang diperiksa"
    ukuran: StatusBadgeSize = StatusBadgeSize.NORMAL, // NORMAL / KECIL
)
```

Perilaku:
- Teks memakai **`displayStatus(status)`** sehingga `Ditinjau` tampil sebagai "Menunggu Review" (sama dengan web dan `ReportCard` sekarang).
- Warna memakai satu fungsi baru `statusPillColors(status): Triple<Color, Color, Color>` (bg, fg, border) yang **diturunkan dari `statusDotColor(status)`** agar dot dan pill tidak pernah berbeda warna:

| Status | bg | fg/border |
|---|---|---|
| Menunggu Review / Ditinjau | `#FEF3C7` | `#92400E` |
| Disetujui | `#EFF6FF` | `#2563EB` |
| Ditugaskan | `#EEF2FF` | `#4F46E5` |
| Sedang Diperbaiki | `#FFF7ED` | `#C2410C` |
| **Selesai** | `#F0FDF4` | `#047857` |
| Ditolak | `#FEF2F2` | `#B91C1C` |
| Diedit / lainnya | `#F8FAFC` | `#475569` |

- `ukuran = KECIL` → 10 sp untuk baris padat (antrean review), `NORMAL` → 12 sp.
- Aksesibilitas: `Modifier.semantics { contentDescription = "Status: $label" }`, kontras teks ≥ 4.5:1 (semua pasangan di atas lolos).

### A2. Pemasangan

| Berkas | Perubahan |
|---|---|
| `ui/components/report/ReportCard.kt` | Ganti `dot + displayStatus()` menjadi `StatusBadge` (dipakai 7 call-site: petugas, warga, supervisor → otomatis seragam) |
| `feature/supervisor/SupervisorReviewScreen.kt` | Tambah `StatusBadge` di `ReviewQueueRow`, tepat di bawah nama jalan atau sebaris kode laporan |
| `feature/supervisor/InspectionReviewScreen.kt` | Chip hardcoded diganti `StatusBadge(if (result.reviewedAt == null) "Menunggu Review" else "Selesai")` |
| `feature/supervisor/PatrolListScreen.kt` | Badge "Aktif/Nonaktif" memakai `StatusBadge` (varian kecil) agar bahasa visual sama |
| `feature/supervisor/InspectionQueueSheet.kt` | *(opsional, lihat §7)* |

---

## 4. Rencana Bagian B — Filter menjadi dropdown

### B1. Komponen baru `FilterDropdown` (`ui/components/FilterDropdown.kt`)

```kotlin
data class FilterOption(val key: String, val label: String, val count: Int? = null)

@Composable
fun FilterDropdown(
    judul: String,                 // mis. "Status"
    opsi: List<FilterOption>,
    terpilih: String,
    onPilih: (String) -> Unit,
    modifier: Modifier = Modifier,
)
```

Perilaku:
- Tampilan tertutup: satu tombol lebar penuh berisi `"Status: Perlu Review (12)"` + ikon panah bawah.
- Terbuka: `DropdownMenu` dengan daftar opsi, tanda centang pada opsi aktif, angka di kanan.
- Target sentuh ≥ 44 dp; `role = Role.Button`; `contentDescription` menyebut judul + nilai aktif.
- **Ditempatkan sebagai `item` di LazyColumn** (bukan di dalam kartu) agar menu tidak terpotong oleh klip kartu.

### B2. Pemasangan

| Layar | Sebelum | Sesudah |
|---|---|---|
| Beranda supervisor | 6 `StatusTab` dalam baris bisa digeser | 1 `FilterDropdown(judul = "Status")` dengan opsi: Perlu Review (n), Disetujui (n), Ditugaskan (n), Diperbaiki (n), **Selesai (n)**, Ditolak (n), Semua |
| Antrean Review | 4 `FilterChip` sumber | 1 `FilterDropdown(judul = "Sumber")`: Semua sumber, Petugas, Warga, Telegram |

`StatusTab` dan `FilterChip` dihapus setelah tidak dipakai (dijaga oleh tes agar tidak ada duplikat komponen).

---

## 5. Rencana Bagian C — Filter "Selesai"

1. `SupervisorViewModel.selectTab()`: tambah `"selesai" -> "Selesai"`, dan `sortBy` untuk `selesai` = `""` (urut default terbaru).
2. Dropdown Beranda menampilkan opsi **Selesai (n)** dengan `n = stats?.selesai`.
3. Kartu pada hasil filter menampilkan `StatusBadge("Selesai")` berwarna hijau — jadi jelas bukan laporan "Diperbaiki" yang masih berjalan.
4. Label chip/tab lama "Diperbaiki" tetap ada (statusnya beda: `Sedang Diperbaiki`).

---

## 6. Perubahan berkas (perkiraan)

| Berkas | Jenis |
|---|---|
| `ui/components/StatusPills.kt` | + `StatusBadge`, + `statusPillColors` |
| `ui/components/FilterDropdown.kt` | **baru** |
| `ui/components/report/ReportCard.kt` | pakai `StatusBadge` |
| `feature/supervisor/SupervisorDashboardScreen.kt` | chip → dropdown, hapus `StatusTab` |
| `feature/supervisor/SupervisorReviewScreen.kt` | `ReviewQueueRow` + status, chip sumber → dropdown, hapus `FilterChip` |
| `feature/supervisor/SupervisorViewModel.kt` | pemetaan `"selesai"` |
| `feature/supervisor/InspectionReviewScreen.kt` | status dinamis |
| `feature/supervisor/PatrolListScreen.kt` | badge → `StatusBadge` |
| Tes baru | `StatusBadgeTest`, `FilterDropdownSelesaiTest`, `SupervisorStatusCoverageTest` |

---

## 7. Yang TIDAK diubah (dan alasannya)

- `PriorityChip` & `ToggleChip` di **Detail Laporan** — itu kontrol tampilan (prioritas penanganan, lihat gambar AI/asli), bukan filter daftar. Mengubahnya jadi dropdown akan menambah satu ketukan untuk hal yang sering dipakai.
- Chip **hari/kecamatan** di kartu Patroli — itu data jadwal, bukan filter.
- **`CandidateRow`** di sheet antrean inspeksi — semua baris berstatus sama ("Menunggu Review"); menambah pill di tiap baris hanya menambah derau. *Alternatif bila diinginkan:* satu label di header sheet ("Kandidat: laporan berstatus Menunggu Review").
- Halaman **Statistik** — tidak menampilkan status per item.

---

## 8. Rencana tes

| Tes | Isi |
|---|---|
| `StatusBadgeTest` | `displayStatus` dipakai (Ditinjau → "Menunggu Review"); semua status punya pasangan warna; `contentDescription` menyebut status |
| `SupervisorStatusCoverageTest` | Setiap komponen kartu supervisor (`ReviewQueueRow`, `InspectionReviewCard`, kartu patroli) memuat `StatusBadge`; `InspectionReviewCard` tidak lagi hardcode `"Menunggu Review"` |
| `FilterDropdownSelesaiTest` | Opsi "Selesai" ada di daftar; memilihnya memanggil `selectTab("selesai")`; `selectTab` memetakan ke `filterStatus = "Selesai"` |
| `SupervisorFilterDropdownTest` | `DashboardScreen` tidak lagi memakai `StatusTab`; `ReviewScreen` tidak lagi memakai `FilterChip` (satu implementasi filter saja) |

Verifikasi: `./gradlew testDebugUnitTest`, `assembleDebug`, `lintDebug` (target: tetap 0 error), lalu uji manual di perangkat.

---

## 9. Risiko & mitigasi

| Risiko | Mitigasi |
|---|---|
| `ReportCard` dipakai 7 tempat (petugas/warga/supervisor) → perubahan tampilan global | Satu komponen, variansi hanya ukuran; uji semua status; tinjau manual di tab warga & petugas sebelum commit |
| `DropdownMenu` terpotong bila berada di dalam kartu | Ditempatkan di `item` header LazyColumn, anchor di `Box` lebar penuh |
| Dropdown menambah satu ketukan dibanding chip | Kompensasi: label aktif selalu terlihat + angka di opsi, dan daftar jadi jauh lebih ringkas di layar 360 dp |
| Status ganda (label laporan vs label inspeksi) membingungkan | `StatusBadge` menampilkan status laporan; label inspeksi tetap terpisah dan **menggantikan** status hanya pada kartu yang sudah punya tugas inspeksi — aturan yang sudah berlaku di `ReportCard`, tidak diubah |

---

## 10. Urutan eksekusi usulan

1. `statusPillColors` + `StatusBadge` + tes.
2. Pasang di `ReportCard`, `ReviewQueueRow`, `InspectionReviewCard`, kartu patroli + tes cakupan.
3. `FilterDropdown` + tes, ganti chip di Beranda (termasuk opsi **Selesai**) dan Antrean Review.
4. `selectTab("selesai")` + tes.
5. Build + unit test + lint, lalu laporan hasil.

### Keputusan yang masih menunggu persetujuan Anda

1. **`ReportCard` global** (semua role) atau pill hanya untuk layar supervisor? — *Rekomendasi: global*, agar bahasa visual satu.
2. **Filter sumber di Antrean Review** ikut diubah menjadi dropdown? — *Rekomendasi: ya*, konsisten dengan permintaan "dropdown saja".
3. **Status di baris kandidat antrean inspeksi** ditambahkan? — *Rekomendasi: tidak* (semua sama), cukup keterangan di header sheet.

---

## 11. CROSSCHECK (verifikasi ke kode sebelum eksekusi)

### 11.1 Yang terbukti benar

| Klaim | Bukti |
|---|---|
| `ReviewQueueRow` tanpa label status | `SupervisorReviewScreen.kt:257-390` hanya dot tenggat, chip PCI, badge sumber W/T, dot AI |
| `InspectionReviewCard` hardcoded | `InspectionReviewScreen.kt:296-305` teks tetap "Menunggu Review" |
| Kartu patroli punya badge sendiri | `PatrolListScreen.kt:307-315` (Aktif/Nonaktif), `PatrolDetailScreen.kt:175` (InfoStat) |
| `selectTab` belum kenal "selesai" | `SupervisorViewModel.kt:250-257` hanya 5 status |
| `stats.selesai` tersedia | `SupervisorModels.kt:25`; backend `Report::STATUS_VALUES` memuat `Selesai` |
| Backend menerima `status=selesai` | `ReportController.php:833-841` memetakan `_`→spasi lalu `LOWER(status::text)` |
| Kartu "Perlu Review" bisa diketuk | `DashboardReviewCtaTest` mengunci `selectTab("menunggu")` — tetap berlaku setelah chip diganti dropdown (tes tidak mengunci `StatusTab`) |
| Chip filter berada di item header LazyColumn | `SupervisorReviewScreen.kt:104-132` → aman untuk dropdown |

### 11.2 Koreksi penting terhadap rencana

| # | Rencana semula | Koreksi |
|---|---|---|
| 1 | **Buat** komponen `StatusBadge` baru di `ui/components/StatusPills.kt` | **Sudah ada** `feature/home/components/StatusBadge.kt` (port `StatusBadge.tsx`) dengan `BadgeVariant` + `normalizeVariant()` + label `Ditinjau`/`Diedit` → "Menunggu Review". Komponen baru = duplikasi. **Perluas yang ada**: tambah varian `DISETUJUI`, `DITUGASKAN`, `AKTIF`, `NONAKTIF`, parameter `ukuran` (12/10 sp), dan parameter `variantOverride` |
| 2 | Warna pill usulan dari `statusDotColor` | `BadgeVariant.SELESAI` sekarang **putih di `#10B981` = 2,54:1 → gagal WCAG AA**. Ganti ke `#047857` di `#F0FDF4` (5,24:1) atau putih di `#047857` (5,48:1). Semua pasangan lain sudah diukur: MENUNGGU 6,37 · DIPROSES 8,01 · DITOLAK 4,70 · usul DITOLAK 5,91 · usul DISETUJUI 4,75 · usul DITUGASKAN 5,62 · usul DIPERBAIKI 4,88 |
| 3 | `InspectionReviewCard`: status dinamis dari `reviewedAt` | **Tidak berlaku.** `GET /inspection-results/pending` memfilter `where('result','submitted')` (`NativeInspectionController.php:611`), jadi `reviewedAt` **selalu null** di layar itu. Label "Menunggu Review" memang benar; yang perlu hanya diganti ke `StatusBadge` agar gayanya seragam |
| 4 | `normalizeVariant` cukup untuk semua status | Tidak: `"Disetujui"` dan `"Hasil AI"` jatuh ke varian `MENUNGGU` (amber, salah makna); `"aktif"` juga jatuh ke `MENUNGGU` (bukan hijau). Karena itu varian tambahan + `variantOverride` wajib |
| 5 | Dropdown butuh `ExposedDropdownMenuBox` | Tidak perlu API eksperimental: pola `DropdownMenu`/`DropdownMenuItem` **sudah dipakai** di `feature/lapor/components/KecamatanDropdown.kt:77` dan `ui/map/ReportMapScreen.kt`. Ikuti pola itu (dan catatan di `KecamatanDropdown`: jangan pakai LazyColumn di dalam DropdownMenu) |
| 6 | `ReportCard` 7 call-site | Benar: `DashboardScreen`, `Tabs`, `WargaRiwayatScreen`, `WargaDashboardScreen`, `SupervisorDashboardScreen` (7 pemanggilan). Pergantian hanya di cabang `else` (saat tidak ada label inspeksi) — label inspeksi tetap **menggantikan** status |
| 7 | "Selesai" cukup ditambah di `selectTab` | Perlu juga memastikan `sortBy` kosong (`""`) agar `sort_by` tidak dikirim → backend memakai `created_at desc` (`ReportController.php:912-920`) |

### 11.3 Rencana eksekusi yang direvisi

1. Perluas `feature/home/components/StatusBadge.kt`: varian + `ukuran` + `variantOverride`, perbaiki kontras `SELESAI`, tambah tes warna/kontras.
2. Pasang di `ReportCard` (cabang tanpa label inspeksi), `ReviewQueueRow`, `InspectionReviewCard` (teks tetap "Menunggu Review"), kartu patroli (`AKTIF`/`NONAKTIF`).
3. `FilterDropdown` mengikuti pola `KecamatanDropdown` (DropdownMenu), dipakai di Beranda (termasuk **Selesai**) dan Antrean Review (filter sumber).
4. `selectTab("selesai")` → `filterStatus = "Selesai"`, `sortBy = ""`.
5. Tes: perluasan `StatusBadge`, cakupan status tiap kartu supervisor, opsi "Selesai" pada dropdown, dan tidak ada chip lama (`StatusTab`/`FilterChip`) yang tertinggal.

---

## 12. HASIL EKSEKUSI (revisi sesuai crosscheck §11)

| Langkah | Hasil |
|---|---|
| Perluas komponen pill | `StatusBadge.kt` (bukan komponen baru): varian `DISETUJUI`, `DITUGASKAN`, `AKTIF`, `NONAKTIF`; `BadgeSize` (NORMAL 12 sp / KECIL 10 sp); `variantOverride`; `contentDescription` status. Kontras `SELESAI` diperbaiki dari **2,54:1** → **5,24:1**; `DITOLAK` → 5,91:1; `DIPROSES` → 4,88:1. `normalizeVariant` diurutkan ulang sehingga "Sedang Diperbaiki" tidak lagi terbaca sebagai severity "Rusak Sedang", dan "nonaktif" dicek sebelum "aktif" |
| Pasang di kartu | `ReportCard` (cabang tanpa label inspeksi), `ReviewQueueRow` (sebelumnya tanpa status), `InspectionReviewCard` (chip hardcoded → pill, teks tetap "Menunggu Review" karena endpoint hanya memuat `submitted`), kartu jadwal patroli (Aktif/Nonaktif) |
| Filter dropdown | `ui/components/FilterDropdown.kt` baru (pola `DropdownMenu` seperti `KecamatanDropdown`, tinggi tombol 44 dp, tanpa `LazyColumn`); dipakai di dashboard (**7 opsi termasuk Selesai**) dan antrean review (filter sumber). `StatusTab` dan `FilterChip` lama dihapus |
| Filter "Selesai" | `SupervisorViewModel.selectTab("selesai")` → `filterStatus = "Selesai"`, `sortBy = ""` (backend: `created_at desc`) |
| Tes | `StatusBadgeKontrasTest` (7) + `SupervisorStatusFilterTest` (7) |

Verifikasi: **200 tes Android / 0 gagal** (dari 186), `assembleDebug` sukses, `lintDebug` **0 error / 117 warning** (turun 1 setelah import tak terpakai dibersihkan).

Belum diverifikasi: tampilan nyata di perangkat (tidak ada perangkat terpasang) — lebar dropdown pada 360 dp, keterbacaan pill 10 sp, dan perilaku menu saat daftar panjang.
