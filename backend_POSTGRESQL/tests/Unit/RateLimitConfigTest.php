<?php

namespace Tests\Unit;

use Illuminate\Cache\RateLimiting\Limit;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\RateLimiter;
use Tests\TestCase;

/**
 * Konfigurasi batas laju endpoint autentikasi.
 *
 * Dijaga di sini karena regresi yang paling berbahaya bersifat senyap: limiter
 * per-identitas hilang → tebak-sandi terdistribusi dan email-bombing OTP hidup
 * lagi tanpa ada error. Tidak butuh database.
 */
class RateLimitConfigTest extends TestCase
{
    /** @return list<Limit> */
    private function limits(string $name, array $body, string $ip = '203.0.113.10'): array
    {
        $callback = RateLimiter::limiter($name);
        $this->assertNotNull($callback, "Limiter '{$name}' belum didaftarkan.");

        $request = Request::create('/api/auth/'.$name, 'POST', $body, server: ['REMOTE_ADDR' => $ip]);
        $limits = $callback($request);

        return is_array($limits) ? $limits : [$limits];
    }

    public function test_login_dibatasi_per_ip_dan_per_akun(): void
    {
        $limits = $this->limits('auth-login', ['email' => 'Budi@Example.com']);

        $this->assertCount(3, $limits);

        $perIp = collect($limits)->first(fn (Limit $l) => str_starts_with($l->key, 'login-ip:'));
        $this->assertNotNull($perIp, 'Batas per IP wajib ada.');
        $this->assertSame(20, $perIp->maxAttempts);

        $perAkun = collect($limits)->first(fn (Limit $l) => str_starts_with($l->key, 'login-akun:'));
        $this->assertNotNull($perAkun, 'Batas per akun per menit wajib ada.');
        $this->assertSame(10, $perAkun->maxAttempts);

        $perAkunJam = collect($limits)->first(fn (Limit $l) => str_starts_with($l->key, 'login-akun-jam:'));
        $this->assertNotNull($perAkunJam, 'Batas per akun per jam wajib ada.');
        $this->assertSame(60, $perAkunJam->maxAttempts);
    }

    public function test_kunci_akun_tidak_terpengaruh_kapitalisasi_dan_ip(): void
    {
        $a = collect($this->limits('auth-login', ['email' => 'Budi@Example.com'], '203.0.113.10'))
            ->first(fn (Limit $l) => str_starts_with($l->key, 'login-akun:'))->key;
        $b = collect($this->limits('auth-login', ['email' => '  budi@example.COM '], '198.51.100.7'))
            ->first(fn (Limit $l) => str_starts_with($l->key, 'login-akun:'))->key;
        $c = collect($this->limits('auth-login', ['email' => 'orang.lain@example.com']))
            ->first(fn (Limit $l) => str_starts_with($l->key, 'login-akun:'))->key;

        $this->assertSame($a, $b, 'Kapitalisasi/spasi tidak boleh menambah jatah percobaan.');
        $this->assertNotSame($a, $c);
    }

    public function test_register_dibatasi_per_ip_dan_per_email_maupun_nomor(): void
    {
        $limits = $this->limits('auth-register', [
            'email' => 'calon@example.com',
            'phone' => '+62 812-3456-7890',
        ]);

        $this->assertCount(4, $limits);
        $this->assertNotNull(collect($limits)->first(fn (Limit $l) => str_starts_with($l->key, 'register-email:')));
        $this->assertNotNull(collect($limits)->first(fn (Limit $l) => str_starts_with($l->key, 'register-phone:')));

        // Nomor dengan format berbeda harus jatuh ke kunci yang sama.
        $a = collect($this->limits('auth-register', ['phone' => '+62 812-3456-7890']))
            ->first(fn (Limit $l) => str_starts_with($l->key, 'register-phone:'))->key;
        $b = collect($this->limits('auth-register', ['phone' => '081234567890']))
            ->first(fn (Limit $l) => str_starts_with($l->key, 'register-phone:'))->key;

        $this->assertSame($a, $b);
    }

    public function test_respons_429_memakai_envelope_json_dan_retry_after(): void
    {
        $limit = $this->limits('auth-login', ['email' => 'budi@example.com'])[0];

        $response = ($limit->responseCallback)(Request::create('/api/auth/login', 'POST'), ['Retry-After' => 120]);

        $this->assertSame(429, $response->getStatusCode());
        $this->assertSame('TOO_MANY_ATTEMPTS', $response->getData(true)['error_code']);
        $this->assertSame(120, $response->getData(true)['retry_after']);
        $this->assertSame('120', $response->headers->get('Retry-After'));
    }

    public function test_limiter_lain_juga_terdaftar(): void
    {
        foreach (['auth-verify', 'auth-resend', 'auth-google', 'auth-password'] as $name) {
            $this->assertNotNull(RateLimiter::limiter($name), "Limiter '{$name}' belum didaftarkan.");
        }
    }
}
