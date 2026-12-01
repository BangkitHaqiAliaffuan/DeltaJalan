package com.jalankita.app.ui.util

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Bug nyata (1 Des 2026): PCI 85,4 tampil sebagai "Kritis".
 *
 * Penyebab: tabel kategori memakai rentang tertutup (71–85, 86–100, ...),
 * sedangkan skor PCI dua desimal — 85,4 tidak cocok kategori mana pun lalu
 * jatuh ke fallback "Kritis". Sekarang memakai ambang batas bawah, dan skor
 * kosong berarti "Belum Dianalisis" (bukan merah/kritis).
 */
class PciConditionLabelTest {

    @Test
    fun `skor desimal di celah kategori tidak dianggap kritis`() {
        assertEquals("Rusak Ringan", pciConditionLabel(85.4))
        assertEquals("Rusak Ringan", pciConditionLabel(85.99))
        assertEquals("Rusak Sedang", pciConditionLabel(70.5))
        assertEquals("Rusak Berat", pciConditionLabel(55.5))
        assertEquals("Kritis", pciConditionLabel(40.5))
    }

    @Test
    fun `batas kategori tetap sama`() {
        assertEquals("Baik", pciConditionLabel(100.0))
        assertEquals("Baik", pciConditionLabel(86.0))
        assertEquals("Rusak Ringan", pciConditionLabel(85.0))
        assertEquals("Rusak Ringan", pciConditionLabel(71.0))
        assertEquals("Rusak Sedang", pciConditionLabel(56.0))
        assertEquals("Rusak Berat", pciConditionLabel(41.0))
        assertEquals("Kritis", pciConditionLabel(40.0))
        assertEquals("Kritis", pciConditionLabel(0.0))
    }

    @Test
    fun `skor kosong bukan kritis`() {
        assertEquals("Belum Dianalisis", pciConditionLabel(null))
    }
}
