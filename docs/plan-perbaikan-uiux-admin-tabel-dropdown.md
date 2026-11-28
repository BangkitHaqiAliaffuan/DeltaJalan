# Rencana Perbaikan UI/UX Panel Admin — Tabel & Menu Aksi

- **Tanggal:** 29 November 2026
- **Lingkup utama:** `Frontend-stable/src/routes/admin/`, `Frontend-stable/src/components/jk/AdminLayout.tsx`
- **Status:** Sudah dieksekusi (P0 + P1; lihat §7). Perubahan ada di working tree, belum di-commit.
- **Acuan desain:** `Frontend-stable/design.md` (Civic Precision), WCAG 2.1 AA
- **Dokumen terkait:** `docs/plan-perbaikan-uiux-admin.md` (Fase 1–3 sudah dieksekusi di commit `62b94a7`; dokumen ini adalah lapisan berikutnya)

---

## 1. Keputusan yang Sudah Disepakati

1. **“Hamburger” yang dimaksud = opsi A**: tombol tiga titik (`more_vert` / ⋮) di kolom **Aksi** tabel laporan, bukan tombol ☰ sidebar dan bukan bell notifikasi.
2. **Pendekatan = komponen bersama.** Tidak menambal per halaman dengan pola berbeda; semua tabel admin memakai shell/state/pagination yang sama, dan menu aksi memakai satu komponen `RowActionMenu`.
3. **Judul halaman = rekomendasi di dokumen ini** (lihat §4): satu `<h1>` yang terlihat per breakpoint, tanpa judul dobel.

### Di luar lingkup dokumen ini (dicatat, tidak dieksekusi)

| Temuan | Alasan ditunda |
|---|---|
| Drawer sidebar (scroll lock, Escape, `inert`, kontras `white/40`) | Bukan “hamburger” yang dimaksud; perlu sesi terpisah |
| Dropdown `NotificationBell` terpotong di viewport ≤360px | Bukan menu tabel; sesi terpisah |
| `ModalBase` memberi `aria-hidden="true"` pada wrapper dialog | **Kritis untuk a11y**, tetapi menyentuh semua modal; direkomendasikan jadi P0 terpisah |
| Filter “Tim Satgas” mengirim `uptd_id` berisi ID tim | Butuh perubahan backend (`ReportController`) dan persetujuan |
| Kartu bersarang & tooltip grafik di dashboard | Polish dashboard, bukan tabel |
| Unifikasi tiga warna biru (`#1A4F8A` / `#1e40af` / `#2563EB`) | Perlu keputusan desain menyeluruh |

---

## 2. Akar Masalah

### 2.1 Menu aksi tabel terpotong

**Bukti kode** — `Frontend-stable/src/routes/admin/reports.tsx`:

```
:304   <div className="relative">
:310     <div className="overflow-x-auto">
:407       <td className="py-3 px-4 text-right relative">
:428         <div className="absolute right-2 top-10 z-50 w-44 ...">
```

**Mekanisme CSS:** `overflow-x-auto` hanya menyetel `overflow-x: auto`. Sesuai spesifikasi CSS Overflow, bila satu sumbu bukan `visible`, maka `overflow-y: visible` dihitung menjadi `auto`. Wrapper tabel **memotong** menu absolut di dalamnya.

**Hitungan kasus data sedikit:**

| Elemen | Perkiraan tinggi |
|---|---|
| `<thead>` | 44px |
| 1 baris `<tbody>` | 44px |
| Tinggi wrapper | **≈88px** |
| Posisi menu (`top-10`) | 40px dari atas `<td>` |
| Tinggi menu | ≈130px |
| Ujung bawah menu | ≈172px |
| **Terpotong** | **≈84px** |

Dengan banyak baris pun, menu pada **baris terakhir** selalu kena potong. Dengan 1–2 baris, semua baris adalah “baris terakhir”.

**Bug interaksi tambahan:**

1. **Klik ⋮ lagi tidak menutup menu.** Listener `mousedown` global menutup menu karena trigger berada di luar `menuRef`; event `click` berikutnya membaca state `null` lalu membuka ulang menu (berkedip tutup–buka).
2. **Tidak menutup saat scroll/resize**, sehingga menu bisa tertinggal dan terpotong.
3. **Tanpa keyboard/a11y**: tidak ada `aria-haspopup`, `aria-expanded`, `role="menu"`, `Escape`, panah atas/bawah, maupun focus return.
4. `menuRef` tunggal untuk menu yang sedang terbuka; rawan salah target saat baris berubah karena `refetchInterval: 30_000`.

