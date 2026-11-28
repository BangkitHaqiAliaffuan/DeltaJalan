<?php

namespace Tests\Unit;

use Tests\TestCase;

/**
 * Penjaga lingkup daftar tugas inspeksi.
 *
 * Sebelumnya `GET /api/inspection-tasks` hanya mengembalikan assignment
 * berstatus `assigned`/`started` tanpa cara meminta yang sudah dikirim,
 * sehingga riwayat inspeksi petugas tidak mungkin dibangun tanpa endpoint
 * baru. Parameter `status` menutup celah itu:
 *   - `active` (bawaan) → perilaku lama, tidak berubah;
 *   - `submitted` → hanya hasil yang sudah dikirim (riwayat);
 *   - `all` → gabungan keduanya.
 *
 * Tes ini membaca sumber controller (tanpa database) karena suite Feature
 * membutuhkan PostgreSQL yang tidak tersedia di mesin pengembangan.
 */
class InspectionHistoryScopeTest extends TestCase
{
    private function sumber(): string
    {
        $path = app_path('Http/Controllers/NativeInspectionController.php');
        $this->assertFileExists($path);

        return (string) file_get_contents($path);
    }

    public function test_scope_bawaan_tetap_hanya_tugas_aktif(): void
    {
        $src = $this->sumber();

        $this->assertStringContainsString(
            "\$request->query('status', 'active')",
            $src,
            'Scope bawaan harus `active` agar perilaku lama tidak berubah.'
        );
        $this->assertStringContainsString("'submitted' => ['submitted']", $src);
        $this->assertStringContainsString("'all' => array_merge(self::ACTIVE, ['submitted'])", $src);
        $this->assertStringContainsString('default => self::ACTIVE', $src);
    }

    public function test_riwayat_memuat_relasi_hasil_dan_foto(): void
    {
        $src = $this->sumber();

        $this->assertStringContainsString(
            "with(['report', 'session.task', 'result.photos'])",
            $src,
            'Daftar riwayat harus memuat `result.photos` agar pengukuran & bukti bisa ditampilkan.'
        );
    }

    public function test_riwayat_diurutkan_dari_yang_terakhir_dikirim(): void
    {
        $src = $this->sumber();

        $this->assertStringContainsString("latest('submitted_at')", $src);
    }
}
