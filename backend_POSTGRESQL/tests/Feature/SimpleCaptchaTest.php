<?php

namespace Tests\Feature;

use App\Models\User;
use App\Services\SimpleCaptchaService;
use App\Support\MathCaptchaPng;
use Illuminate\Http\Exceptions\HttpResponseException;
use Illuminate\Support\Facades\Cache;
use Tests\TestCase;

/**
 * Simple Captcha mandiri (App\Services\SimpleCaptchaService + App\Support\MathCaptchaPng).
 *
 * Tidak memakai RefreshDatabase: challenge disimpan di Cache (`array` di
 * phpunit.xml), bukan di tabel. Test yang butuh jawaban pasti menyemai entri
 * cache sendiri dengan rumus HMAC yang sama seperti service, karena jawaban
 * tidak pernah dikirim sebagai teks ke klien.
 */
class SimpleCaptchaTest extends TestCase
{
    private const PNG_SIGNATURE = "\x89PNG\r\n\x1a\n";

    private const WIDTH = 196;

    private const HEIGHT = 56;

    private function service(): SimpleCaptchaService
    {
        return app(SimpleCaptchaService::class);
    }

    /**
     * User in-memory (tidak disimpan): challenge hanya butuh `id`, jadi test
     * tidak perlu database sama sekali.
     */
    private function makeUser(int $id = 7): User
    {
        $user = new User;
        $user->forceFill([
            'id' => $id,
            'name' => 'Petugas Uji',
            'email' => 'petugas.uji@example.com',
            'role' => 'petugas',
        ]);

        return $user;
    }

    private function cacheKey(string $token): string
    {
        return 'captcha:'.hash('sha256', $token);
    }

    /**
     * Semai challenge dengan jawaban yang diketahui (meniru issue()).
     */
    private function seedChallenge(
        string $token,
        string $answer,
        string $purpose = SimpleCaptchaService::PURPOSE_WARGA_REPORT,
        ?int $ownerId = null,
        int $attempts = 0,
    ): void {
        Cache::put($this->cacheKey($token), [
            'answer_hash' => hash_hmac('sha256', $answer, (string) config('app.key')),
            'purpose' => $purpose,
            'owner_id' => $ownerId,
            'attempts' => $attempts,
            'expires_at' => now()->addMinutes(5)->timestamp,
        ], now()->addMinutes(5));
    }

    /**
     * Jalankan verifikasi dan tangkap envelope error-nya.
     *
     * @return array{status: int, code: string, message: string}
     */
    private function failureOf(callable $verify): array
    {
        try {
            $verify();
        } catch (HttpResponseException $e) {
            $response = $e->getResponse();
            $data = $response->getData(true);

            return [
                'status' => $response->getStatusCode(),
                'code' => $data['error_code'] ?? '',
                'message' => $data['message'] ?? '',
            ];
        }

        $this->fail('Verifikasi captcha seharusnya gagal, tetapi lolos.');
    }

    /**
     * Pecah PNG menjadi chunk (type => data) sambil memvalidasi CRC-nya.
     *
     * @return array<string, string>
     */
    private function pngChunks(string $png): array
    {
        $this->assertStringStartsWith(self::PNG_SIGNATURE, $png, 'PNG harus diawali signature 8 byte.');

        $offset = strlen(self::PNG_SIGNATURE);
        $chunks = [];

        while ($offset < strlen($png)) {
            $length = unpack('N', substr($png, $offset, 4))[1];
            $type = substr($png, $offset + 4, 4);
            $data = substr($png, $offset + 8, $length);
            $crc = unpack('N', substr($png, $offset + 8 + $length, 4))[1];

            $this->assertSame(
                crc32($type.$data),
                $crc,
                "CRC chunk {$type} tidak valid — file PNG akan ditolak decoder.",
            );

            $chunks[$type] = $data;
            $offset += 12 + $length;
        }

        return $chunks;
    }

