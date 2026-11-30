<?php

namespace App\Services;

use App\Http\Controllers\NativeInspectionController;
use App\Models\Report;
use App\Models\SurveyTask;
use App\Models\SurveyTaskReport;
use App\Models\Uptd;
use App\Models\User;
use App\Notifications\TeamAssignedNotification;
use Illuminate\Database\QueryException;
use Illuminate\Support\Facades\Log;
use Illuminate\Support\Facades\Notification;

/**
 * Membuat **kunjungan hari itu** untuk laporan yang butuh inspeksi tetapi tidak
 * punya jadwal patroli yang cocok.
 *
 * ── Mengapa ada ───────────────────────────────────────────────────────────
 * `NativeInspectionController::queue()` mewajibkan `survey_task_id`. Akibatnya
 * laporan warga yang butuh pengukuran lapangan tertahan ketika kecamatannya
 * belum punya shift patroli — padahal petugas bisa berangkat hari itu juga.
 *
 * Solusinya bukan membuat sesi tanpa tugas (yang akan menyentuh filter daftar,
 * riwayat, dan review), melainkan **membuat tugasnya saat pekerjaan masuk**:
 * satu baris `survey_tasks` bertanggal hari ini dengan `alasan_tugas=pengaduan`.
 * Jalur antrean yang sudah teruji (`queueReportIds`) tetap dipakai apa adanya.
 *
 * ── Idempotensi ───────────────────────────────────────────────────────────
 * Dijamin **data**, bukan kode: unique index parsial
 * `idx_survey_tasks_team_kecamatan_tgl` (team_id, kecamatan, tanggal_patroli,
 * WHERE status='aktif'). Bila dua permintaan berbarengan, salah satunya gagal
 * insert dan kita pakai baris yang menang.
 */
class AdHocVisitPlanner
{
    /** Batas bawaan bila config tidak ada (mis. config lama ter-cache). */
    private const DEFAULT_MAX_PER_DAY = 6;

    /**
     * Apakah antrean otomatis tanpa jadwal diaktifkan.
     */
    public function enabled(): bool
    {
        return (bool) config('inspection.auto_queue', true);
    }

    /**
     * Tim yang paling tepat menangani laporan ini.
     *
     * Urutan: tim yang sudah ditugaskan pada laporan → tim UPTD pemilik
     * kecamatan dengan beban paling ringan hari ini. `Uptd::resolveTeamIdByDistrict`
     * hanya mengambil tim pertama, sehingga UPTD dengan beberapa tim bisa
     * menumpuk di satu tim; di sini beban dihitung lebih dulu.
     */
    public function resolveTeamId(Report $report, ?string $tanggal = null): ?string
    {
        if ($report->assigned_team_id) {
            return (string) $report->assigned_team_id;
        }

        $district = trim((string) $report->district);
        if ($district === '') {
            return null;
        }

        $tanggal ??= now()->toDateString();
        $uptd = Uptd::whereJsonContains('kecamatan_wilayah', $district)->first();
        if ($uptd === null) {
            return null;
        }

        $teams = $uptd->teams()->pluck('id');
        if ($teams->isEmpty()) {
            return null;
        }

        $beban = SurveyTaskReport::query()
            ->whereIn('team_id', $teams)
            ->whereIn('status', ['assigned', 'started', 'submitted'])
            ->whereHas('session.task', fn ($t) => $t->whereDate('tanggal_patroli', $tanggal))
            ->selectRaw('team_id, COUNT(*) as jumlah')
            ->groupBy('team_id')
            ->pluck('jumlah', 'team_id');

        return $teams
            ->sortBy(fn ($id) => (int) ($beban[$id] ?? 0))
            ->first();
    }

    /**
     * Berapa pekerjaan yang sudah dibebankan ke tim ini untuk tanggal tersebut.
     */
    public function bebanHariIni(string $teamId, ?string $tanggal = null): int
    {
        $tanggal ??= now()->toDateString();

        return (int) SurveyTaskReport::query()
            ->where('team_id', $teamId)
            ->whereIn('status', ['assigned', 'started', 'submitted'])
            ->whereHas('session.task', fn ($t) => $t->whereDate('tanggal_patroli', $tanggal))
            ->count();
    }

    /**
     * Kunjungan (tugas) untuk tim + kecamatan pada hari itu — dibuat bila belum ada.
     */
    public function visitForToday(Report $report, ?string $teamId = null, ?string $tanggal = null): ?SurveyTask
    {
        $teamId ??= $this->resolveTeamId($report, $tanggal);
        $district = trim((string) $report->district);
        $tanggal ??= now()->toDateString();

        if ($teamId === null || $district === '') {
            return null;
        }

        $atribut = [
            'team_id' => $teamId,
            'kecamatan' => $district,
            'tanggal_patroli' => $tanggal,
            'status' => 'aktif',
        ];

        try {
            return SurveyTask::firstOrCreate($atribut, [
                'jam_mulai' => config('inspection.default_jam_mulai', '08:00'),
                'jam_selesai' => config('inspection.default_jam_selesai', '16:00'),
                'alasan_tugas' => 'pengaduan',
                'catatan' => 'Kunjungan otomatis dari antrean inspeksi',
                'road_geometry' => [],
            ]);
        } catch (QueryException $e) {
            // Balapan dengan permintaan lain: baris yang menang sudah ada.
            $existing = SurveyTask::where($atribut)->first();
            if ($existing !== null) {
                return $existing;
            }

            // Peluang kecil: baris pemenang belum terlihat pada snapshot transaksi
            // ini. Beri jeda singkat lalu coba sekali lagi sebelum menyerah.
            usleep(50_000);
            $existing = SurveyTask::where($atribut)->first();
            if ($existing !== null) {
                return $existing;
            }

            Log::warning('DeltaJalan: gagal membuat kunjungan otomatis.', [
                'report_code' => $report->report_code,
                'team_id' => $teamId,
                'kecamatan' => $district,
                'error' => $e->getMessage(),
            ]);

            return null;
        }
    }

