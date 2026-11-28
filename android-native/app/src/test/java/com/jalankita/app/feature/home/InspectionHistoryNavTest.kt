package com.jalankita.app.feature.home

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Penjaga halaman **Riwayat Inspeksi** petugas.
 *
 * Latar belakang: `GET /api/inspection-tasks` hanya mengembalikan tugas aktif
 * (`assigned`/`started`), jadi setelah hasil dikirim petugas kehilangan jejak
 * pengukurannya — hanya supervisor yang bisa melihatnya. Tab Riwayat memakai
 * lingkup `status=submitted` dan halaman detailnya **tanpa** tombol kirim,
 * karena backend tidak menyediakan penyuntingan setelah submit.
 */
class InspectionHistoryNavTest {

    private fun readSource(relatif: String): String {
        val kandidat = listOf(
            File("src/main/java/com/jalankita/app/$relatif"),
            File("app/src/main/java/com/jalankita/app/$relatif"),
        )
        val file = kandidat.firstOrNull { it.exists() }
        assertTrue("Sumber tidak ditemukan untuk $relatif", file != null)
        return file!!.readText()
    }

    @Test
    fun `tab riwayat ada di bottom navigation petugas`() {
        val chrome = readSource("feature/home/components/Chrome.kt")
        assertTrue("PetugasTab harus punya RIWAYAT.", chrome.contains("RIWAYAT(\"Riwayat\")"))
        assertTrue(
            "Item navigasi Riwayat harus dirender dengan ikon riwayat.",
            chrome.contains("TabItem(PetugasTab.RIWAYAT, AppIcon.History"),
        )
    }

    @Test
    fun `layar riwayat terhubung ke navigasi dan detailnya`() {
        val main = readSource("MainActivity.kt")
        assertTrue("MainScreen harus punya RIWAYAT.", main.contains("RIWAYAT,"))
        assertTrue("MainScreen harus punya RIWAYAT_DETAIL.", main.contains("RIWAYAT_DETAIL,"))
        assertTrue("Tab RIWAYAT harus dipetakan ke layar.", main.contains("MainScreen.RIWAYAT -> PetugasTab.RIWAYAT"))
        assertTrue("Layar RIWAYAT harus merender InspectionHistoryScreen.", main.contains("MainScreen.RIWAYAT -> InspectionHistoryScreen("))
        assertTrue("Detail riwayat harus dirender terpisah.", main.contains("MainScreen.RIWAYAT_DETAIL -> InspectionHistoryDetailScreen("))
        assertTrue(
            "Tombol kembali sistem di detail riwayat harus dipegang BackHandler.",
            main.contains("BackHandler(enabled = mainScreen == MainScreen.RIWAYAT_DETAIL)"),
        )
    }

    @Test
    fun `riwayat memakai lingkup submitted dan ikut disegarkan setelah kirim`() {
        val vm = readSource("feature/home/InspectionHistoryViewModel.kt")
        assertTrue(
            "Riwayat wajib memakai status=submitted, bukan daftar tugas aktif.",
            vm.contains("repository.getTasks(status = \"submitted\""),
        )
        assertTrue(
            "Harus ada saringan klien agar server versi lama tidak menampilkan tugas aktif sebagai riwayat.",
            vm.contains("filter { it.status == \"submitted\" }"),
        )
        val main = readSource("MainActivity.kt")
        assertTrue(
            "Setelah hasil dikirim, riwayat harus langsung disegarkan.",
            main.contains("inspectionHistoryVm.refresh()"),
        )
    }

    @Test
    fun `halaman detail riwayat hanya-baca tanpa tombol kirim`() {
        val layar = readSource("feature/home/InspectionHistoryScreens.kt")
        assertFalse(
            "Detail riwayat tidak boleh memakai form pengiriman.",
            layar.contains("InspectionResultScreen("),
        )
        assertFalse(
            "Detail riwayat tidak boleh punya tombol Kirim Hasil Inspeksi.",
            layar.contains("Kirim Hasil Inspeksi"),
        )
        assertTrue(
            "Detail riwayat wajib menampilkan pengukuran petugas.",
            layar.contains("Hasil Pengukuran"),
        )
        assertTrue(
            "Detail riwayat wajib menampilkan catatan supervisor bila ada.",
            layar.contains("reviewNotes"),
        )
    }
}