    public function test_challenge_endpoint_mengirim_png_base64_yang_valid(): void
    {
        $response = $this->getJson('/api/captcha/challenge?purpose=warga_report');

        $response->assertOk()->assertJsonPath('success', true);
        $token = $response->json('data.captcha_token');
        $image = $response->json('data.image');

        $this->assertIsString($token);
        $this->assertSame(48, strlen($token));
        $this->assertSame(300, $response->json('data.expires_in'));
        $this->assertStringStartsWith('data:image/png;base64,', $image);

        $png = base64_decode(substr($image, strlen('data:image/png;base64,')), true);
        $this->assertNotFalse($png, 'Base64 gambar captcha harus bisa didekode.');

        $chunks = $this->pngChunks($png);

        // IHDR: lebar, tinggi, bit depth 8, color type 3 (indexed).
        $ihdr = unpack('Nwidth/Nheight/Cdepth/Ccolor', $chunks['IHDR']);
        $this->assertSame(self::WIDTH, $ihdr['width']);
        $this->assertSame(self::HEIGHT, $ihdr['height']);
        $this->assertSame(8, $ihdr['depth']);
        $this->assertSame(3, $ihdr['color']);

        // Ada palet warna dan data piksel yang bisa di-inflate dengan zlib.
        $this->assertArrayHasKey('PLTE', $chunks);
        $this->assertSame(0, strlen($chunks['PLTE']) % 3);
        $raw = gzuncompress($chunks['IDAT']);
        $this->assertNotFalse($raw, 'IDAT harus berupa stream zlib.');
        $this->assertSame(self::HEIGHT * (1 + self::WIDTH), strlen($raw));

        // Challenge benar-benar tersimpan di cache.
        $state = Cache::get($this->cacheKey($token));
        $this->assertIsArray($state);
        $this->assertSame(SimpleCaptchaService::PURPOSE_WARGA_REPORT, $state['purpose']);
        $this->assertSame(0, $state['attempts']);
    }

    public function test_challenge_menolak_purpose_yang_tidak_dikenal(): void
    {
        $this->getJson('/api/captcha/challenge?purpose=hapus_semua_data')
            ->assertStatus(422)
            ->assertJsonPath('error_code', 'CAPTCHA_INVALID_PURPOSE');
    }

    public function test_challenge_diikat_ke_user_bila_request_membawa_token_sanctum(): void
    {
        $user = $this->makeUser();

        $response = $this->actingAs($user, 'sanctum')
            ->getJson('/api/captcha/challenge?purpose=inspection_submit');

        $response->assertOk();
        $state = Cache::get($this->cacheKey($response->json('data.captcha_token')));

        $this->assertSame(7, $state['owner_id']);
        $this->assertSame(SimpleCaptchaService::PURPOSE_INSPECTION_SUBMIT, $state['purpose']);
    }

    public function test_token_dan_jawaban_kosong_ditolak_captcha_required(): void
    {
        $failure = $this->failureOf(fn () => $this->service()->verifyOrFail(null, null, 'warga_report'));

        $this->assertSame(422, $failure['status']);
        $this->assertSame('CAPTCHA_REQUIRED', $failure['code']);
    }

    public function test_jawaban_benar_meloloskan_dan_token_hangus_sekali_pakai(): void
    {
        $this->seedChallenge('token-benar', '12');

        $this->service()->verifyOrFail('token-benar', '12', 'warga_report');
        $this->assertNull(Cache::get($this->cacheKey('token-benar')), 'Token harus langsung dihapus.');

        $failure = $this->failureOf(fn () => $this->service()->verifyOrFail('token-benar', '12', 'warga_report'));
        $this->assertSame('CAPTCHA_EXPIRED', $failure['code']);
    }

    public function test_jawaban_salah_mengembalikan_captcha_invalid_dan_menambah_percobaan(): void
    {
        $this->seedChallenge('token-salah', '12');

        $failure = $this->failureOf(fn () => $this->service()->verifyOrFail('token-salah', '13', 'warga_report'));

        $this->assertSame(422, $failure['status']);
        $this->assertSame('CAPTCHA_INVALID', $failure['code']);
        $this->assertSame(1, Cache::get($this->cacheKey('token-salah'))['attempts']);
    }

    public function test_jawaban_bukan_angka_dianggap_salah(): void
    {
        $this->seedChallenge('token-teks', '12');

        // Format salah tidak boleh menghabiskan percobaan yang sama seperti
        // jawaban numerik salah? Ia tetap dihitung percobaan (anti brute force).
        $failure = $this->failureOf(fn () => $this->service()->verifyOrFail('token-teks', 'dua belas', 'warga_report'));

        $this->assertSame('CAPTCHA_INVALID', $failure['code']);
    }