    /**
     * Apakah laporan sudah punya antrean inspeksi yang masih berlaku.
     *
     * Dipakai SEBELUM membuat kunjungan: tanpa ini, `queueReportIds()` melempar
     * 409 dan pemanggil menyimpulkan "gagal", lalu menandai `[PERLU INSPEKSI]`
     * padahal laporan sudah diantrekan — penanda itu akan menyesatkan supervisor.
     */
    public function sudahDiantrekan(Report $report): bool
    {
        return SurveyTaskReport::where('report_id', $report->id)
            ->whereIn('status', ['assigned', 'started', 'submitted'])
            ->exists();
    }

    /**
     * Antrekan satu laporan tanpa menunggu jadwal.
     *
     * @return array{status: string, visit_id: ?string, reason: ?string}
     *                                                                   `status`: `queued` | `exists` | `disabled` | `no_team` | `capacity` | `failed`
     */
    public function queue(Report $report, int $actorId): array
    {
        if ($this->sudahDiantrekan($report)) {
            return ['status' => 'exists', 'visit_id' => null, 'reason' => 'laporan sudah punya antrean inspeksi'];
        }

        if (! $this->enabled()) {
            return ['status' => 'disabled', 'visit_id' => null, 'reason' => 'auto_queue dimatikan'];
        }

        $teamId = $this->resolveTeamId($report);
        if ($teamId === null) {
            return ['status' => 'no_team', 'visit_id' => null, 'reason' => 'tim untuk kecamatan ini tidak ditemukan'];
        }

        $maks = (int) config('inspection.auto_visit_max_per_day', self::DEFAULT_MAX_PER_DAY);
        if ($maks > 0 && $this->bebanHariIni($teamId) >= $maks) {
            return ['status' => 'capacity', 'visit_id' => null, 'reason' => "beban tim sudah mencapai {$maks} pekerjaan hari ini"];
        }

        $visit = $this->visitForToday($report, $teamId);
        if ($visit === null) {
            return ['status' => 'failed', 'visit_id' => null, 'reason' => 'kunjungan gagal dibuat'];
        }

        try {
            app(NativeInspectionController::class)->enqueueForReport(
                task: $visit,
                report: $report,
                actorId: $actorId,
            );
        } catch (\Throwable $e) {
            // Balapan: permintaan lain mengantrekan laporan ini lebih dulu.
            if ($this->sudahDiantrekan($report)) {
                return ['status' => 'exists', 'visit_id' => $visit->id, 'reason' => 'laporan sudah diantrekan permintaan lain'];
            }

            Log::warning('DeltaJalan: gagal mengantrekan laporan ke kunjungan otomatis.', [
                'report_code' => $report->report_code,
                'visit_id' => $visit->id,
                'error' => $e->getMessage(),
            ]);

            return ['status' => 'failed', 'visit_id' => $visit->id, 'reason' => $e->getMessage()];
        }

        // Petugas tim diberi tahu bahwa ada pekerjaan hari ini (best-effort).
        $this->notifyTeam($visit, $report);

        return ['status' => 'queued', 'visit_id' => $visit->id, 'reason' => null];
    }

    /**
     * Beri tahu petugas tim bahwa ada pekerjaan baru hari ini.
     *
     * Tanpa ini, laporan yang masuk siang hanya terlihat kalau petugas membuka
     * daftar tugas; pengingat pagi (09:00) sudah lewat. Notifikasi bersifat
     * best-effort: kegagalan pengiriman tidak boleh menggagalkan antrean.
     */
    private function notifyTeam(SurveyTask $visit, Report $report): void
    {
        try {
            $petugas = User::where('team_id', $visit->team_id)
                ->where('role', 'petugas')
                ->get();

            if ($petugas->isEmpty()) {
                return;
            }

            Notification::send($petugas, new TeamAssignedNotification(
                report: $report,
                assignedBy: 'Sistem (kunjungan otomatis)',
                teamName: $visit->team?->name,
            ));
        } catch (\Throwable $e) {
            Log::warning('DeltaJalan: gagal mengirim notifikasi kunjungan otomatis.', [
                'report_code' => $report->report_code,
                'visit_id' => $visit->id,
                'error' => $e->getMessage(),
            ]);
        }
    }
}
