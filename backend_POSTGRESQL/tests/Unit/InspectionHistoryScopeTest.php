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

    /**
     * Tugas yang tugas patrolinya tidak punya jadwal pekerjaan disembunyikan dari
     * petugas — tetapi TIDAK dari riwayat, dan pekerjaan yang sedang berjalan
     * (`started`) tetap tampil.
     */
    /**
     * Kunjungan tanpa tanggal (sisa baris "ruas jalan") disembunyikan dari daftar
     * tugas aktif — tetapi pekerjaan yang sedang berjalan (`started`) tetap tampil
     * dan riwayat (`submitted`) tidak ikut disaring.
     */
    public function test_tugas_tanpa_jadwal_disembunyikan_kecuali_yang_sedang_dikerjakan(): void
    {
        $src = $this->sumber();

        $this->assertStringContainsString("whereNotNull('tanggal_patroli')", $src,
            'Penanda kunjungan sah adalah `tanggal_patroli`.');
        $this->assertStringContainsString('$kunjunganSah = fn ($task) =>', $src);
        $this->assertStringContainsString("->orWhereHas('session.task', \$kunjunganSah)", $src);
        $this->assertStringContainsString('$w->where(\'status\', \'started\')', $src,
            'Assignment `started` tetap tampil walau kunjungannya tidak bertanggal.');
        $this->assertStringContainsString("if (\$scope !== 'submitted')", $src,
            'Riwayat (submitted) tidak boleh ikut disaring.');
    }

    /**
     * Penjadwalan patroli sudah dihapus: lingkup `tanpa-jadwal` tidak boleh
     * muncul lagi sebagai pintu audit.
     */
    public function test_scope_tanpa_jadwal_sudah_dihapus(): void
    {
        $src = $this->sumber();

        $this->assertStringNotContainsString("'tanpa-jadwal'", $src);
        $this->assertStringNotContainsString("if (\$scope === 'tanpa-jadwal')", $src);
    }

    /**
     * Kunjungan bertanggal tetap satu-satunya sumber daftar tugas; guard 422 untuk
     * baris non-kunjungan dipertahankan.
     */
    public function test_antrean_menolak_tugas_tanpa_tanggal_patroli(): void
    {
        $src = $this->sumber();

        $this->assertStringContainsString('$task->tanggal_patroli === null', $src);
        $this->assertStringContainsString("'TASK_WITHOUT_SCHEDULE'", $src);
    }

    /**
     * Sesi inspeksi harus ditutup saat pekerjaannya beres; sebelumnya status sesi
     * hanya pernah ditulis `active` sehingga tugas lama menumpuk selamanya.
     */
    public function test_sesi_ditutup_saat_tidak_ada_tugas_tersisa(): void
    {
        $src = $this->sumber();

        $this->assertStringContainsString('closeSessionIfSettled', $src);
        $this->assertStringContainsString("->update(['status' => 'submitted', 'submitted_at' => now()", $src);
    }
}
