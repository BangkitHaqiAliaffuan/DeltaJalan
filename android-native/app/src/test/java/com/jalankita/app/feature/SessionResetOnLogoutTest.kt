package com.jalankita.app.feature

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Penjaga "logout benar-benar mengosongkan sesi".
 *
 * Bug yang dijaga: layar awal (`mainScreen`) dulu disimpan di `Root`, di luar
 * cabang sesi. Logout dari tab Profil lalu login akun lain membuka aplikasi
 * langsung di Profil — tab dan data milik sesi sebelumnya.
 */
class SessionResetOnLogoutTest {

    private val akar: File = listOf(
        File("src/main/java/com/jalankita/app"),
        File("app/src/main/java/com/jalankita/app"),
    ).first { it.exists() }

    private fun baca(relatif: String): String = File(akar, relatif).readText()

    @Test
    fun `layar awal direset per user`() {
        val main = baca("MainActivity.kt")

        assertTrue(
            "mainScreen harus hidup di dalam cabang Authenticated dan dikunci user.id.",
            main.contains("var mainScreen by remember(s.user.id) { mutableStateOf(MainScreen.BERANDA) }"),
        )
        assertFalse(
            "State layar awal tidak boleh lagi berada di Root (bertahan lintas sesi).",
            main.contains("var mainScreen by remember { mutableStateOf(MainScreen.BERANDA) }"),
        )
    }

    @Test
    fun `state navigasi scaffold dikunci per user`() {
        val main = baca("MainActivity.kt")
        listOf("detailId", "riwayatAssignmentId", "inspectionAssignmentId", "returnTab", "notifReturn")
            .forEach { nama ->
                assertTrue(
                    "$nama harus remember(user.id) agar tidak terbawa antar akun.",
                    main.contains("var $nama by remember(user.id)"),
                )
            }

        val warga = baca("feature/warga/WargaScaffold.kt")
        listOf("detailId", "returnTab", "notifReturn").forEach { nama ->
            assertTrue(
                "WargaScaffold.$nama harus remember(user.id).",
                warga.contains("var $nama by remember(user.id)"),
            )
        }

        val supervisor = baca("feature/supervisor/SupervisorScaffold.kt")
        listOf("detailId", "queueTaskId", "returnTab", "notifReturn", "reviewTab").forEach { nama ->
            assertTrue(
                "SupervisorScaffold.$nama harus remember(user.id).",
                supervisor.contains("var $nama by remember(user.id)"),
            )
        }
    }

    @Test
    fun `viewmodel data dikunci per user`() {
        val main = baca("MainActivity.kt")
        assertTrue(main.contains("viewModel(key = \"dashboard-\${user.id}\")"))
        assertTrue(main.contains("viewModel(key = \"queue-\${user.id}\")"))
        assertTrue(main.contains("viewModel(key = \"inspection-\${user.id}\")"))

        val warga = baca("feature/warga/WargaScaffold.kt")
        assertTrue(warga.contains("viewModel(key = \"warga-\${user.id}\")"))
        assertTrue(warga.contains("viewModel(key = \"warga-lapor-\${user.id}\")"))

        val supervisor = baca("feature/supervisor/SupervisorScaffold.kt")
        assertTrue(supervisor.contains("viewModel(key = \"supervisor-\${user.id}\")"))
        assertTrue(supervisor.contains("viewModel(key = \"supervisor-dashboard-\${user.id}\")"))
    }

    @Test
    fun `logout membersihkan token dan state auth`() {
        val authVm = baca("feature/auth/AuthViewModel.kt")
        assertTrue(authVm.contains("fun logout()"))
        assertTrue(authVm.contains("auth.logout()"))
        assertTrue(authVm.contains("session = SessionState.Unauthenticated"))
        assertTrue(authVm.contains("clearOnboardingFields()"))

        val repo = baca("core/data/AuthRepository.kt")
        assertTrue(
            "Token lokal wajib ikut dihapus saat logout.",
            repo.contains("tokenStore.clear()"),
        )
    }
}
