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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jalankita.app.core.network.UserDto
import com.jalankita.app.feature.home.components.EmptyState
import com.jalankita.app.feature.home.components.SkeletonCard
import com.jalankita.app.ui.components.AppIcon
import com.jalankita.app.ui.components.report.ReportCard
import com.jalankita.app.ui.theme.BrandBlue
import com.jalankita.app.ui.theme.BrandBlueLight
import com.jalankita.app.ui.theme.SuccessGreen
import com.jalankita.app.ui.theme.TextDark
import com.jalankita.app.ui.theme.TextMuted

/**
 * Tab Tugas petugas — dua pilar kerja lapangan:
 *
 * 1. **Inspeksi Laporan** — pengukuran/verifikasi laporan warga
 *    (`GET /inspection-tasks`).
 * 2. **Perbaikan Aktif** — eksekusi perbaikan tim (`GET /reports?team_tasks=1`)
 *    dengan pencarian, filter status/PCI, urutan, dan pagination server-side.
 *
 * Sejak penjadwalan patroli dihapus (30 Nov 2026), bagian "Kunjungan Inspeksi
 * Tim" (`GET /survei`) dibuang dari layar ini: isinya baris lama tanpa tanggal
 * yang tidak bisa dikerjakan lagi. Sesi inspeksi tetap bisa dibuka dari
 * pengantrean supervisor (`PatrolSessionScreen`).
 */
@Composable
fun TugasScreen(
    user: UserDto,
    vm: DashboardViewModel,
    inspectionVm: InspectionViewModel,
    onOpenDetail: (String) -> Unit,
    onOpenInspection: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var tab by rememberSaveable { mutableStateOf(TugasTab.INSPEKSI) }

    LaunchedEffect(user.id) {
        vm.refresh(user)
        vm.loadAllTeamTasks()
        vm.loadTeamTaskKpi()
    }

    Column(modifier = modifier.fillMaxSize()) {
        TugasHeader(user = user, tab = tab, onTabChange = { tab = it })
        Spacer(Modifier.height(12.dp))
        KpiStrip(kpi = vm.teamTaskKpi)
        when (tab) {
            TugasTab.INSPEKSI -> Box(Modifier.weight(1f)) {
                InspectionTaskListScreen(
                    user = user,
                    vm = inspectionVm,
                    onOpenAssignment = onOpenInspection,
                    showTitle = false,
                    modifier = Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, top = 12.dp),
                )
            }
            TugasTab.PERBAIKAN -> TeamTaskSection(
                user = user,
                vm = vm,
                onOpenDetail = onOpenDetail,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

private enum class TugasTab(val label: String) {
    INSPEKSI("Inspeksi Laporan"),
    PERBAIKAN("Perbaikan Aktif"),
}

@Composable
private fun TugasHeader(user: UserDto, tab: TugasTab, onTabChange: (TugasTab) -> Unit) {
    // Hero gradien full-bleed — sama dengan GreetingHero Beranda supaya bahasa
    // visual antar tab konsisten (bukan kartu putih terpisah).
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Brush.linearGradient(listOf(BrandBlue, BrandBlueLight)))
            .padding(horizontal = 16.dp, vertical = 16.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Tugas Saya", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(2.dp))
                Text(
                    text = user.teamName ?: "Tim belum ditentukan",
                    color = Color(0xFFBFDBFE),
                    fontSize = 13.sp,
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.White.copy(alpha = 0.15f))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(
                    text = "PETUGAS",
                    color = Color(0xFFBFDBFE),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.sp,
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(Color.White.copy(alpha = 0.18f))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            TugasTab.entries.forEach { item ->
                val selected = item == tab
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) Color.White else Color.Transparent)
                        .clickable { onTabChange(item) }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = item.label,
                        color = if (selected) BrandBlue else Color.White,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    )
                }
            }
        }
    }
}

/** Empat angka ringkas: rusak berat, dikerjakan, lewat tenggat, selesai hari ini. */
@Composable
private fun KpiStrip(kpi: TeamTaskKpi) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        KpiCell("Rusak Berat", kpi.kritis, Color(0xFFE11D48), Modifier.weight(1f))
        KpiCell("Dikerjakan", kpi.dikerjakan, Color(0xFFF97316), Modifier.weight(1f))
        KpiCell("Lewat Tenggat", kpi.terlambat, Color(0xFFB45309), Modifier.weight(1f))
        KpiCell("Selesai Hari Ini", kpi.selesaiHariIni, SuccessGreen, Modifier.weight(1f))
    }
}

@Composable
private fun KpiCell(label: String, value: Int, color: Color, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .height(66.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White)
            .border(1.dp, Color(0xFFE2E8F0), RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = value.toString(),
            color = color,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            color = TextMuted,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
        )
    }
}