### 2.2 Tabel saat data sedikit

| # | Masalah | Bukti | Dampak |
|---|---|---|---|
| 1 | Pagination selalu tampil walau 1 baris | `users.tsx:279-302` | Tombol mati + “1 / 1” terlihat seperti bug |
| 2 | Aturan footer tidak konsisten | `users.tsx:279` (selalu), `reports.tsx:475` (`>20`), `activity.tsx:207` (`>30`) | Halaman terasa berbeda-beda |
| 3 | Empty state hanya teks di `<td>` | `reports.tsx:345-350`, `users.tsx:198-203`, `pci.tsx:160-165` | Kartu tabel terlihat “menggantung” |
| 4 | Empty vs “tidak ada hasil filter” tidak dibedakan | `users.tsx:201`, `reports.tsx:348` | Admin tidak tahu harus menghapus filter |
| 5 | Loading/error masih teks polos | `reports.tsx:312-314`, `teams.tsx:149-151`, `activity.tsx:169-171` | Layout shift dan tidak ada tombol retry |
| 6 | Tidak ada lebar minimum kolom | `reports.tsx:317`, `users.tsx:184`, `teams.tsx:164`, `pci.tsx:148,213` | Di mobile kolom memipih & teks membungkus, bukan scroll |
| 7 | Lebar kolom berubah saat jumlah baris berubah (`table-auto`) | semua tabel | Layout shift saat data datang |
| 8 | Header tabel tidak seragam | `reports.tsx:319` (`#F8FAFC`, normal case) vs `dashboard.tsx:664` (`#F1F5F9`, uppercase) | Tidak sesuai `design.md §6.7` |
| 9 | Tombol aksi hanya ≈30px | `reports.tsx:412,421`, `users.tsx:244-266`, `teams.tsx:193-201` | Di bawah target sentuh 44px |
| 10 | Gradient hint scroll selalu tampil | `reports.tsx:306-309` | Menyesatkan saat tabel muat |
| 11 | Bulk bar berpotensi overflow di 360px | `reports.tsx:273-303` | Tombol terpotong/terlipat |
| 12 | Seleksi lintas halaman/filter tidak dibersihkan | `reports.tsx:58,141-156` | Aksi massal mengenai baris yang tidak terlihat |
| 13 | Filter role user tidak punya `warga` | `users.tsx:148-151` | Warga tidak bisa difilter |
| 14 | Tanggal ISO mentah `2026-11-29` | `reports.tsx:405`, `pci.tsx:260` | Tidak konsisten dengan halaman lain |
| 15 | Badge severity/status diduplikasi | `reports.tsx:19-31` vs `lib/format.ts:68-103` | Gaya badge berbeda antar halaman |
| 16 | `th` tanpa `scope`, tabel tanpa `aria-label`, select tanpa label | `reports.tsx:228-271`, `users.tsx:140-152` | A11y lemah |

### 2.3 Judul halaman dobel

Tujuh dari delapan halaman merender `<h1>` yang sama dengan judul di sticky header:

| Halaman | Judul header (`PAGE_TITLES`) | Judul halaman |
|---|---|---|
| `users.tsx:114` | Manajemen User | Manajemen User |
| `teams.tsx:117` | Tim Satgas | Kelola Tim Satgas |
| `reports.tsx:203` | Semua Laporan | Semua Laporan |
| `pci.tsx:92` | PCI Dashboard | PCI Dashboard |
| `export.tsx:141` | Export Laporan | Export Laporan |
| `activity.tsx:100` | Aktivitas Sistem | Aktivitas Sistem |
| `config.tsx:99` | Pengaturan Sistem | Pengaturan Sistem |

Akibatnya di desktop terlihat dua judul bertumpuk (18px lalu 24px), dan ada dua `<h1>` di DOM.

---

## 3. Arsitektur Komponen Bersama

Semua komponen baru ditempatkan di `Frontend-stable/src/components/jk/admin/` (subfolder, mengikuti pola `components/jk/report-card/`).

