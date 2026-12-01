package com.jalankita.app.core.data

import com.jalankita.app.core.network.ApiService
import com.jalankita.app.core.network.ReportItemDto
import com.jalankita.app.core.network.StatsDto
import com.jalankita.app.core.network.WargaMapData
import retrofit2.HttpException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Akses endpoint dashboard petugas (replikasi home.tsx).
 * Pola mengikuti [ReportRepository]: tanpa exception, 401 → [UnauthorizedException].
 */
@Singleton
class DashboardRepository @Inject constructor(
    private val api: ApiService,
) {
    /** GET /api/reports/stats. */
    suspend fun stats(): DashboardResult<StatsDto> = runCatchingDashboard {
        api.reportStats().data ?: throw Exception("Statistik kosong.")
    }

    /** GET /api/reports?user_reports=true&limit= — laporan milik sendiri. */
    suspend fun myReports(limit: Int = 10): DashboardResult<List<ReportItemDto>> =
        runCatchingDashboard {
            // Sejak petugas tidak lagi membuat laporan, kartu "Terbaru" menampilkan
            // laporan yang ia tangani (milik timnya) — scope bawaan petugas di server.
            val res = api.reports(limit = limit)
            if (!res.success) throw Exception(res.message ?: "Gagal memuat laporan.")
            res.data.orEmpty()
        }

    /** GET /api/reports?limit=3&team_tasks=1 — tugas tim (difilter aktif di VM). */
    suspend fun teamTasks(limit: Int = 3): DashboardResult<List<ReportItemDto>> =
        runCatchingDashboard {
            val res = api.reports(teamTasks = true, limit = limit)
            if (!res.success) throw Exception(res.message ?: "Gagal memuat tugas.")
            res.data.orEmpty()
        }

    /**
     * GET /api/reports?team_tasks=1 — satu halaman tugas perbaikan tim.
     *
     * Semua filter dikerjakan server (q/status/pci/sort) supaya tugas ke-21 dan
     * seterusnya tidak hilang. Sebelumnya hanya `teamTasks(limit=20)` tanpa
     * parameter `page`, jadi daftar terpotong diam-diam.
     */
    suspend fun teamTaskPage(
        page: Int = 1,
        limit: Int = 10,
        status: String? = null,
        query: String? = null,
        pci: String? = null,
        sortBy: String? = null,
        order: String? = null,
    ): DashboardResult<HistoryPage> = runCatchingDashboard {
        val res = api.reports(
            teamTasks = true,
            limit = limit,
            page = page,
            status = status?.takeIf { it.isNotBlank() },
            q = query?.takeIf { it.isNotBlank() },
            pci = pci?.takeIf { it.isNotBlank() },
            sortBy = sortBy?.takeIf { it.isNotBlank() },
            order = order?.takeIf { it.isNotBlank() },
        )
        if (!res.success) throw Exception(res.message ?: "Gagal memuat tugas perbaikan.")
        HistoryPage(
            items = res.data.orEmpty(),
            total = res.total,
            page = res.page,
            lastPage = res.lastPage,
        )
    }

    /**
     * Dua angka KPI yang tidak ada di `/reports/stats` (yang hanya total, bukan
     * per hari): tugas lewat tenggat dan pekerjaan yang tuntas hari ini.
     * `limit=1` cukup karena yang dipakai hanya `total`.
     */
    suspend fun teamTaskCount(
        statusDeadline: String? = null,
        selesaiHariIni: Boolean = false,
    ): DashboardResult<Int> = runCatchingDashboard {
        val res = api.reports(
            teamTasks = true,
            limit = 1,
            statusDeadline = statusDeadline?.takeIf { it.isNotBlank() },
            selesaiHariIni = selesaiHariIni.takeIf { it },
        )
        if (!res.success) throw Exception(res.message ?: "Gagal memuat ringkasan tugas.")
        res.total
    }

    /** GET /api/reports — laporan yang pernah ditangani (milik tim + milik sendiri). */
    suspend fun history(
        limit: Int = 20,
        page: Int = 1,
        status: String? = null,
        query: String? = null,
    ): DashboardResult<HistoryPage> = runCatchingDashboard {
        val res = api.reports(
            limit = limit,
            page = page,
            status = status,
            q = query?.takeIf { it.isNotBlank() },
        )
        if (!res.success) throw Exception(res.message ?: "Gagal memuat riwayat.")
        HistoryPage(
            items = res.data.orEmpty(),
            total = res.total,
            page = res.page,
            lastPage = res.lastPage,
        )
    }

    /** GET /api/reports/{id} — 403 bila bukan laporan sendiri/tim. */
    suspend fun detail(id: String): DashboardResult<ReportItemDto> = runCatchingDashboard {
        try {
            api.reportDetail(id).data ?: throw Exception("Laporan tidak ditemukan.")
        } catch (e: HttpException) {
            if (e.code() == 403) {
                throw Exception("Anda hanya dapat melihat laporan Anda sendiri atau tim Anda.")
            }
            throw e
        }
    }

    /** GET /api/reports/map-data — sebaran untuk tab Peta petugas. */
    suspend fun mapData(): DashboardResult<WargaMapData> = runCatchingDashboard {
        val res = api.petugasMapData()
        if (!res.success || res.data == null) throw Exception(res.message ?: "Gagal memuat peta.")
        res.data
    }

    private suspend fun <T> runCatchingDashboard(block: suspend () -> T): DashboardResult<T> {
        return try {
            DashboardResult.Success(block())
        } catch (e: HttpException) {
            if (e.code() == 401) throw UnauthorizedException()
            DashboardResult.Error("Terjadi kesalahan (${e.code()}).", code = e.code())
        } catch (e: UnauthorizedException) {
            throw e
        } catch (e: Exception) {
            DashboardResult.Error(
                e.message ?: "Tidak dapat terhubung ke server.",
                kind = classifyFailure(e),
            )
        }
    }
}

