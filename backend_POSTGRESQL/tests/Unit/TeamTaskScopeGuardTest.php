<?php

namespace Tests\Unit;

use PHPUnit\Framework\TestCase;

/**
 * Penjaga kontrak filter `GET /api/reports` yang dipakai tab Tugas petugas
 * (Android native). Dibaca sebagai sumber karena tes ini tidak butuh DB.
 *
 * Temuan crosscheck (docs/plan-enhance-uiux-tugas-petugas.md §7.2 B1):
 * petugas TANPA tim yang memanggil `?team_tasks=1` dulu menerima SELURUH
 * laporan aplikasi karena blok filter hanya berjalan bila `team_id` ada.
 */
class TeamTaskScopeGuardTest extends TestCase
{
    private function sumber(): string
    {
        return file_get_contents(
            __DIR__.'/../../app/Http/Controllers/ReportController.php'
        );
    }

    public function test_petugas_tanpa_tim_tidak_melihat_seluruh_laporan(): void
    {
        $sumber = $this->sumber();

        $this->assertStringContainsString("elseif (\$user->role === 'petugas') {", $sumber);
        $this->assertStringContainsString("whereRaw('1 = 0')", $sumber);
    }

    public function test_filter_district_tersedia_untuk_daftar_laporan(): void
    {
        $sumber = $this->sumber();

        $this->assertStringContainsString("\$request->filled('district')", $sumber);
        $this->assertStringContainsString("LOWER(district) = ?", $sumber);
    }

    public function test_filter_selesai_hari_ini_memakai_waktu_penyelesaian(): void
    {
        $sumber = $this->sumber();

        $this->assertStringContainsString("\$request->boolean('selesai_hari_ini')", $sumber);
        $this->assertStringContainsString("whereDate('perbaikan_selesai_at'", $sumber);
    }
}
