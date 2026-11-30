<?php

namespace Tests\Unit;

use Tests\TestCase;

/**
 * Penjaga "inspeksi tetap bisa tanpa jadwal".
 *
 * Aturan yang dijaga:
 *  1. `POST /inspection-queues` boleh dipanggil **tanpa** `survey_task_id`; server
 *     membuat kunjungan hari itu lewat AdHocVisitPlanner.
 *  2. Triase otomatis mencoba kunjungan otomatis sebelum menandai `[PERLU INSPEKSI]`.
 *  3. Kunjungan otomatis idempoten (unique index tim·kecamatan·tanggal), dibatasi
 *     kuota harian, dan memilih tim dengan beban paling ringan.
 *  4. Pengingat pagi ikut menyasar kunjungan yang tidak berasal dari pola jadwal.
 *  5. Supervisor bisa menyaring laporan yang menunggu inspeksi.
 *
 * Dibaca sebagai sumber (tanpa database) karena suite Feature membutuhkan driver
 * SQLite/PostgreSQL yang tidak selalu tersedia di mesin pengembangan.
 */
class InspectionWithoutScheduleTest extends TestCase
{
    private function baca(string $relatif): string
    {
        $path = base_path($relatif);
        $this->assertFileExists($path);

        return (string) file_get_contents($path);
    }

    public function test_antrean_boleh_tanpa_survey_task_id(): void
    {
        $src = $this->baca('app/Http/Controllers/NativeInspectionController.php');

        $this->assertStringContainsString("'survey_task_id' => 'nullable|exists:survey_tasks,id'", $src);
        $this->assertStringContainsString('AdHocVisitPlanner::class)->visitForToday', $src);
        $this->assertStringContainsString("'TEAM_NOT_RESOLVED'", $src);
        $this->assertStringContainsString("'MIXED_DISTRICTS'", $src);
        $this->assertStringNotContainsString(
            "'survey_task_id wajib diisi.'",
            $src,
            'Antrean tanpa jadwal tidak boleh ditolak lagi.'
        );
    }

    public function test_triase_membuat_kunjungan_otomatis_sebelum_menandai_tertunda(): void
    {
        $src = $this->baca('app/Services/ReportTriageHook.php');

        $this->assertStringContainsString('AdHocVisitPlanner::class)->queue', $src);
        $this->assertStringContainsString("in_array(\$hasil['status'], ['queued', 'exists'], true)", $src);
        // Penanda masih dipakai sebagai jejak audit bila kunjungan gagal dibuat.
        $this->assertStringContainsString('$this->markPending($report, $hasil[\'reason\'])', $src);
    }

    public function test_laporan_sudah_diantrekan_tidak_ditandai_tertunda(): void
    {
        $planner = $this->baca('app/Services/AdHocVisitPlanner.php');

        // Tanpa pemeriksaan ini, antrean ganda ditangkap sebagai kegagalan (409)
        // lalu ditandai [PERLU INSPEKSI] padahal laporannya sudah masuk antrean.
        $this->assertStringContainsString('sudahDiantrekan', $planner);
        $this->assertStringContainsString("'status' => 'exists'", $planner);
        $this->assertStringContainsString("whereIn('status', ['assigned', 'started', 'submitted'])", $planner);
    }

    public function test_planner_idempoten_dan_menghormati_kuota(): void
    {
        $src = $this->baca('app/Services/AdHocVisitPlanner.php');

        $this->assertStringContainsString('SurveyTask::firstOrCreate', $src);
        $this->assertStringContainsString('QueryException', $src, 'Balapan insert harus memakai baris pemenang.');
        $this->assertStringContainsString("config('inspection.auto_visit_max_per_day'", $src);
        $this->assertStringContainsString("config('inspection.auto_queue'", $src);
        $this->assertStringContainsString("'alasan_tugas' => 'pengaduan'", $src);
    }

    public function test_planner_memberi_tahu_petugas_dan_mencoba_ulang_saat_balapan(): void
    {
        $src = $this->baca('app/Services/AdHocVisitPlanner.php');

        // Celah #5: laporan yang masuk siang tidak boleh hanya terlihat di daftar.
        $this->assertStringContainsString('TeamAssignedNotification', $src);
        $this->assertStringContainsString('$this->notifyTeam($visit, $report)', $src);
        $this->assertStringContainsString("where('role', 'petugas')", $src);

        // Celah #6: baris pemenang bisa belum terlihat pada snapshot transaksi ini.
        $this->assertStringContainsString('usleep(50_000)', $src);
    }

    public function test_planner_memilih_tim_beban_terendah(): void
    {
        $src = $this->baca('app/Services/AdHocVisitPlanner.php');

        $this->assertStringContainsString('$report->assigned_team_id', $src, 'Tim yang sudah ditugaskan dipakai lebih dulu.');
        $this->assertStringContainsString('sortBy(fn ($id) => (int) ($beban[$id] ?? 0))', $src);
        $this->assertStringContainsString('bebanHariIni', $src);
    }

    public function test_pengingat_pagi_menyasar_kunjungan_hari_ini(): void
    {
        $src = $this->baca('app/Console/Commands/PatrolMorningReminder.php');

        // Penjadwalan sudah dihapus: pengingat hanya menyisir kunjungan bertanggal
        // hari ini, tanpa daftar "tim yang sudah dikirimi" dari pola jadwal.
        $this->assertStringNotContainsString('$timSudahDikirimi', $src);
        $this->assertStringNotContainsString('PatrolSchedule', $src);
        $this->assertStringContainsString("SurveyTask::whereDate('tanggal_patroli'", $src);
    }

    public function test_supervisor_bisa_menyaring_laporan_menunggu_inspeksi(): void
    {
        $src = $this->baca('app/Http/Controllers/ReportController.php');

        $this->assertStringContainsString("if (\$request->boolean('needs_inspection'))", $src);
        $this->assertStringContainsString("'%[PERLU INSPEKSI]%'", $src);
    }

    public function test_konfigurasi_antrean_otomatis_tersedia(): void
    {
        $src = $this->baca('config/inspection.php');

        $this->assertStringContainsString("'auto_queue'", $src);
        $this->assertStringContainsString("'auto_visit_max_per_day'", $src);
    }
}
