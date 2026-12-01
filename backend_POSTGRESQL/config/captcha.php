<?php

return [

    /*
    |--------------------------------------------------------------------------
    | Simple Captcha Mandiri (Math Visual PNG)
    |--------------------------------------------------------------------------
    |
    | Menggantikan Google reCAPTCHA v3 agar verifikasi bekerja konsisten di
    | Web, Android native, serta lingkungan dev/CI tanpa layanan pihak ketiga.
    | Challenge disimpan di Cache (lihat App\Services\SimpleCaptchaService).
    |
    */

    /** Aktifkan pemeriksaan captcha pada endpoint pelaporan & inspeksi. */
    'enabled' => (bool) env('CAPTCHA_ENABLED', true),

    /** Masa berlaku satu challenge (detik). */
    'ttl_seconds' => (int) env('CAPTCHA_TTL_SECONDS', 300),

    /** Maksimal percobaan jawaban salah sebelum challenge hangus. */
    'max_attempts' => (int) env('CAPTCHA_MAX_ATTEMPTS', 3),

    /** Konteks aksi yang diizinkan untuk menerbitkan challenge. */
    'purposes' => [
        'warga_report',
        'inspection_submit',
    ],

];
