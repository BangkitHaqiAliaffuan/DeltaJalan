package com.jalankita.app.feature.home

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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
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
import com.jalankita.app.core.network.InspectionAssignmentDto
import com.jalankita.app.core.network.InspectionResultDto
import com.jalankita.app.ui.components.AppIcon
import com.jalankita.app.ui.components.LokasiCard
import com.jalankita.app.ui.components.PhotoViewerDialog
import com.jalankita.app.ui.components.ReportThumbnail
import com.jalankita.app.ui.components.safeContentPadding
import com.jalankita.app.ui.theme.BrandBlue
import com.jalankita.app.ui.theme.ErrorRed
import com.jalankita.app.ui.theme.SuccessGreen
import com.jalankita.app.ui.theme.TextDark
import com.jalankita.app.ui.theme.TextMuted
import com.jalankita.app.ui.theme.WarningAmber
import com.jalankita.app.ui.util.Waktu
import java.util.Locale

/**
 * Tab **Riwayat inspeksi** — daftar tugas yang sudah petugas kirim.
 *
 * Latar belakang: `GET /inspection-tasks` hanya mengembalikan tugas aktif
 * (`assigned`/`started`), sehingga begitu hasil dikirim tugas itu hilang dari
 * layar petugas dan pengukurannya hanya bisa dilihat supervisor. Halaman ini
 * memakai lingkup `status=submitted` supaya petugas bisa menelusuri kembali
 * apa yang pernah ia laporkan.
 */
@Composable
fun InspectionHistoryScreen(
    vm: InspectionHistoryViewModel,
    onOpenDetail: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(Unit) {
        // Selalu segarkan saat tab dibuka: status ulasan supervisor bisa berubah
        // sejak kunjungan terakhir. Daftar lama tetap tampil selama memuat
        // (items tidak dikosongkan), jadi tidak ada kedipan kosong.
        vm.refresh()
    }

    Column(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Riwayat Inspeksi",
                    color = TextDark,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.weight(1f))
                if (vm.total > 0) {
                    Text(
                        "${vm.total} hasil",
                        color = TextMuted,
                        fontSize = 12.sp,
                    )
                }
            }
            Text(
                "Hasil inspeksi yang sudah Anda kirim. Ketuk untuk melihat detail pengukuran.",
                color = TextMuted,
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 2.dp),
            )
        }

        when {
            vm.loading && vm.items.isEmpty() -> Box(
                Modifier.fillMaxWidth().height(140.dp),
                contentAlignment = Alignment.Center,
            ) { CircularProgressIndicator(color = BrandBlue, modifier = Modifier.size(28.dp)) }

            vm.error != null && vm.items.isEmpty() -> Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(vm.error.orEmpty(), color = ErrorRed, fontSize = 13.sp)
                OutlinedButton(onClick = vm::refresh) { Text("Coba lagi", fontSize = 12.sp) }
            }

            vm.kosong -> Column(
                modifier = Modifier.fillMaxWidth().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFFE8F0FA)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(AppIcon.History, contentDescription = null, tint = BrandBlue, modifier = Modifier.size(26.dp))
                }
                Text(
                    "Belum ada hasil inspeksi",
                    color = TextDark,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 12.dp),
                )
                Text(
                    "Hasil yang sudah dikirim akan muncul di sini.",
                    color = TextMuted,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }

            else -> LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(vm.items, key = { it.id }) { assignment ->
                    InspectionHistoryCard(assignment, onOpenDetail)
                }
                if (vm.bisaMuatLagi || vm.loadingMore) {
                    item(key = "muat-lagi") {
                        Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                            if (vm.loadingMore) {
                                CircularProgressIndicator(color = BrandBlue, modifier = Modifier.size(22.dp))
                            } else {
                                OutlinedButton(onClick = vm::muatLagi) { Text("Muat lagi", fontSize = 12.sp) }
                            }
                        }
                    }
                }
                vm.error?.let { pesan ->
                    item(key = "galat-lagi") {
                        Text(pesan, color = ErrorRed, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun InspectionHistoryCard(
    assignment: InspectionAssignmentDto,
    onOpenDetail: (String) -> Unit,
) {
    val report = assignment.report
    val hasil = assignment.result
    val sudahDiulas = hasil?.reviewedAt != null

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White)
            .border(1.dp, Color(0xFFE2E8F0), RoundedCornerShape(10.dp))
            .clickable { onOpenDetail(assignment.id) }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(54.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFFEEF3FA)),
            contentAlignment = Alignment.Center,
        ) {
            ReportThumbnail(
                url = report?.imageOriginalUrl ?: report?.imageOriginalPath,
                contentDescription = null,
                modifier = Modifier.size(54.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                report?.roadName ?: "Laporan tanpa nama jalan",
                color = TextDark,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
            Text(
                listOfNotNull(report?.reportCode, report?.district?.let { "Kec. $it" })
                    .joinToString(" • ").ifBlank { "—" },
                color = TextMuted,
                fontSize = 11.sp,
                maxLines = 1,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (sudahDiulas) SuccessGreen else WarningAmber),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    if (sudahDiulas) "Sudah diulas" else "Menunggu review",
                    color = if (sudahDiulas) SuccessGreen else WarningAmber,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                )
                Waktu.tanggalJam(assignment.submittedAt ?: hasil?.reviewedAt)?.let {
                    Text(" • $it", color = TextMuted, fontSize = 11.sp)
                }
            }
            ringkasanUkuran(hasil)?.let {
                Text(it, color = TextMuted, fontSize = 11.sp, maxLines = 1)
            }
        }
        Icon(AppIcon.ChevronRight, contentDescription = null, tint = TextMuted, modifier = Modifier.size(18.dp))
    }
}

