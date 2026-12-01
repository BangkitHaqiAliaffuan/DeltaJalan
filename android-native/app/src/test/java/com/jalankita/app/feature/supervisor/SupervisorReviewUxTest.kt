package com.jalankita.app.feature.supervisor

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Penjaga UX layar review supervisor (tab "Laporan Warga" + "Hasil Inspeksi").
 *
 * Keluhan: detail laporan saat menyetujui/menolak tidak rapi dan tidak nyaman,
 * serta keputusan inspeksi tidak memberi umpan balik karena dialog langsung
 * menutup sebelum permintaan selesai.
 */
class SupervisorReviewUxTest {

    private val akar: File = listOf(
        File("src/main/java/com/jalankita/app"),
        File("app/src/main/java/com/jalankita/app"),
    ).first { it.exists() }

    private fun baca(relatif: String): String = File(akar, relatif).readText()

    @Test
    fun `aksi setujui dan tolak menempel di bawah layar detail`() {
        val detail = baca("feature/supervisor/SupervisorDetailScreen.kt")

        assertTrue("Bilah aksi tetap harus ada.", detail.contains("private fun SupervisorActionBar("))
        assertTrue(
            "Bilah aksi wajib dipanggil dari layar detail, bukan dari dalam gulungan.",
            detail.contains("SupervisorActionBar(") && detail.contains("Modifier.weight(1f)"),
        )
        assertTrue("Harus aman dari gesture bar.", detail.contains("navigationBarsPadding()"))
        assertFalse(
            "Footer aksi lama di ujung gulungan harus hilang.",
            detail.contains("item { DetailFooter("),
        )
        // Tolak harus outline merah, bukan tombol netral seperti sebelumnya.
        assertTrue(detail.contains("BorderStroke(1.dp, ErrorRed)"))
    }

    @Test
    fun `dialog setujui menjelaskan akibat keputusan`() {
        val detail = baca("feature/supervisor/SupervisorDetailScreen.kt")

        assertTrue(detail.contains("primaryEnabled = !busy"))
        assertTrue(
            "Judul dialog menyertakan kode/jalan laporan.",
            detail.contains("subtitle = listOfNotNull(detail.reportCode"),
        )
        assertTrue(
            "Supervisor harus tahu aplikasi bisa meminta memilih tim.",
            detail.contains("aplikasi akan meminta Anda memilih tim"),
        )
    }

    @Test
    fun `keputusan inspeksi tidak menutup dialog sebelum selesai`() {
        val layar = baca("feature/supervisor/InspectionReviewScreen.kt")

        assertFalse(
            "Dialog tidak boleh ditutup langsung setelah vm.review dipanggil.",
            layar.contains("showActions = false\n        },"),
        )
        assertTrue(
            "Dialog ditutup otomatis setelah item hilang dari daftar (sukses).",
            layar.contains("vm.results.none { it.id == selectedId }"),
        )
        assertTrue(
            "Gagal keputusan ditampilkan di dalam dialog.",
            layar.contains("vm.actionError?.let { pesan ->"),
        )
        assertTrue(
            "Aksi berisiko dipisahkan dari aksi utama.",
            layar.contains("Perlu tindakan petugas (catatan wajib)"),
        )
    }

    @Test
    fun `vm menyimpan galat aksi terpisah dari galat daftar`() {
        val vm = baca("feature/supervisor/InspectionReviewViewModel.kt")
        assertTrue(vm.contains("var actionError by mutableStateOf<String?>(null)"))
        assertTrue(vm.contains("fun consumeActionError()"))
        assertTrue(vm.contains("is DashboardResult.Error -> actionError = response.message"))
    }

    @Test
    fun `kontrak review memakai review_notes dan memicu penyegaran daftar`() {
        val dto = baca("core/network/InspectionModels.kt")
        assertTrue(
            "Nama field harus sama dengan validasi backend (review_notes).",
            dto.contains("@Json(name = \"review_notes\") val reviewNotes: String? = null"),
        )

        val scaffold = baca("feature/supervisor/SupervisorScaffold.kt")
        assertTrue(
            "Setelah keputusan, daftar laporan warga harus disegarkan.",
            scaffold.contains("vm.refreshAfterInspectionReview()"),
        )
    }
}
