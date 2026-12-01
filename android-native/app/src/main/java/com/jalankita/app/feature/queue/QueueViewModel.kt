package com.jalankita.app.feature.queue

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jalankita.app.core.data.CaptchaChallenge
import com.jalankita.app.core.data.CaptchaRepository
import com.jalankita.app.core.data.DashboardResult
import com.jalankita.app.core.data.DiscoveredReportRequest
import com.jalankita.app.core.data.InspectionRepository
import com.jalankita.app.core.data.InspectionSubmitRequest
import com.jalankita.app.core.data.TokenStore
import com.jalankita.app.core.data.UnauthorizedException
import com.jalankita.app.core.data.WargaRepository
import com.jalankita.app.core.data.WargaSubmitException
import com.jalankita.app.core.data.outbox.OutboxRepository
import com.jalankita.app.core.data.outbox.QueuePolicy
import com.jalankita.app.core.data.outbox.QueuedSubmission
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

/**
 * Layar "Antrean Kirim": menampilkan kiriman yang belum berhasil dikirim
 * (laporan warga, hasil inspeksi, temuan lapangan) dan memberi pengguna
 * kendali atasnya — kirim sekarang, kirim ulang, atau batalkan.
 *
 * Sebelum ini antrean bersifat *write-only*: aplikasi menulis ke berkas dan
 * pengguna tidak punya cara melihat, mempercayai, atau mengendalikannya.
 *
 * Tambahan Simple Captcha: server menolak kiriman tanpa `captcha_answer`
 * (`CAPTCHA_REQUIRED`). Worker latar tidak bisa membaca gambar soal, jadi item
 * seperti itu diparkir di [QueuedSubmission.STATUS_WAITING_CAPTCHA] dan hanya
 * bisa dilanjutkan dari sini — pengguna menjawab satu soal singkat, lalu item
 * langsung dikirim memakai token tersebut.
 */
