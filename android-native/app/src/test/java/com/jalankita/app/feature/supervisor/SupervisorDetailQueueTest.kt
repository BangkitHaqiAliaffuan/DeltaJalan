package com.jalankita.app.feature.supervisor

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Penjaga "antrekan inspeksi tanpa jadwal" di sisi klien.
 *
 * Kontrak server: `POST /inspection-queues` menerima `survey_task_id` **opsional**;
 * bila kosong, server membuat kunjungan hari itu (AdHocVisitPlanner). Klien harus
 * benar-benar mengirim tanpa field itu — bukan mengirim id palsu/kosong — supaya
 * jalur otomatis di server yang dipakai.
 */
class SupervisorDetailQueueTest {

    private val akar: File = listOf(
        File("src/main/java/com/jalankita/app"),
        File("app/src/main/java/com/jalankita/app"),
    ).first { it.exists() }

    private fun baca(relatif: String) = File(akar, relatif).readText()

    @Test
    fun `repository mengizinkan survey task id null`() {
        val src = baca("core/data/InspectionRepository.kt")
        assertTrue(
            "queue() harus menerima surveyTaskId nullable",
            src.contains("suspend fun queue(surveyTaskId: String?, reportIds: List<String>"),
        )
    }

    @Test
    fun `view model tidak menolak antrean tanpa sesi`() {
        val src = baca("feature/supervisor/InspectionQueueViewModel.kt")
        assertTrue(
            "queue() harus menerima taskId nullable",
            src.contains("fun queue(taskId: String?, reportIds: List<String>"),
        )
        assertTrue(
            "validasi 'Sesi patroli tidak diketahui' harus hilang",
            !src.contains("Sesi patroli tidak diketahui"),
        )
    }

    @Test
    fun `detail supervisor menyediakan tombol antrekan tanpa jadwal`() {
        val src = baca("feature/supervisor/SupervisorDetailScreen.kt")
        assertTrue(src.contains("Antrekan inspeksi sekarang"))
        assertTrue(
            "callback harus diteruskan ke body detail",
            src.contains("onQueueInspection: (() -> Unit)? = null"),
        )
    }

    @Test
    fun `scaffold memanggil antrean tanpa task id`() {
        val src = baca("feature/supervisor/SupervisorScaffold.kt")
        assertTrue(
            src.contains("inspectionQueueVm.queue(") &&
                src.contains("taskId = null") &&
                src.contains("reportIds = listOf(id)"),
        )
        assertTrue(
            "detail harus dimuat ulang setelah berhasil agar kotak peringatan hilang",
            src.contains("onQueued = { vm.loadDetail(id) }"),
        )
    }

    @Test
    fun `kontrak request mengirim survey task id opsional`() {
        val src = baca("core/network/InspectionModels.kt")
        assertTrue(
            src.contains("@Json(name = \"survey_task_id\") val surveyTaskId: String? = null"),
        )
    }
}
