package com.jalankita.app.feature.supervisor

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Penjaga konsistensi status & filter di layar supervisor.
 *
 * Keluhan pengguna: tidak semua kartu menampilkan status yang jelas, filter
 * masih berupa deretan chip yang harus digeser, dan "Selesai" belum tersedia
 * sebagai filter padahal backend sudah mendukungnya.
 *
 * Aturan sekarang:
 * - setiap kartu supervisor memakai `StatusBadge` (satu komponen pill),
 * - filter status/sumber berupa `FilterDropdown`, bukan chip,
 * - opsi "Selesai" tersedia dan memetakan ke `filterStatus = "Selesai"`.
 */
class SupervisorStatusFilterTest {

    private val akar: File = listOf(
        File("src/main/java/com/jalankita/app"),
        File("app/src/main/java/com/jalankita/app"),
    ).first { it.exists() }

    private fun baca(relatif: String): String = File(akar, relatif).readText()

    @Test
    fun `kartu antrean review menampilkan status`() {
        val layar = baca("feature/supervisor/SupervisorReviewScreen.kt")
        val posisiFungsi = layar.indexOf("private fun ReviewQueueRow")
        val posisiBadge = layar.indexOf("StatusBadge(raw = report.status")
        assertTrue("ReviewQueueRow harus ada.", posisiFungsi >= 0)
        assertTrue(
            "ReviewQueueRow wajib menampilkan pill status laporan.",
            posisiBadge > posisiFungsi,
        )
    }

    @Test
    fun `kartu hasil inspeksi memakai pill bersama`() {
        val layar = baca("feature/supervisor/InspectionReviewScreen.kt")
        assertTrue(
            "Chip hardcoded harus diganti StatusBadge agar gayanya seragam.",
            layar.contains("StatusBadge(raw = \"Menunggu Review\""),
        )
    }

    @Test
    fun `kartu jadwal patroli memakai pill bersama`() {
        val layar = baca("feature/supervisor/PatrolListScreen.kt")
        assertTrue(
            "Badge Aktif/Nonaktif memakai StatusBadge.",
            layar.contains("StatusBadge("),
        )
        assertFalse(
            "Badge buatan sendiri tidak boleh tersisa.",
            layar.contains("if (aktif) Color(0xFFF0FDF4)"),
        )
    }

    @Test
    fun `kartu laporan memakai pill status bersama`() {
        val kartu = baca("ui/components/report/ReportCard.kt")
        assertTrue(
            "ReportCard wajib memakai StatusBadge pada cabang tanpa label inspeksi.",
            kartu.contains("StatusBadge("),
        )
    }

    @Test
    fun `filter supervisor berupa dropdown dan menyertakan selesai`() {
        val dashboard = baca("feature/supervisor/SupervisorDashboardScreen.kt")
        assertTrue("Dashboard wajib memakai FilterDropdown.", dashboard.contains("FilterDropdown("))
        assertFalse("Chip status lama harus hilang.", dashboard.contains("StatusTab("))
        assertTrue(
            "Opsi Selesai wajib ada di dropdown.",
            dashboard.contains("FilterOption(\"selesai\", \"Selesai\""),
        )

        val review = baca("feature/supervisor/SupervisorReviewScreen.kt")
        assertTrue("Antrean review wajib memakai FilterDropdown.", review.contains("FilterDropdown("))
        assertFalse("Chip sumber lama harus hilang.", review.contains("FilterChip("))
    }

    @Test
    fun `filter selesai memetakan ke status selesai`() {
        val vm = baca("feature/supervisor/SupervisorViewModel.kt")
        assertTrue(
            "selectTab wajib memetakan kunci selesai ke status \"Selesai\".",
            vm.contains("\"selesai\" -> \"Selesai\""),
        )
    }

    @Test
    fun `komponen dropdown filter menargetkan sentuh 44 dp`() {
        val komponen = baca("ui/components/FilterDropdown.kt")
        assertTrue(
            "Tombol dropdown minimal 44 dp.",
            komponen.contains(".height(44.dp)"),
        )
        assertFalse(
            "Menu tidak boleh memakai LazyColumn (menyebabkan crash di DropdownMenu).",
            komponen.contains("LazyColumn("),
        )
    }
}
