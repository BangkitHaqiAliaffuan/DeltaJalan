<?php

namespace Tests\Feature;

use App\Contracts\FirebaseTokenVerifier;
use App\Models\User;
use App\Support\VerifiedFirebaseUser;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\Cache;
use Illuminate\Support\Facades\Hash;
use Illuminate\Support\Str;
use Illuminate\Testing\TestResponse;
use Kreait\Firebase\Exception\Auth\FailedToVerifyToken;
use Laravel\Sanctum\Sanctum;
use Mockery\MockInterface;
use Tests\TestCase;

class GoogleAuthTest extends TestCase
{
    use RefreshDatabase;

    private function fakeGoogle(
        string $uid = 'firebase-uid-1',
        string $email = 'warga.google@example.com',
        string $name = 'Warga Google',
        bool $emailVerified = true,
        string $provider = 'google.com',
    ): void {
        $this->mock(FirebaseTokenVerifier::class, function (MockInterface $mock) use ($uid, $email, $name, $emailVerified, $provider) {
            $mock->shouldReceive('verify')
                ->once()
                ->andReturn(new VerifiedFirebaseUser($uid, $email, $name, $emailVerified, $provider));
        });
    }

    private function googleLogin(): TestResponse
    {
        return $this->postJson('/api/auth/google', [
            'firebase_token' => 'firebase-id-token',
        ]);
    }

    /**
     * Token onboarding milik jalur LAMA (legacy). `login()` tidak lagi
     * menerbitkannya — akun Google sekarang langsung dibuat saat login — tetapi
     * endpoint `complete` masih melayani APK lama yang memegang token hidup.
     */
    private function seedOnboardingToken(string $uid = 'firebase-uid-1', array $overrides = []): string
    {
        $token = Str::random(64);
        Cache::put('google_onboarding:'.hash('sha256', $token), array_merge([
            'firebase_uid' => $uid,
            'email' => 'warga.google@example.com',
            'name' => 'Warga Google',
            'user_id' => null,
            'is_new_user' => true,
        ], $overrides), now()->addMinutes(15));

        return $token;
    }

    public function test_user_google_baru_langsung_dibuat_dan_login(): void
    {
        $this->fakeGoogle();

        $response = $this->googleLogin();

        // Tidak ada `needs_onboarding`: akun langsung ada dan token langsung
        // diterbitkan, jadi aplikasi tidak perlu form pendaftaran apa pun.
        $response->assertOk()
            ->assertJsonPath('success', true)
            ->assertJsonPath('needs_onboarding', false)
            ->assertJsonPath('user.role', 'warga')
            ->assertJsonPath('user.name', 'Warga Google')
            ->assertJsonPath('user.email', 'warga.google@example.com')
            ->assertJsonPath('user.phone', null)
            ->assertJsonPath('user.needs_phone', true)
            ->assertJsonPath('user.email_verified', true)
            ->assertJsonStructure(['token', 'user' => ['id']]);

        $user = User::where('email', 'warga.google@example.com')->firstOrFail();

        $this->assertSame('firebase-uid-1', $user->firebase_uid);
        $this->assertNull($user->phone, 'Nomor telepon dilengkapi belakangan, bukan syarat login.');
        $this->assertNotNull($user->email_verified_at, 'Email Google sudah terverifikasi.');
        $this->assertNotEmpty($response->json('token'));

        // Password acak 32 karakter: tidak bisa ditebak, tidak dipakai login.
        $this->assertTrue(Hash::isHashed($user->password));
    }

    public function test_login_google_berulang_tidak_menduplikasi_akun(): void
    {
        $this->fakeGoogle();
        $userId = $this->googleLogin()->assertOk()->json('user.id');

        $this->fakeGoogle();
        $this->googleLogin()->assertOk()
            ->assertJsonPath('user.id', $userId)
            ->assertJsonPath('needs_onboarding', false);

        $this->assertSame(1, User::where('firebase_uid', 'firebase-uid-1')->count());
    }

