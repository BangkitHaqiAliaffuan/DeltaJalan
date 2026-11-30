# Analisis: Reset Password Warga via Kode Email

**Status:** SELESAI DIEKSEKUSI (30 Nov 2026, Android saja)
**Tanggal:** 30 Nov 2026
**Pertanyaan:** Apakah sistem siap membuat fitur reset password warga dengan kode lewat email terdaftar?

## 1. Kesimpulan

**Siap dibangun, belum siap dipakai.** Infrastruktur intinya sudah ada (±80% bisa dipakai ulang): penyimpanan challenge di Cache, OTP 6 digit ber-HMAC, pembatas percobaan, mailer + template, pencabutan token Sanctum, dan konvensi `error_code`.

Yang **belum ada sama sekali**: endpoint reset, template email reset, pembatas kirim per-email, UI masuk di web & Android, dan kebijakan untuk akun non-email.

Satu **prasyarat operasional** di luar kode: `MAIL_MAILER` produksi. Saat ini repo hanya menetapkan `log` sebagai default; kalau produksi masih `log`, kode reset akan "terkirim" tanpa email — kegagalan senyap yang sudah dicegat untuk registrasi (`AuthController::sendOtpOrFail`), jadi pola itu harus dipakai ulang.

## 2. Yang sudah tersedia (bisa dipakai ulang)

| Komponen | Bukti | Relevansi |
|---|---|---|
| `users.email` unik + `email_verified_at` | `0001_01_01_000000_create_users_table.php:16,18` | Lookup & syarat akun sah |
| `users.password` NOT NULL | idem `:19` | Semua akun punya hash (warga Google diisi saat onboarding) |
| Akun diblokir | `users.banned_at` (`2026_07_23_084723`), dicek login `AuthController:114-120` | Reset harus menolak akun banned |
| Pola OTP: token 64 char, kode HMAC-SHA256, `hash_equals`, TTL, attempts, cooldown, max sends | `app/Services/RegistrationOtpService.php` | Bisa ditiru 1:1 untuk reset |
| Angka kebijakan terpusat | `config/registration.php` (15 menit, 6 digit, 5 percobaan, cooldown 60 s, 3 kirim) | Tinggal bikin `config/password_reset.php` |
| Mailer inline + guard produksi | `AuthController::sendOtpOrFail():290-307` (`MAIL_NOT_CONFIGURED` 503) | Hindari "reset sukses" palsu |
| Mailable + template | `app/Mail/OtpVerificationMail.php`, `resources/views/emails/otp-verification.blade.php` | Satu-satunya template; perlu satu lagi untuk reset |
| Throttle per identitas | `LoginThrottleService` (5 gagal/15 menit) + `throttle:10,1` di rute | Pola untuk membatasi verifikasi kode |
| Cabut semua sesi | `SanctumTokenService::revokeAllAndIssue():65-67` (`tokens()->delete()`) | Wajib setelah reset berhasil |
| Bentuk error seragam | `App\Support\ApiError` (`{success:false,message,error_code}`) | Konsistensi klien |
| Pola UI OTP 2 langkah | Web `routes/daftar.tsx`, Android `feature/auth/OtpScreen.kt` | Reset bisa mengikuti layar yang sama |
| Tabel `password_reset_tokens` | migrasi default Laravel | **Tidak perlu dipakai** — Cache lebih konsisten dengan OTP registrasi |

## 3. Gap yang harus ditutup