/** Ringkasan satu baris: "2,5 × 1,2 × 0,4 m". */
private fun ringkasanUkuran(hasil: InspectionResultDto?): String? {
    if (hasil == null) return null
    val bagian = mutableListOf<String>()
    val p = hasil.kerusakanPanjang
    val l = hasil.kerusakanLebar
    val d = hasil.kerusakanKedalaman
    val dimensi = listOfNotNull(p, l, d)
    if (dimensi.isNotEmpty()) {
        bagian += dimensi.joinToString(" × ") { fmt(it) } + " m"
    }
    hasil.jenisPerkerasan?.let { bagian += labelPerkerasan(it) }
    hasil.kepadatanLaluLintas?.let { bagian += "Lalu lintas ${it}" }
    return bagian.takeIf { it.isNotEmpty() }?.joinToString(" • ")
}

private fun labelPerkerasan(kode: String): String = when (kode) {
    "aspal" -> "Aspal"
    "beton" -> "Beton"
    "paving" -> "Paving Block"
    "kerikil_tanah" -> "Kerikil/Tanah"
    else -> kode
}

private fun fmt(v: Double): String =
    String.format(Locale.US, if (v % 1.0 == 0.0) "%.0f" else "%.2f", v)

/**
 * Detail satu hasil inspeksi dalam **mode baca**.
 *
 * Tidak ada tombol kirim/ubah: backend tidak menyediakan penyuntingan setelah
 * `submit` (perubahan hanya lewat inspeksi ulang yang dibuat supervisor).
 */
