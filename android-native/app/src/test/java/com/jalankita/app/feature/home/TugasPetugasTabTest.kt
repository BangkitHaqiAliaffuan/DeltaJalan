package com.jalankita.app.feature.home

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Penjaga tab Tugas petugas setelah penyederhanaan (docs/plan-enhance-uiux-tugas-petugas.md).
 *
 * Aturan yang dikunci:
 * - tab dibagi dua pilar: Inspeksi Laporan + Perbaikan Aktif,
 * - daftar "Kunjungan Inspeksi Tim" (`GET /survei`) tidak boleh muncul lagi,
 * - tugas perbaikan memakai pagination & filter server-side (tidak lagi
 *   terpotong di 20 baris pertama).
 */
class TugasPetugasTabTest {

    private val akar: File = listOf(
        File("src/main/java/com/jalankita/app"),
        File("app/src/main/java/com/jalankita/app"),
    ).first { it.exists() }

    private fun baca(relatif: String): String = File(akar, relatif).readText()

    @Test
    fun `tab tugas dibagi dua pilar`() {
        val layar = baca("feature/home/TugasScreen.kt")
        assertTrue(layar.contains("INSPEKSI(\"Inspeksi Laporan\")"))
        assertTrue(layar.contains("PERBAIKAN(\"Perbaikan Aktif\")"))
        assertTrue("KPI ringkas wajib ada.", layar.contains("KpiStrip("))
        assertTrue(
            "Daftar inspeksi memakai InspectionTaskListScreen.",
            layar.contains("InspectionTaskListScreen("),
        )
    }

    @Test
    fun `kunjungan inspeksi tim dari survei tidak dipakai lagi`() {
        val layar = baca("feature/home/TugasScreen.kt")
        assertFalse(layar.contains("loadSurveys"))
        assertFalse(layar.contains("Kunjungan Inspeksi Tim"))

        val tabs = baca("feature/home/Tabs.kt")
        assertFalse(
            "Baris sesi patroli lama harus hilang dari tab Laporan/Tugas.",
            tabs.contains("PatrolSessionRow"),
        )
    }

    @Test
    fun `tugas perbaikan memakai pagination dan filter server`() {
        val vm = baca("feature/home/DashboardViewModel.kt")
        assertTrue(vm.contains("repo.teamTaskPage("))
        assertTrue("Halaman dikirim ke server.", vm.contains("page = halaman"))
        assertTrue("Pencarian dikirim ke server.", vm.contains("query = teamTaskQuery"))
        assertTrue("Filter PCI dikirim ke server.", vm.contains("pci = teamTaskPci"))
        assertTrue("Urutan dikirim ke server.", vm.contains("sortBy = teamTaskSort.sortBy"))
        assertTrue(
            "Halaman berikutnya diakumulasi untuk tombol muat lebih banyak.",
            vm.contains("allTeamTasks + r.data.items"),
        )

        val layar = baca("feature/home/TugasScreen.kt")
        assertTrue(layar.contains("vm.loadTeamTasks()"))
        assertTrue(layar.contains("teamTaskLastPage"))
    }

    @Test
    fun `kpi memakai angka server bukan hitungan lokal`() {
        val vm = baca("feature/home/DashboardViewModel.kt")
        assertTrue(vm.contains("repo.teamTaskCount(statusDeadline = \"terlambat\")"))
        assertTrue(vm.contains("repo.teamTaskCount(selesaiHariIni = true)"))
    }

    @Test
    fun `filter perbaikan punya label dan outline`() {
        val layar = baca("feature/home/TugasScreen.kt")

        // Label kelompok filter: pengguna harus tahu itu filter apa.
        assertTrue(layar.contains("FilterGroup(title = \"Status\")"))
        assertTrue(layar.contains("FilterGroup(title = \"Prioritas (PCI)\")"))
        assertTrue(layar.contains("FilterGroup(title = \"Urutkan\")"))

        // Pill tidak aktif wajib berlatar putih + outline, bukan abu tanpa tepi.
        assertTrue(layar.contains(".background(if (selected) BrandBlue else Color.White)"))
        assertTrue(layar.contains("color = if (selected) BrandBlue else Color(0xFFCBD5E1)"))

        // Ada jalan keluar cepat dari kombinasi filter.
        assertTrue(layar.contains("Reset filter"))
        assertTrue(baca("feature/home/DashboardViewModel.kt").contains("fun resetTeamTaskFilter()"))
    }
}