| # | Gap | Dampak bila tidak ditutup |
|---|---|---|
| G1 | Tidak ada endpoint apa pun: `grep password routes/api.php` → kosong | Fitur tidak bisa dipanggil |
| G2 | Tidak ada UI masuk: web `masuk.tsx` hanya email+password (tanpa "Lupa password"), Android `LoginScreen.kt` juga | Pengguna tidak punya jalan masuk |
| G3 | Tidak ada mailable/template reset (hanya `emails/otp-verification.blade.php`) | Email reset memakai subjek pendaftaran → membingungkan |
| G4 | Tidak ada batas kirim **per email** (rute hanya `throttle:10,1` per IP) | Email bombing: 1 email bisa dikirimi kode berkali-kali lewat banyak IP |
| G5 | Reset belum mencabut token | Penyerang yang memegang sesi tetap punya akses walau korban mengganti password |
| G6 | Akun **Telegram** memakai email sintetis `telegram_{chatId}@telegram.jalankita.lokal` (`TelegramService.php:496`) — tidak akan pernah menerima email | Bila tidak difilter: kirim email ke domain lokal → gagal kirim / bot mencoba reset yang mustahil |
| G7 | Kebijakan role belum ditetapkan | Endpoint bisa dipakai petugas/supervisor/admin bila tidak dibatasi |
| G8 | Anti-enumerasi belum dirancang | Respons "email tidak terdaftar" membocorkan akun warga |
| G9 | Tidak ada audit log reset | Insiden "akun diambil alih" tidak bisa ditelusuri |
| G10 | Prasyarat produksi: `MAIL_MAILER=smtp` belum terbukti (SSH produksi belum diizinkan) | Kode tidak terkirim, pengguna buntu |

Catatan pembeda akun:

| Jenis akun warga | Email nyata | Password | Bisa reset email? |
|---|---|---|---|
| Daftar manual (OTP) | ✅ | ✅ dipilih sendiri | ✅ |
| Google (`/auth/google/complete`) | ✅ | ✅ diisi saat onboarding | ✅ (boleh juga tetap login Google) |
| Telegram | ❌ sintetis, `email_verified_at` NULL | ✅ acak 32 char | ❌ arahkan ke admin |

## 4. Keputusan produk yang dibutuhkan

1. **Cakupan role:** hanya `warga`, atau semua role? (rekomendasi: `warga` saja; petugas/supervisor/admin direset admin)
2. **Akun Telegram:** kirim ke admin, atau sediakan alur reset lewat bot?
3. **Akun Google:** setelah reset boleh login dengan password, atau tetap "login via Google" saja (password diabaikan)?
4. **Sesi setelah reset:** cabut **semua** token (semua perangkat logout) — rekomendasi — atau hanya token lain?
5. **Angka kebijakan:** TTL 15 menit, 5 percobaan, cooldown 60 s, maksimal 5 kirim/email/jam — sama seperti registrasi?

## 5. Rancangan yang disarankan (bila disetujui)

### 5.1 Endpoint (semua `throttle:10,1`)

| Endpoint | Body | Balasan |
|---|---|---|
| `POST /api/auth/password/forgot` | `{email}` | Selalu `200 {success:true, message:"Jika email terdaftar, kode telah dikirim."}` — **tanpa** membocorkan keberadaan akun. Panggilan ulang berfungsi sebagai kirim ulang (kena cooldown 60 s). |
| `POST /api/auth/password/reset` | `{email, code, password, password_confirmation}` | `200 {success:true, message:"Kata sandi diperbarui. Silakan masuk ulang."}` |

Tidak ada endpoint `resend` terpisah: `forgot` yang dipanggil ulang sudah berperan sebagai kirim ulang, sehingga permukaan API tetap kecil.

### 5.2 Penyimpanan challenge (Cache, bukan tabel)

```
key    : password_reset:<sha256(mb_strtolower(email))>
payload: {user_id, code_hash (HMAC APP_KEY), attempts, last_sent_at, sends}
TTL    : 15 menit   | attempts maks 5 | cooldown 60 s | maks 5 kirim/jam/email
```

Alasan key berbasis email (bukan token seperti registrasi): email adalah satu-satunya identitas yang dimiliki warga, dan klien hanya perlu mengirim `email + code` — tidak ada token yang bisa bocor lewat URL.

### 5.3 Alur aman

