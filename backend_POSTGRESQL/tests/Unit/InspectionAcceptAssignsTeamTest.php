<?php

namespace Tests\Unit;

use PHPUnit\Framework\TestCase;

/**
 * Penjaga A1 — laporan hasil inspeksi tidak boleh berhenti di `Disetujui`
 * tanpa tim pelaksana (lihat docs/analisis-alur-android-native.md §A1).
 *
 * Kontrak yang dijaga:
 * - `accept()` menulis `assigned_team_id` dari assignment + status `Ditugaskan`,
 * - tersedia perintah penyapu untuk data lama (`reports:assign-inspection-team`).
 *
 * Dibaca sebagai sumber karena suite Feature butuh Postgres (tidak tersedia
 * di lingkungan ini).
 */
class InspectionAcceptAssignsTeamTest extends TestCase
{
    private function sumberController(): string
    {
        return file_get_contents(
            __DIR__.'/../../app/Http/Controllers/NativeInspectionController.php'
        );
    }

    public function test_accept_menulis_tim_pelaksana_dan_status_ditugaskan(): void
    {
        $sumber = $this->sumberController();

        $posisi = strpos($sumber, "if (\$action === 'accept') {");
        $this->assertNotFalse($posisi, 'Cabang accept() harus ada.');

        $badan = substr($sumber, $posisi, 3000);

        $this->assertStringContainsString('$timPelaksana = $assignment->team_id;', $badan);
        $this->assertStringContainsString("\$perubahan['assigned_team_id'] = \$timPelaksana;", $badan);
        $this->assertStringContainsString("\$perubahan['status'] = 'Ditugaskan';", $badan);
        $this->assertStringContainsString("\$perubahan['ditugaskan_at'] = now();", $badan);
        $this->assertStringNotContainsString(
            "\$report->update(['status' => 'Disetujui']);",
            $badan,
            'Accept tidak boleh lagi menyetel Disetujui tanpa tim.'
        );
    }

    public function test_tersedia_perintah_penyapu_data_lama(): void
    {
        $berkas = __DIR__.'/../../app/Console/Commands/AssignInspectionTeam.php';
        $this->assertFileExists($berkas);

        $sumber = file_get_contents($berkas);
        $this->assertStringContainsString('reports:assign-inspection-team', $sumber);
        $this->assertStringContainsString("->where('status', 'Disetujui')", $sumber);
        $this->assertStringContainsString("->whereNull('assigned_team_id')", $sumber);
        $this->assertStringContainsString("'assigned_team_id' => \$timId", $sumber);
        $this->assertStringContainsString('--dry-run', $sumber);
    }
}