/** Daftar tugas perbaikan: pencarian, filter, urutan, dan "muat lebih banyak". */
@Composable
private fun TeamTaskSection(
    user: UserDto,
    vm: DashboardViewModel,
    onOpenDetail: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "search") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterLabel("Cari tugas")
                OutlinedTextField(
                    value = vm.teamTaskQuery,
                    onValueChange = vm::updateTeamTaskQuery,
                    placeholder = { Text("Nama jalan atau kode laporan…", fontSize = 13.sp) },
                    singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp),
                    trailingIcon = {
                        Text(
                            text = "Cari",
                            color = BrandBlue,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { vm.submitTeamTaskQuery() }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        item(key = "status-filter") {
            FilterGroup(title = "Status") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(TEAM_TASK_STATUS) { (label, value) ->
                        FilterPill(
                            label = label,
                            selected = vm.teamTaskStatus == value,
                            onClick = { vm.applyTeamTaskStatus(value) },
                        )
                    }
                }
            }
        }

        item(key = "pci-filter") {
            FilterGroup(title = "Prioritas (PCI)") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(TEAM_TASK_PCI) { (label, value) ->
                        FilterPill(
                            label = label,
                            selected = vm.teamTaskPci == value,
                            onClick = { vm.applyTeamTaskPci(value) },
                        )
                    }
                }
            }
        }

        item(key = "sort-filter") {
            FilterGroup(title = "Urutkan") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(TeamTaskSort.entries) { sort ->
                        FilterPill(
                            label = sort.label,
                            selected = vm.teamTaskSort == sort,
                            onClick = { vm.applyTeamTaskSort(sort) },
                        )
                    }
                }
            }
        }

        if (vm.teamTaskTotal > 0 || vm.adaFilterAktif) {
            item(key = "count") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Menampilkan ${vm.allTeamTasks.size} dari ${vm.teamTaskTotal} tugas",
                        color = TextMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f),
                    )
                    if (vm.adaFilterAktif) {
                        Text(
                            text = "Reset filter",
                            color = BrandBlue,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { vm.resetTeamTaskFilter() }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }

        when {
            vm.allTeamTasksLoading && vm.allTeamTasks.isEmpty() -> item(key = "skel") { SkeletonCard() }
            vm.allTeamTasks.isEmpty() -> item(key = "empty") {
                EmptyState(
                    icon = AppIcon.Construction,
                    title = "Tidak ada tugas perbaikan",
                    subtitle = "Laporan yang disetujui dan ditugaskan ke timmu akan muncul di sini",
                )
            }
            else -> {
                items(vm.allTeamTasks, key = { "team-${it.id}" }) { report ->
                    ReportCard(
                        report = report,
                        onClick = { onOpenDetail(report.id) },
                        actions = {
                            ReportCardActions(
                                report = report,
                                user = user,
                                vm = vm,
                                onOpenDetail = onOpenDetail,
                            )
                        },
                    )
                }
                if (vm.teamTaskPage < vm.teamTaskLastPage) {
                    item(key = "more") {
                        OutlinedButton(
                            onClick = { vm.loadTeamTasks() },
                            enabled = !vm.allTeamTasksLoading,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            if (vm.allTeamTasksLoading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                )
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(if (vm.allTeamTasksLoading) "Memuat…" else "Muat lebih banyak")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterLabel(text: String) {
    Text(
        text = text,
        color = TextMuted,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.3.sp,
    )
}

/** Satu kelompok filter: label kecil di atas, pill sejajar di bawahnya. */
@Composable
private fun FilterGroup(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterLabel(title)
        content()
    }
}

/**
 * Pill filter dengan keadaan jelas:
 * - tidak aktif: latar putih + outline `#CBD5E1` (bukan abu-abu tanpa tepi),
 * - aktif: latar biru merek + teks putih + outline biru.
 */
@Composable
private fun FilterPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) BrandBlue else Color.White)
            .border(
                width = 1.dp,
                color = if (selected) BrandBlue else Color(0xFFCBD5E1),
                shape = RoundedCornerShape(999.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(
            text = label,
            color = if (selected) Color.White else TextDark,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        )
    }
}

/** Label + nilai `?status=` (server case-insensitive, underscore → spasi). */
private val TEAM_TASK_STATUS: List<Pair<String, String?>> = listOf(
    "Semua" to null,
    "Baru" to "Ditugaskan",
    "Dikerjakan" to "Sedang Diperbaiki",
    "Selesai" to "Selesai",
)

private val TEAM_TASK_PCI: List<Pair<String, String?>> = listOf(
    "Semua PCI" to null,
    "Kritis ≤40" to "kritis",
    "Sedang 41–70" to "sedang",
    "Baik ≥71" to "baik",
)