    public function test_nomor_telepon_dilengkapi_setelah_login_google(): void
    {
        $this->fakeGoogle();
        $token = $this->googleLogin()->assertOk()->json('token');

        $this->withHeader('Authorization', 'Bearer '.$token)
            ->postJson('/api/auth/phone', ['phone' => '081234567890'])
            ->assertOk()
            ->assertJsonPath('user.phone', '081234567890')
            ->assertJsonPath('user.needs_phone', false);
    }

    /**
     * Jalur Google tidak memakai OTP: klaim `email_verified` Firebase sudah
     * membuktikan kepemilikan email, jadi akun dibuat langsung di `complete`.
     */
    public function test_complete_google_membuat_user_dan_langsung_login(): void
    {
        $this->fakeGoogle();

        $onboardingToken = $this->seedOnboardingToken();

        $response = $this->postJson('/api/auth/google/complete', [
            'onboarding_token' => $onboardingToken,
            'phone' => '+6281234567890',
            'password' => 'Kucing#Oren2026',
            'password_confirmation' => 'Kucing#Oren2026',
            // Client tidak boleh bisa mengganti identitas Google.
            'name' => 'Nama Palsu',
            'email' => 'palsu@example.com',
        ]);

        $response->assertOk()
            ->assertJsonPath('success', true)
            ->assertJsonPath('needs_onboarding', false)
            ->assertJsonPath('user.role', 'warga')
            ->assertJsonPath('user.phone', '081234567890')
            ->assertJsonPath('user.needs_phone', false)
            ->assertJsonPath('user.email_verified', true)
            ->assertJsonStructure(['token', 'user' => ['id', 'name', 'email']]);

        $user = User::where('email', 'warga.google@example.com')->firstOrFail();

        $this->assertSame('081234567890', $user->phone);
        $this->assertSame('firebase-uid-1', $user->firebase_uid);
        $this->assertSame('Warga Google', $user->name);
        $this->assertNotNull($user->email_verified_at, 'Email Google sudah terverifikasi.');
        $this->assertTrue(Hash::check('Kucing#Oren2026', $user->password));

        // Akun Google yang punya password tetap bisa login lewat email + password.
        $this->postJson('/api/auth/login', [
            'email' => 'warga.google@example.com',
            'password' => 'Kucing#Oren2026',
        ])->assertOk()
            ->assertJsonPath('success', true)
            ->assertJsonPath('user.role', 'warga')
            ->assertJsonStructure(['token']);
    }

    public function test_complete_google_tidak_menduplikasi_akun_dengan_uid_sama(): void
    {
        $existing = User::factory()->create([
            'role' => 'warga',
            'email' => 'warga.google@example.com',
            'phone' => '081234567890',
            'firebase_uid' => 'firebase-uid-1',
        ]);

        // Simulasikan onboarding_token yang masih hidup (mis. dua request
        // `complete` beruntun karena respons pertama hilang di jaringan).
        $token = Str::random(64);
        Cache::put('google_onboarding:'.hash('sha256', $token), [
            'firebase_uid' => 'firebase-uid-1',
            'email' => 'warga.google@example.com',
            'name' => 'Warga Google',
            'user_id' => null,
            'is_new_user' => true,
        ], now()->addMinutes(15));

        $this->postJson('/api/auth/google/complete', [
            'onboarding_token' => $token,
            'phone' => '081234567890',
            'password' => 'Kucing#Oren2026',
            'password_confirmation' => 'Kucing#Oren2026',
        ])->assertOk()
            ->assertJsonPath('user.id', $existing->id);

        $this->assertSame(1, User::where('firebase_uid', 'firebase-uid-1')->count());
    }

    public function test_complete_google_tanpa_password_ditolak(): void
    {
        $token = $this->seedOnboardingToken();

        $this->postJson('/api/auth/google/complete', [
            'onboarding_token' => $token,
            'phone' => '081234567890',
        ])->assertStatus(422)
            ->assertJsonValidationErrors('password');

        $this->assertDatabaseMissing('users', ['email' => 'warga.google@example.com']);
    }

