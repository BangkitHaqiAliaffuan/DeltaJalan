<?php

namespace App\Console\Commands;

use App\Models\Report;
use App\Models\SurveyTaskReport;
use Illuminate\Console\Command;

/**
 * Memperbaiki laporan yang tertahan di status `Disetujui` TANPA tim pelaksana.
 *
 * Sebelum perbaikan A1 (1 Des 2026), `NativeInspectionController::accept()`
 * hanya menulis `status = 'Disetujui'` tanpa `assigned_team_id`. Laporan seperti
 * itu tidak pernah muncul di daftar tugas petugas (yang difilter
 * `assigned_team_id`) dan tidak bisa ditugaskan lewat `approve-and-assign`
 * (hanya menerima `Menunggu Review`/`Ditinjau`).
 *
 * Perintah ini mengambil tim dari assignment inspeksi yang sudah `accepted`,
 * lalu memindahkan laporan ke `Ditugaskan` supaya bisa dikerjakan.
 *
 * Pemakaian:
 *   php artisan reports:assign-inspection-team --dry-run
 *   php artisan reports:assign-inspection-team
 */
class AssignInspectionTeam extends Command
{
    protected $signature = 'reports:assign-inspection-team
        {--dry-run : Tampilkan laporan yang akan diperbaiki tanpa menyimpan}
        {--limit=500 : Jumlah maksimum laporan yang diproses sekali jalan}';

    protected $description = 'Tugaskan tim pelaksana pada laporan hasil inspeksi yang tertahan di status Disetujui';

    public function handle(): int
    {
        $dryRun = (bool) $this->option('dry-run');
        $limit = max(1, (int) $this->option('limit'));

        $laporan = Report::query()
            ->where('status', 'Disetujui')
            ->whereNull('assigned_team_id')
            ->orderBy('created_at')
            ->limit($limit)
            ->get(['id', 'report_code', 'road_name', 'district', 'status']);

        if ($laporan->isEmpty()) {
            $this->info('Tidak ada laporan Disetujui tanpa tim. Tidak ada yang perlu diperbaiki.');

            return self::SUCCESS;
        }

        $diperbaiki = 0;
        $dilewati = 0;

        foreach ($laporan as $report) {
            $timId = SurveyTaskReport::query()
                ->where('report_id', $report->id)
                ->where('status', 'accepted')
                ->orderByDesc('submitted_at')
                ->orderByDesc('assigned_at')
                ->value('team_id');

            if (! $timId) {
                $dilewati++;
                $this->line("  lewat  {$report->report_code} — tidak ada assignment inspeksi yang diterima");

                continue;
            }

            if ($dryRun) {
                $this->line("  akan   {$report->report_code} → tim {$timId}");
                $diperbaiki++;

                continue;
            }

            $report->update([
                'status' => 'Ditugaskan',
                'assigned_team_id' => $timId,
                'assigned_at' => now(),
                'ditugaskan_at' => now(),
            ]);
            $diperbaiki++;

            $this->line("  ubah   {$report->report_code} → Ditugaskan (tim {$timId})");
        }

        $this->newLine();
        $this->info(sprintf(
            '%s %d laporan, %d dilewati (tanpa assignment accepted).',
            $dryRun ? 'Akan memperbaiki' : 'Memperbaiki',
            $diperbaiki,
            $dilewati,
        ));

        if ($dryRun) {
            $this->comment('Jalankan tanpa --dry-run untuk menyimpan perubahan.');
        }

        return self::SUCCESS;
    }
}