```
src/components/jk/admin/
├── adminNav.ts             # PAGE_TITLES + ADMIN_MENU (dipindah dari AdminLayout)
├── AdminPageHeader.tsx     # header halaman: judul (desktop) + deskripsi + aksi
├── RowActionMenu.tsx       # menu aksi baris (portal, flip, keyboard, aria)
├── TableShell.tsx          # kartu + toolbar + scroll area + hint + footer slot
├── TableStates.tsx         # TableSkeletonRows, TableEmptyRow, TableErrorRow
├── TablePagination.tsx     # footer jumlah + navigasi halaman
└── tableStyles.ts          # kelas th/td bersama
```

### 3.1 `RowActionMenu.tsx`

**API:**

```tsx
export type RowActionTone = "default" | "danger";

export interface RowActionItem {
  key: string;
  label: string;
  icon: string;
  tone?: RowActionTone;
  disabled?: boolean;
  onSelect: () => void;
}

export interface RowActionMenuProps {
  /** aria-label tombol trigger, mis. "Aksi laporan LP-2026-001" */
  label: string;
  items: RowActionItem[];
  /** default "end" (rata kanan trigger) */
  align?: "start" | "end";
  /** default 176px */
  width?: number;
}
```

**Perilaku:**

- Trigger `<button>` minimal 36×36px (disarankan 40×40px), `aria-haspopup="menu"`, `aria-expanded`, `aria-controls`, `aria-label`.
- Render menu lewat `Portal` (`components/jk/Portal.tsx`) dengan `position: fixed` dan `z-index: 9999` (setara `ModalBase`).
- Posisi dihitung dari `getBoundingClientRect()` trigger:
  - **Vertikal:** default bawah (`rect.bottom + 4`). Jika `rect.bottom + menuHeight + 8 > innerHeight` dan `rect.top - menuHeight - 8 >= 8`, flip ke atas. Jika keduanya tidak cukup, buka ke bawah dengan `maxHeight` + scroll internal.
  - **Horizontal:** rata kanan trigger (`left = rect.right - width`), lalu clamp `8 ≤ left ≤ innerWidth - width - 8`.
- Ukur tinggi menu setelah render (`useLayoutEffect`) dengan `visibility: hidden` pada frame pertama agar tidak berkedip; sediakan estimasi awal `items.length * 40 + 8`.
- **Tutup saat:** klik/pointerdown di luar trigger & menu, `Escape`, `scroll` (capture, passive), `resize`, item dipilih, dan route berubah.
- **Fokus:** saat buka fokus ke item pertama yang enabled; `ArrowDown`/`ArrowUp`/`Home`/`End`; `Enter`/`Space` memilih; `Tab` menutup; saat tutup kembalikan fokus ke trigger.
- **Peran ARIA:** `role="menu"` pada container, `role="menuitem"` pada item, `aria-disabled` untuk item nonaktif.
- Item minimal 40px tinggi, ikon 18px, tone `danger` memakai `text-[#E11D48]` + hover `bg-[#FFF1F2]`; pemisah (`<hr>`) sebelum grup danger bila ada.
- Tidak merender apa pun saat `items.length === 0`.

**Alasan portal:** menyelesaikan clipping `overflow-x-auto`, mengikuti scroll tabel, dan memungkinkan flip/clamp di viewport kecil.

### 3.2 `TableShell.tsx`

**API:**

```tsx
export interface TableShellProps {
  /** aria-label untuk <table>, mis. "Daftar laporan" */
  label: string;
  toolbar?: React.ReactNode;
  footer?: React.ReactNode;
  /** true saat refetch/filter berubah; menampilkan indikator halus */
  isFetching?: boolean;
  /** lebar minimum tabel, mis. 860 */
  minWidth?: number;
  children: React.ReactNode; // <thead> + <tbody>
}
```

**Isi:**

- Kartu: `bg-white rounded-xl border border-[#E2E8F0]`.
- `toolbar` di atas dengan `p-4 border-b`.
- Scroll area `relative` + `overflow-x-auto`; gradien kanan **hanya** muncul bila `scrollWidth > clientWidth + 1` dan belum di ujung kanan (dihitung lewat ref + `onScroll` + `ResizeObserver`).
- `<table aria-label={label} className="w-full text-body-sm font-body-sm" style={{ minWidth }}>`.
- `aria-busy={isFetching}` pada wrapper; saat `isFetching` dan sudah ada data, beri `opacity-60 transition-opacity` pada tabel (bukan skeleton) agar data lama tetap terbaca.
- `footer` di bawah dengan `border-t`.