    public function test_percobaan_berlebih_menghanguskan_challenge(): void
    {
        $this->seedChallenge('token-batas', '12');

        $this->failureOf(fn () => $this->service()->verifyOrFail('token-batas', '1', 'warga_report'));
        $this->failureOf(fn () => $this->service()->verifyOrFail('token-batas', '2', 'warga_report'));

        $failure = $this->failureOf(fn () => $this->service()->verifyOrFail('token-batas', '3', 'warga_report'));
        $this->assertSame('CAPTCHA_ATTEMPTS_EXCEEDED', $failure['code']);
        $this->assertNull(Cache::get($this->cacheKey('token-batas')));

        // Token yang sudah hangus: jawaban benar pun tidak lagi diterima.
        $failure = $this->failureOf(fn () => $this->service()->verifyOrFail('token-batas', '12', 'warga_report'));
        $this->assertSame('CAPTCHA_EXPIRED', $failure['code']);
    }

    public function test_purpose_berbeda_ditolak(): void
    {
        $this->seedChallenge('token-lintas', '12', SimpleCaptchaService::PURPOSE_WARGA_REPORT);

        $failure = $this->failureOf(fn () => $this->service()->verifyOrFail(
            'token-lintas',
            '12',
            SimpleCaptchaService::PURPOSE_INSPECTION_SUBMIT,
        ));

        $this->assertSame('CAPTCHA_INVALID', $failure['code']);
        $this->assertNotNull(Cache::get($this->cacheKey('token-lintas')), 'Token tidak boleh hangus oleh purpose salah.');
    }

    public function test_challenge_terikat_pemilik_tidak_bisa_dipakai_user_lain(): void
    {
        $this->seedChallenge('token-pemilik', '12', 'warga_report', 11);

        $failure = $this->failureOf(fn () => $this->service()->verifyOrFail('token-pemilik', '12', 'warga_report', 22));
        $this->assertSame('CAPTCHA_INVALID', $failure['code']);

        // Pemiliknya sendiri tetap bisa memakai.
        $this->service()->verifyOrFail('token-pemilik', '12', 'warga_report', 11);
    }

    public function test_verifikasi_dilewati_saat_captcha_dinonaktifkan(): void
    {
        config(['captcha.enabled' => false]);

        $this->service()->verifyOrFail(null, null, 'warga_report');

        $this->assertTrue(true, 'Config disabled harus menjadi no-op tanpa exception.');
    }

    public function test_answer_dihitung_per_giliran_tanpa_percobaan_paralel(): void
    {
        // Try kedua setelah jawaban benar harus CAPTCHA_EXPIRED, bukan INVALID:
        // memastikan lock + delete berjalan sebelum exception lain muncul.
        $this->seedChallenge('token-lock', '9');
        $this->service()->verifyOrFail('token-lock', '9', 'warga_report');

        $failure = $this->failureOf(fn () => $this->service()->verifyOrFail('token-lock', '8', 'warga_report'));
        $this->assertSame('CAPTCHA_EXPIRED', $failure['code']);
    }

    public function test_render_png_menghasilkan_ukuran_tetap_untuk_ekspresi_berbeda(): void
    {
        foreach (['7 + 5 = ?', '19 - 4 = ?', '1 + 1 = ?'] as $expression) {
            $png = MathCaptchaPng::render($expression);
            $chunks = $this->pngChunks($png);
            $ihdr = unpack('Nwidth/Nheight', $chunks['IHDR']);

            $this->assertSame(self::WIDTH, $ihdr['width']);
            $this->assertSame(self::HEIGHT, $ihdr['height']);
            $this->assertArrayHasKey('IEND', $chunks);
        }
    }

    public function test_png_kosong_tidak_membocorkan_soal_sebagai_teks(): void
    {
        $response = $this->getJson('/api/captcha/challenge?purpose=warga_report');

        $body = $response->getContent();

        $this->assertStringNotContainsString('= ?', $body, 'Soal tidak boleh muncul sebagai teks di JSON.');
        $this->assertArrayNotHasKey('expression', $response->json('data'));
        $this->assertArrayNotHasKey('answer', $response->json('data'));
    }
}
