package com.jalankita.app.feature.supervisor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jalankita.app.core.network.InspectionResultDto
import com.jalankita.app.feature.home.components.BadgeSize
import com.jalankita.app.feature.home.components.StatusBadge
import com.jalankita.app.core.network.InspectionReviewAction
import com.jalankita.app.ui.components.AppIcon
import com.jalankita.app.ui.components.JkDialog
import com.jalankita.app.ui.components.ReportThumbnail
import com.jalankita.app.ui.components.PhotoViewerDialog
import com.jalankita.app.ui.theme.BrandBlue
import com.jalankita.app.ui.theme.ErrorRed
import com.jalankita.app.ui.theme.SuccessGreen
import com.jalankita.app.ui.theme.TextDark
import com.jalankita.app.ui.theme.TextMuted
import com.jalankita.app.ui.theme.WarningAmber

/** Panjang minimum alasan review — sinkron dengan validasi backend (`min:5`). */
private const val MIN_REVIEW_NOTES = 5

@Composable
fun NativeInspectionReviewScreen(
    vm: InspectionReviewViewModel,
    modifier: Modifier = Modifier,
) {
    var selectedId by remember { mutableStateOf<String?>(null) }
    var notes by remember { mutableStateOf("") }
    var showActions by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { vm.load() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFFF8FAFC))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text("Review Hasil Inspeksi", color = TextDark, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text("Verifikasi hasil pengecekan lapangan petugas", color = TextMuted, fontSize = 13.sp)
            }
            OutlinedButton(onClick = vm::load, enabled = !vm.loading) {
                Icon(AppIcon.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Muat ulang", fontSize = 12.sp)
            }
        }

        vm.error?.let {
            Text(it, color = ErrorRed, fontSize = 13.sp)
        }

        when {
            vm.loading && vm.results.isEmpty() -> Box(
                Modifier.fillMaxWidth().height(160.dp),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = BrandBlue)
            }
            vm.results.isEmpty() -> Box(
                Modifier.fillMaxWidth().height(160.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("Tidak ada hasil inspeksi yang menunggu review saat ini.", color = TextMuted, fontSize = 14.sp)
            }
            else -> LazyColumn(
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(vm.results, key = { it.id }) { result ->
                    InspectionReviewCard(
                        result = result,
                        onClick = {
                            selectedId = result.id
                            notes = ""
                            showActions = true
                        },
                    )
                }
            }
        }
    }

    if (showActions && selectedId != null) {
        val selected = vm.results.firstOrNull { it.id == selectedId }
        val reasonMissing = notes.trim().length < MIN_REVIEW_NOTES
        val memproses = vm.reviewingId == selectedId
        val busy = vm.loading

        // Dialog ditutup hanya setelah item benar-benar hilang dari daftar
        // (= server menerima keputusan). Sebelumnya dialog langsung ditutup
        // saat tombol ditekan, sehingga kegagalan (mis. 403/422) tidak terlihat.
        LaunchedEffect(vm.results.size) {
            if (vm.results.none { it.id == selectedId }) {
                showActions = false
                vm.consumeActionError()
            }
        }

        JkDialog(
        title = "Keputusan Hasil Inspeksi",
        subtitle = selected?.report?.reportCode,
        onDismissRequest = { if (!busy) showActions = false },
        primaryLabel = if (memproses) "Memproses…" else "Tutup",
        showSecondary = false,
        onPrimary = { showActions = false },
        primaryEnabled = !busy,
    ) {
        Column(
        modifier = Modifier
        .fillMaxWidth()
        .heightIn(max = 420.dp)
        .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
        Text(
        selected?.report?.roadName ?: "Laporan inspeksi",
        color = TextDark,
        fontSize = 15.sp,
        fontWeight = FontWeight.Bold,
        )
        selected?.report?.district?.let {
        Text("Kecamatan: $it", color = TextMuted, fontSize = 12.sp)
        }

        // Galeri Foto Bukti Inspeksi Petugas
        val photos = selected?.photos.orEmpty()
        if (photos.isNotEmpty()) {
        Text("Foto Bukti Petugas (${photos.size}):", color = TextDark, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        // Penampil layar penuh: supervisor memutuskan berdasarkan bukti ini, dan
        // thumbnail 100 dp tidak cukup untuk menilai retak/tepi lubang.
        var fotoReview by remember(selected?.id) { mutableStateOf<Int?>(null) }
        fotoReview?.let { idx ->
        PhotoViewerDialog(
        urls = photos.mapNotNull { it.displayUrl },
        initialIndex = idx,
        onDismiss = { fotoReview = null },
        )
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        itemsIndexed(photos, key = { idx, photo -> "bukti-${photo.id ?: "foto"}-$idx" }) { idx, photo ->
        ReportThumbnail(
        url = photo.displayUrl,
        contentDescription = "Bukti inspeksi",
        modifier = Modifier
        .size(100.dp)
        .clip(RoundedCornerShape(8.dp))
        .border(1.dp, Color(0xFFCBD5E1), RoundedCornerShape(8.dp))
        .clickable { fotoReview = idx },
        )
        }
        }
        }

        Text("Kondisi teknis: ${selected?.condition ?: "-"}", color = TextDark, fontSize = 13.sp)
        // Dimensi hasil ukur petugas. Sengaja menampilkan "tidak diukur"
        // alih-alih 0 — angka nol akan disalahartikan sebagai hasil ukur.
        Text(
        "Dimensi: ${dimensionText(selected)}",
        color = TextDark,
        fontSize = 13.sp,
        )
        // Karakteristik lokasi. Kepadatan lalu lintas menentukan
        // prioritas setelah `accept` disetujui, jadi supervisor
        // perlu melihatnya SEBELUM memutuskan.
        Text(
        "Perkerasan: ${labelPerkerasan(selected?.jenisPerkerasan)}",
        color = TextDark,
        fontSize = 13.sp,
        )
        Text(
        "Kepadatan lalu lintas: ${labelKepadatan(selected?.kepadatanLaluLintas)}",
        color = TextDark,
        fontSize = 13.sp,
        )
        Text("Catatan petugas: ${selected?.notes ?: "-"}", color = TextDark, fontSize = 13.sp)

        Spacer(Modifier.height(4.dp))

        OutlinedTextField(
        value = notes,
        onValueChange = { notes = it },
        label = { Text("Catatan Reviewer") },
        placeholder = { Text("Wajib diisi jika dikembalikan, reinspeksi, atau ditolak") },
        isError = reasonMissing,
        supportingText = if (reasonMissing) {
        { Text("Wajib min. $MIN_REVIEW_NOTES karakter untuk kembalikan / reinspeksi / tolak.", color = ErrorRed, fontSize = 11.sp) }
        } else null,
        modifier = Modifier.fillMaxWidth(),
        minLines = 2,
        )

        // ── Keputusan ────────────────────────────────────────────────────
        // Satu aksi utama (terima), lalu kelompok "perlu tindakan petugas",
        // lalu aksi merusak yang dipisah garis. Urutan ini mengikuti tingkat
        // risiko keputusan supaya supervisor tidak salah tekan.
        vm.actionError?.let { pesan ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFFFEF2F2))
                    .border(1.dp, Color(0xFFFECACA), RoundedCornerShape(8.dp))
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(AppIcon.Warning, contentDescription = null, tint = ErrorRed, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(pesan, color = ErrorRed, fontSize = 12.sp, modifier = Modifier.weight(1f))
            }
        }

        Button(
            onClick = { vm.review(selectedId!!, InspectionReviewAction.ACCEPT, notes.ifBlank { null }) },
            colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen),
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (memproses) "Memproses…" else "Terima Hasil Inspeksi", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }

        HorizontalDivider(color = Color(0xFFE2E8F0))
        Text(
            "Perlu tindakan petugas (catatan wajib)",
            color = TextMuted,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
        )
        OutlinedButton(
            onClick = { vm.review(selectedId!!, InspectionReviewAction.RETURN, notes) },
            enabled = !busy && !reasonMissing,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, WarningAmber),
        ) {
            Text("Kembalikan untuk diperbaiki", color = WarningAmber, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        OutlinedButton(
            onClick = { vm.review(selectedId!!, InspectionReviewAction.REINSPECT, notes) },
            enabled = !busy && !reasonMissing,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, BrandBlue),
        ) {
            Text("Minta inspeksi ulang", color = BrandBlue, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }

        HorizontalDivider(color = Color(0xFFE2E8F0))
        OutlinedButton(
            onClick = { vm.review(selectedId!!, InspectionReviewAction.REJECT, notes) },
            enabled = !busy && !reasonMissing,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, ErrorRed),
        ) {
            Text("Tolak laporan", color = ErrorRed, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        }
    }
    }
}