### 3.3 `TableStates.tsx`

```tsx
export function TableSkeletonRows({ cols, rows = 5 }: { cols: number; rows?: number });
export function TableEmptyRow({
  colSpan, icon, title, description, action,
}: {
  colSpan: number;
  icon?: string;
  title: string;
  description?: string;
  action?: { label: string; onClick: () => void };
});
export function TableErrorRow({
  colSpan, onRetry, title?, description?,
}: {
  colSpan: number;
  onRetry: () => void;
  title?: string;
  description?: string;
});
```

- Semua dirender sebagai `<tr><td colSpan={colSpan} className="p-0">…</td></tr>` agar `<thead>` tetap terlihat (tidak ada layout shift).
- `TableSkeletonRows` memakai `SkeletonTableRow` yang sudah ada (`components/jk/Skeleton.tsx:62`).
- `TableEmptyRow` / `TableErrorRow` memakai `EmptyState` (`components/jk/EmptyState.tsx`). Tambahkan prop aditif `compact?: boolean` pada `EmptyState` (`py-10` vs `py-16`) agar tinggi state di dalam tabel tidak berlebihan.

### 3.4 `TablePagination.tsx`

```tsx
export interface TablePaginationProps {
  page: number;
  lastPage: number;
  total: number;
  from: number;
  to: number;
  onPageChange: (page: number) => void;
  /** "laporan" | "pengguna" | "aktivitas" */
  itemLabel: string;
}
```

**Aturan render:**

| Kondisi | Footer |
|---|---|
| `total === 0` | Tidak dirender |
| `total > 0` | Teks “Menampilkan {from}–{to} dari {total} {itemLabel}” |
| `lastPage <= 1` | Teks saja, tanpa tombol navigasi |
| `lastPage > 1` | Teks + tombol Sebelumnya/Selanjutnya |

- Tombol minimal 40px tinggi, `aria-label="Halaman sebelumnya"` / `"Halaman berikutnya"`, `disabled` sesuai batas.
- Teks jumlah memakai `aria-live="polite"` agar perubahan hasil filter diumumkan.

### 3.5 `AdminPageHeader.tsx`

```tsx
export function AdminPageHeader({
  description,
  actions,
}: {
  description?: string;
  actions?: React.ReactNode;
});
```

- Judul **diambil otomatis** dari `PAGE_TITLES` berdasarkan `useLocation().pathname` (fallback “Admin”), sehingga tidak ada duplikasi string di setiap halaman.
- Merender `<h1 className="hidden md:block …">` + deskripsi (`mt-1`) + slot aksi.
- Container: `mb-6 flex flex-wrap items-start justify-between gap-3`; slot aksi `shrink-0`.
- Halaman yang memakai: users, teams, reports, pci, export, activity, config. Dashboard tetap memakai hero greeting.

### 3.6 `tableStyles.ts`

Ekspor konstanta kelas agar semua tabel seragam:

```ts
export const TH = "py-3 px-4 font-semibold text-[#475569] uppercase text-label-sm tracking-wider";
export const TH_LEFT = `text-left ${TH}`;
export const TH_RIGHT = `text-right ${TH}`;
export const TH_CENTER = `text-center ${TH}`;
export const TD = "py-3 px-4 align-middle";
export const TD_NOWRAP = `${TD} whitespace-nowrap`;
export const TABLE_HEAD_ROW = "border-b border-[#E2E8F0] bg-[#F1F5F9]";
```

> Catatan: Tailwind memindai `src` lewat `@source "../src"` di `styles.css`, jadi kelas di file `.ts` tetap terdeteksi. Verifikasi di hasil build.

---

## 4. Keputusan Judul Halaman (Rekomendasi)

**Aturan:** satu `<h1>` yang terlihat per breakpoint.

