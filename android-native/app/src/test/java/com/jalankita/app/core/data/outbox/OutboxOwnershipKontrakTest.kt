package com.jalankita.app.core.data.outbox

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Kontrak isolasi antrean kiriman per akun (temuan audit R1 & R2).
 *
 * Regresi yang dijaga:
 * - R1: layar Antrean Kirim membaca `outbox.snapshot` apa adanya, sehingga
 *   setelah berganti akun di perangkat yang sama kiriman akun sebelumnya tetap
 *   tampil — dan tombol batalkan/kirim ulang bekerja padanya.
 * - R2: `QueuePolicy.belongsTo(null, x)` mengembalikan `true`, sehingga item
 *   lama tanpa pemilik diunggah memakai token akun yang kebetulan login.
 *
 * [OutboxRepository] bergantung pada Android (`Context`, DataStore), jadi
 * perilakunya dijaga lewat kontrak sumber seperti tes lain di repo ini;
 * aturan murninya diuji di `QueuePolicyTest`.
 */
class OutboxOwnershipKontrakTest {

    private val akar: File = listOf(
        File("src/main/java/com/jalankita/app"),
        File("app/src/main/java/com/jalankita/app"),
    ).first { it.exists() }

    private fun baca(relatif: String): String = File(akar, relatif).readText()

    private val outbox: String get() = baca("core/data/outbox/OutboxRepository.kt")
    private val viewModel: String get() = baca("feature/queue/QueueViewModel.kt")
    private val authRepo: String get() = baca("core/data/AuthRepository.kt")
    private val tokenStore: String get() = baca("core/data/TokenStore.kt")

    @Test
    fun `layar antrean tidak lagi membaca snapshot mentah`() {
        assertFalse(
            "QueueViewModel.semua tidak boleh mengalirkan outbox.snapshot apa adanya",
            viewModel.contains("outbox.snapshot\n") &&
                !viewModel.contains("items.filter { QueuePolicy.belongsTo("),
        )
        assertTrue(
            "daftar antrean wajib disaring dengan pemilik sesi",
            viewModel.contains("QueuePolicy.belongsTo(it.userId, userId)"),
        )
        assertTrue(
            "pemilik sesi dibaca dari TokenStore",
            viewModel.contains("tokenStore.userId"),
        )
    }

    @Test
    fun `mutasi antrean menolak item milik akun lain`() {
        val guard = "!isOwnedBy(target, currentUserId())"
        assertTrue(
            "cancel/setPendingCaptcha/markUploaded lewat mutate() harus dicek pemiliknya",
            outbox.contains("private suspend fun mutate(") && outbox.contains(guard),
        )
        assertTrue(
            "markFailure juga harus menolak item akun lain",
            outbox.contains("target == null || !isOwnedBy(target, currentUserId())"),
        )
        assertTrue(
            "retryNow('kirim semua') tidak boleh menyentuh antrean akun lain",
            outbox.contains("(id == null || item.id == id) && isOwnedBy(item, ownerId)"),
        )
    }

    @Test
    fun `kiriman tanpa pemilik ditolak saat masuk antrean`() {
        assertTrue(
            "enqueue wajib berhenti bila tidak ada sesi aktif",
            outbox.contains("if (owner.isNullOrBlank())"),
        )
    }

    @Test
    fun `item lama tanpa pemilik dicap sekali, bukan dibiarkan menggantung`() {
        assertTrue(
            "harus ada jalur pencap item lama",
            outbox.contains("private fun claimUnowned("),
        )
        assertTrue(
            "pencap dipanggil saat antrean dibaca",
            outbox.contains("claimUnowned(imported, ownerId)"),
        )
    }

    @Test
    fun `pemilik sesi dipulihkan untuk token lama`() {
        assertTrue(
            "TokenStore menyediakan ensureUserId",
            tokenStore.contains("suspend fun ensureUserId("),
        )
        assertTrue(
            "AuthRepository::me memulihkan user_id setelah validasi token",
            authRepo.contains("tokenStore.ensureUserId(user.id.toString())"),
        )
    }
}
