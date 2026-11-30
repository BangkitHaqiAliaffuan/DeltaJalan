<?php

namespace App\Services;

use App\Models\User;
use App\Support\ApiError;
use Illuminate\Http\Exceptions\HttpResponseException;
use Illuminate\Support\Facades\Cache;

/**
 * Challenge "lupa kata sandi" warga.
 *
 * Prinsip yang sama dengan RegistrationOtpService:
 *  - Challenge di Cache, bukan tabel — tidak perlu migrasi, TTL otomatis.
 *  - Key berbasis email (bukan token) karena email adalah satu-satunya
 *    identitas yang dikirim klien; tidak ada token yang bisa bocor lewat URL.
 *  - Kode disimpan sebagai HMAC-SHA256 APP_KEY dan dibandingkan `hash_equals`.
 *  - Batas kirim (cooldown + per jam) dihitung untuk SEMUA email, termasuk
 *    yang tidak terdaftar, supaya status 429/200 tidak membocorkan akun.
 */
class PasswordResetService
{
    private const CACHE_PREFIX = 'password_reset:';

    private const COOLDOWN_PREFIX = 'password_reset_last:';

    private const SEND_PREFIX = 'password_reset_sends:';

    /** Domain email sintetis akun Telegram — bukan email sungguhan. */
    private const SYNTHETIC_DOMAIN = '@telegram.jalankita.lokal';

    /** Email dinormalisasi: huruf kecil, tanpa spasi tepi. */
    public function normalize(string $email): string
    {
        return mb_strtolower(trim($email));
    }

    /**
     * Akun yang berhak menerima kode reset.
     *
     * Hanya `warga`; akun diblokir, email belum terverifikasi, dan email
     * sintetis (Telegram) sengaja ditolak — mereka tidak punya kotak masuk
     * sungguhan sehingga reset lewat email mustahil.
     */
    public function findEligibleUser(string $email): ?User
    {
        $normalized = $this->normalize($email);

        if ($normalized === '' || str_ends_with($normalized, self::SYNTHETIC_DOMAIN)) {
            return null;
        }

        return User::query()
            ->whereRaw('LOWER(email) = ?', [$normalized])
            ->where('role', 'warga')
            ->whereNull('banned_at')
            ->whereNotNull('email_verified_at')
            ->first();
    }

    /** Sisa detik cooldown pengiriman untuk email ini (0 = boleh kirim). */
    public function cooldownRemaining(string $email): int
    {
        $last = (int) Cache::get($this->cooldownKey($email), 0);
        if ($last <= 0) {
            return 0;
        }

        $cooldown = $this->cooldownSeconds();
        $waited = now()->timestamp - $last;

        return $waited >= $cooldown ? 0 : $cooldown - $waited;
    }

    /** Jumlah permintaan dalam satu jam terakhir (semua email, terdaftar atau tidak). */
    public function hourlySends(string $email): int
    {
        return (int) Cache::get($this->sendKey($email), 0);
    }

    /**
     * Catat percobaan pengiriman: cooldown + counter per jam.
     *
     * Dipanggil SEBELUM email dikirim supaya kegagalan SMTP pun ikut dihitung
     * (kalau tidak, penyerang bisa memicu percobaan kirim tanpa batas).
     */
    public function registerSendAttempt(string $email): void
    {
        Cache::put($this->cooldownKey($email), now()->timestamp, now()->addSeconds($this->cooldownSeconds() * 2));

        $key = $this->sendKey($email);
        $count = (int) Cache::get($key, 0);

        if ($count === 0) {
            Cache::put($key, 1, now()->addHour());
        } else {
            Cache::put($key, $count + 1, now()->addHour());
        }
    }

    /**
     * Buat challenge baru untuk akun ini dan kembalikan kodenya (untuk dikirim).
     *
     * @throws HttpResponseException bila email sama masih dalam cooldown
     */
    public function start(User $user, string $email): string
    {
        return $this->withLock($email, function () use ($user, $email): string {
            $code = $this->generateCode();

            Cache::put($this->cacheKey($email), [
                'user_id' => (int) $user->id,
                'code_hash' => $this->hashCode($code),
                'attempts' => 0,
            ], now()->addMinutes($this->ttlMinutes()));

            return $code;
        });
    }