/** Satu halaman riwayat + info paginasi (kontrak index: total/page/last_page). */
data class HistoryPage(
    val items: List<ReportItemDto> = emptyList(),
    val total: Int = 0,
    val page: Int = 1,
    val lastPage: Int = 1,
)

/**
 * Hasil operasi dashboard tanpa exception (401 dilempar sebagai
 * [UnauthorizedException]).
 *
 * [Error] membawa **kode HTTP** (null bila gagal sebelum ada respons) dan
 * [ErrorKind] hasil klasifikasi. Sebelumnya hanya ada pesan teks, sehingga
 * pemanggil harus menebak "offline atau bukan" dari isi pesan — sumber cacat
 * antrean offline. Gunakan [Error.isNetwork] / [Error.isPermanent].
 */
sealed interface DashboardResult<out T> {
    data class Success<T>(val data: T) : DashboardResult<T>

    data class Error(
        val message: String,
        val code: Int? = null,
        val kind: ErrorKind = if (code == null) ErrorKind.NETWORK else classifyStatus(code),
        /**
         * `error_code` dari body server (mis. `CAPTCHA_REQUIRED`, `PHOTO_TOO_OLD`).
         * Dipakai antrean offline untuk membedakan "soal captcha perlu dijawab"
         * dari penolakan permanen biasa. Null bila server tidak mengirimnya.
         */
        val errorCode: String? = null,
    ) : DashboardResult<Nothing> {
        /** Gangguan sementara — layak disimpan ke antrean offline & dicoba ulang. */
        val isNetwork: Boolean get() = kind == ErrorKind.NETWORK

        /** Ditolak server (4xx) — mengulang tidak akan pernah berhasil. */
        val isPermanent: Boolean get() = kind == ErrorKind.SERVER

        /** Penolakan karena captcha: bisa diselesaikan pengguna, bukan gagal. */
        val isCaptcha: Boolean
            get() = errorCode in setOf(
                "CAPTCHA_REQUIRED", "CAPTCHA_INVALID",
                "CAPTCHA_EXPIRED", "CAPTCHA_ATTEMPTS_EXCEEDED",
            )
    }
}
