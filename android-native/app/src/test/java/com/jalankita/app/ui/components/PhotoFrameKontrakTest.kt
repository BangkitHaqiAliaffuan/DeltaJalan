package com.jalankita.app.ui.components

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Kontrak [PhotoFrame]: tinggi bingkai foto harus mengikuti rasio asli foto.
 *
 * Regresi yang dijaga: layar Review supervisor dulu memaksa foto ke
 * `height(140.dp)` + `ContentScale.Crop`. Foto potret (3:4) hanya menampilkan
 * potongan tengah sehingga terlihat terdistorsi/terpendekkan, dan foto lanskap
 * kehilangan sisi kiri-kanan. Bingkai sekarang menghitung tinggi dari
 * `intrinsicSize` foto dengan batas atas agar foto sangat tinggi tidak
 * mendominasi layar.
 */
class PhotoFrameKontrakTest {

    private val akar: File = listOf(
        File("src/main/java/com/jalankita/app"),
        File("app/src/main/java/com/jalankita/app"),
    ).first { it.exists() }

    private fun baca(relatif: String): String = File(akar, relatif).readText()

    private val frame: String get() = baca("ui/components/PhotoFrame.kt")

    @Test
    fun `tinggi dihitung dari rasio foto, bukan dipaku`() {
        assertTrue(
            "rasio wajib diambil dari ukuran intrinsik painter",
            frame.contains("painter.intrinsicSize"),
        )
        assertTrue(
            "tinggi dihitung dari lebar tersedia dibagi rasio",
            frame.contains("maxWidth / rasio"),
        )
        assertTrue(
            "harus ada batas atas agar foto potret panjang tidak mengambil seluruh layar",
            frame.contains("coerceIn(minTinggi, maxTinggi)"),
        )
    }

    @Test
    fun `tidak meregangkan atau memotong foto`() {
        // Dicek pada pemakaian kode (`contentScale = …`), bukan komentar KDoc
        // yang memang menyebut kedua nama itu sebagai alasan komponen ini ada.
        assertFalse(
            "ContentScale.FillBounds meregangkan foto (distorsi)",
            frame.contains("contentScale = ContentScale.FillBounds"),
        )
        assertFalse(
            "Crop di bingkai ber-rasio tetap memotong tepi foto",
            frame.contains("contentScale = ContentScale.Crop"),
        )
        assertTrue(frame.contains("contentScale = ContentScale.Fit"))
    }

    @Test
    fun `layar review supervisor memakai bingkai berasio`() {
        val review = baca("feature/supervisor/SupervisorReviewScreen.kt")

        assertTrue(
            "pratinjau foto di layar Review wajib memakai PhotoFrame",
            review.contains("PhotoFrame("),
        )
        assertFalse(
            "tinggi tetap 140 dp yang lama tidak boleh kembali",
            review.contains(".height(140.dp)"),
        )
    }

    @Test
    fun `foto utama detail supervisor memakai bingkai berasio`() {
        val detail = baca("feature/supervisor/SupervisorDetailScreen.kt")

        assertTrue(detail.contains("PhotoFrame("))
        assertFalse(
            "kontainer foto utama tidak boleh dikunci 260 dp",
            detail.contains("Modifier\n                .fillMaxWidth()\n                .height(260.dp)"),
        )
    }
}
