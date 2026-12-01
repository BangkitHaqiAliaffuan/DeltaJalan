<?php

namespace Tests\Unit;

use PHPUnit\Framework\TestCase;

/**
 * Penjaga privasi detail laporan lewat `GET /api/reports/{id}`.
 *
 * `ReportController::show()` sebelumnya hanya membatasi peran `petugas`.
 * Akibatnya token `warga` bisa membaca laporan warga lain bila memanggil
 * endpoint ini langsung (mis. dari peta). Endpoint warga yang benar adalah
 * `GET /api/warga/reports/{id}` yang sudah dibatasi `user_id`.
 */
class ReportDetailWargaGuardTest extends TestCase
{
    private function sumber(): string
    {
        return file_get_contents(
            __DIR__.'/../../app/Http/Controllers/ReportController.php'
        );
    }

    public function test_detail_laporan_membatasi_warga_pada_laporannya_sendiri(): void
    {
        $sumber = $this->sumber();

        $posisiShow = strpos($sumber, 'public function show(string $id)');
        $this->assertNotFalse($posisiShow);

        $badanShow = substr($sumber, $posisiShow, 4000);

        $this->assertStringContainsString('if ($user && $user->role === \'warga\') {', $badanShow);
        $this->assertStringContainsString(
            'if ((string) $report->user_id !== (string) $user->id) {',
            $badanShow
        );
        $this->assertStringContainsString('403', $badanShow);
    }
}
