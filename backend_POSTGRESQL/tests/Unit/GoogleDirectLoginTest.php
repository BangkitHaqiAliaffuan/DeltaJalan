<?php

namespace Tests\Unit;

use PHPUnit\Framework\TestCase;

/**
 * Kontrak "login Google = akun langsung dibuat".
 *
 * Regresi yang dijaga: `GoogleAuthController::login` pernah hanya mengembalikan
 * `onboarding_token` untuk email baru, sehingga pengguna wajib mengisi form
 * (nomor telepon + kata sandi) sebelum punya sesi. Sekarang akun dibuat di
 * dalam `login` dan token Sanctum diterbitkan saat itu juga.
 */
class GoogleDirectLoginTest extends TestCase
{
    private function source(string $relative): string
    {
        $path = dirname(__DIR__, 2).'/'.$relative;

        $this->assertFileExists($path, "Sumber tidak ditemukan: $relative");

        return (string) file_get_contents($path);
    }

    public function test_login_membuat_akun_warga_baru_langsung(): void
    {
        $controller = $this->source('app/Http/Controllers/GoogleAuthController.php');

        $this->assertStringContainsString(
            'WargaRegistrationService $registrations',
            $controller,
            'login() harus menyuntikkan WargaRegistrationService untuk membuat akun.',
        );
        $this->assertStringContainsString('$registrations->create([', $controller);
        $this->assertStringContainsString("'phone' => null", $controller);
        $this->assertStringContainsString(
            "'firebase_uid' => \$identity->uid",
            $controller,
            'Akun baru harus langsung ditautkan ke UID Firebase.',
        );
    }

    public function test_login_tidak_lagi_mengembalikan_onboarding(): void
    {
        $controller = $this->source('app/Http/Controllers/GoogleAuthController.php');

        $this->assertStringNotContainsString(
            'onboardingResponse(',
            $controller,
            'Respons onboarding tidak boleh dipakai lagi oleh login().',
        );
        $this->assertStringNotContainsString(
            'blank($user->phone)',
            $controller,
            'Akun tanpa nomor telepon tetap boleh login (nomor pelengkap profil).',
        );
    }

    public function test_pembuatan_akun_warga_menerima_phone_null(): void
    {
        $service = $this->source('app/Services/WargaRegistrationService.php');

        $this->assertStringContainsString(
            "\$phone = filled(\$payload['phone'] ?? null) ? (string) \$payload['phone'] : null;",
            $service,
        );
        $this->assertStringContainsString(
            '$phoneQuery = $phone === null ? null : User::where(\'phone\', $phone);',
            $service,
            'Cek keunikan nomor harus dilewati bila nomor belum ada.',
        );

        $guard = $this->source('app/Support/WargaAccountGuard.php');
        $this->assertStringContainsString(
            'public static function applyOnboarding(User $user, ?string $phone, string $uid): void',
            $guard,
        );
    }

    public function test_endpoint_complete_dipertahankan_untuk_apk_lama(): void
    {
        $routes = $this->source('routes/api.php');
        $this->assertStringContainsString('/auth/google/complete', $routes);

        $controller = $this->source('app/Http/Controllers/GoogleAuthController.php');
        $this->assertStringContainsString('public function complete(', $controller);
        $this->assertStringContainsString('@deprecated', $controller);
    }
}
