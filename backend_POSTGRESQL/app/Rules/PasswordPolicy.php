<?php

namespace App\Rules;

use Closure;
use Illuminate\Contracts\Validation\ValidationRule;
use Illuminate\Http\Client\Factory as HttpFactory;
use Illuminate\Support\Facades\Log;
use Illuminate\Validation\NotPwnedVerifier;
use Throwable;

/**
 * Satu-satunya kebijakan kata sandi untuk semua jalur pembuatan/ganti sandi.
 *
 * Dipakai oleh: AuthController::register, GoogleAuthController::complete,
 * PasswordResetController::reset, dan UserController::store. Sebelumnya
 * keempatnya menulis aturan sendiri-sendiri (`min:8`, satu tanpa `confirmed`,
 * tanpa batas atas) sehingga kebijakan tidak konsisten dan mudah menyimpang.
 *
 * Aturan:
 *  1. panjang minimal 12 karakter (dihitung karakter, bukan byte);
 *  2. maksimal 72 BYTE — bcrypt memotong input di 72 byte, jadi karakter
 *     setelah itu tidak pernah ikut dibandingkan; lebih baik ditolak terang-
 *     terangan daripada memberi rasa aman palsu;
 *  3. memuat huruf besar, huruf kecil, angka, dan simbol;
 *  4. tidak diawali/diakhiri spasi atau karakter kontrol;
 *  5. tidak memuat email atau nama pengguna (≥3 karakter);
 *  6. bukan kata sandi umum (daftar statis, offline);
 *  7. tidak muncul pada kebocoran data publik (HaveIBeenPwned, k-anonymity).
 *
 * Pemeriksaan HIBP bersifat GAGAL-TERBUKA: bila api.pwnedpasswords.com tidak
 * dapat dihubungi, kata sandi tetap diterima dan kejadiannya dicatat ke log.
 * Mendaftar tidak boleh mati hanya karena layanan pihak ketiga sedang down.
 */
final class PasswordPolicy implements ValidationRule
{
    public const MIN_LENGTH = 12;

    /** bcrypt (PASSWORD_BCRYPT / Hash::make default) memotong input pada 72 byte. */
    public const MAX_BYTES = 72;

    /** Batas waktu panggilan api.pwnedpasswords.com (detik). */
    public const HIBP_TIMEOUT_SECONDS = 3;

    /**
     * Kata sandi paling sering dipakai + konteks aplikasi (huruf kecil semua).
     * Sengaja kecil dan offline: cukup untuk menolak pilihan paling malas tanpa
     * menambah dependensi atau panggilan jaringan.
     */
    private const BLOCKLIST = [
        'password', 'password123', 'passw0rd', 'password1234', 'password12345',
        'qwerty123456', 'qwertyuiop', '123456789012', '1234567890123', '12345678901234',
        '111111111111', 'aaaaaaaaaaaa', 'administrator', 'admin1234567', 'adminsidoarjo',
        'sidoarjo2024', 'sidoarjo2025', 'sidoarjo2026', 'deltajalan', 'deltajalan123',
        'jalankita', 'jalankita123', 'kitaselalu', 'sayangibukota', 'indonesia123',
        'rahasia12345', 'katasandi123', 'katasandi1234', 'bismillah123', 'jakarta12345',
    ];

    public function __construct(
        private readonly ?string $email = null,
        private readonly ?string $name = null,
        private readonly bool $checkBreaches = true,
    ) {}

    /**
     * Aturan siap pakai untuk `$request->validate()`.
     *
     * @return array<int, mixed>
     */
    public static function rules(
        ?string $email = null,
        ?string $name = null,
        bool $confirmed = true,
        bool $checkBreaches = true,
    ): array {
        $rules = ['required', 'string'];
        if ($confirmed) {
            $rules[] = 'confirmed';
        }
        $rules[] = new self($email, $name, $checkBreaches);

        return $rules;
    }