    public function test_complete_google_password_tidak_cocok_ditolak(): void
    {
        $token = $this->seedOnboardingToken();

        $this->postJson('/api/auth/google/complete', [
            'onboarding_token' => $token,
            'phone' => '081234567890',
            'password' => 'Kucing#Oren2026',
            'password_confirmation' => 'beda12345',
        ])->assertStatus(422)
            ->assertJsonValidationErrors('password');

        $this->assertDatabaseMissing('users', ['email' => 'warga.google@example.com']);
    }

    public function test_phone_duplikat_tidak_menghapus_onboarding_token(): void
    {
        User::factory()->create([
            'role' => 'warga',
            'phone' => '081111111111',
        ]);

        $this->fakeGoogle();
        $token = $this->seedOnboardingToken();

        $this->postJson('/api/auth/google/complete', [
            'onboarding_token' => $token,
            'phone' => '081111111111',
            'password' => 'Kucing#Oren2026',
            'password_confirmation' => 'Kucing#Oren2026',
        ])->assertStatus(422)
            ->assertJsonPath('error_code', 'PHONE_TAKEN');

        // Token onboarding masih bisa dipakai setelah user memperbaiki nomor;
        // akun langsung dibuat karena email sudah diverifikasi Google.
        $this->postJson('/api/auth/google/complete', [
            'onboarding_token' => $token,
            'phone' => '082222222222',
            'password' => 'Kucing#Oren2026',
            'password_confirmation' => 'Kucing#Oren2026',
        ])->assertOk()
            ->assertJsonPath('needs_onboarding', false)
            ->assertJsonPath('user.phone', '082222222222')
            ->assertJsonStructure(['token']);

        $this->assertDatabaseHas('users', [
            'email' => 'warga.google@example.com',
            'phone' => '082222222222',
        ]);
    }

    public function test_onboarding_token_kedaluwarsa_ditolak(): void
    {
        $token = $this->seedOnboardingToken();

        $this->travel(16)->minutes();

        $this->postJson('/api/auth/google/complete', [
            'onboarding_token' => $token,
            'phone' => '081234567890',
            'password' => 'Kucing#Oren2026',
            'password_confirmation' => 'Kucing#Oren2026',
        ])->assertStatus(422)
            ->assertJsonPath('error_code', 'ONBOARDING_EXPIRED');
    }

    public function test_warga_lama_dengan_phone_langsung_login_tanpa_password(): void
    {
        $user = User::factory()->create([
            'role' => 'warga',
            'email' => 'warga.lama@example.com',
            'phone' => '081234567890',
        ]);
        $originalPassword = $user->password;
        $originalName = $user->name;

        $this->fakeGoogle(
            uid: 'firebase-uid-lama',
            email: 'warga.lama@example.com',
            name: 'Nama Google Baru',
        );

        $this->googleLogin()
            ->assertOk()
            ->assertJsonPath('needs_onboarding', false)
            ->assertJsonPath('user.id', $user->id)
            ->assertJsonStructure(['token']);

        $user->refresh();
        $this->assertSame('firebase-uid-lama', $user->firebase_uid);
        $this->assertSame($originalName, $user->name);
        $this->assertSame($originalPassword, $user->password);
    }

    public function test_warga_lama_tanpa_phone_tetap_langsung_login(): void
    {
        $user = User::factory()->create([
            'role' => 'warga',
            'email' => 'warga.tanpa.phone@example.com',
            'phone' => null,
            'password' => Hash::make('passwordlama'),
        ]);

        $this->fakeGoogle(
            uid: 'firebase-uid-tanpa-phone',
            email: 'warga.tanpa.phone@example.com',
            name: 'Nama Google',
        );

        // Tanpa nomor telepon pun login langsung dapat token: nomor hanya
        // pelengkap profil, bukan syarat masuk.
        $token = $this->googleLogin()
            ->assertOk()
            ->assertJsonPath('needs_onboarding', false)
            ->assertJsonPath('user.id', $user->id)
            ->assertJsonPath('user.phone', null)
            ->assertJsonPath('user.needs_phone', true)
            ->json('token');

        $this->assertNotEmpty($token);

        $user->refresh();
        $this->assertTrue(Hash::check('passwordlama', $user->password), 'Sandi lama tidak diubah.');
        $this->assertSame('firebase-uid-tanpa-phone', $user->firebase_uid);
    }

