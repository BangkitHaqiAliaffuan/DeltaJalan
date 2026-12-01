<?php

namespace App\Services;

use App\Support\ApiError;
use App\Support\MathCaptchaPng;
use Illuminate\Contracts\Cache\LockTimeoutException;
use Illuminate\Http\Exceptions\HttpResponseException;
use Illuminate\Support\Facades\Cache;
use Illuminate\Support\Str;

/**
 * Layanan Simple Captcha mandiri berbasis challenge matematika visual (PNG).
 *
 * Pola mengikuti RegistrationOtpService & PasswordResetService:
 *  - Challenge disimpan di Cache (`captcha:<sha256(token)>`), tidak butuh tabel DB.
 *  - Jawaban disimpan sebagai HMAC-SHA256(APP_KEY) dan dibandingkan dengan
 *    `hash_equals()`.
 *  - Verifikasi dilindungi Cache::lock() agar satu token tidak bisa dipakai
 *    paralel (race condition) dan langsung dihapus setelah lolos (single-use).
 */
class SimpleCaptchaService
{
    public const PURPOSE_WARGA_REPORT = 'warga_report';

    public const PURPOSE_INSPECTION_SUBMIT = 'inspection_submit';

    private const CACHE_PREFIX = 'captcha:';

    /**
     * Terbitkan challenge matematika baru dan kembalikan token + gambar PNG base64.
     *
     * @return array{captcha_token: string, image: string, expires_in: int}
     *
     * @throws HttpResponseException
     */
    public function issue(string $purpose, ?int $ownerId = null): array
    {
        $allowed = config('captcha.purposes', [self::PURPOSE_WARGA_REPORT, self::PURPOSE_INSPECTION_SUBMIT]);
        if (! in_array($purpose, $allowed, true)) {
            throw ApiError::httpFail('Konteks captcha tidak valid.', 422, 'CAPTCHA_INVALID_PURPOSE');
        }

        if (random_int(0, 1) === 0) {
            $a = random_int(1, 15);
            $b = random_int(1, 15);
            $op = '+';
            $answer = $a + $b;
        } else {
            $a = random_int(4, 19);
            $b = random_int(1, $a - 1);
            $op = '-';
            $answer = $a - $b;
        }

        $expression = sprintf('%d %s %d = ?', $a, $op, $b);
        $token = Str::random(48);
        $ttl = max(60, (int) config('captcha.ttl_seconds', 300));

        Cache::put($this->cacheKey($token), [
            'answer_hash' => $this->hashAnswer((string) $answer),
            'purpose' => $purpose,
            'owner_id' => $ownerId,
            'attempts' => 0,
            'expires_at' => now()->addSeconds($ttl)->timestamp,
        ], now()->addSeconds($ttl));

        $png = MathCaptchaPng::render($expression);

        return [
            'captcha_token' => $token,
            'image' => 'data:image/png;base64,'.base64_encode($png),
            'expires_in' => $ttl,
        ];
    }

    /**
     * Verifikasi jawaban captcha dan langsung hanguskan challenge bila cocok.
     *
     * @throws HttpResponseException
     */
    public function verifyOrFail(?string $token, ?string $answer, string $purpose, ?int $userId = null): void
    {
        if (! config('captcha.enabled', true)) {
            return;
        }

        $normalizedToken = trim((string) $token);
        $normalizedAnswer = trim((string) $answer);

        if ($normalizedToken === '' || $normalizedAnswer === '') {
            throw ApiError::httpFail(
                'Verifikasi keamanan wajib diisi.',
                422,
                'CAPTCHA_REQUIRED',
            );
        }

        $lockKey = 'captcha_lock:'.hash('sha256', $normalizedToken);

        try {
            Cache::lock($lockKey, 5)->block(5, function () use ($normalizedToken, $normalizedAnswer, $purpose, $userId): void {
                $this->consume($normalizedToken, $normalizedAnswer, $purpose, $userId);
            });
        } catch (LockTimeoutException) {
            // Dua request memakai token yang sama secara bersamaan (mis. tombol
            // kirim ditekan dua kali). Jangan sampai menjadi HTTP 500: balas
            // sebagai captcha tidak valid supaya klien memuat soal baru.
            throw ApiError::httpFail(
                'Kode verifikasi sedang dipakai. Muat ulang soal baru.',
                422,
                'CAPTCHA_INVALID',
            );
        }
    }

    /**
     * Inti verifikasi — selalu dipanggil di dalam Cache::lock().
     *
     * @throws HttpResponseException
     */
    private function consume(string $token, string $answer, string $purpose, ?int $userId): void
    {
        $cacheKey = $this->cacheKey($token);
        $state = Cache::get($cacheKey);

        if (! is_array($state) || ! isset($state['answer_hash'])) {
            throw ApiError::httpFail(
                'Kode verifikasi kedaluwarsa. Muat ulang soal baru.',
                422,
                'CAPTCHA_EXPIRED',
            );
        }

        if (($state['purpose'] ?? null) !== $purpose) {
            throw ApiError::httpFail(
                'Kode verifikasi tidak berlaku untuk aksi ini.',
                422,
                'CAPTCHA_INVALID',
            );
        }

        if ($state['owner_id'] !== null && (int) $state['owner_id'] !== (int) $userId) {
            throw ApiError::httpFail(
                'Kode verifikasi bukan milik sesi Anda.',
                422,
                'CAPTCHA_INVALID',
            );
        }

        $maxAttempts = max(1, (int) config('captcha.max_attempts', 3));
        $attempts = (int) ($state['attempts'] ?? 0);

        if ($attempts >= $maxAttempts) {
            Cache::forget($cacheKey);

            throw ApiError::httpFail(
                'Terlalu banyak percobaan salah. Silakan muat ulang soal baru.',
                422,
                'CAPTCHA_ATTEMPTS_EXCEEDED',
            );
        }

        $validFormat = preg_match('/^-?[0-9]{1,4}$/', $answer) === 1;
        $matches = $validFormat && hash_equals((string) $state['answer_hash'], $this->hashAnswer($answer));

        if (! $matches) {
            $attempts++;

            if ($attempts >= $maxAttempts) {
                Cache::forget($cacheKey);

                throw ApiError::httpFail(
                    'Terlalu banyak percobaan salah. Silakan muat ulang soal baru.',
                    422,
                    'CAPTCHA_ATTEMPTS_EXCEEDED',
                );
            }

            $state['attempts'] = $attempts;
            $remainingTtl = max(1, (int) (($state['expires_at'] ?? now()->timestamp) - now()->timestamp));
            Cache::put($cacheKey, $state, now()->addSeconds($remainingTtl));

            throw ApiError::httpFail(
                'Jawaban verifikasi salah. Silakan coba lagi.',
                422,
                'CAPTCHA_INVALID',
            );
        }

        // Single-use: hapus segera setelah jawaban benar.
        Cache::forget($cacheKey);
    }

    private function cacheKey(string $token): string
    {
        return self::CACHE_PREFIX.hash('sha256', $token);
    }

    private function hashAnswer(string $answer): string
    {
        return hash_hmac('sha256', $answer, (string) config('app.key'));
    }
}