| Breakpoint | App bar (`AdminLayout`) | Halaman (`AdminPageHeader`) |
|---|---|---|
| Mobile (<768px) | `<h1>` judul halaman (terlihat) | `<h1>` disembunyikan; deskripsi tetap tampil |
| Desktop (≥768px) | Breadcrumb `Admin / Judul` (terlihat); `<h1>` disembunyikan | `<h1>` 24px (terlihat) |

**Implementasi:**

- `AdminLayout.tsx:193-195` → `<h1 className="md:hidden …">`.
- `AdminPageHeader` → `<h1 className="hidden md:block …">`.
- `PAGE_TITLES` dan `ADMIN_MENU` dipindah ke `adminNav.ts` dan diimpor oleh `AdminLayout` + `AdminPageHeader`.
- Judul halaman disamakan dengan judul navigasi; untuk tim, gunakan “Tim Satgas” (bukan “Kelola Tim Satgas”) agar konsisten dengan sidebar dan app bar.

**Hasil:**

- Tidak ada lagi dua judul bertumpuk.
- Hierarki desktop tetap kuat (24px) dan mobile memakai app bar yang sticky (18px).
- Hanya satu `<h1>` yang masuk accessibility tree pada setiap breakpoint (`display: none` menghapus yang lain).
- Dashboard: app bar `<h1>` hilang di desktop, tetapi breadcrumb “Admin / Dashboard” + hero greeting tetap memberi konteks; di mobile app bar menampilkan “Dashboard”.

**Alternatif yang ditolak:** menghapus `<h1>` halaman dan hanya mengandalkan app bar 18px — hierarki visual desktop melemah.

---

## 5. Perubahan per Halaman

### 5.1 `reports.tsx` (prioritas tertinggi)

- Hapus state `actionMenuReportId`, `menuRef`, dan `useEffect` click-outside.
- Ganti tombol ⋮ + menu absolut dengan `<RowActionMenu>`:
  - Item: **Edit**, **Ubah Status**, **Hapus** (danger). Tombol “Lihat Detail” tetap sebagai ikon tautan langsung di sebelahnya.
- Bungkus tabel dengan `<TableShell label="Daftar laporan" minWidth={860} …>`.
- State:
  - loading → `TableSkeletonRows cols={9} rows={5}`;
  - error → `TableErrorRow colSpan={9} onRetry={reportsQuery.refetch}`;
  - kosong tanpa filter → `TableEmptyRow` “Belum ada laporan”;
  - kosong dengan filter → `TableEmptyRow` “Tidak ada hasil” + aksi “Reset filter”.
- Footer → `<TablePagination itemLabel="laporan" …>` (bukan `total > 20`).
- Kolom: `scope="col"`, `min-w`, `whitespace-nowrap` untuk Kode/PCI/Status/Tanggal/Aksi; Ruas Jalan `min-w-[180px]` boleh membungkus.
- Tanggal → `formatDate(r.created_at, { short: true })`.
- Badge → `severityBadgeStyle` / `statusBadgeStyle` dari `lib/format.ts`.
- Seleksi: reset `selectedIds` saat `page`/`search`/`statusFilter`/`uptdFilter`/`pciFilter` berubah; select-all memakai `indeterminate`; bulk bar `flex-wrap` + tombol `shrink-0`.
- Bulk approve/tolak: cek `res.ok`; tampilkan toast sukses/gagal (sonner sudah dipakai); pertahankan seleksi bila gagal.
- Filter: `aria-label`, tinggi `h-10 md:h-9`; perbaikan param Tim Satgas dicatat sebagai butuh backend (lihat §10).

### 5.2 `users.tsx`

- Ganti header manual dengan `<AdminPageHeader description="Kelola akun pengguna sistem" />`.
- Bungkus dengan `TableShell` + `TableStates`.
- Footer → `TablePagination itemLabel="pengguna"`; sembunyikan saat error/0.
- Empty state membedakan “Belum ada pengguna” vs “Tidak ada hasil” + reset filter.
- Filter role: tambah `warga`; `aria-label="Filter role"`.
- Tombol aksi: naikkan hit area ke 40px, tambah `aria-label` kontekstual (mis. “Nonaktifkan akun Budi”).
- Tambah varian badge `warga` di `ROLE_VARIANTS`.
- Skeleton tetap dipertahankan; error state tetap `EmptyState` + retry.

### 5.3 `teams.tsx`