    public function test_akun_staff_ditolak(): void
    {
        User::factory()->create([
            'role' => 'supervisor',
            'email' => 'supervisor@example.com',
            'phone' => '081234567890',
        ]);

        $this->fakeGoogle(email: 'supervisor@example.com');

        $this->googleLogin()
            ->assertStatus(403)
            ->assertJsonPath('error_code', 'GOOGLE_WARGA_ONLY');
    }

    public function test_akun_banned_ditolak(): void
    {
        User::factory()->create([
            'role' => 'warga',
            'email' => 'banned@example.com',
            'phone' => '081234567890',
            'banned_at' => now(),
        ]);

        $this->fakeGoogle(email: 'banned@example.com');

        $this->googleLogin()
            ->assertStatus(403)
            ->assertJsonPath('error_code', 'ACCOUNT_BANNED');
    }

    public function test_provider_selain_google_ditolak(): void
    {
        $this->fakeGoogle(provider: 'password');

        $this->googleLogin()
            ->assertStatus(401)
            ->assertJsonPath('error_code', 'FIREBASE_TOKEN_INVALID');
    }

    public function test_email_belum_verified_ditolak(): void
    {
        $this->fakeGoogle(emailVerified: false);

        $this->googleLogin()
            ->assertStatus(401)
            ->assertJsonPath('error_code', 'FIREBASE_TOKEN_INVALID');
    }

    public function test_token_firebase_invalid_ditolak(): void
    {
        $this->mock(FirebaseTokenVerifier::class, function (MockInterface $mock) {
            $mock->shouldReceive('verify')
                ->once()
                ->andThrow(new FailedToVerifyToken('invalid token'));
        });

        $this->googleLogin()
            ->assertStatus(401)
            ->assertJsonPath('error_code', 'FIREBASE_TOKEN_INVALID');
    }

    public function test_akun_dengan_firebase_uid_berbeda_ditolak(): void
    {
        User::factory()->create([
            'role' => 'warga',
            'email' => 'konflik@example.com',
            'phone' => '081234567890',
            'firebase_uid' => 'firebase-uid-lain',
        ]);

        $this->fakeGoogle(uid: 'firebase-uid-baru', email: 'konflik@example.com');

        $this->googleLogin()
            ->assertStatus(409)
            ->assertJsonPath('error_code', 'FIREBASE_UID_CONFLICT');
    }

    public function test_warga_tanpa_phone_tidak_bisa_akses_endpoint_warga(): void
    {
        $user = User::factory()->create([
            'role' => 'warga',
            'phone' => null,
        ]);

        Sanctum::actingAs($user);

        $this->getJson('/api/warga/reports')
            ->assertStatus(403)
            ->assertJsonPath('error_code', 'PHONE_REQUIRED');
    }

    public function test_me_mengirim_needs_phone(): void
    {
        $user = User::factory()->create([
            'role' => 'warga',
            'phone' => null,
        ]);

        Sanctum::actingAs($user);

        $this->getJson('/api/auth/me')
            ->assertOk()
            ->assertJsonPath('user.needs_phone', true);
    }

    public function test_auth_phone_melengkapi_sesi_lama(): void
    {
        $user = User::factory()->create([
            'role' => 'warga',
            'phone' => null,
        ]);

        Sanctum::actingAs($user);

        $this->postJson('/api/auth/phone', [
            'phone' => '+6281234567890',
        ])->assertOk()
            ->assertJsonPath('user.phone', '081234567890')
            ->assertJsonPath('user.needs_phone', false);
    }
}
