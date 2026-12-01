<?php

namespace Tests\Unit;

use Tests\TestCase;

/**
 * Penjaga fitur "reset kata sandi warga via kode email".
 *
 * Aturan yang dijaga:
 *  1. Endpoint hanya untuk role warga; akun banned / email belum terverifikasi /
 *     email sintetis Telegram tidak boleh menerima kode.
 *  2. `forgot` selalu membalas 200 generik (tanpa token/penanda akun) — anti-enumerasi.
 *  3. Cooldown & batas kirim dihitung untuk SEMUA email, bukan hanya yang terdaftar.
 *  4. Kode disimpan sebagai HMAC-SHA256 dan dibandingkan `hash_equals`.
 *  5. Reset sukses mencabut seluruh token Sanctum.
 *  6. Produksi dengan MAIL_MAILER=log ditolak keras (`MAIL_NOT_CONFIGURED`).
 *
 * Dibaca sebagai sumber (tanpa database) mengikuti pola tes Unit repo ini.
 */
class PasswordResetGuardsTest extends TestCase
{
    private function baca(string $relatif): string
    {
        $isi = file_get_contents(base_path($relatif));
        $this->assertIsString($isi, "Berkas {$relatif} tidak ditemukan.");

        return (string) $isi;
    }

    public function test_rute_reset_password_terdaftar_dengan_throttle(): void
    {
        $rute = $this->baca('routes/api.php');

        $this->assertStringContainsString("Route::post('/auth/password/forgot'", $rute);
        $this->assertStringContainsString("Route::post('/auth/password/reset'", $rute);
        // Limiter bernama: per IP + per email (lihat AppServiceProvider).
        $this->assertStringContainsString("PasswordResetController::class, 'forgot'])->middleware('throttle:auth-password')", $rute);
        $this->assertStringContainsString("PasswordResetController::class, 'reset'])->middleware('throttle:auth-password')", $rute);
    }

    public function test_hanya_warga_terverifikasi_yang_berhak_menerima_kode(): void
    {
        $svc = $this->baca('app/Services/PasswordResetService.php');

        $this->assertStringContainsString("->where('role', 'warga')", $svc);
        $this->assertStringContainsString("->whereNull('banned_at')", $svc);
        $this->assertStringContainsString("->whereNotNull('email_verified_at')", $svc);
        $this->assertStringContainsString('@telegram.jalankita.lokal', $svc,
            'Email sintetis Telegram tidak punya kotak masuk dan harus ditolak.');
    }

    public function test_respons_forgot_tidak_membocorkan_keberadaan_akun(): void
    {
        $ctl = $this->baca('app/Http/Controllers/PasswordResetController.php');

        // Satu pesan untuk semua hasil; tidak ada token/penanda akun di respons.
        $this->assertStringContainsString('private const FORGOT_MESSAGE', $ctl);
        $this->assertStringNotContainsString('reset_token', $ctl);
        $this->assertStringNotContainsString('needs_verification', $ctl);

        // Cabang "user tidak ditemukan" tetap membalas 200.
        $this->assertMatchesRegularExpression(
            '/\$user === null[\s\S]{0,400}?\'success\' => true/s',
            $ctl,
            'Email tanpa akun berhak tetap dibalas 200 dengan pesan yang sama.',
        );
    }

    public function test_batas_kirim_dihitung_sebelum_pencarian_akun(): void
    {
        $ctl = $this->baca('app/Http/Controllers/PasswordResetController.php');

        $posisiBatas = strpos($ctl, 'registerSendAttempt');
        $posisiCariUser = strpos($ctl, 'findEligibleUser');

        $this->assertNotFalse($posisiBatas);
        $this->assertNotFalse($posisiCariUser);
        $this->assertLessThan(
            $posisiCariUser,
            $posisiBatas,
            'Batas/cooldown harus dicatat untuk semua email, sebelum akun dicari.',
        );

        $this->assertStringContainsString("'RESET_COOLDOWN'", $ctl);
        $this->assertStringContainsString("'RESET_SEND_LIMIT'", $ctl);
    }

    public function test_kode_disimpan_sebagai_hmac_dan_dibandingkan_constant_time(): void
    {
        $svc = $this->baca('app/Services/PasswordResetService.php');

        $this->assertStringContainsString("hash_hmac('sha256', \$code, (string) config('app.key'))", $svc);
        $this->assertStringContainsString('hash_equals(', $svc);
        $this->assertStringContainsString("'RESET_INVALID'", $svc);
        $this->assertStringContainsString("'RESET_EXPIRED'", $svc);
        $this->assertStringContainsString("'RESET_ATTEMPTS_EXCEEDED'", $svc);
    }

    public function test_reset_sukses_mencabut_semua_token_dan_membuka_kunci_login(): void
    {
        $ctl = $this->baca('app/Http/Controllers/PasswordResetController.php');

        $this->assertStringContainsString('$user->tokens()->delete();', $ctl);
        $this->assertStringContainsString('forceFill([\'password\' =>', $ctl);
        $this->assertStringContainsString('$throttle->clear(', $ctl);
        $this->assertStringContainsString('Log::info(', $ctl, 'Reset harus meninggalkan jejak audit.');
        $this->assertStringContainsString("'digits:6'", $ctl);
        // Kebijakan sandi sekarang terpusat di App\Rules\PasswordPolicy, bukan
        // aturan `min:8` yang ditulis ulang di controller.
        $this->assertStringContainsString('PasswordPolicy::rules(', $ctl);
        $this->assertStringNotContainsString("'min:8'", $ctl, 'Aturan sandi tidak boleh diduplikasi di controller.');
    }

    public function test_produksi_dengan_mailer_log_ditolak_keras(): void
    {
        $ctl = $this->baca('app/Http/Controllers/PasswordResetController.php');

        $this->assertStringContainsString("config('mail.default') === 'log'", $ctl);
        $this->assertStringContainsString("'MAIL_NOT_CONFIGURED'", $ctl);
        $this->assertStringContainsString("'EMAIL_SEND_FAILED'", $ctl);
        $this->assertStringNotContainsString('implements ShouldQueue', $this->baca('app/Mail/ResetPasswordMail.php'),
            'Mailable reset tidak boleh ber-queue: tanpa queue:work email tidak akan pernah terkirim.');
    }

    public function test_konfigurasi_reset_tersedia(): void
    {
        $cfg = $this->baca('config/password_reset.php');

        foreach (['otp_ttl_minutes', 'otp_length', 'otp_max_attempts', 'cooldown_seconds', 'max_sends_per_hour'] as $kunci) {
            $this->assertStringContainsString("'{$kunci}'", $cfg);
        }
    }
}
