# Rencana Implementasi Simple Captcha (Pelaporan Warga & Inspeksi Petugas)

Dokumen ini merangkum rencana implementasi **Simple Captcha mandiri (Opsi A: Math Visual PNG)** untuk menggantikan Google reCAPTCHA v3 pada alur pelaporan warga dan menambahkan proteksi yang sama pada alur inspeksi lapangan petugas.

---

## 1. Keputusan Desain yang Disepakati

1. **Bentuk Captcha (Opsi A — Math Visual PNG):**
   - Soal aritmetika sederhana (`a + b = ?` atau `a - b = ?`, hasil positif) yang dirender di backend menjadi gambar PNG Base64 (`image/png`).
   - Generator PNG memakai bitmap font 5×7 + `gzcompress()` (`zlib` standar PHP) di `App\Support\MathCaptchaPng`, sehingga **tidak bergantung pada `ext-gd`** (berjalan identik di Docker produksi, host lokal, dan CI) dan **tidak memerlukan `coil-svg`** di Android Native.
   - Soal tidak pernah dikirim sebagai teks mentah di JSON, sementara pengguna di lapangan cukup mengetik 1–2 digit angka dengan keyboard numerik.

2. **Cakupan Endpoint:**
   - **Warga membuat laporan:**
     - `POST /api/public/reports` (`WargaReportController::storePublic`)
     - `POST /api/warga/reports` (`WargaReportController::store`)
     - *(Webhook Telegram `POST /telegram/webhook` tetap dikecualikan.)*
   - **Petugas menginspeksi laporan:**
     - `POST /api/inspection-tasks/{assignment}/submit` (`NativeInspectionController::submit`)
     - `POST /api/inspection-sessions/{session}/discovered-reports` (`NativeInspectionController::discovered`)
     - *(Tombol "Mulai Inspeksi" `/start` dan aksi perbaikan `/mulai`, `/progress`, `/complete` tidak diberi captcha.)*

3. **Antrean Offline Android (`OutboxRepository` & `WorkManager`):**
   - Menambahkan status `STATUS_WAITING_CAPTCHA = "waiting_captcha"` di `QueuedSubmission` dan `QueuePolicy.isCaptchaError()` untuk kode `CAPTCHA_REQUIRED`, `CAPTCHA_INVALID`, `CAPTCHA_EXPIRED`, `CAPTCHA_ATTEMPTS_EXCEEDED`.
   - Item yang disimpan saat offline atau gagal karena captcha kedaluwarsa saat background sync tidak menghabiskan `MAX_ATTEMPTS = 8`, melainkan menunggu pengguna menyelesaikan captcha singkat di layar **Antrean Kirim** (`QueueScreen`).

---

## 2. Arsitektur Backend (`backend_POSTGRESQL/`)

- **Konfigurasi:** `config/captcha.php` (`enabled`, `ttl_seconds` = 300, `max_attempts` = 3, `purposes` = `['warga_report', 'inspection_submit']`).
- **Service:** `App\Services\SimpleCaptchaService`
  - Challenge disimpan di Cache (`captcha:<sha256(token)>`), jawaban di-hash HMAC-SHA256 `APP_KEY`, dibandingkan dengan `hash_equals()`.
  - Verifikasi dilindungi `Cache::lock()` dan langsung dihapus setelah valid (single-use).
  - Terikat ke `purpose` dan `owner_id` (jika dipanggil oleh user terautentikasi).
- **Endpoint Challenge:** `GET /api/captcha/challenge?purpose=...` (`CaptchaController::challenge`, `throttle:30,1`).
- **Urutan Idempotency:** Pengecekan `idempotency_key` yang sudah tersimpan dijalankan **sebelum** verifikasi captcha agar retry jaringan tidak ditolak `CAPTCHA_EXPIRED`.
- **Error Codes (`App\Support\ApiError`):** `CAPTCHA_REQUIRED`, `CAPTCHA_INVALID`, `CAPTCHA_EXPIRED`, `CAPTCHA_ATTEMPTS_EXCEEDED` (HTTP 422).

---

## 3. Rencana Web Frontend (`Frontend-stable/`)

- Tambah `src/lib/captcha.ts` (`fetchCaptchaChallenge`) dan komponen `src/components/jk/SimpleCaptchaField.tsx` (gambar PNG, tombol muat ulang via `Icon.tsx`, input numerik, auto-refresh saat gagal submit).
- Integrasikan ke `src/routes/lapor.tsx` (`POST /api/public/reports`) dan `src/routes/warga/lapor.tsx` (`POST /api/warga/reports`).
- Hapus `src/lib/recaptcha.ts` dan CSS `.grecaptcha-badge` dari `src/styles.css` serta kedua halaman lapor.

---

## 4. Rencana Android Native (`android-native/`)

- **Network & Data:**
  - Tambah `GET captcha/challenge` di `ApiService.kt` + DTO di `Models.kt`.
  - Tambah `core/data/CaptchaRepository.kt`.
  - Tambah `captcha_token` & `captcha_answer` di `WargaRepository.submit`, `InspectionRepository.submitResult`, `InspectionRepository.createDiscoveredReport`, serta teruskan `errorCode` pada `InspectionRepository`.
- **UI:**
  - Tambah `ui/components/SimpleCaptchaCard.kt` (decode Base64 PNG ke `ImageBitmap`, input numerik, tombol muat ulang).
  - Integrasikan ke `WargaLaporScreen.kt` + `WargaLaporViewModel.kt`, serta `InspectionResultScreen.kt` (form hasil inspeksi & temuan lapangan) + `InspectionResultViewModel.kt`.
- **Offline Outbox:**
  - Perbarui `QueuedSubmission.kt`, `QueuePolicy.kt`, `ReportUploadWorker.kt`, `InspectionUploadWorker.kt`, `QueueViewModel.kt`, dan `QueueScreen.kt` untuk mendukung `STATUS_WAITING_CAPTCHA` beserta dialog verifikasi & kirim ulang.

---

## 5. Rencana Pengujian & Verifikasi

1. **Backend:** `tests/Feature/SimpleCaptchaTest.php` + pembaruan `tests/Feature/NativeInspectionWorkflowTest.php`, jalankan `composer run test` dan `php vendor/bin/pint --test`.
2. **Web:** `npm run lint`, `npx tsc --noEmit`, `npm run build`.
3. **Android Native:** `./gradlew testDebugUnitTest` dan `./gradlew assembleDebug`.
