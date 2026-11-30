package com.jalankita.app.feature.home

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Penjaga semantik "Laporan Ditangani" untuk petugas.
 *
 * Latar belakang: petugas tidak lagi membuat laporan sendiri (hanya warga).
 * Karena itu tab/daftar laporan petugas harus menampilkan laporan yang pernah
 * ia tangani (milik timnya), bukan `user_reports=true` (hanya buatan sendiri).
 *
 * Dibaca sebagai sumber karena proyek tidak punya UI test Compose.
 */
class LaporanDitanganiTest {

    private fun baca(relatif: String): String =
        File("src/main/java/com/jalankita/app", relatif).readText()

    @Test
    fun `riwayat petugas memakai scope laporan yang ditangani`() {
        val repo = baca("core/data/DashboardRepository.kt")

        assertFalse(
            "history() tidak boleh lagi meminta user_reports=true (hanya milik sendiri)",
            repo.contains("userReports = true"),
        )
        assertTrue(
            "Kartu Terbaru juga memakai scope yang sama agar konsisten",
            repo.contains("val res = api.reports(limit = limit)"),
        )
    }

    @Test
    fun `label tab dan kartu memakai kata Ditangani`() {
        val chrome = baca("feature/home/components/Chrome.kt")
        assertTrue(chrome.contains("LAPORAN(\"Ditangani\")"))

        val extras = baca("feature/home/components/DashboardExtras.kt")
        assertTrue(extras.contains("\"Laporan Ditangani\""))
        assertTrue(extras.contains("\"Laporan Ditangani Terbaru\""))
        assertTrue(extras.contains("Laporan yang pernah diurus"))

        val tabs = baca("feature/home/Tabs.kt")
        assertTrue(tabs.contains("Belum ada laporan yang ditangani"))
        assertFalse(
            "Empty state lama (\"Upload laporan pertama\") tidak relevan lagi",
            tabs.contains("Upload laporan pertama Anda"),
        )
    }
}