@Composable
private fun InspectionReviewCard(
    result: InspectionResultDto,
    onClick: () -> Unit,
) {
    val report = result.report
    val photos = result.photos.orEmpty()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White)
            .border(1.dp, Color(0xFFE2E8F0), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(
                report?.reportCode ?: "HASIL INSPEKSI",
                color = BrandBlue,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
            )
            // Endpoint daftar ini hanya memuat hasil berstatus `submitted`
            // (NativeInspectionController::pending), jadi labelnya memang
            // "Menunggu Review" — kini lewat komponen pill bersama.
            StatusBadge(raw = "Menunggu Review", ukuran = BadgeSize.KECIL)
        }

        Text(
            report?.roadName ?: "Laporan tanpa nama jalan",
            color = TextDark,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )

        report?.district?.let {
            Text("Kecamatan: $it", color = TextMuted, fontSize = 12.sp)
        }

        // Tampilkan preview foto bukti inspeksi petugas (kartu ringkas, tidak
        // bisa diketuk: seluruh kartu sudah membuka dialog review).
        if (photos.isNotEmpty()) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(vertical = 4.dp),
            ) {
                items(photos, key = { it.id }) { photo ->
                    ReportThumbnail(
                        url = photo.displayUrl,
                        contentDescription = "Bukti inspeksi",
                        modifier = Modifier
                            .size(72.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .border(1.dp, Color(0xFFCBD5E1), RoundedCornerShape(6.dp)),
                    )
                }
            }
        }

        Text("Kondisi: ${result.condition ?: "-"}", color = TextDark, fontSize = 12.sp)
        Text("Dimensi: ${dimensionText(result)}", color = TextMuted, fontSize = 12.sp)
        result.notes?.takeIf { it.isNotBlank() }?.let {
            Text("Catatan petugas: \"$it\"", color = TextMuted, fontSize = 12.sp, maxLines = 2)
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Buka Keputusan", color = BrandBlue, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Icon(AppIcon.ChevronRight, contentDescription = null, tint = BrandBlue, modifier = Modifier.size(16.dp))
        }
    }
}