1. `forgot`: normalisasi email (`LOWER`), cari user `role=warga`, `banned_at IS NULL`, `email_verified_at IS NOT NULL`, email **bukan** `%@telegram.jalankita.lokal`. Bila tidak lolos → tetap `200` generik dan **jangan** simpan challenge.
2. Kirim kode inline (`Mail::to()->send()`), dengan guard `MAIL_NOT_CONFIGURED` di produksi (pakai ulang pola `sendOtpOrFail`).
3. `reset`: bandingkan HMAC dengan `hash_equals`; salah → `422 RESET_INVALID` (attempts++, habis → `429 RESET_ATTEMPTS_EXCEEDED`), kedaluwarsa → `422 RESET_EXPIRED`.
4. Sukses: `forceFill(['password' => Hash::make($password)])` (cast `hashed` idempoten), `tokens()->delete()`, hapus challenge, `Log::info` audit (`user_id`, ip, user-agent), `LoginThrottleService::clear(email)`.
5. Kode **single-use** (challenge dihapus setelah sukses), tidak mengubah `email_verified_at`.

### 5.4 Klien

- **Web** `routes/lupa-password.tsx`: langkah 1 email → langkah 2 kode + password baru + konfirmasi (meniru `daftar.tsx`, tanpa token di URL), lalu arahkan ke `/masuk`.
- **Android** `feature/auth/ForgotPasswordScreen.kt` + 2 method di `ApiService`/`AuthViewModel`; tautan "Lupa kata sandi?" di `LoginScreen`.
- Pesan galat wajib memakai `error_code`, bukan teks (konsisten dengan `OTP_*`).

## 6. Perkiraan pekerjaan

| Bagian | Isi | Estimasi |
|---|---|---|
| Backend | `config/password_reset.php`, `PasswordResetService`, `ResetPasswordMail` + blade, 2-3 rute & controller, guard mail, audit log | 0,5-1 hari |
| Tes backend | Unit: HMAC, attempts, cooldown, filter Telegram/banned, pencabutan token; Feature: enumerasi & status | 0,5 hari |
| Web | Halaman 2 langkah + tautan di login | 0,5 hari |
| Android | Layar + ViewModel + 2 endpoint, tes unit | 0,5 hari |
| **Total** | | **±2 hari kerja** + QA |

## 7. Kriteria siap-rilis (checklist)

- [ ] `MAIL_MAILER=smtp` aktif di produksi & satu email uji benar-benar sampai (bukan hanya `storage/logs`)
- [ ] `forgot` untuk email **tidak** terdaftar membalas 200 generik dan tidak mengirim apa pun
- [ ] Email Telegram & akun banned tidak pernah dikirimi kode
- [ ] Kode salah 5× → `429 RESET_ATTEMPTS_EXCEEDED` dan challenge hilang
- [ ] Reset sukses → semua token lama `401` (uji dengan dua perangkat)
- [ ] Kode kedaluwarsa 15 menit ditolak `RESET_EXPIRED`
- [ ] Batas kirim per email tercapai → `429 RESET_SEND_LIMIT` tanpa memblokir pengguna lain
- [ ] Setelah reset, login password baru berhasil dan password lama gagal
- [ ] Audit log mencatat waktu, IP, dan user yang direset
- [ ] Dokumentasi: `AGENTS.md` (bagian auth) + `docs/akun-testing.md` (cara uji) diperbarui

## 8. Risiko utama

| Risiko | Mitigasi |
|---|---|
| Email tidak sampai (prod masih `log`) | Guard `MAIL_NOT_CONFIGURED` + checklist go-live |
| Enumerasi akun | Respons generik 200; verifikasi selalu "kode salah" bila challenge tak ada |
| Email bombing | Cooldown 60 s + maks kirim/jam/email + `throttle:10,1` |
| Pengambilalihan akun lewat sesi lama | `tokens()->delete()` setelah reset |
| Domain email sintetis | Filter `@telegram.jalankita.lokal` + `email_verified_at` wajib |
| Password lemah | Validasi `min:8` + `confirmed` (samakan dengan registrasi) |

---

## 9. Crosscheck rencana (30 Nov 2026)

