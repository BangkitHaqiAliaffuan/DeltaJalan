package com.jalankita.app.ui.util

import androidx.compose.ui.graphics.Color

/**
 * Port persis Frontend-stable/src/lib/pci.ts — warna & label kondisi PCI.
 * Dipakai kartu laporan (warna teks) + PciCard (bar & badge).
 */

private data class PciRange(val label: String, val minScore: Double, val color: Long)

/**
 * Ambang BATAS BAWAH per kategori (bukan rentang tertutup).
 *
 * Rentang tertutup menyisakan celah pada skor berdesimal: 85,4 tidak cocok
 * dengan "71–85" maupun "86–100", lalu jatuh ke fallback "Kritis".
 * Keluhan nyata: PCI 85,4 tampil sebagai Kritis.
 */
private val CONDITION_THRESHOLDS = listOf(
    PciRange("Baik", 86.0, 0xFF22C55E),
    PciRange("Rusak Ringan", 71.0, 0xFF86EFAC),
    PciRange("Rusak Sedang", 56.0, 0xFFEAB308),
    PciRange("Rusak Berat", 41.0, 0xFFF97316),
)

private const val KRITIS_COLOR = 0xFFEF4444L
private const val UNKNOWN_COLOR = 0xFF6B7280L

/**
 * Label kondisi: Baik / Rusak Ringan / Rusak Sedang / Rusak Berat / Kritis.
 * Skor kosong berarti BELUM dianalisis AI — bukan kritis.
 */
fun pciConditionLabel(score: Double?): String {
    if (score == null) return "Belum Dianalisis"
    return CONDITION_THRESHOLDS.firstOrNull { score >= it.minScore }?.label ?: "Kritis"
}

/** Warna teks/dot PCI (hex persis lib/pci.ts). */
fun pciColor(score: Double?): Color {
    if (score == null) return Color(UNKNOWN_COLOR)
    val hex = CONDITION_THRESHOLDS.firstOrNull { score >= it.minScore }?.color ?: KRITIS_COLOR
    return Color(hex)
}

/** Warna latar + teks badge PCI (bg-*-50 text-*-800 ala Tailwind). */
data class PciBadgeColors(val bg: Color, val fg: Color)

fun pciBgColor(score: Double?): PciBadgeColors = when (pciConditionLabel(score)) {
    "Baik" -> PciBadgeColors(Color(0xFFDCFCE7), Color(0xFF166534))
    "Rusak Ringan" -> PciBadgeColors(Color(0xFFF0FDF4), Color(0xFF15803D))
    "Rusak Sedang" -> PciBadgeColors(Color(0xFFFEF9C3), Color(0xFF854D0E))
    "Rusak Berat" -> PciBadgeColors(Color(0xFFFFF7ED), Color(0xFF9A3412))
    "Belum Dianalisis" -> PciBadgeColors(Color(0xFFF1F5F9), Color(0xFF475569))
    else -> PciBadgeColors(Color(0xFFFEF2F2), Color(0xFF991B1B))
}

/** Format skor PCI utk tampilan: 0 desimal di kartu (web: toFixed(0)), 1 desimal di PciCard. */
fun pciText(score: Double?, decimals: Int = 0): String {
    if (score == null) return "-"
    return String.format(java.util.Locale.US, "%.${decimals}f", score)
}