- `<AdminPageHeader description="Atur tim satgas dan anggota">` + aksi “Buat Tim Baru” (slot `actions`, `flex-wrap`).
- `TableShell` + `TableStates`; empty state tetap menampilkan `<thead>` (tidak mengganti seluruh tabel).
- `minWidth={560}`, `scope="col"`, `aria-label` pada tombol edit/hapus.
- Search input `aria-label="Cari nama tim"`.

### 5.4 `pci.tsx`

- `<AdminPageHeader description="Indeks Kondisi Jalan (PCI) Kab. Sidoarjo" />`.
- Dua tabel memakai `TableShell` + state:
  - per kecamatan: `minWidth={640}`, `colSpan={6}`;
  - laporan kritis: `minWidth={820}`, `colSpan={7}`.
- Tambah error state untuk `overviewQuery` dan `kritisQuery` (sekarang tidak ada).
- Tanggal → `formatDate(r.created_at, { short: true })`.
- Tombol “Tinjau Laporan” minimal 40px.

### 5.5 `activity.tsx`

- `<AdminPageHeader description="Riwayat semua aktivitas pengguna dalam sistem" />`.
- Ini daftar, bukan tabel: gunakan `EmptyState` untuk kosong/error + skeleton baris (5 item) saat loading.
- Footer → `TablePagination itemLabel="aktivitas"` (komponen yang sama, meski dipakai di luar tabel).
- Filter tanggal tetap; tambah `aria-label` pada input.

### 5.6 `dashboard.tsx`

- Samakan header tabel “Kinerja Tim Satgas” dengan `TABLE_HEAD_ROW` + `TH_*`.
- `minWidth={480}` untuk tabel tim.
- (Kartu bersarang & tooltip grafik tetap di luar lingkup.)

### 5.7 `AdminLayout.tsx`

- Pindahkan `PAGE_TITLES` + `ADMIN_MENU` ke `adminNav.ts`.
- App bar `<h1>` → `md:hidden`.
- (Scroll lock/Escape/`inert` drawer tetap di luar lingkup.)

---

## 6. Spesifikasi State Tabel

### 6.1 Matriks state

| Kondisi | Tampilan |
|---|---|
| `isPending` (muat pertama) | `<thead>` + `TableSkeletonRows` 5 baris; `aria-busy="true"`; toolbar tetap |
| `isError` | `<thead>` + `TableErrorRow` + tombol “Coba Lagi”; toolbar tetap |
| `isFetching` (refetch/filter) | Baris lama tetap; `opacity-60` + indikator halus; `aria-busy="true"` |
| `total === 0`, tanpa filter | `TableEmptyRow` + ilustrasi + deskripsi |
| `total === 0`, ada filter/search | `TableEmptyRow` ikon `search_off`, “Tidak ada hasil”, aksi “Reset filter” |
| `rows.length === 0` tetapi `total > 0` | `TableEmptyRow` “Halaman ini kosong” + aksi “Ke halaman 1” |
| `rows.length > 0` | Baris normal |

### 6.2 Lebar minimum & kolom

| Tabel | `minWidth` | Kolom `whitespace-nowrap` |
|---|---|---|
| Laporan | 860px | Kode, PCI, Status, Tanggal, Aksi |
| Pengguna | 720px | Role, Status, Aksi |
| Tim Satgas | 560px | Anggota, Aksi |
| PCI per kecamatan | 640px | Rata-rata PCI, Min, Max, Total, Kritis |
| PCI kritis | 820px | Kode, PCI, Status, Tanggal, Aksi |
| Dashboard tim | 480px | Total, Diproses, Selesai |

- Gunakan `table-auto` + `minWidth` + lebar eksplisit pada kolom kunci; hindari `table-fixed` tanpa `<colgroup>`.
- `align-middle` pada semua `td`; tinggi baris konsisten.
- Di mobile, `px-4` boleh turun menjadi `px-3` untuk tabel lebar.

### 6.3 Target sentuh & a11y

