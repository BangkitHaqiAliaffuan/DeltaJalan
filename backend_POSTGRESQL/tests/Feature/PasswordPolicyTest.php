<?php

namespace Tests\Feature;

use App\Mail\OtpVerificationMail;
use App\Rules\PasswordPolicy;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\Http;
use Illuminate\Support\Facades\Mail;
use Tests\TestCase;

/**
 * Kebijakan kata sandi (App\Rules\PasswordPolicy) pada semua jalur yang
 * membuat atau mengganti sandi.
 *
 * HIBP di-stub pada Tests\TestCase::setUp agar suite tidak pernah menghubungi
 * api.pwnedpasswords.com; test di bawah menimpa stub itu untuk menguji deteksi
 * kebocoran dan perilaku gagal-terbuka.
 */
class PasswordPolicyTest extends TestCase
{
    use RefreshDatabase;

    private const STRONG = 'Kucing#Oren2026';

    private function payload(array $overrides = []): array
    {
        return array_merge([
            'name' => 'Budi Santoso',
            'email' => 'budi.santoso@example.com',
            'phone' => '081234567891',
            'password' => self::STRONG,
            'password_confirmation' => self::STRONG,
        ], $overrides);
    }

    /** Stub HIBP yang menyatakan sandi ini BOCOR. */
    private function fakeBreached(string $password): void
    {
        $hash = strtoupper(sha1($password));
        Http::fake([
            'api.pwnedpasswords.com/*' => Http::response(substr($hash, 5).":42\r\n", 200),
        ]);
    }

    // ── Aturan komposisi ─────────────────────────────────────────────────

    public function test_sandi_minimal_12_karakter(): void
    {
        Mail::fake();

        $this->postJson('/api/auth/register', $this->payload([
            'password' => 'Kucing#2026',
            'password_confirmation' => 'Kucing#2026',
        ]))->assertStatus(422)->assertJsonValidationErrors('password');

        Mail::assertNothingSent();
    }

    public function test_sandi_tanpa_simbol_ditolak(): void
    {
        Mail::fake();

        $this->postJson('/api/auth/register', $this->payload([
            'password' => 'KucingOren2026',
            'password_confirmation' => 'KucingOren2026',
        ]))->assertStatus(422)->assertJsonValidationErrors('password');
    }

    public function test_sandi_tanpa_huruf_besar_ditolak(): void
    {
        Mail::fake();

        $this->postJson('/api/auth/register', $this->payload([
            'password' => 'kucing#oren2026',
            'password_confirmation' => 'kucing#oren2026',
        ]))->assertStatus(422)->assertJsonValidationErrors('password');
    }

    public function test_sandi_lebih_dari_72_byte_ditolak(): void
    {
        Mail::fake();

        $panjang = str_repeat('Aa#1', 20); // 80 byte > batas bcrypt

        $this->postJson('/api/auth/register', $this->payload([
            'password' => $panjang,
            'password_confirmation' => $panjang,
        ]))->assertStatus(422)->assertJsonValidationErrors('password');
    }

    public function test_sandi_memuat_email_atau_nama_ditolak(): void
    {
        Mail::fake();

        $this->postJson('/api/auth/register', $this->payload([
            'password' => 'Budi#Santoso2026',
            'password_confirmation' => 'Budi#Santoso2026',
        ]))->assertStatus(422)->assertJsonValidationErrors('password');
    }

    public function test_sandi_umum_ditolak(): void
    {
        Mail::fake();

        $this->postJson('/api/auth/register', $this->payload([
            'password' => 'deltajalan123',
            'password_confirmation' => 'deltajalan123',
        ]))->assertStatus(422)->assertJsonValidationErrors('password');
    }

    public function test_sandi_kuat_diterima(): void
    {
        Mail::fake();

        $this->postJson('/api/auth/register', $this->payload())
            ->assertOk()
            ->assertJsonPath('needs_verification', true);

        Mail::assertSent(OtpVerificationMail::class);
    }

    // ── HaveIBeenPwned ───────────────────────────────────────────────────

    public function test_sandi_yang_bocor_ditolak(): void
    {
        Mail::fake();
        $this->fakeBreached(self::STRONG);

        $this->postJson('/api/auth/register', $this->payload())
            ->assertStatus(422)
            ->assertJsonValidationErrors('password');
    }

    public function test_hibp_tidak_terjangkau_tidak_memblokir_pendaftaran(): void
    {
        Mail::fake();
        Http::fake([
            'api.pwnedpasswords.com/*' => Http::response('', 500),
        ]);

        // Gagal-terbuka: layanan pihak ketiga yang mati tidak boleh mematikan
        // pendaftaran warga.
        $this->postJson('/api/auth/register', $this->payload())
            ->assertOk()
            ->assertJsonPath('needs_verification', true);
    }

    // ── Konsistensi antar jalur ──────────────────────────────────────────

    public function test_reset_sandi_memakai_kebijakan_yang_sama(): void
    {
        $this->postJson('/api/auth/password/reset', [
            'email' => 'budi.santoso@example.com',
            'code' => '123456',
            'password' => 'lemah123',
            'password_confirmation' => 'lemah123',
        ])->assertStatus(422)->assertJsonValidationErrors('password');
    }

    public function test_login_menolak_input_terlalu_panjang(): void
    {
        $this->postJson('/api/auth/login', [
            'email' => str_repeat('a', 300).'@example.com',
            'password' => 'apa-saja',
        ])->assertStatus(422)->assertJsonValidationErrors('email');

        $this->postJson('/api/auth/login', [
            'email' => 'budi.santoso@example.com',
            'password' => str_repeat('x', 2000),
        ])->assertStatus(422)->assertJsonValidationErrors('password');
    }

    public function test_batas_byte_bcrypt_sesuai_konstanta(): void
    {
        $this->assertSame(12, PasswordPolicy::MIN_LENGTH);
        $this->assertSame(72, PasswordPolicy::MAX_BYTES);
    }
}
