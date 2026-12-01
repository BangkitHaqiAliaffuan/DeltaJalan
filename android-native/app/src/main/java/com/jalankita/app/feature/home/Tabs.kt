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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import com.jalankita.app.ui.components.BrandPrimaryButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jalankita.app.core.network.UserDto
import com.jalankita.app.ui.components.AppIcon
import com.jalankita.app.feature.home.components.EmptyState
import com.jalankita.app.ui.components.report.ReportCard
import com.jalankita.app.feature.home.components.SectionHeader
import com.jalankita.app.feature.home.ReportCardActions
import com.jalankita.app.feature.home.components.formatDateShort
import com.jalankita.app.ui.theme.BrandBlue
import com.jalankita.app.ui.theme.TextDark
import com.jalankita.app.ui.theme.TextMuted
import com.jalankita.app.ui.theme.WarningAmber


/** Filter status untuk tab Laporan — nilai dikirim apa adanya ke ?status= (server case-insensitive). */
private val HISTORY_FILTERS: List<Pair<String, String?>> = listOf(
    "Semua" to null,
    "Menunggu Review" to "menunggu_review",
    "Disetujui" to "disetujui",
    "Ditugaskan" to "ditugaskan",
    "Diperbaiki" to "sedang_diperbaiki",
    "Selesai" to "selesai",
    "Ditolak" to "ditolak",
)

/** Tab Laporan — laporan yang pernah ditangani petugas/timnya + cari + filter status. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RiwayatScreen(
    user: UserDto,
    vm: DashboardViewModel,
    onOpenDetail: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(user.id) {
        if (vm.history.isEmpty() && !vm.historyLoading) vm.loadHistory(reset = true)
    }
    val ptr = rememberPullToRefreshState()
    Column(modifier = modifier.fillMaxSize()) {
        OutlinedTextField(
            value = vm.historyQuery,
            onValueChange = vm::updateHistoryQuery,
            placeholder = { Text("Cari kode / jalan / pelapor…") },
            singleLine = true,
            trailingIcon = {
                Text(
                    text = "Cari",
                    color = BrandBlue,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = vm::submitHistoryQuery)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(HISTORY_FILTERS) { (label, value) ->
                val selected = vm.historyFilter == value
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (selected) BrandBlue else Color(0xFFF1F5F9))
                        .clickable(onClick = { vm.applyHistoryFilter(value) })
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = label,
                        color = if (selected) Color.White else TextDark,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        PullToRefreshBox(
            isRefreshing = vm.historyLoading && vm.history.isEmpty(),
            state = ptr,
            onRefresh = { vm.loadHistory(reset = true) },
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (vm.historyTotal > 0) {
                    item(key = "count") {
                        Text(
                            text = "Menampilkan ${vm.history.size} dari ${vm.historyTotal} laporan",
                            color = TextMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                        )
                    }
                }
                if (!vm.historyLoading && vm.history.isEmpty()) {
                    item(key = "empty") {
                        EmptyState(
                            title = "Belum ada laporan yang ditangani",
                            subtitle = "Laporan warga yang ditugaskan ke tim Anda akan muncul di sini.",
                        )
                    }
                } else {
                    items(vm.history, key = { "hist-${it.id}" }) { report ->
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
                    if (vm.historyPage < vm.historyLastPage) {
                        item(key = "more") {
                            OutlinedButton(
                                onClick = { vm.loadHistory() },
                                enabled = !vm.historyLoading,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                if (vm.historyLoading) {
                                    CircularProgressIndicator(Modifier.padding(end = 8.dp))
                                }
                                Text(if (vm.historyLoading) "Memuat…" else "Muat lebih banyak")
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Tab Profil — kartu peran (pindahan HomeScreen lama) + versi + keluar. */
@Composable
fun ProfilScreen(
    user: UserDto,
    versionName: String,
    logoutBusy: Boolean,
    onLogout: () -> Unit,
    /** Non-null ⇒ tampilkan ajakan melengkapi nomor telepon (akun Google baru). */
    onLengkapiPhone: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "card") {
            val shape = RoundedCornerShape(12.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(Color.White)
                    .padding(16.dp),
            ) {
                val initial = user.name.firstOrNull()?.uppercase() ?: "?"
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(BrandBlue)
                            .padding(14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(initial, color = Color.White, fontSize = 20.sp,
                            fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.padding(horizontal = 6.dp))
                    Column(Modifier.weight(1f)) {
                        Text(user.name, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text(
                            user.roleLabel ?: user.role,
                            color = TextMuted, fontSize = 13.sp,
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                user.teamName?.let { Text("Tim: $it", color = TextDark, fontSize = 14.sp) }
                user.email?.let { Text(it, color = TextDark, fontSize = 14.sp) }
                user.phone?.let { Text(it, color = TextDark, fontSize = 14.sp) }
            }
        }
        // Akun Google baru boleh masuk tanpa nomor telepon, tetapi backend
        // menolak `/warga/reports*` tanpa nomor (`PHONE_REQUIRED`). Kartu ini
        // satu-satunya tempat melengkapinya tanpa memblokir login.
        if (onLengkapiPhone != null && user.phone.isNullOrBlank()) {
            item(key = "phone") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFFFFFBEB))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            AppIcon.Phone,
                            contentDescription = null,
                            tint = WarningAmber,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Nomor telepon belum diisi",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextDark,
                        )
                    }
                    Text(
                        "Nomor dipakai petugas untuk menghubungi Anda soal laporan. " +
                            "Tanpa nomor, laporan belum bisa dikirim.",
                        color = TextMuted,
                        fontSize = 12.sp,
                    )
                    BrandPrimaryButton(
                        text = "Lengkapi nomor",
                        onClick = onLengkapiPhone,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        item(key = "version") {
            Text(
                text = "DeltaJalan v$versionName",
                color = TextMuted, fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
        item(key = "logout") {
            Button(
                onClick = onLogout,
                enabled = !logoutBusy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (logoutBusy) "Keluar…" else "Keluar")
            }
        }
    }
}


