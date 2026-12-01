<?php

namespace App\Providers;

use App\Contracts\FirebaseTokenVerifier;
use App\Models\Report;
use App\Notifications\Channels\FcmChannel;
use App\Notifications\Channels\WebPushChannel;
use App\Observers\ReportObserver;
use App\Services\FcmPushService;
use App\Services\KreaitFirebaseTokenVerifier;
use App\Services\WebPushService;
use Illuminate\Cache\RateLimiting\Limit;
use Illuminate\Http\Request;
use Illuminate\Notifications\ChannelManager;
use Illuminate\Support\Facades\Notification;
use Illuminate\Support\Facades\RateLimiter;
use Illuminate\Support\Facades\URL;
use Illuminate\Support\ServiceProvider;
use Symfony\Component\HttpFoundation\Response;

class AppServiceProvider extends ServiceProvider
{
    // ── Batas laju endpoint autentikasi ──────────────────────────────────
    // Angka ini sengaja lebih ketat dari `throttle:10,1` per IP yang dipakai
    // sebelumnya: `throttle:10,1` hanya menghitung per alamat IP, sehingga
    // penyerang dengan banyak IP tetap bisa (a) menebak sandi satu akun,
    // (b) membombardir satu alamat email dengan email OTP pendaftaran, dan
    // (c) membakar CPU lewat bcrypt. Selain per IP, tiap limiter menghitung
    // per IDENTITAS (email/nomor telepon/token) yang dinormalisasi.

    /** Login: percobaan per IP per menit. */
    private const LOGIN_PER_IP_PER_MINUTE = 20;

    /** Login: percobaan per akun per menit (semua IP). */
    private const LOGIN_PER_IDENTIFIER_PER_MINUTE = 10;

    /** Login: percobaan per akun per jam (semua IP). */
    private const LOGIN_PER_IDENTIFIER_PER_HOUR = 60;

    /** Pendaftaran: pengiriman OTP per IP per menit & per jam. */
    private const REGISTER_PER_IP_PER_MINUTE = 5;

    private const REGISTER_PER_IP_PER_HOUR = 20;

    /** Pendaftaran: email/nomor telepon yang sama maksimal 3 kali per jam. */
    private const REGISTER_PER_IDENTIFIER_PER_HOUR = 3;

    public function register(): void
    {
        $this->app->singleton(WebPushService::class);
        $this->app->singleton(FcmPushService::class);
        $this->app->singleton(FirebaseTokenVerifier::class, KreaitFirebaseTokenVerifier::class);
    }

    public function boot(): void
    {
        URL::useOrigin(config('app.url'));

        Report::observe(ReportObserver::class);

        $this->configureAuthRateLimiters();

        Notification::resolved(function (ChannelManager $manager) {
            $manager->extend('webpush', function ($app) {
                return new WebPushChannel($app->make(WebPushService::class));
            });
            $manager->extend('fcm', function ($app) {
                return new FcmChannel($app->make(FcmPushService::class));
            });
        });
    }

    /**
     * Limiter bernama untuk endpoint autentikasi (dipakai `throttle:auth-*`).
     *
     * `Limit::response()` dipanggil dengan (Request, headers) oleh middleware
     * ThrottleRequests; kita memakai bentuk keduanya untuk mengirim envelope
     * JSON yang sama dengan error lain + header Retry-After.
     */
    private function configureAuthRateLimiters(): void
    {
        RateLimiter::for('auth-login', function (Request $request) {
            $identifier = $this->identityKey($request->input('email'));

            return [
                $this->limit(self::LOGIN_PER_IP_PER_MINUTE, 60, 'login-ip:'.$request->ip()),
                $this->limit(self::LOGIN_PER_IDENTIFIER_PER_MINUTE, 60, 'login-akun:'.$identifier),
                $this->limit(self::LOGIN_PER_IDENTIFIER_PER_HOUR, 3600, 'login-akun-jam:'.$identifier),
            ];
        });

        RateLimiter::for('auth-register', function (Request $request) {
            $email = $this->identityKey($request->input('email'));
            $phone = $this->identityKey($request->input('phone'));

            return [
                $this->limit(self::REGISTER_PER_IP_PER_MINUTE, 60, 'register-ip:'.$request->ip()),
                $this->limit(self::REGISTER_PER_IP_PER_HOUR, 3600, 'register-ip-jam:'.$request->ip()),
                $this->limit(self::REGISTER_PER_IDENTIFIER_PER_HOUR, 3600, 'register-email:'.$email),
                $this->limit(self::REGISTER_PER_IDENTIFIER_PER_HOUR, 3600, 'register-phone:'.$phone),
            ];
        });

        RateLimiter::for('auth-verify', fn (Request $request) => [
            $this->limit(15, 60, 'verify-ip:'.$request->ip()),
            $this->limit(10, 3600, 'verify-token:'.$this->identityKey($request->input('registration_token'))),
        ]);

        RateLimiter::for('auth-resend', fn (Request $request) => [
            $this->limit(10, 60, 'resend-ip:'.$request->ip()),
            $this->limit(5, 3600, 'resend-token:'.$this->identityKey($request->input('registration_token'))),
        ]);

        RateLimiter::for('auth-google', fn (Request $request) => [
            $this->limit(10, 60, 'google-ip:'.$request->ip()),
        ]);

        RateLimiter::for('auth-password', fn (Request $request) => [
            $this->limit(10, 60, 'password-ip:'.$request->ip()),
            $this->limit(5, 3600, 'password-email:'.$this->identityKey($request->input('email'))),
        ]);
    }

    /**
     * Satu batas laju dengan respons JSON yang seragam untuk semua limiter.
     *
     * Pesan sengaja tidak menyebut "email terdaftar" atau "akun terkunci" agar
     * tidak menjadi alat enumerasi akun.
     */
    private function limit(int $maxAttempts, int $decaySeconds, string $key): Limit
    {
        return Limit::perMinutes(max(1, (int) ceil($decaySeconds / 60)), $maxAttempts)
            ->by($key)
            ->response(function (Request $request, array $headers) use ($decaySeconds): Response {
                $retryAfter = (int) ($headers['Retry-After'] ?? $decaySeconds);

                return response()->json([
                    'success' => false,
                    'message' => 'Terlalu banyak percobaan. Coba lagi dalam '
                        .max(1, (int) ceil($retryAfter / 60)).' menit.',
                    'error_code' => 'TOO_MANY_ATTEMPTS',
                    'retry_after' => $retryAfter,
                ], 429, ['Retry-After' => (string) $retryAfter]);
            });
    }

    /**
     * Kunci identitas untuk limiter: huruf kecil, tanpa pemisah, dan nomor
     * telepon dinormalisasi ke bentuk 08… supaya "+62 812…", "62812…", dan
     * "0812…" dihitung sebagai satu identitas.
     */
    private function identityKey(mixed $value): string
    {
        $text = mb_strtolower(trim((string) $value));

        if ($text === '') {
            return 'kosong';
        }

        if (preg_match('/^[\d\s()+.-]+$/', $text) === 1) {
            $digits = preg_replace('/\D+/', '', $text) ?? '';
            if (str_starts_with($digits, '62')) {
                $digits = '0'.substr($digits, 2);
            }
            $text = $digits;
        } else {
            $text = preg_replace('/[\s]+/', '', $text) ?? $text;
        }

        return hash('sha256', $text);
    }
}