    /**
     * Verifikasi kode dan kembalikan akun pemiliknya.
     *
     * Challenge TIDAK dibuang di sini; pemanggil memanggil [discard] setelah
     * baris `users` benar-benar diperbarui — kalau DB gagal, pengguna masih
     * bisa mengulang dengan kode yang sama (pola RegistrationOtpService).
     *
     * @throws HttpResponseException
     */
    public function verify(string $email, string $code): User
    {
        return $this->withLock($email, function () use ($email, $code): User {
            $state = Cache::get($this->cacheKey($email));

            if (! is_array($state) || ! isset($state['user_id'], $state['code_hash'])) {
                throw ApiError::httpFail(
                    'Kode tidak valid atau sudah kedaluwarsa. Minta kode baru.',
                    422,
                    'RESET_EXPIRED',
                );
            }

            if ((int) ($state['attempts'] ?? 0) >= $this->maxAttempts()) {
                Cache::forget($this->cacheKey($email));

                throw ApiError::httpFail(
                    'Terlalu banyak percobaan. Minta kode baru.',
                    429,
                    'RESET_ATTEMPTS_EXCEEDED',
                );
            }

            if (! hash_equals((string) $state['code_hash'], $this->hashCode($code))) {
                $state['attempts'] = ((int) ($state['attempts'] ?? 0)) + 1;

                if ($state['attempts'] >= $this->maxAttempts()) {
                    Cache::forget($this->cacheKey($email));

                    throw ApiError::httpFail(
                        'Terlalu banyak percobaan. Minta kode baru.',
                        429,
                        'RESET_ATTEMPTS_EXCEEDED',
                    );
                }

                Cache::put($this->cacheKey($email), $state, now()->addMinutes($this->ttlMinutes()));

                throw ApiError::httpFail(
                    'Kode reset salah.',
                    422,
                    'RESET_INVALID',
                );
            }

            $user = User::find((int) $state['user_id']);

            if ($user === null) {
                Cache::forget($this->cacheKey($email));

                throw ApiError::httpFail(
                    'Kode tidak valid atau sudah kedaluwarsa. Minta kode baru.',
                    422,
                    'RESET_EXPIRED',
                );
            }

            return $user;
        });
    }

    /** Buang challenge (setelah sukses, atau saat email gagal dikirim). */
    public function discard(string $email): void
    {
        $this->withLock($email, function () use ($email): void {
            Cache::forget($this->cacheKey($email));
        });
    }

    // ── Internal ─────────────────────────────────────────────────────────

    /**
     * @template T
     *
     * @param  callable(): T  $callback
     * @return T
     */
    private function withLock(string $email, callable $callback): mixed
    {
        return Cache::lock('password_reset-lock:'.hash('sha256', $this->normalize($email)), 10)
            ->block(10, $callback);
    }

    private function cacheKey(string $email): string
    {
        return self::CACHE_PREFIX.hash('sha256', $this->normalize($email));
    }

    private function cooldownKey(string $email): string
    {
        return self::COOLDOWN_PREFIX.hash('sha256', $this->normalize($email));
    }

    private function sendKey(string $email): string
    {
        return self::SEND_PREFIX.hash('sha256', $this->normalize($email));
    }

    private function hashCode(string $code): string
    {
        return hash_hmac('sha256', $code, (string) config('app.key'));
    }

    private function generateCode(): string
    {
        $length = $this->codeLength();
        $max = (10 ** $length) - 1;

        return str_pad((string) random_int(0, $max), $length, '0', STR_PAD_LEFT);
    }

    private function ttlMinutes(): int
    {
        return max(1, (int) config('password_reset.otp_ttl_minutes', 15));
    }

    private function codeLength(): int
    {
        return max(4, min(8, (int) config('password_reset.otp_length', 6)));
    }

    private function maxAttempts(): int
    {
        return max(1, (int) config('password_reset.otp_max_attempts', 5));
    }

    private function cooldownSeconds(): int
    {
        return max(0, (int) config('password_reset.cooldown_seconds', 60));
    }
}