Keputusan pemilik produk yang sudah final:
1. **Hanya role `warga`.**
2. Akun Telegram **diabaikan** (tidak dipakai).
3. Akun Google **boleh** login dengan password setelah reset.
4. Setelah reset: **cabut semua token**.
5. Angka kebijakan mengikuti rekomendasi (TTL 15 menit, 5 percobaan, cooldown 60 s, maks 5 kirim/jam/email).
6. Cakupan klien: **Android native saja** (web tidak dikerjakan).

### 9.1 Asumsi rencana yang terbukti benar

| Asumsi | Bukti |
|---|---|
| Challenge bisa disimpan di Cache | `.env.example:40` `CACHE_STORE=database`; tabel `cache` ada (`0001_01_01_000001_create_cache_table.php`) |
| Cast `password` aman untuk update | `User::casts()` memuat `'password' => 'hashed'` (Laravel 13) — tidak double-hash |
| Sanctum bisa dicabut | `User` memakai `HasApiTokens`; tabel `personal_access_tokens` ada (`2026_05_20_023242`) |
| Email tersimpan huruf kecil | `AuthController:187` `mb_strtolower($validated['email'])` |
| Akun sah punya `email_verified_at` | `WargaRegistrationService:95` (manual & Google); Telegram NULL → otomatis tersaring |
| Rute publik tanpa middleware peran | `routes/api.php:64-78` (`throttle:10,1`) — endpoint reset ikut pola ini |
| Helper error seragam | `App\Support\ApiError`; template mail `resources/views/emails/otp-verification.blade.php` (79 baris, CSS inline) |

### 9.2 Koreksi rencana setelah crosscheck

| # | Rencana awal | Koreksi |
|---|---|---|
| K1 | Endpoint `resend` terpisah | Dihapus. `forgot` dipanggil ulang = kirim ulang, dibatasi cooldown 60 s |
| K2 | Cooldown hanya untuk email terdaftar | **Salah**: bila begitu, `429` vs `200` membocorkan akun. Cooldown & counter **dihitung untuk semua email**; email tetap hanya dikirim bila akun lolos filter |
| K3 | Anti-enumerasi cukup "selalu 200" | Ditambah: respons **tidak** memuat `reset_token`/`needs_verification` — klien selalu lanjut ke langkah 2 tanpa informasi tambahan |
| K4 | Klien hanya perlu 2 endpoint | Perlu juga: `AuthRepository::apiErrorMessage()` (`:267-291`) ditambah pemetaan `RESET_INVALID`, `RESET_EXPIRED`, `RESET_ATTEMPTS_EXCEEDED`, `RESET_COOLDOWN`, `RESET_SEND_LIMIT`, `MAIL_NOT_CONFIGURED` |
| K5 | `cache:clear` tidak disinggung | Challenge reset **hilang** bila `cache:clear` dijalankan (sama seperti OTP registrasi) — catat di dokumentasi operasional |
| K6 | Titik integrasi Android belum spesifik | Lihat 9.3 |
| K7 | Tidak ada syarat `email_verified_at` di UI | Akun tanpa `email_verified_at` tidak menerima kode; Android harus menampilkan pesan generik yang sama (bukan "akun tidak ditemukan") |

### 9.3 Titik integrasi Android (tepat)

| Berkas | Perubahan |
|---|---|
| `core/network/ApiService.kt` | `@POST("auth/password/forgot")`, `@POST("auth/password/reset")` |
| `core/network/Models.kt` | `ForgotPasswordRequest`, `PasswordResetRequest`, `ForgotPasswordResponse`, `PasswordResetResponse` (pola `RegisterResponse`) |
| `core/data/AuthRepository.kt` | `forgotPassword(email)`, `resetPassword(...)`; tambah kode `RESET_*` di `apiErrorMessage()` |
| `feature/auth/AuthViewModel.kt` | state `forgotStage`/`forgotEmail`/`forgotCode`/`forgotPassword`/`forgotPasswordConfirm`/`forgotBusy`/`forgotError`/`forgotInfo`/`forgotCooldown` (meniru ticker OTP `:351-357`) |
| `feature/auth/ForgotPasswordScreen.kt` | Layar baru 2 langkah memakai `BrandTextField` & `BrandPrimaryButton` |
| `feature/auth/LoginScreen.kt` | Tautan "Lupa kata sandi?" → `onNavigateForgot` |
| `MainActivity.kt` | `AuthScreen.FORGOT_PASSWORD` di enum `:229`, cabang `when` `:253-259`, `BackHandler` `:248` diperluas |
| `app/src/test/.../feature/auth/ForgotPasswordTest.kt` | Tes gaya source-text: field 6 digit, tombol kirim ulang menghormati cooldown, pesan galat memakai `error_code` |

