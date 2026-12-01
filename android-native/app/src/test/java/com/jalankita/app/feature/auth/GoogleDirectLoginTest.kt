package com.jalankita.app.feature.auth

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Penjaga alur "login Google = langsung masuk".
 *
 * Backend membuat akun warga dan menerbitkan token pada `POST /auth/google`,
 * jadi aplikasi tidak boleh lagi memasang dinding form di depan pengguna baru.
 * Nomor telepon tetap wajib untuk MENGIRIM laporan (middleware
 * `ensure.warga.phone`), sehingga pelengkapannya dipindah ke tab Profil.
 */
class GoogleDirectLoginTest {

    private val akar: File = listOf(
        File("src/main/java/com/jalankita/app"),
        File("app/src/main/java/com/jalankita/app"),
    ).first { it.exists() }

    private fun baca(relatif: String): String = File(akar, relatif).readText()

    @Test
    fun `login google langsung memakai token tanpa onboarding`() {
        val repo = baca("core/data/AuthRepository.kt")

        // Token yang datang bersama user harus langsung dipakai (login selesai).
        assertTrue(repo.contains("if (res.success && !token.isNullOrBlank() && user != null) {"))
        // Onboarding hanya jaring pengaman server lama, bukan jalur utama.
        assertTrue(repo.contains("res.needsOnboarding"))
    }

    @Test
    fun `sesi warga tanpa nomor telepon tidak dicegat layar penuh`() {
        val main = baca("MainActivity.kt")

        assertFalse(
            "Tidak boleh ada gate form nomor telepon sebelum scaffold warga.",
            main.contains("PhoneRequiredScreen"),
        )
        assertFalse(
            "Gate lama memakai needsPhone untuk mengunci seluruh aplikasi.",
            main.contains("s.user.role == UserRole.WARGA && s.user.needsPhone"),
        )
        assertTrue(
            "Sesi terautentikasi langsung masuk scaffold sesuai role.",
            main.contains("when (s.user.role) {"),
        )
    }

    @Test
    fun `nomor telepon dilengkapi dari tab profil`() {
        val tabs = baca("feature/home/Tabs.kt")
        assertTrue(tabs.contains("onLengkapiPhone: (() -> Unit)? = null"))
        assertTrue(tabs.contains("Nomor telepon belum diisi"))

        val scaffold = baca("feature/warga/WargaScaffold.kt")
        assertTrue(scaffold.contains("onLengkapiPhone = if (user.needsPhone)"))
        assertTrue(scaffold.contains("PhoneCompletionDialog(vm = authVm"))

        val dialog = baca("feature/warga/PhoneCompletionDialog.kt")
        assertTrue(dialog.contains("onPrimary = vm::completePhone"))
        assertTrue(
            "Dialog harus bisa ditunda.",
            dialog.contains("secondaryLabel = \"Nanti saja\""),
        )
    }

    @Test
    fun `layar onboarding lama tetap ada sebagai jaring pengaman`() {
        val onboarding = baca("feature/auth/OnboardingScreen.kt")
        assertTrue(onboarding.contains("fun OnboardingScreen("))
        assertTrue(
            "Alasan keberadaannya harus terdokumentasi agar tidak dihapus tanpa pikir.",
            onboarding.contains("jalur legacy"),
        )
    }
}
