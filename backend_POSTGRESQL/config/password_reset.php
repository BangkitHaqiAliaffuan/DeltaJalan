<?php

return [

    /*
    |--------------------------------------------------------------------------
    | Reset Kata Sandi Warga via Kode Email
    |--------------------------------------------------------------------------
    |
    | Angka-angka di bawah mengatur alur "lupa kata sandi" untuk role `warga`.
    | Challenge disimpan di Cache (bukan tabel) — lihat
    | App\Services\PasswordResetService, mengikuti pola OTP registrasi.
    |
    | Batas dikenakan untuk SEMUA email yang diminta, termasuk yang tidak
    | terdaftar, supaya respons 429/200 tidak membocorkan keberadaan akun.
    |
    */

    /** Masa berlaku kode reset (menit). */
    'otp_ttl_minutes' => (int) env('PASSWORD_RESET_TTL_MINUTES', 15),

    /** Panjang kode (digit). */
    'otp_length' => (int) env('PASSWORD_RESET_CODE_LENGTH', 6),

    /** Maksimal percobaan verifikasi salah sebelum challenge dibuang. */
    'otp_max_attempts' => (int) env('PASSWORD_RESET_MAX_ATTEMPTS', 5),

    /** Jeda minimum antar permintaan kode untuk email yang sama (detik). */
    'cooldown_seconds' => (int) env('PASSWORD_RESET_COOLDOWN', 60),

    /** Batas permintaan kode per email per jam (anti email bombing). */
    'max_sends_per_hour' => (int) env('PASSWORD_RESET_MAX_SENDS_PER_HOUR', 5),

];