    public function validate(string $attribute, mixed $value, Closure $fail): void
    {
        if (! is_string($value) || $value === '') {
            // `required` sudah menangani kasus ini; jangan menambah pesan ganda.
            return;
        }

        if (mb_strlen($value, 'UTF-8') < self::MIN_LENGTH) {
            $fail('Kata sandi minimal '.self::MIN_LENGTH.' karakter.');

            return;
        }

        if (strlen($value) > self::MAX_BYTES) {
            $fail('Kata sandi terlalu panjang: maksimal '.self::MAX_BYTES.' byte (sekitar '.self::MAX_BYTES.' karakter ASCII).');

            return;
        }

        if ($value !== trim($value) || preg_match('/[\x00-\x1F\x7F]/', $value) === 1) {
            $fail('Kata sandi tidak boleh diawali/diakhiri spasi atau memuat karakter kontrol.');

            return;
        }

        $missing = [];
        if (preg_match('/\p{Lu}/u', $value) !== 1) {
            $missing[] = 'huruf besar';
        }
        if (preg_match('/\p{Ll}/u', $value) !== 1) {
            $missing[] = 'huruf kecil';
        }
        if (preg_match('/\p{N}/u', $value) !== 1) {
            $missing[] = 'angka';
        }
        if (preg_match('/[^\p{L}\p{N}\s]/u', $value) !== 1) {
            $missing[] = 'simbol';
        }

        if ($missing !== []) {
            $fail('Kata sandi harus memuat '.implode(', ', $missing).'.');

            return;
        }

        $lower = mb_strtolower($value, 'UTF-8');

        if (in_array($lower, self::BLOCKLIST, true)) {
            $fail('Kata sandi terlalu umum dan mudah ditebak. Gunakan kombinasi lain.');

            return;
        }

        foreach ($this->identityTokens() as $token) {
            if (mb_strlen($token, 'UTF-8') >= 3 && str_contains($lower, $token)) {
                $fail('Kata sandi tidak boleh memuat nama atau email Anda.');

                return;
            }
        }

        if ($this->checkBreaches && ! $this->passedBreachCheck($value)) {
            $fail('Kata sandi ini pernah muncul pada kebocoran data publik. Gunakan kata sandi lain.');
        }
    }

    /**
     * Potongan identitas yang tidak boleh muncul di dalam kata sandi:
     * email utuh, bagian sebelum "@", dan setiap kata (≥3 huruf) dari email
     * maupun nama.
     *
     * @return list<string>
     */
    private function identityTokens(): array
    {
        $tokens = [];

        $email = mb_strtolower(trim((string) $this->email), 'UTF-8');
        if ($email !== '') {
            $tokens[] = $email;
            $local = explode('@', $email)[0] ?? '';
            if ($local !== '') {
                $tokens[] = $local;
                $tokens = array_merge($tokens, $this->words($local));
            }
        }

        $tokens = array_merge($tokens, $this->words(mb_strtolower(trim((string) $this->name), 'UTF-8')));

        return array_values(array_unique(array_filter($tokens, 'strlen')));
    }

    /**
     * Pecah teks menjadi kata (huruf/angka), hanya yang panjangnya ≥3.
     * Batas 3 mencegah false-positive untuk nama pendek seperti "Al".
     *
     * @return list<string>
     */
    private function words(string $value): array
    {
        if ($value === '') {
            return [];
        }

        $words = [];
        foreach (preg_split('/[^\p{L}\p{N}]+/u', $value) ?: [] as $word) {
            if (mb_strlen($word, 'UTF-8') >= 3) {
                $words[] = $word;
            }
        }

        return $words;
    }

    /**
     * True bila kata sandi TIDAK ditemukan pada kebocoran publik.
     * Gagal-terbuka: kegagalan jaringan bukan alasan menolak pendaftaran.
     */
    private function passedBreachCheck(string $value): bool
    {
        try {
            // NotPwnedVerifier bawaan framework memakai timeout 30 detik dan
            // tidak dapat dikonfigurasi; untuk jalur pendaftaran itu terlalu
            // lama. Instansiasi sendiri dengan batas 3 detik (k-anonymity,
            // hanya 5 karakter pertama hash SHA-1 yang dikirim).
            return (new NotPwnedVerifier(app(HttpFactory::class), self::HIBP_TIMEOUT_SECONDS))->verify([
                'value' => $value,
                'threshold' => 0,
            ]);
        } catch (Throwable $e) {
            Log::warning('PasswordPolicy: cek HIBP dilewati (gagal-terbuka).', [
                'error' => $e->getMessage(),
            ]);

            return true;
        }
    }
}
