package com.jalankita.app.feature.warga

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.jalankita.app.BuildConfig
import com.jalankita.app.core.network.UserDto
import com.jalankita.app.feature.auth.AuthViewModel
import com.jalankita.app.feature.home.ProfilScreen
import com.jalankita.app.feature.home.components.DeltaTopBar
import com.jalankita.app.feature.notif.NotifScreen
import com.jalankita.app.feature.queue.QueueBanner
import com.jalankita.app.feature.queue.QueueScreen
import com.jalankita.app.feature.queue.QueueViewModel
import com.jalankita.app.feature.notif.NotifViewModel
import com.jalankita.app.ui.components.AppIcon

/** Layar warga — 3 tab meniru WARGA_ITEMS web (Beranda/Peta/Laporan). */
enum class WargaScreen { BERANDA, PETA, LAPORAN, PROFIL, DETAIL, LAPOR, SUKSES, NOTIFIKASI, QUEUE }

enum class WargaTab(val label: String, val icon: ImageVector, val screen: WargaScreen) {
    BERANDA("Beranda", AppIcon.Home, WargaScreen.BERANDA),
    PETA("Peta", AppIcon.Map, WargaScreen.PETA),
    LAPORAN("Laporan", AppIcon.Description, WargaScreen.LAPORAN),
}

/**
 * Kerangka warga — hanya menyentuh endpoint warga (isolasi role).
 * Profil reuse milik petugas (generik).
 */