/**
 * Teks dimensi hasil ukur petugas: `1.50 × 0.80 × 0.15 m`.
 *
 * Nilai yang tidak diisi ditampilkan sebagai "tidak diukur", BUKAN "0".
 * Alasannya: 0 berarti "tidak ada kerusakan", sedangkan kosong berarti
 * "petugas tidak membawa meteran" — dua hal berbeda yang tidak boleh
 * dicampur dalam keputusan perbaikan.
 */
private fun dimensionText(result: InspectionResultDto?): String {
    if (result == null) return "tidak diukur"

    val bagian = listOfNotNull(
        result.kerusakanPanjang?.let { "P ${fmtDim(it)}" },
        result.kerusakanLebar?.let { "L ${fmtDim(it)}" },
        result.kerusakanKedalaman?.let { "K ${fmtDim(it)}" },
    )

    return if (bagian.isEmpty()) "tidak diukur" else bagian.joinToString(" × ") + " m"
}

private fun fmtDim(value: Double): String =
    if (value % 1.0 == 0.0) value.toInt().toString() else String.format(java.util.Locale.ROOT, "%.2f", value)

/** Label jenis perkerasan untuk ditampilkan; kosong → "belum dicatat". */
private fun labelPerkerasan(nilai: String?): String = when (nilai) {
    "aspal" -> "Aspal"
    "beton" -> "Beton"
    "paving" -> "Paving Block"
    "kerikil_tanah" -> "Kerikil / Tanah"
    else -> "belum dicatat"
}

/**
 * Label kepadatan lalu lintas, sekaligus memberi tahu supervisor prioritas
 * apa yang akan diterapkan saat `accept` — supaya keputusan tidak mengejutkan.
 */
private fun labelKepadatan(nilai: String?): String = when (nilai) {
    "sepi" -> "Sepi (prioritas Rendah)"
    "sedang" -> "Sedang (prioritas Sedang)"
    "padat" -> "Padat (prioritas Tinggi)"
    else -> "belum dicatat (prioritas tidak berubah)"
}
