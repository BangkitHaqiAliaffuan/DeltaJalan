package com.jalankita.app.feature.home

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Penjaga privasi peta: marker menampilkan sebaran seluruh kabupaten, tetapi
 * detail hanya boleh dibuka untuk laporan yang memang boleh dibaca peran itu.
 *
 * Kontrak server:
 * - `GET /warga/reports/{id}` hanya melayani laporan milik warga sendiri,
 * - `GET /reports/{id}` melayani petugas untuk laporan sendiri/timnya.
 */
class PetaDetailGuardTest {

    private val akar: File = listOf(
        File("src/main/java/com/jalankita/app"),
        File("app/src/main/java/com/jalankita/app"),
    ).first { it.exists() }

    private fun baca(relatif: String): String = File(akar, relatif).readText()

    @Test
    fun `peta warga hanya membuka laporan milik sendiri`() {
        val layar = baca("feature/warga/WargaPetaScreen.kt")
        assertTrue(layar.contains("detailAllowed = { report ->"))
        assertTrue(layar.contains("report.userId == currentUserId"))
    }

    @Test
    fun `peta petugas hanya membuka laporan sendiri atau timnya`() {
        val layar = baca("feature/home/PetugasPetaScreen.kt")
        assertTrue(layar.contains("detailAllowed = { report ->"))
        assertTrue(layar.contains("report.userId == user.id"))
        assertTrue(layar.contains("report.assignedTeamId == user.teamId"))
    }

    @Test
    fun `kartu marker menyembunyikan tautan detail bila tidak diizinkan`() {
        val peta = baca("ui/map/ReportMapScreen.kt")
        assertTrue(peta.contains("detailAllowed: (MapReportDto) -> Boolean"))
        assertTrue(peta.contains("clickable(enabled = bolehBuka"))
        assertTrue(
            "Pengguna harus diberi tahu alasannya, bukan layar galat setelah diketuk.",
            peta.contains("Laporan pengguna lain — detail tidak dapat dibuka"),
        )
    }

    @Test
    fun `dto marker memuat pemilik dan tim`() {
        val model = baca("core/network/WargaModels.kt")
        assertTrue(model.contains("@Json(name = \"user_id\") val userId: Long?"))
        assertTrue(model.contains("@Json(name = \"assigned_team_id\") val assignedTeamId: String?"))
    }
}
