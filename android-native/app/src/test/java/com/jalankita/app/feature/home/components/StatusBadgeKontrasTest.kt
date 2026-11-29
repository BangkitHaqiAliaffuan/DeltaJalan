package com.jalankita.app.feature.home.components

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Penjaga komponen pill status bersama.
 *
 * Dua hal yang pernah salah dan tidak terlihat lewat kompilasi:
 * 1. Varian `SELESAI` memakai putih di atas `#10B981` — kontras **2,54:1**,
 *    jauh di bawah ambang WCAG AA 4,5:1 untuk teks kecil.
 * 2. `normalizeVariant` memeriksa kata severity lebih dulu, sehingga status
 *    "Sedang Diperbaiki" tertangkap `"sedang"` dan berubah menjadi varian
 *    severity "Rusak Sedang"; "Disetujui" dan "aktif" jatuh ke "Menunggu".
 */
class StatusBadgeKontrasTest {

    /** Rasio kontras WCAG 2.1 (teks vs latar). */
    private fun rasio(a: Color, b: Color): Double {
        fun lin(c: Float): Double {
            val v = c.toDouble()
            return if (v <= 0.03928) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4)
        }

        fun lum(c: Color): Double = 0.2126 * lin(c.red) + 0.7152 * lin(c.green) + 0.0722 * lin(c.blue)
        val l1 = lum(a)
        val l2 = lum(b)
        val hi = maxOf(l1, l2)
        val lo = minOf(l1, l2)
        return (hi + 0.05) / (lo + 0.05)
    }

    @Test
    fun `semua varian lolos kontras minimal 4_5 banding 1`() {
        BadgeVariant.entries.forEach { v ->
            val r = rasio(v.fg, v.bg)
            assertTrue(
                "Varian ${v.name} hanya ${"%.2f".format(r)}:1 (fg di bg) — wajib >= 4.5:1",
                r >= 4.5,
            )
        }
    }

    @Test
    fun `varian selesai tidak lagi putih di atas hijau`() {
        val selesai = BadgeVariant.SELESAI
        assertTrue(
            "Latar SELESAI tidak boleh sama dengan warna teks (dulu putih di #10B981).",
            selesai.bg != selesai.fg,
        )
        assertTrue(
            "Latar SELESAI harus terang agar teks hijau tua terbaca.",
            rasio(selesai.fg, selesai.bg) >= 4.5,
        )
    }

    @Test
    fun `status sedang diperbaiki tidak dianggap severity sedang`() {
        assertEquals(BadgeVariant.DIPROSES, normalizeVariant("Sedang Diperbaiki"))
        assertEquals(BadgeVariant.DIPROSES, normalizeVariant("sedang_diperbaiki"))
    }

    @Test
    fun `status persetujuan dan penugasan punya varian sendiri`() {
        assertEquals(BadgeVariant.DISETUJUI, normalizeVariant("Disetujui"))
        assertEquals(BadgeVariant.DITUGASKAN, normalizeVariant("Ditugaskan"))
        assertEquals(BadgeVariant.DITOLAK, normalizeVariant("Ditolak"))
        assertEquals(BadgeVariant.SELESAI, normalizeVariant("Selesai"))
        assertEquals(BadgeVariant.MENUNGGU, normalizeVariant("Menunggu Review"))
    }

    @Test
    fun `aktif dan nonaktif dibedakan`() {
        assertEquals(BadgeVariant.AKTIF, normalizeVariant("aktif"))
        assertEquals(BadgeVariant.NONAKTIF, normalizeVariant("nonaktif"))
    }

    @Test
    fun `severity tetap memakai varian severity`() {
        assertEquals(BadgeVariant.BERAT, normalizeVariant("Rusak Berat"))
        assertEquals(BadgeVariant.SEDANG, normalizeVariant("Rusak Sedang"))
        assertEquals(BadgeVariant.RINGAN, normalizeVariant("Rusak Ringan"))
        assertEquals(BadgeVariant.BAIK, normalizeVariant("Baik"))
    }

    @Test
    fun `label ditinjau dibaca sebagai menunggu review`() {
        assertEquals("Menunggu Review", statusLabel("Ditinjau"))
        assertEquals("Menunggu Review", statusLabel("Diedit"))
    }
}