@HiltViewModel
class QueueViewModel @Inject constructor(
    private val outbox: OutboxRepository,
    private val wargaRepo: WargaRepository,
    private val inspectionRepo: InspectionRepository,
    private val captchaRepo: CaptchaRepository,
    private val tokenStore: TokenStore,
) : ViewModel() {

    /**
     * Semua kiriman milik pengguna aktif (termasuk yang gagal/kedaluwarsa).
     *
     * Disaring per pemilik — temuan audit R1: layar ini dulu membaca
     * `outbox.snapshot` apa adanya, sehingga setelah berganti akun di perangkat
     * yang sama kiriman akun sebelumnya tetap tampil, lengkap dengan tombol
     * batalkan/kirim ulang. Penyaringan memakai aturan yang sama dengan worker
     * ([QueuePolicy.belongsTo]) supaya UI dan pengiriman tidak pernah berbeda.
     */
    val semua: StateFlow<List<QueuedSubmission>> =
        combine(outbox.snapshot, tokenStore.userId) { items, userId ->
            items.filter { QueuePolicy.belongsTo(it.userId, userId) }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList(),
        )

    // ── Dialog verifikasi captcha ────────────────────────────────────────
    /** Item yang sedang diverifikasi; null = dialog tertutup. */
    var captchaItem by mutableStateOf<QueuedSubmission?>(null)
        private set
    var captchaChallenge by mutableStateOf<CaptchaChallenge?>(null)
        private set
    var captchaAnswer by mutableStateOf("")
        private set
    var captchaLoading by mutableStateOf(false)
        private set
    var captchaSending by mutableStateOf(false)
        private set
    var captchaError by mutableStateOf<String?>(null)
        private set

    init {
        viewModelScope.launch { outbox.refresh() }
    }

    fun segarkan() {
        viewModelScope.launch { outbox.refresh() }
    }

    /** Kirim ulang satu item, atau semua bila [id] null. */
    fun kirimUlang(id: String? = null) {
        viewModelScope.launch { outbox.retryNow(id) }
    }

    fun batalkan(id: String) {
        viewModelScope.launch { outbox.cancel(id) }
    }

    // ── Captcha ───────────────────────────────────────────────────────────

    /** Buka dialog verifikasi untuk satu item lalu muat soal pertamanya. */
    fun bukaCaptcha(item: QueuedSubmission) {
        captchaItem = item
        captchaAnswer = ""
        captchaError = null
        muatCaptcha()
    }

    fun tutupCaptcha() {
        captchaItem = null
        captchaChallenge = null
        captchaAnswer = ""
        captchaError = null
    }

    fun muatCaptcha() {
        val item = captchaItem ?: return
        captchaAnswer = ""
        captchaError = null
        captchaLoading = true
        viewModelScope.launch {
            try {
                captchaChallenge = captchaRepo.challenge(purposeUntuk(item))
            } catch (e: Exception) {
                captchaChallenge = null
                captchaError = e.message ?: "Verifikasi keamanan tidak dapat dimuat."
            } finally {
                captchaLoading = false
            }
        }
    }

    fun ubahJawabanCaptcha(nilai: String) {
        captchaAnswer = nilai
        captchaError = null
    }

    /**
     * Kirim item yang sedang diverifikasi memakai token captcha aktif.
     *
     * Sengaja mengirim langsung (bukan menyerahkan ke worker) supaya pengguna
     * mendapat hasil seketika: sukses menutup dialog, jawaban salah memuat soal
     * baru tanpa menutup formulir.
     */
    fun kirimDenganCaptcha() {
        val item = captchaItem ?: return
        val token = captchaChallenge?.token
        val jawaban = captchaAnswer.trim()
        if (token.isNullOrBlank() || jawaban.isBlank()) {
            captchaError = "Isi hasil verifikasi keamanan terlebih dahulu."
            return
        }
        val files = item.photoPaths.map(::File).filter(File::exists)
        if (files.isEmpty()) {
            captchaError = "Foto kiriman ini sudah tidak ada di perangkat."
            return
        }
        captchaSending = true
        captchaError = null
        viewModelScope.launch {
            try {
                when (item.kind) {
                    QueuedSubmission.KIND_WARGA_REPORT ->
                        kirimWarga(item, files, token, jawaban)

                    QueuedSubmission.KIND_DISCOVERED_REPORT ->
                        kirimTemuan(item, files.first(), token, jawaban)

                    else ->
                        kirimHasilInspeksi(item, files, token, jawaban)
                }
            } catch (_: UnauthorizedException) {
                captchaError = "Sesi berakhir, silakan masuk kembali."
            } catch (e: WargaSubmitException) {
                if (CaptchaRepository.isCaptchaError(e.errorCode)) {
                    muatCaptcha()
                    captchaError = e.displayMessage
                } else {
                    gagal(item, e.displayMessage, e.errorCode)
                }
            } catch (e: Exception) {
                gagal(item, e.message, null)
            } finally {
                captchaSending = false
            }
        }
    }

    private suspend fun kirimWarga(
        item: QueuedSubmission,
        files: List<File>,
        token: String,
        jawaban: String,
    ) {
        when (val res = wargaRepo.submit(
            reporterName = item.reporterName.orEmpty(),
            roadName = item.roadName.orEmpty(),
            district = item.district.orEmpty(),
            latitude = item.latitude ?: 0.0,
            longitude = item.longitude ?: 0.0,
            description = item.description,
            panjang = item.panjang,
            lebar = item.lebar,
            fullAddress = item.fullAddress,
            imageFiles = files,
            idempotencyKey = item.idempotencyKey,
            captchaToken = token,
            captchaAnswer = jawaban,
        )) {
            is DashboardResult.Success -> berhasil(item)
            is DashboardResult.Error -> tanganiError(item, res)
        }
    }

    private suspend fun kirimHasilInspeksi(
        item: QueuedSubmission,
        files: List<File>,
        token: String,
        jawaban: String,
    ) {
        when (val res = inspectionRepo.submitResult(
            item.assignmentId.orEmpty(),
            InspectionSubmitRequest(
                idempotencyKey = item.idempotencyKey,
                condition = item.condition,
                notes = item.notes,
                kerusakanPanjang = item.kerusakanPanjang,
                kerusakanLebar = item.kerusakanLebar,
                kerusakanKedalaman = item.kerusakanKedalaman,
                jenisPerkerasan = item.jenisPerkerasan,
                kepadatanLaluLintas = item.kepadatanLaluLintas,
                latitude = item.latitude,
                longitude = item.longitude,
                photos = files,
                captchaToken = token,
                captchaAnswer = jawaban,
            ),
        )) {
            is DashboardResult.Success -> berhasil(item)
            is DashboardResult.Error -> tanganiError(item, res)
        }
    }

    private suspend fun kirimTemuan(
        item: QueuedSubmission,
        foto: File,
        token: String,
        jawaban: String,
    ) {
        when (val res = inspectionRepo.createDiscoveredReport(
            item.sessionId.orEmpty(),
            DiscoveredReportRequest(
                idempotencyKey = item.idempotencyKey,
                roadName = item.roadName.orEmpty(),
                district = item.district.orEmpty(),
                latitude = item.latitude,
                longitude = item.longitude,
                description = item.notes,
                photo = foto,
                captchaToken = token,
                captchaAnswer = jawaban,
            ),
        )) {
            is DashboardResult.Success -> berhasil(item)
            is DashboardResult.Error -> tanganiError(item, res)
        }
    }

    private suspend fun tanganiError(item: QueuedSubmission, res: DashboardResult.Error) {
        if (res.isCaptcha) {
            // Token terpakai/kedaluwarsa → soal baru, dialog tetap terbuka.
            muatCaptcha()
            captchaError = res.message
        } else {
            gagal(item, res.message, res.errorCode)
        }
    }

    private suspend fun berhasil(item: QueuedSubmission) {
        outbox.markUploaded(item.id)
        tutupCaptcha()
    }

    private suspend fun gagal(item: QueuedSubmission, message: String?, errorCode: String?) {
        outbox.markFailure(item.id, message, errorCode = errorCode)
        captchaError = message ?: "Gagal mengirim kiriman ini."
    }

    /** Konteks captcha yang sesuai jenis kiriman (dipakai server untuk validasi). */
    private fun purposeUntuk(item: QueuedSubmission): String =
        if (item.isWargaReport) {
            CaptchaRepository.PURPOSE_WARGA_REPORT
        } else {
            CaptchaRepository.PURPOSE_INSPECTION_SUBMIT
        }

    /** True bila item perlu dijawab captcha-nya sebelum bisa dikirim. */
    fun perluCaptcha(item: QueuedSubmission): Boolean =
        item.isWaitingCaptcha || QueuePolicy.isCaptchaError(item.lastErrorCode)
}
