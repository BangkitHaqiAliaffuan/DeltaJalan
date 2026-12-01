package com.jalankita.app.feature.auth

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Penjaga alur "Lupa kata sandi" warga lewat kode email (Android).
 *
 * Aturan yang dijaga:
 *  1. Tautan masuk ada di layar Login dan scred terhubung ke layar baru.
 *  2. Layar reset punya 3 langkah (EMAIL → CODE → DONE) dan menampilkan
 *     hitung mundur "minta kode lagi" dari `retry_after` server.
 *  3. ViewModel tidak menyimpan kode/kata sandi setelah berhasil, dan
 *     memvalidasi panjang sandi + konfirmasi sebelum mengirim.
 *  4. Repository memetakan kode galat `RESET_*` (bukan menampilkan teks mentah).
 *
 * Dibaca sebagai sumber: proyek ini tidak punya framework UI test Compose,
 * sehingga perilaku statis dijaga lewat pembacaan berkas (pola yang sama
 * dipakai CameraLangsungTest/UxAlurTest).
 */
class ForgotPasswordTest {

    private fun baca(relatif: String): String {
        val akar = File("src/main/java/com/jalankita/app")
        return File(akar, relatif).readText()
    }

    @Test
    fun `login menampilkan tautan lupa kata sandi`() {
        val login = baca("feature/auth/LoginScreen.kt")

        assertTrue(login.contains("Lupa kata sandi?"))
        assertTrue(login.contains("onNavigateForgotPassword"))
        assertTrue(
            "Tautan harus membersihkan state reset sebelum pindah layar",
            login.contains("vm.resetForgotState()"),
        )

        val main = File("src/main/java/com/jalankita/app/MainActivity.kt").readText()
        assertTrue(main.contains("AuthScreen.FORGOT_PASSWORD"))
        assertTrue(
            "Tombol back sistem di layar reset harus kembali ke Login",
            main.contains("authScreen == AuthScreen.REGISTER || authScreen == AuthScreen.FORGOT_PASSWORD"),
        )
        assertTrue(main.contains("ForgotPasswordScreen("))
    }

    @Test
    fun `layar reset punya tiga langkah dan hitung mundur`() {
        val layar = baca("feature/auth/ForgotPasswordScreen.kt")

        assertTrue(layar.contains("ForgotStage.EMAIL ->"))
        assertTrue(layar.contains("ForgotStage.CODE ->"))
        assertTrue(layar.contains("ForgotStage.DONE ->"))

        assertTrue("Kode hanya menerima digit", layar.contains("KeyboardType.NumberPassword"))
        assertTrue("Kata sandi harus disamarkan", layar.contains("KeyboardType.Password"))
        assertTrue(
            "Tombol minta kode lagi wajib menghormati cooldown",
            layar.contains("if (cooldown > 0)"),
        )
        assertFalse(
            "Layar tidak boleh menyimpan kode di preferensi/berkas",
            layar.contains("SharedPreferences") || layar.contains("FileOutputStream"),
        )
    }

    @Test
    fun `viewmodel memvalidasi input dan membersihkan rahasia setelah sukses`() {
        val vm = baca("feature/auth/AuthViewModel.kt")

        assertTrue(vm.contains("fun requestResetCode()"))
        assertTrue(vm.contains("fun submitPasswordReset()"))
        assertTrue(vm.contains("forgotCode.length != OTP_CODE_LENGTH"))
        // Validasi sandi kini memakai kebijakan bersama (min 12 + kelas karakter),
        // bukan ambang 8 karakter yang ditulis ulang di tiap layar.
        assertTrue(vm.contains("PasswordPolicy.evaluate(forgotPassword"))
        assertTrue(vm.contains("forgotPassword != forgotPasswordConfirmation"))
        assertTrue(
            "Setelah sukses, kode dan kata sandi harus dikosongkan dari state",
            vm.contains("forgotCode = \"\"") && vm.contains("forgotPassword = \"\""),
        )
        assertTrue(
            "Cooldown memakai retry_after dari server bila ada",
            vm.contains("r.retryAfterSeconds ?: OTP_RESEND_COOLDOWN_SECONDS"),
        )
    }

    @Test
    fun `repository memetakan kode galat reset`() {
        val repo = baca("core/data/AuthRepository.kt")

        for (kode in listOf(
            "RESET_INVALID",
            "RESET_EXPIRED",
            "RESET_ATTEMPTS_EXCEEDED",
            "RESET_COOLDOWN",
            "RESET_SEND_LIMIT",
            "RESET_WARGA_ONLY",
            "MAIL_NOT_CONFIGURED",
        )) {
            assertTrue("Kode $kode harus dipetakan ke pesan Indonesia", repo.contains("\"$kode\""))
        }

        assertTrue(repo.contains("parsed.retryAfter"))

        val api = baca("core/network/ApiService.kt")
        assertTrue(api.contains("@POST(\"auth/password/forgot\")"))
        assertTrue(api.contains("@POST(\"auth/password/reset\")"))
    }
}