### 9.4 Berkas backend yang akan dibuat/diubah

- **Baru**: `config/password_reset.php`, `app/Services/PasswordResetService.php`, `app/Mail/ResetPasswordMail.php`, `resources/views/emails/password-reset.blade.php`, `app/Http/Controllers/PasswordResetController.php`, `tests/Unit/PasswordResetGuardsTest.php`
- **Diubah**: `routes/api.php` (2 rute), `.env.example` (`PASSWORD_RESET_*`), `AGENTS.md` bagian auth

### 9.5 Kesimpulan crosscheck

Rencana **layak dieksekusi** setelah 7 koreksi di atas. Tidak ada blocker teknis: cache, mailer, Sanctum, dan pola OTP semuanya tersedia; satu-satunya prasyarat operasional tetap `MAIL_MAILER=smtp` di produksi.

---

## 10. Catatan eksekusi (30 Nov 2026)

**Backend (selesai)**
- `config/password_reset.php` — `otp_ttl_minutes`, `otp_length`, `otp_max_attempts`, `cooldown_seconds`, `max_sends_per_hour` (+ `PASSWORD_RESET_*` di `.env.example`).
- `app/Services/PasswordResetService.php` — normalisasi email, filter warga/terverifikasi/bukan-banned/bukan Telegram, cooldown + batas kirim per email, challenge Cache ber-HMAC, `hash_equals`, lock terdistribusi.
- `app/Http/Controllers/PasswordResetController.php` — `forgot` (selalu 200 generik, guard `MAIL_NOT_CONFIGURED`, 429 `retry_after`) dan `reset` (ganti sandi, `tokens()->delete()`, `clear()` throttle, audit log).
- `app/Mail/ResetPasswordMail.php` + `resources/views/emails/password-reset.blade.php` (inline, CSS inline).
- `app/Support/ApiError::fail()` menerima `$extra` untuk `retry_after`.
- Rute: `POST /api/auth/password/forgot`, `POST /api/auth/password/reset` (throttle 10,1).
- Tes: `tests/Unit/PasswordResetGuardsTest.php` (8 kasus sumber).

**Android (selesai)**
- `Models.kt` (`ForgotPasswordRequest`, `PasswordResetRequest`, `PasswordActionResponse`, `retry_after` di `ApiErrorResponse`), `ApiService` (2 endpoint), `AuthRepository` (2 method + pemetaan `RESET_*`), `AuthViewModel` (`ForgotStage`, state + cooldown + validasi + pembersihan rahasia), `ForgotPasswordScreen.kt` (3 langkah), `LoginScreen` (tautan "Lupa kata sandi?"), `MainActivity` (`AuthScreen.FORGOT_PASSWORD` + BackHandler).
- Tes: `app/src/test/.../feature/auth/ForgotPasswordTest.kt` (4 kasus).

**Verifikasi:** PHPUnit Unit **123 tes OK** · pint PASS (file baru) · Android **205 tes, 0 gagal** + `assembleDebug` sukses · rute terdaftar (`route:list --path=auth/password`).

**Belum:** deploy backend, APK baru, dan bukti `MAIL_MAILER=smtp` produksi (SSH prod belum diizinkan). Halaman web sengaja tidak dibuat sesuai keputusan.
