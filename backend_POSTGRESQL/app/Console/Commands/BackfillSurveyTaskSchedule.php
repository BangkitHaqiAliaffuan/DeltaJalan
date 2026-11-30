<?php

namespace App\Console\Commands;

use App\Models\PatrolSchedule;
use App\Models\SurveyTask;
use Illuminate\Console\Command;
use Illuminate\Support\Collection;

/**
 * Isi `survey_tasks.patrol_schedule_id` untuk tugas hasil generate jadwal.
 *
 * ── Mengapa perlu ─────────────────────────────────────────────────────────
 * `PatrolScheduleController::generateTasks()` sejak awal tidak pernah menulis
 * kolom `patrol_schedule_id`, sehingga relasi tugas → jadwal kosong untuk semua
 * baris. Akibatnya tidak ada cara membedakan tugas patroli sungguhan dari baris
 * "ruas jalan" (`TeamController::assignRoads`) yang hidup di tabel yang sama.
 * Generator sudah diperbaiki; command ini merapikan data lama.
 *
 * Aman dijalankan berulang: hanya menyentuh baris yang kolomnya masih NULL.
 */
class BackfillSurveyTaskSchedule extends Command
{
    protected $signature = 'survey-tasks:backfill-schedule
                            {--apply : Tulis perubahan (tanpa ini hanya pratinjau)}';

    protected $description = 'Isi survey_tasks.patrol_schedule_id dari jadwal patroli yang cocok';

    public function handle(): int
    {
        $apply = (bool) $this->option('apply');

        $tasks = SurveyTask::query()
            ->whereNull('patrol_schedule_id')
            ->whereNotNull('tanggal_patroli')
            ->orderBy('tanggal_patroli')
            ->get();

        if ($tasks->isEmpty()) {
            $this->info('Tidak ada tugas yang perlu dirapikan.');

            return self::SUCCESS;
        }

        $schedules = PatrolSchedule::query()
            ->orderByDesc('status')
            ->get()
            ->groupBy('team_id');

        $cocok = 0;
        $tidakCocok = 0;

        foreach ($tasks as $task) {
            $jadwal = $this->cariJadwal($task, $schedules->get($task->team_id, collect()));

            if ($jadwal === null) {
                $tidakCocok++;
                $this->line("  − {$task->tanggal_patroli?->format('Y-m-d')} {$task->kecamatan}: tidak ada jadwal yang cocok");

                continue;
            }

            $cocok++;
            $this->line("  ✓ {$task->tanggal_patroli?->format('Y-m-d')} {$task->kecamatan}: → jadwal {$jadwal->id}");

            if ($apply) {
                $task->update(['patrol_schedule_id' => $jadwal->id]);
            }
        }

        $this->newLine();
        $this->info("Cocok: {$cocok} · tidak cocok: {$tidakCocok} · total diperiksa: {$tasks->count()}");

        if (! $apply) {
            $this->warn('Mode pratinjau. Jalankan ulang dengan --apply untuk menyimpan.');
        }

        return self::SUCCESS;
    }

    /**
     * Jadwal yang paling mungkin melahirkan tugas ini: tim sama, tanggal di dalam
     * rentang jadwal, kecamatan termasuk daftar jadwal, dan hari sesuai pola.
     *
     * @param  Collection<int, PatrolSchedule>  $schedules
     */
    private function cariJadwal(SurveyTask $task, $schedules): ?PatrolSchedule
    {
        $tanggal = $task->tanggal_patroli;
        if ($tanggal === null) {
            return null;
        }

        foreach ($schedules as $schedule) {
            $mulai = $schedule->start_date;
            if ($mulai === null || $tanggal->lt($mulai)) {
                continue;
            }

            $selesai = $schedule->end_date ?? $mulai->copy()->addWeeks(2)->endOfDay();
            if ($tanggal->gt($selesai)) {
                continue;
            }

            $kecamatanList = $schedule->kecamatan_list ?? [];
            if ($kecamatanList !== [] && ! in_array($task->kecamatan, $kecamatanList, true)) {
                continue;
            }

            if (! $schedule->isPatrolDay($tanggal->copy())) {
                continue;
            }

            return $schedule;
        }

        return null;
    }
}
