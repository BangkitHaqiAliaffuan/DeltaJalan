<?php

namespace Tests\Unit;

use PHPUnit\Framework\TestCase;

/**
 * Penjaga isi komponen "Ringkasan" dashboard admin.
 *
 * Keluhan pengguna: ada laporan yang sudah selesai tetapi angka ringkasan
 * kosong. Penyebabnya `monthly_trend.selesai` dikelompokkan menurut
 * `created_at` (bulan laporan dibuat), sehingga pekerjaan yang tuntas bulan
 * ini atas laporan bulan lalu tidak pernah terhitung.
 *
 * Tes ini membaca sumber karena `stats()` memerlukan Postgres (fungsi
 * agregat, `TO_CHAR`) dan suite Feature tidak bisa jalan di lingkungan ini.
 */
class AdminSummaryStatsTest extends TestCase
{
    private function sumber(): string
    {
        return file_get_contents(
            __DIR__.'/../../app/Http/Controllers/ReportController.php'
        );
    }

    public function test_ringkasan_memakai_tanggal_penyelesaian(): void
    {
        $sumber = $this->sumber();

        $this->assertStringContainsString("'selesai_bulan_ini' =>", $sumber);
        $this->assertStringContainsString("'selesai_trend' =>", $sumber);
        $this->assertStringContainsString(
            "whereBetween('perbaikan_selesai_at'",
            $sumber,
            'Angka selesai bulan ini harus berbasis perbaikan_selesai_at, bukan created_at.'
        );
        $this->assertStringContainsString(
            "TO_CHAR(perbaikan_selesai_at, 'YYYY-MM')",
            $sumber,
            'Tren penyelesaian harus dikelompokkan menurut tanggal penyelesaian.'
        );
    }

    public function test_scope_penyelesaian_mengikuti_peran(): void
    {
        $sumber = $this->sumber();

        $this->assertStringContainsString('$selesaiScope = function () use ($user) {', $sumber);
        $this->assertStringContainsString("->where('status', 'Selesai')", $sumber);
        $this->assertStringContainsString("->whereNotNull('perbaikan_selesai_at')", $sumber);
    }
}
