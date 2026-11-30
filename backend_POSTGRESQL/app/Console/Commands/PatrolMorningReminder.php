<?php

namespace App\Console\Commands;

use App\Models\SurveyTask;
use App\Models\User;
use App\Notifications\PatrolMorningNotification;
use Carbon\Carbon;
use Illuminate\Console\Command;
use Illuminate\Support\Facades\Notification;

/**
 * Pengingat pagi untuk kunjungan inspeksi tim hari ini.
 *
 * Sejak penjadwalan patroli dihapus (30 Nov 2026), satu-satunya sumber
 * pekerjaan adalah `survey_tasks` bertanggal hari ini — dibuat oleh
 * `AdHocVisitPlanner` saat laporan warga butuh inspeksi, atau oleh supervisor
 * lewat `POST /survei`. Tidak ada lagi pola mingguan yang menyisir
 * `patrol_schedules`.
 */
class PatrolMorningReminder extends Command
{
    protected $signature = 'patrol:reminder-morning';

    protected $description = 'Send 09:00 reminder to petugas with inspection visit today';

    private const DAY_MAP = [
        'Minggu' => 0, 'Senin' => 1, 'Selasa' => 2, 'Rabu' => 3,
        'Kamis' => 4, 'Jumat' => 5, 'Sabtu' => 6,
    ];

    public function handle(): int
    {
        $today = Carbon::today();
        $todayName = array_search((int) $today->format('w'), self::DAY_MAP);
        if ($todayName === false) {
            return 0;
        }

        $kunjungan = SurveyTask::whereDate('tanggal_patroli', $today->format('Y-m-d'))
            ->where('status', 'aktif')
            ->whereNotNull('team_id')
            ->get()
            ->groupBy('team_id');

        $sent = 0;

        foreach ($kunjungan as $teamId => $tasks) {
            $petugas = User::where('team_id', $teamId)->where('role', 'petugas')->get();
            if ($petugas->isEmpty()) {
                continue;
            }

            $kecList = $tasks->pluck('kecamatan')->filter()->unique()->values()->toArray();

            Notification::send($petugas, new PatrolMorningNotification(
                teamName: (string) ($tasks->first()->team?->name ?? 'Tim Satgas'),
                kecamatan: $kecList,
                hari: (string) $todayName,
                tanggal: $today->format('Y-m-d'),
                jamMulai: (string) ($tasks->first()->jam_mulai ?? '09:00'),
                jamSelesai: (string) ($tasks->first()->jam_selesai ?? '16:00'),
            ));
            $sent++;
        }

        $this->info("Inspection morning reminder: {$sent} teams notified.");

        return 0;
    }
}
