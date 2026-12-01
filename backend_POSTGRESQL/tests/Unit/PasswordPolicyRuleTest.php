<?php

namespace Tests\Unit;

use App\Rules\PasswordPolicy;
use PHPUnit\Framework\TestCase;

/**
 * Uji aturan sandi tanpa database maupun jaringan (cek kebocoran dimatikan).
 * Cakupan HIBP diuji pada tests/Feature/PasswordPolicyTest.php yang memerlukan
 * DB SQLite.
 */
class PasswordPolicyRuleTest extends TestCase
{
    /** @return list<string> */
    private function violations(string $password, ?string $email = null, ?string $name = null): array
    {
        $errors = [];
        $rule = new PasswordPolicy($email, $name, checkBreaches: false);

        $rule->validate('password', $password, function (string $message) use (&$errors): void {
            $errors[] = $message;
        });

        return $errors;
    }

    public function test_sandi_kuat_tidak_melanggar(): void
    {
        $this->assertSame([], $this->violations('Kucing#Oren2026'));
    }

    public function test_panjang_minimum_dan_maksimum(): void
    {
        $this->assertNotSame([], $this->violations('Kucing#2026'), '11 karakter harus ditolak.');
        $this->assertSame([], $this->violations('Kucing#Oren26'), '12 karakter harus diterima.');

        $delapan_puluh = str_repeat('Aa#1', 20);
        $pesan = $this->violations($delapan_puluh);
        $this->assertNotSame([], $pesan);
        $this->assertStringContainsString('72 byte', $pesan[0]);
    }

    public function test_setiap_kelas_karakter_diwajibkan(): void
    {
        $this->assertNotSame([], $this->violations('kucing#oren2026'), 'tanpa huruf besar');
        $this->assertNotSame([], $this->violations('KUCING#OREN2026'), 'tanpa huruf kecil');
        $this->assertNotSame([], $this->violations('KucingOrenTebal'), 'tanpa angka & simbol');
        $this->assertNotSame([], $this->violations('KucingOren2026'), 'tanpa simbol');
    }

    public function test_spasi_di_tepi_dan_karakter_kontrol_ditolak(): void
    {
        $this->assertNotSame([], $this->violations(' Kucing#Oren2026'));
        $this->assertNotSame([], $this->violations('Kucing#Oren2026 '));
        $this->assertNotSame([], $this->violations("Kucing#Oren\t2026"));
    }

    public function test_tidak_boleh_memuat_email_atau_nama(): void
    {
        $this->assertNotSame([], $this->violations('Budi#Santoso2026', 'budi.santoso@example.com'));
        $this->assertNotSame([], $this->violations('Kucing#Oren2026', 'kucing.oren@example.com'));
        $this->assertNotSame([], $this->violations('Kucing#Oren2026', null, 'Oren Wijaya'));
    }

    public function test_nama_pendek_tidak_membuat_false_positive(): void
    {
        // Nama "Al" hanya 2 huruf: tidak boleh memaksa sandi menolak kata umum.
        $this->assertSame([], $this->violations('Kucing#Oren2026', null, 'Al'));
    }

    public function test_kata_sandi_umum_ditolak(): void
    {
        $this->assertNotSame([], $this->violations('Deltajalan123'));
        $this->assertNotSame([], $this->violations('password1234'));
    }

    public function test_rules_mengembalikan_required_string_confirmed(): void
    {
        $rules = PasswordPolicy::rules('a@b.c', 'Nama');
        $this->assertContains('required', $rules);
        $this->assertContains('string', $rules);
        $this->assertContains('confirmed', $rules);

        $tanpaKonfirmasi = PasswordPolicy::rules('a@b.c', 'Nama', confirmed: false);
        $this->assertNotContains('confirmed', $tanpaKonfirmasi);
    }
}