@Composable
fun InspectionHistoryDetailScreen(
    vm: InspectionHistoryDetailViewModel,
    assignmentId: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(assignmentId) { vm.load(assignmentId) }

    var fotoDibuka by remember { mutableStateOf<Int?>(null) }
    val urls = remember(vm.detail) {
        vm.detail?.result?.photos?.mapNotNull { it.displayUrl } ?: emptyList()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFFF8FAFC))
            .safeContentPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.White)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                AppIcon.ArrowBack,
                contentDescription = "Kembali",
                tint = BrandBlue,
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFFE8F0FA))
                    .clickable(onClick = onBack)
                    .padding(9.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Hasil Inspeksi", color = TextDark, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text(
                    vm.detail?.report?.reportCode ?: "Memuat…",
                    color = TextMuted,
                    fontSize = 11.sp,
                )
            }
        }
        HorizontalDivider(color = Color(0xFFD0DAE8), thickness = 1.dp)

        when {
            vm.loading && vm.detail == null -> Box(
                Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) { CircularProgressIndicator(color = BrandBlue, modifier = Modifier.size(28.dp)) }

            vm.error != null && vm.detail == null -> Column(
                modifier = Modifier.fillMaxWidth().padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(vm.error.orEmpty(), color = ErrorRed, fontSize = 13.sp)
                OutlinedButton(onClick = { vm.load(assignmentId, force = true) }) {
                    Text("Coba lagi", fontSize = 12.sp)
                }
            }

            else -> {
                val assignment = vm.detail
                val hasil = assignment?.result
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (hasil == null) {
                        Kartu {
                            Text(
                                "Hasil inspeksi belum tersedia untuk tugas ini.",
                                color = TextMuted,
                                fontSize = 13.sp,
                            )
                        }
                    } else {
                        // Status ulasan supervisor — inti dari halaman ini:
                        // petugas perlu tahu hasilnya diterima/dikembalikan.
                        Kartu {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                val diulas = hasil.reviewedAt != null
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(if (diulas) SuccessGreen else WarningAmber),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    if (diulas) "Sudah diulas supervisor" else "Menunggu review supervisor",
                                    color = if (diulas) SuccessGreen else WarningAmber,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            Waktu.tanggalJam(assignment?.submittedAt)?.let {
                                Text("Dikirim $it", color = TextMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                            }
                            hasil.reviewedAt?.let {
                                Text(
                                    "Diulas ${Waktu.tanggalJam(it) ?: ""}",
                                    color = TextMuted,
                                    fontSize = 12.sp,
                                )
                            }
                            hasil.reviewNotes?.takeIf { it.isNotBlank() }?.let { catatan ->
                                Text(
                                    "Catatan supervisor: $catatan",
                                    color = TextDark,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(top = 6.dp),
                                )
                            }
                        }

                        if (urls.isNotEmpty()) {
                            Kartu {
                                Text("Foto Bukti Inspeksi (${urls.size})", color = TextDark, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(top = 8.dp),
                                ) {
                                    itemsIndexed(urls) { index, url ->
                                        ReportThumbnail(
                                            url = url,
                                            contentDescription = "Bukti inspeksi ${index + 1}",
                                            modifier = Modifier
                                                .size(96.dp)
                                                .clickable { fotoDibuka = index },
                                        )
                                    }
                                }
                            }
                        }

                        Kartu {
                            Text("Hasil Pengukuran", color = TextDark, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            val baris = listOfNotNull(
                                hasil.kerusakanPanjang?.let { "Panjang" to "${fmt(it)} m" },
                                hasil.kerusakanLebar?.let { "Lebar" to "${fmt(it)} m" },
                                hasil.kerusakanKedalaman?.let { "Kedalaman" to "${fmt(it)} m" },
                                hasil.jenisPerkerasan?.let { "Jenis perkerasan" to labelPerkerasan(it) },
                                hasil.kepadatanLaluLintas?.let { "Kepadatan lalu lintas" to it },
                                hasil.condition?.takeIf { it.isNotBlank() }?.let { "Kondisi teknis" to it },
                            )
                            if (baris.isEmpty()) {
                                Text(
                                    "Tidak ada pengukuran yang dicatat.",
                                    color = TextMuted,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(top = 6.dp),
                                )
                            } else {
                                baris.forEach { (label, nilai) ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(label, color = TextMuted, fontSize = 12.sp)
                                        Text(nilai, color = TextDark, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                    }
                                }
                            }
                        }

                        hasil.notes?.takeIf { it.isNotBlank() }?.let { catatan ->
                            Kartu {
                                Text("Catatan Saya", color = TextDark, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                Text(
                                    catatan,
                                    color = TextDark,
                                    fontSize = 13.sp,
                                    modifier = Modifier.padding(top = 6.dp),
                                )
                            }
                        }

                        LokasiCard(
                            latitude = hasil.latitude ?: assignment?.report?.latitude,
                            longitude = hasil.longitude ?: assignment?.report?.longitude,
                            roadName = assignment?.report?.roadName,
                            district = assignment?.report?.district,
                            title = "Lokasi Inspeksi",
                            mapLabel = "Titik inspeksi",
                        )
                    }
                }
            }
        }
    }

    fotoDibuka?.let { index ->
        PhotoViewerDialog(
            urls = urls,
            initialIndex = index,
            onDismiss = { fotoDibuka = null },
        )
    }
}

@Composable
private fun Kartu(konten: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White)
            .border(1.dp, Color(0xFFE2E8F0), RoundedCornerShape(12.dp))
            .padding(14.dp),
    ) { konten() }
}