@Composable
fun WargaScaffold(
    user: UserDto,
    authVm: AuthViewModel,
    wargaScreen: WargaScreen,
    onNavigate: (WargaScreen) -> Unit,
    deepLinkReportId: String? = null,
    onDeepLinkConsumed: () -> Unit = {},
    /** Notifikasi "gagal terkirim" ditekan → langsung buka antrean. */
    openQueue: Boolean = false,
) {
    // ViewModel di-scope per user (`key`): instance lama tetap tinggal di store
    // activity, tetapi state-nya (daftar laporan, statistik, detail) tidak lagi
    // tampil ke akun berikutnya setelah logout.
    val vm: WargaViewModel = viewModel(key = "warga-${user.id}")
    val queueVm: QueueViewModel = viewModel(key = "queue-${user.id}")
    val laporVm: WargaLaporViewModel = viewModel(key = "warga-lapor-${user.id}")
    var detailId by remember(user.id) { mutableStateOf<String?>(null) }
    var returnTab by remember(user.id) { mutableStateOf(WargaScreen.BERANDA) }
    // Layar Notifikasi dipakai bersama (endpoint per-user, tanpa sekat role).
    val notifVm: NotifViewModel = viewModel()
    var notifReturn by remember(user.id) { mutableStateOf(WargaScreen.BERANDA) }
    val snackbar = remember { SnackbarHostState() }
    // Pelengkap nomor telepon (akun Google baru) — opsional, tidak memblokir.
    var showPhoneDialog by remember { mutableStateOf(false) }
    var phoneReminderClosed by remember(user.id) { mutableStateOf(false) }
    LaunchedEffect(user.needsPhone) {
        if (!user.needsPhone) showPhoneDialog = false
    }

    fun openDetail(id: String) {
        // Rekam tab asal saja — deep-link beruntun tidak boleh menimpa.
        if (wargaScreen != WargaScreen.DETAIL && wargaScreen != WargaScreen.NOTIFIKASI) {
            returnTab = wargaScreen
        }
        detailId = id
        onNavigate(WargaScreen.DETAIL)
    }

    fun openNotif() {
        if (wargaScreen != WargaScreen.DETAIL && wargaScreen != WargaScreen.NOTIFIKASI) {
            notifReturn = wargaScreen
        }
        onNavigate(WargaScreen.NOTIFIKASI)
    }

    // G4: tap notifikasi FCM → buka detail laporan (deep-link Fase 4).
    LaunchedEffect(deepLinkReportId) {
        if (deepLinkReportId != null) {
            openDetail(deepLinkReportId)
            onDeepLinkConsumed()
        }
    }

    fun goTab(tab: WargaTab) {
        detailId = null
        onNavigate(tab.screen)
    }

    LaunchedEffect(vm.sessionExpired) {
        if (vm.sessionExpired) authVm.refreshSession()
    }
    // 401 dari alur Lapor warga (kirim/analisis foto) → sesi mati → kembali ke
    // login. Sebelumnya `laporVm.sessionExpired` diset tetapi tidak pernah
    // dibaca, sehingga warga dengan token dicabut hanya melihat tombol yang
    // seolah tidak bereaksi.
    LaunchedEffect(laporVm.sessionExpired) {
        if (laporVm.sessionExpired) authVm.refreshSession()
    }
    // 401 dari endpoint notifikasi → sesi mati → kembali ke login.
    LaunchedEffect(notifVm.sessionExpired) {
        if (notifVm.sessionExpired) authVm.refreshSession()
    }
    LaunchedEffect(vm.errorMessage) {
        vm.errorMessage?.let {
            snackbar.showSnackbar(it)
            vm.consumeError()
        }
    }
    LaunchedEffect(notifVm.errorMessage) {
        notifVm.errorMessage?.let {
            snackbar.showSnackbar(it)
            notifVm.consumeError()
        }
    }
    // Badge bell TopBar — muat saat scaffold dibuka (best-effort, 0 bila gagal).
    LaunchedEffect(Unit) {
        notifVm.loadUnread()
    }

    androidx.activity.compose.BackHandler(
        enabled = wargaScreen == WargaScreen.PETA ||
            wargaScreen == WargaScreen.LAPORAN ||
            wargaScreen == WargaScreen.PROFIL,
    ) {
        onNavigate(WargaScreen.BERANDA)
    }
    androidx.activity.compose.BackHandler(enabled = wargaScreen == WargaScreen.DETAIL) {
        detailId = null
        onNavigate(returnTab)
    }
    androidx.activity.compose.BackHandler(enabled = wargaScreen == WargaScreen.LAPOR) {
        onNavigate(WargaScreen.BERANDA)
    }
    androidx.activity.compose.BackHandler(enabled = wargaScreen == WargaScreen.NOTIFIKASI) {
        onNavigate(notifReturn)
    }
    androidx.activity.compose.BackHandler(enabled = wargaScreen == WargaScreen.QUEUE) {
        onNavigate(WargaScreen.BERANDA)
    }
    // Tap notifikasi "gagal terkirim" → buka antrean sekali, lalu bersihkan extra.
    LaunchedEffect(openQueue) {
        if (openQueue) {
            onNavigate(WargaScreen.QUEUE)
            onDeepLinkConsumed()
        }
    }

    when (wargaScreen) {
        WargaScreen.LAPOR -> {
            WargaLaporScreen(
                user = user,
                vm = vm,
                laporVm = laporVm,
                onBack = { onNavigate(WargaScreen.BERANDA) },
                onSuccess = { onNavigate(WargaScreen.SUKSES) },
                onOpenQueue = { onNavigate(WargaScreen.QUEUE) },
            )
        }
        WargaScreen.SUKSES -> {
            androidx.activity.compose.BackHandler { onNavigate(WargaScreen.BERANDA) }
            WargaSuksesScreen(
                laporVm = laporVm,
                onBeranda = {
                    laporVm.reset()
                    onNavigate(WargaScreen.BERANDA)
                },
                onRiwayat = {
                    laporVm.reset()
                    onNavigate(WargaScreen.LAPORAN)
                },
            )
        }
        WargaScreen.DETAIL -> {
            WargaDetailScreen(
                reportId = detailId.orEmpty(),
                vm = vm,
                onBack = {
                    detailId = null
                    onNavigate(returnTab)
                },
            )
        }
        WargaScreen.QUEUE -> QueueScreen(
            vm = queueVm,
            onBack = { onNavigate(WargaScreen.BERANDA) },
        )
        // NOTIFIKASI di luar Scaffold tab → SnackbarHost sendiri.
        WargaScreen.NOTIFIKASI -> {
            Box(Modifier.fillMaxSize()) {
                NotifScreen(
                    vm = notifVm,
                    onBack = { onNavigate(notifReturn) },
                    onOpenReport = ::openDetail,
                )
                SnackbarHost(
                    hostState = snackbar,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(16.dp),
                )
            }
        }
        else -> {
            Scaffold(
                snackbarHost = { SnackbarHost(snackbar) },
                topBar = {
                    DeltaTopBar(
                        user = user,
                        onAvatarClick = { onNavigate(WargaScreen.PROFIL) },
                        unreadCount = notifVm.unread,
                        onNotifClick = ::openNotif,
                    )
                    HorizontalDivider(color = Color(0xFFD0DAE8), thickness = 1.dp)
                },
                bottomBar = {
                    HorizontalDivider(color = Color(0xFFD0DAE8), thickness = 1.dp)
                    WargaBottomNav(
                        selected = when (wargaScreen) {
                            WargaScreen.PETA -> WargaTab.PETA
                            WargaScreen.LAPORAN -> WargaTab.LAPORAN
                            else -> WargaTab.BERANDA
                        },
                        onSelect = ::goTab,
                    )
                },
                containerColor = Color(0xFFF5F7FA),
            ) { inner ->
                when (wargaScreen) {
                    WargaScreen.BERANDA -> Column(Modifier.padding(inner)) {
                        // Akun Google baru boleh langsung masuk tanpa nomor, tetapi
                        // laporan belum bisa dikirim sebelum nomor diisi. Ingatkan
                        // sekali di Beranda; bisa ditutup kapan saja.
                        if (user.needsPhone && !phoneReminderClosed) {
                            PhoneReminderBanner(
                                onLengkapi = {
                                    authVm.onOnboardingPhoneChange("")
                                    showPhoneDialog = true
                                },
                                onDismiss = { phoneReminderClosed = true },
                            )
                        }
                        val antrean by queueVm.semua.collectAsState()
                        QueueBanner(
                            jumlah = antrean.count { !it.isFailed },
                            gagal = antrean.count { it.isFailed },
                            onClick = { onNavigate(WargaScreen.QUEUE) },
                        )
                        WargaDashboardScreen(
                            user = user,
                            vm = vm,
                            onLapor = {
                                laporVm.reset()
                                vm.loadRemaining()
                                onNavigate(WargaScreen.LAPOR)
                            },
                            onOpenLaporan = { goTab(WargaTab.LAPORAN) },
                            onOpenDetail = ::openDetail,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    WargaScreen.PETA -> WargaPetaScreen(
                        vm = vm,
                        onOpenDetail = ::openDetail,
                        modifier = Modifier.padding(inner),
                        currentUserId = user.id,
                    )
                    WargaScreen.LAPORAN -> WargaRiwayatScreen(
                        vm = vm,
                        onOpenDetail = ::openDetail,
                        modifier = Modifier.padding(inner),
                    )
                    WargaScreen.PROFIL -> ProfilScreen(
                        user = user,
                        versionName = BuildConfig.VERSION_NAME,
                        logoutBusy = authVm.logoutBusy,
                        onLogout = authVm::logout,
                        // Akun Google boleh masuk tanpa nomor; ajakan melengkapi
                        // muncul di Profil, bukan sebagai dinding setelah login.
                        onLengkapiPhone = if (user.needsPhone) {
                            {
                                authVm.onOnboardingPhoneChange("")
                                showPhoneDialog = true
                            }
                        } else {
                            null
                        },
                        modifier = Modifier.padding(inner),
                    )
                    else -> Unit
                }
            }
        }
    }

    // Dialog di atas konten apa pun (bukan layar penuh): warga tetap bisa
    // melewati dan mengisi nanti dari tab Profil.
    if (showPhoneDialog) {
        PhoneCompletionDialog(vm = authVm, onDismiss = { showPhoneDialog = false })
    }
}