- Tombol ikon: minimal 40×40px (idealnya 44×44px), `aria-label` kontekstual.
- `th` wajib `scope="col"`.
- `<table aria-label="…">`.
- `select` filter wajib `aria-label`.
- Checkbox select-all: `aria-label="Pilih semua laporan di halaman ini"` + state `indeterminate`.
- Fokus terlihat: `focus-visible:ring-2 focus-visible:ring-[#1A4F8A] focus-visible:ring-offset-2` pada tombol/tautan ikon.
- `aria-busy` pada wrapper tabel saat loading/refetch.
- `EmptyState` sudah `role="status"`.

---

## 7. Fase Eksekusi

### P0 — Bug yang terlihat langsung

- [x] Buat `RowActionMenu.tsx` (portal, flip, clamp, keyboard, aria, close on scroll/resize/Escape).
- [x] Ganti menu aksi `reports.tsx` dengan `RowActionMenu`; hapus state/ref lama; perbaiki bug toggle.
- [x] Buat `adminNav.ts`, `AdminPageHeader.tsx`; terapkan aturan judul (§4) di `AdminLayout` + 7 halaman.
- [x] Buat `TableShell.tsx`, `TableStates.tsx`, `TablePagination.tsx`, `tableStyles.ts`.
- [x] Terapkan shell/state/pagination di `reports.tsx` dan `users.tsx`.

### P1 — Tabel saat data sedikit

- [x] Terapkan shell/state/pagination di `teams.tsx`, `pci.tsx`, `activity.tsx`, `dashboard.tsx`.
- [x] `minWidth` + `whitespace-nowrap` + `scope="col"` di semua tabel.
- [x] Empty vs no-result + aksi “Reset filter”.
- [x] Footer konsisten (hilang saat `total === 0`; navigasi hanya bila `lastPage > 1`).
- [x] Target sentuh 40px + `aria-label` pada semua tombol ikon.
- [x] Gradient hint hanya saat benar-benar overflow.
- [x] Bulk bar `flex-wrap`; reset seleksi saat filter/halaman berubah; `indeterminate`; feedback gagal.
- [x] Tanggal → `formatDate`; badge → helper bersama.
- [x] Filter role `warga`; `aria-label` pada filter.

### P2 — Polish

- [x] Samakan header tabel dengan `design.md §6.7`.
- [ ] Migrasi sisa `text-[Npx]` di berkas admin yang disentuh.
- [x] `Icon` aktif sidebar: ganti `filled` → `fill` (temuan lama; opsional bila menyentuh `AdminLayout`).
- [x] Rapikan spasi/jarak halaman yang terdampak.

> **Catatan eksekusi:** komponen bersama ada di `Frontend-stable/src/components/jk/admin/`. Verifikasi: `npx eslint` (0 error), `npm run build` (lulus), `npx tsc --noEmit` (tidak ada error baru; error lama tetap). Migrasi `text-[Npx]` sengaja ditunda agar perubahan tetap fokus.

---

## 8. Verifikasi

### 8.1 Perintah

```bash
cd Frontend-stable
npx eslint src/routes/admin src/components/jk/AdminLayout.tsx src/components/jk/admin
npm run build
npx tsc --noEmit
```

- Target ESLint: **0 error** di berkas yang disentuh (baseline admin saat ini 0).
- `npm run build` harus exit 0.
- `npx tsc --noEmit`: tidak menambah error baru (3 error lama: prop `filled` pada `Icon`, cast Capacitor di `export.tsx`, tipe query self-reference).

### 8.2 Matriks uji manual

| Skenario | Langkah | Ekspektasi |
|---|---|---|
| Dropdown baris terakhir | Tabel 1 baris → klik ⋮ | Menu tampil penuh; jika ruang bawah kurang, flip ke atas |
| Toggle menu | Klik ⋮ → klik ⋮ lagi | Menu tertutup (tidak berkedip buka lagi) |
| Klik luar / Escape | Buka menu → klik area lain / tekan Escape | Menu tertutup, fokus kembali ke trigger |
| Scroll | Buka menu → scroll halaman/tabel | Menu tertutup (tidak tertinggal) |
| Keyboard | Tab ke ⋮ → Enter → panah/Enter/Escape | Navigasi dan pemilihan berfungsi |
| Viewport 360px | Buka menu di kolom Aksi paling kanan | Menu tidak keluar layar (clamp) |
| Data kosong | Filter tanpa hasil | Empty state + “Reset filter” |
| Data 1 baris | Buka halaman users/reports | Footer tidak menampilkan “1 / 1” dengan tombol mati |
| Error | DevTools offline → muat ulang | Error state + “Coba Lagi” |
| Refetch | Ubah filter | Baris lama meredup + indikator; hasil baru muncul |
| Judul | Desktop & mobile | Hanya satu judul terlihat per breakpoint |
| Zoom 200% | Perbesar halaman | Tidak ada teks/tombol terpotong |

