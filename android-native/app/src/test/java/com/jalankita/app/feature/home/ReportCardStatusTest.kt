package com.jalankita.app.feature.home

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Keluhan pengguna: kartu laporan di beranda petugas dan daftar "Ditangani"
 * tidak menampilkan status sama sekali sehingga kartu terasa kurang data.
 *
 * Dua penyebab yang dikunci di sini:
 * 1. label tahap inspeksi MENGGANTIKAN pill status (status jadi hilang total),
 * 2. status kosong dari API menghasilkan pill tanpa teks.
 */
class ReportCardStatusTest {

    private val akar: File = listOf(
        File("src/main/java/com/jalankita/app"),
        File("app/src/main/java/com/jalankita/app"),
    ).first { it.exists() }

    private fun baca(relatif: String): String = File(akar, relatif).readText()

    @Test
    fun `kartu selalu menampilkan status dengan penanda teks`() {
        val kartu = baca("ui/components/report/ReportCard.kt")

        assertTrue(
            "Kartu wajib memberi penanda kata \"Status\" agar jelas dibaca.",
            kartu.contains("text = \"Status\""),
        )
        assertTrue("Pill status wajib tetap ada.", kartu.contains("StatusBadge("))
        assertTrue(
            "Pill status tidak boleh kecil di kartu penuh.",
            kartu.contains("ukuran = if (compact) BadgeSize.KECIL else BadgeSize.NORMAL"),
        )
        assertFalse(
            "Status tidak boleh lagi hanya muncul di cabang `else` label inspeksi.",
            kartu.contains("} else {\n                // Pill status bersama"),
        )
    }

    @Test
    fun `label inspeksi tampil berdampingan bukan menggantikan status`() {
        val kartu = baca("ui/components/report/ReportCard.kt")
        val posisiStatus = kartu.indexOf("text = \"Status\"")
        val posisiInspeksi = kartu.indexOf("if (inspeksi != null) {", posisiStatus.coerceAtLeast(0))
        assertTrue(
            "Pill tahap inspeksi harus dirender setelah pill status (berdampingan).",
            posisiStatus >= 0 && posisiInspeksi > posisiStatus,
        )
    }

    @Test
    fun `status kosong tidak menghasilkan pill tanpa teks`() {
        val badge = baca("feature/home/components/StatusBadge.kt")
        assertTrue(
            "String kosong harus diperlakukan seperti null.",
            badge.contains("status.isNullOrBlank() -> \"Menunggu\""),
        )
    }

    @Test
    fun `tombol edit hapus memakai user_id pemilik`() {
        val aksi = baca("feature/home/CardActions.kt")
        assertTrue(
            "Gerbang kepemilikan harus memakai user_id, bukan perbandingan nama.",
            aksi.contains("report.userId?.let { it.toLong() == user.id }"),
        )
    }
}
