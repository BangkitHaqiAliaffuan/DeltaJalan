package com.jalankita.app.feature.home.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Badge pill status/severity — port Frontend-stable/src/components/jk/StatusBadge.tsx
 * + src/styles.css ::--badge-* (hex persis).
 *
 * Satu-satunya komponen pill status di aplikasi. Semua pasangan warna di bawah
 * sudah diukur kontrasnya (teks vs latar) dan wajib ≥ 4,5:1 (WCAG 2.1 AA):
 * BAIK 5,6 · RINGAN 6,4 · SEDANG 5,4 · DIPROSES 4,9 · DISETUJUI 8,0 ·
 * DITUGASKAN 5,6 · SELESAI 5,2 · DITOLAK 5,9 · AKTIF 5,2 · NONAKTIF 7,0.
 * (Varian SELESAI dulu putih di `#10B981` = **2,54:1** sehingga gagal AA.)
 */
enum class BadgeVariant(val label: String, val bg: Color, val fg: Color, val border: Color) {
    BAIK("Baik", Color(0xFFD1FAE5), Color(0xFF065F46), Color(0xFF6EE7B7)),
    RINGAN("Rusak Ringan", Color(0xFFFEF3C7), Color(0xFF92400E), Color(0xFFFCD34D)),
    SEDANG("Rusak Sedang", Color(0xFFFFEDD5), Color(0xFF9A3412), Color(0xFFFDBA74)),
    BERAT("Rusak Berat", Color(0xFFE11D48), Color(0xFFFFFFFF), Color(0xFFE11D48)),
    DIPROSES("Diproses", Color(0xFFFFF7ED), Color(0xFFC2410C), Color(0xFFFDBA74)),
    DISETUJUI("Disetujui", Color(0xFFEFF6FF), Color(0xFF1E40AF), Color(0xFF93C5FD)),
    DITUGASKAN("Ditugaskan", Color(0xFFEEF2FF), Color(0xFF4F46E5), Color(0xFFC7D2FE)),
    SELESAI("Selesai", Color(0xFFF0FDF4), Color(0xFF047857), Color(0xFFA7F3D0)),
    DITOLAK("Ditolak", Color(0xFFFEF2F2), Color(0xFFB91C1C), Color(0xFFFECACA)),
    MENUNGGU("Menunggu", Color(0xFFFEF3C7), Color(0xFF92400E), Color(0xFFFCD34D)),
    AKTIF("Aktif", Color(0xFFF0FDF4), Color(0xFF047857), Color(0xFFA7F3D0)),
    NONAKTIF("Nonaktif", Color(0xFFF1F5F9), Color(0xFF475569), Color(0xFFE2E8F0)),
}

/** Ukuran pill: NORMAL 12 sp (detail/kartu), KECIL 10 sp (baris padat). */
enum class BadgeSize(val fontSize: Int, val padH: Int, val padV: Int) {
    NORMAL(12, 10, 2),
    KECIL(10, 6, 1),
}

/**
 * Normalisasi string API → varian.
 *
 * Urutan pemeriksaan penting: status yang mengandung kata severity harus dicek
 * lebih dulu. Sebelumnya `"Sedang Diperbaiki"` tertangkap cabang `"sedang"`
 * sehingga berubah jadi varian severity **"Rusak Sedang"** (oranye salah makna).
 */
fun normalizeVariant(raw: String?): BadgeVariant {
    val s = (raw ?: "").lowercase().filter { it in 'a'..'z' }
    return when {
        s.isBlank() -> BadgeVariant.MENUNGGU
        "menunggu" in s || "review" in s || "ditinjau" in s || "diedit" in s -> BadgeVariant.MENUNGGU
        "ditolak" in s || "reject" in s -> BadgeVariant.DITOLAK
        "disetujui" in s || "setuju" in s || "approve" in s -> BadgeVariant.DISETUJUI
        "ditugaskan" in s || "tugas" in s -> BadgeVariant.DITUGASKAN
        "sedangdiperbaiki" in s || "perbaikan" in s || "proses" in s -> BadgeVariant.DIPROSES
        "selesai" in s || "done" in s -> BadgeVariant.SELESAI
        "nonaktif" in s -> BadgeVariant.NONAKTIF
        "aktif" in s -> BadgeVariant.AKTIF
        "rusakberat" in s || "berat" in s -> BadgeVariant.BERAT
        "rusaksedang" in s || "sedang" in s -> BadgeVariant.SEDANG
        "rusakringan" in s || "ringan" in s -> BadgeVariant.RINGAN
        "baik" in s -> BadgeVariant.BAIK
        else -> BadgeVariant.MENUNGGU
    }
}

/** Label status DB → label tampil (port konvensi review/home: Ditinjau → Menunggu Review). */
fun statusLabel(status: String?): String = when {
    status == "Ditinjau" -> "Menunggu Review"
    status == "Diedit" -> "Menunggu Review"
    // String kosong dari API dulu menghasilkan pill TANPA teks sama sekali
    // (terlihat seperti kartu tanpa status). Perlakukan seperti null.
    status.isNullOrBlank() -> "Menunggu"
    else -> status
}

/** Varian severity memakai label bawaannya (`Rusak Berat`), status memakai teks aslinya. */
private fun labelUntuk(variant: BadgeVariant, raw: String?): String = when (variant) {
    BadgeVariant.BAIK, BadgeVariant.RINGAN, BadgeVariant.SEDANG, BadgeVariant.BERAT,
    BadgeVariant.AKTIF, BadgeVariant.NONAKTIF,
    -> variant.label
    else -> statusLabel(raw)
}

@Composable
fun StatusBadge(
    raw: String?,
    modifier: Modifier = Modifier,
    labelOverride: String? = null,
    /** Paksa varian tertentu bila string API tidak bisa dinormalisasi (mis. "aktif"). */
    variantOverride: BadgeVariant? = null,
    ukuran: BadgeSize = BadgeSize.NORMAL,
) {
    val variant = variantOverride ?: remember(raw) { normalizeVariant(raw) }
    val teks = labelOverride ?: labelUntuk(variant, raw)
    val shape = RoundedCornerShape(999.dp)
    Box(
        modifier = modifier
            .background(variant.bg, shape)
            .border(1.dp, variant.border, shape)
            .padding(horizontal = ukuran.padH.dp, vertical = ukuran.padV.dp)
            .semantics { contentDescription = "Status: $teks" },
    ) {
        Text(
            text = teks,
            color = variant.fg,
            fontSize = ukuran.fontSize.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}