### 8.3 Definition of Done

1. Tidak ada menu aksi yang terpotong pada data 0/1/2/20/21+ baris di viewport 360–1440px.
2. Menu aksi bisa dibuka/ditutup dengan mouse, sentuh, dan keyboard; fokus kembali ke trigger.
3. Semua tabel memakai `TableShell` + `TableStates` + `TablePagination`; tidak ada teks “Memuat data…” / “Tidak ada …” polos yang tersisa di halaman admin.
4. Footer pagination konsisten dan tidak menampilkan kontrol mati saat data sedikit.
5. Hanya satu `<h1>` terlihat per breakpoint; tidak ada judul dobel.
6. `npm run build` lulus; ESLint 0 error di berkas yang disentuh; tidak ada error TypeScript baru.
7. `design.md §6.7` terpenuhi untuk header tabel (background `#F1F5F9`, label uppercase, `scope="col"`).

---

## 9. Risiko & Mitigasi

| Risiko | Mitigasi |
|---|---|
| Menu `position: fixed` salah posisi saat keyboard mobile muncul | Tutup menu pada `resize`/`scroll`; hitung ulang dari `getBoundingClientRect` setiap buka |
| Menu terpotong oleh stacking context lain | Render lewat `Portal` + `z-index: 9999` (setara `ModalBase`) |
| Kelas Tailwind di `tableStyles.ts` tidak terdeteksi | `styles.css` memakai `@source "../src"`; verifikasi kelas di hasil `npm run build` |
| `TableShell` membuat nested scroll yang mengganggu | Jangan set `max-height` pada scroll area; biarkan halaman yang scroll; menu memakai portal |
| Perubahan pagination memengaruhi ekspektasi API | Backend `UserController::index` dan `ReportController::index` sudah mengirim `total`/`page`/`last_page`; tidak ada perubahan API |
| Menghapus `<h1>` halaman memengaruhi SEO | Halaman admin `ssr: false`; tidak ada kebutuhan SEO |
| `EmptyState` berubah untuk halaman lain | Tambah prop `compact` bersifat aditif (default tetap `py-16`) |
| Refactor besar sekaligus | Kerjakan P0 per halaman (reports → users), verifikasi build tiap langkah |

---

## 10. Rekomendasi Lanjutan (Perlu Sesi/Keputusan Terpisah)

1. **`ModalBase` `aria-hidden`** — `ModalBase.tsx:21` menaruh `aria-hidden="true"` pada wrapper yang membungkus dialog, sehingga seluruh dialog hilang dari accessibility tree. Perbaikan: hapus `aria-hidden` dari wrapper, tambah `aria-labelledby`/`aria-describedby`, `Escape`, focus trap, dan focus return. **Prioritas tinggi.**
2. **Drawer sidebar** — scroll lock, `Escape`, `inert`/`visibility` saat tertutup, `aria-expanded`/`aria-controls`, kontras `white/40` → `white/70`, `safe-area-inset-bottom`.
3. **`NotificationBell`** — lebar `min(20rem, 100vw-2rem)`, tinggi `min(20rem, 100dvh-7rem)`, posisi `fixed` di mobile.
4. **Filter Tim Satgas** — frontend mengirim `uptd_id` berisi ID tim; backend memfilter `Team::where('uptd_id', …)` (`ReportController.php:859-862`). Opsi “Belum Assign” (`value="0"`) juga mengembalikan kosong. Perlu param `team_id` + `belum_assign=1` (atau pakai `upr_id` yang sudah memfilter `assigned_team_id`).
5. **Dashboard** — pisahkan kartu PCI yang bersarang (`dashboard.tsx:540-544`), tambah nilai/tooltip grafik untuk perangkat sentuh.
6. **Konsistensi warna** — putuskan apakah `#1e40af` (sidebar/hero) dipertahankan sebagai tone terpisah atau disamakan ke `--primary #1A4F8A`.
