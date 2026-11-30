<?php

namespace App\Console\Commands;

use App\Models\InspectionSession;
use App\Models\Report;
use App\Models\SurveyTaskReport;
use Illuminate\Console\Command;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Log;

/**
 * Bersihkan tugas inspeksi yang tugas patrolinya tidak punya jadwal pekerjaan.
 *
 * ── Latar belakang ────────────────────────────────────────────────────────
 * Daftar tugas petugas kini menyembunyikan assignment yang `survey_tasks`-nya
 * tidak punya `tanggal_patroli` (baris "ruas jalan" dari `assignRoads`). Data
 * lama tetap ada di database, sehingga laporannya akan tersangkut di status
 * `Ditugaskan`: petugas tidak melihat tugasnya dan `inspection-queues/candidates`
 * mengecualikan laporan yang punya assignment aktif.
 *
 * Command ini melakukan hal yang sama dengan tombol "Batalkan" supervisor
 * (`DELETE /api/inspection-tasks/{id}`): hapus assignment yang BELUM dikerjakan,
 * hapus sesi bila kosong, kembalikan laporan ke `Menunggu Review`.
 *
 * Assignment `started`/`submitted` TIDAK disentuh — pekerjaan yang sudah berjalan
 * atau menunggu review tidak boleh dihapus.
 */
class CleanupUnscheduledInspections extends Command
{
    protected $signature = 'inspections:cleanup-unscheduled
                            {--apply : Hapus benar-benar (tanpa ini hanya pratinjau)}';

    protected $description = 'Batalkan tugas inspeksi yang tidak punya jadwal pekerjaan (tanggal patroli kosong/dibatalkan)';

    public function handle(): int
    {
        $apply = (bool) $this->option('apply');

        $assignments = SurveyTaskReport::with(['session.task', 'report'])
            ->where('status', 'assigned')
            ->whereHas('session.task', fn ($t) => $t->where(
                fn ($w) => $w->whereNull('tanggal_patroli')->orWhere('status', 'dibatalkan')
            ))
            ->get();

        if ($assignments->isEmpty()) {
            $this->info('Tidak ada tugas inspeksi tanpa jadwal yang perlu dibersihkan.');

            return self::SUCCESS;
        }

        foreach ($assignments as $assignment) {
            $kode = $assignment->report?->report_code ?? '-';
            $this->line("  • {$kode} · assignment {$assignment->id} · sesi {$assignment->inspection_session_id}");
        }

        $this->newLine();
        $this->info('Total tugas yang akan dibatalkan: '.$assignments->count());

        if (! $apply) {
            $this->warn('Mode pratinjau. Jalankan ulang dengan --apply untuk mengeksekusi.');

            return self::SUCCESS;
        }

        $dibatalkan = 0;

        foreach ($assignments as $assignment) {
            DB::transaction(function () use ($assignment, &$dibatalkan) {
                $fresh = SurveyTaskReport::whereKey($assignment->id)->lockForUpdate()->first();
                if ($fresh === null || $fresh->status !== 'assigned') {
                    return;
                }

                $sessionId = $fresh->inspection_session_id;
                $reportId = $fresh->report_id;

                $fresh->delete();

                $tersisa = SurveyTaskReport::where('inspection_session_id', $sessionId)->exists();
                if (! $tersisa) {
                    InspectionSession::whereKey($sessionId)->delete();
                }

                $report = Report::find($reportId);
                if ($report && in_array($report->status, ['Ditugaskan', 'Ditinjau'], true)) {
                    $report->update(['status' => 'Menunggu Review']);
                }

                $dibatalkan++;
            });
        }

        Log::info('DeltaJalan: pembersihan tugas inspeksi tanpa jadwal.', ['jumlah' => $dibatalkan]);

        $this->info("Selesai: {$dibatalkan} tugas dibatalkan, laporan dikembalikan ke Menunggu Review.");

        return self::SUCCESS;
    }
}
