<?php

namespace Tests\Unit;

use Tests\TestCase;

/**
 * Penjaga daftar laporan (GET /api/reports) setelah petugas berhenti membuat laporan.
 *
 * Aturan yang dijaga:
 *  1. Petugas melihat laporan yang ia buat ATAU yang ditugaskan ke timnya —
 *     itulah "laporan yang pernah ia tangani" (bukan hanya buatannya sendiri).
 *  2. Warga TIDAK boleh mendapat daftar global saat memanggil tanpa `user_reports`
 *     (pertahanan berlapis; halaman web petugas juga dijaga di klien).
 *  3. Payload memuat `user_id` agar klien bisa membedakan pemilik laporan —
 *     tombol Hapus hanya sah untuk pemilik (`ReportController::destroy`).
 */
class ReportListScopeTest extends TestCase
{
    private function baca(string $relatif): string
    {
        $isi = file_get_contents(base_path($relatif));
        $this->assertIsString($isi, "Berkas {$relatif} tidak ditemukan.");

        return (string) $isi;
    }

    public function test_petugas_melihat_laporan_tim_dan_buatannya(): void
    {
        $src = $this->baca('app/Http/Controllers/ReportController.php');

        $this->assertStringContainsString("} elseif (\$user->role === 'petugas') {", $src);
        $this->assertMatchesRegularExpression(
            "/role === 'petugas'\)[\s\S]{0,260}?where\('user_id', \\\$user->id\)[\s\S]{0,120}?orWhere\('assigned_team_id', \\\$user->team_id\)/",
            $src,
            'Scope petugas harus mencakup laporan yang ditugaskan ke timnya.',
        );
    }

    public function test_warga_tidak_bisa_melihat_daftar_global(): void
    {
        $src = $this->baca('app/Http/Controllers/ReportController.php');

        $this->assertMatchesRegularExpression(
            "/elseif \(\\\$user->role === 'warga'\) \{[\s\S]{0,400}?where\('user_id', \\\$user->id\)/",
            $src,
            'Tanpa blok ini, GET /reports tanpa user_reports membocorkan laporan warga lain.',
        );
    }

    public function test_payload_memuat_pemilik_laporan(): void
    {
        $src = $this->baca('app/Http/Controllers/ReportController.php');

        $this->assertStringContainsString("'user_id' => \$report->user_id,", $src);
    }
}
