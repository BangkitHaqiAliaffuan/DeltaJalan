package com.jalankita.app.core.data

import com.jalankita.app.core.network.ApiService
import com.jalankita.app.core.network.CaptchaChallengeDto
import java.io.IOException
import javax.inject.Inject
import retrofit2.HttpException

/**
 * Simple Captcha mandiri — pengganti Google reCAPTCHA v3.
 *
 * Server mengirim soal aritmetika sebagai **PNG base64** (soal tidak pernah
 * tampil sebagai teks), lalu klien mengirim kembali `captcha_token` +
 * `captcha_answer` saat submit. Token berlaku sekali pakai dengan TTL 5 menit.
 *
 * Dipakai tiga alur: lapor warga (`warga_report`), submit hasil inspeksi dan
 * temuan lapangan (`inspection_submit`).
 */
class CaptchaRepository @Inject constructor(
    private val api: ApiService,
) {
    /**
     * Ambil soal baru.
     *
     * @throws IOException untuk gangguan sementara (jaringan/5xx) — pemanggil
     *   menampilkan tombol "coba lagi" tanpa menghapus form yang sudah diisi.
     * @throws CaptchaUnavailableException untuk penolakan server (4xx).
     */
    suspend fun challenge(purpose: String = PURPOSE_WARGA_REPORT): CaptchaChallenge {
        val response = try {
            api.captchaChallenge(purpose)
        } catch (e: HttpException) {
            if (e.code() == 401) throw UnauthorizedException()
            if (e.code() >= 500 || e.code() == 408 || e.code() == 429) {
                throw IOException("Server sedang bermasalah (${e.code()}). Coba lagi.")
            }
            throw CaptchaUnavailableException(
                message = "Verifikasi keamanan tidak dapat dimuat.",
                errorCode = e.code().toString(),
            )
        }

        val dto: CaptchaChallengeDto? = response.data
        if (!response.success || dto == null) {
            throw CaptchaUnavailableException(
                message = response.message ?: "Verifikasi keamanan tidak dapat dimuat.",
                errorCode = response.errorCode,
            )
        }

        return CaptchaChallenge(
            token = dto.captchaToken,
            imageDataUrl = dto.image,
            expiresInSeconds = dto.expiresIn,
        )
    }

    companion object {
        /** Konteks backend untuk laporan warga (`config/captcha.php`). */
        const val PURPOSE_WARGA_REPORT = "warga_report"

        /** Konteks backend untuk submit inspeksi & temuan lapangan. */
        const val PURPOSE_INSPECTION_SUBMIT = "inspection_submit"

        /** `error_code` server yang berarti "soal perlu dijawab/dimuat ulang". */
        val ERROR_CODES = setOf(
            "CAPTCHA_REQUIRED",
            "CAPTCHA_INVALID",
            "CAPTCHA_EXPIRED",
            "CAPTCHA_ATTEMPTS_EXCEEDED",
        )

        /** True bila `error_code` berasal dari captcha (bukan penolakan biasa). */
        fun isCaptchaError(errorCode: String?): Boolean =
            errorCode != null && errorCode in ERROR_CODES
    }
}

/**
 * Satu soal captcha siap ditampilkan.
 *
 * [imageDataUrl] berbentuk `data:image/png;base64,<...>` — lihat
 * [pngBytes] untuk mendapatkan byte PNG murni.
 */
data class CaptchaChallenge(
    val token: String,
    val imageDataUrl: String,
    val expiresInSeconds: Int,
) {
    /** Byte PNG hasil dekode Base64; null bila data URL rusak. */
    fun pngBytes(): ByteArray? {
        val base64 = imageDataUrl.substringAfter("base64,", imageDataUrl)
        return runCatching { android.util.Base64.decode(base64, android.util.Base64.DEFAULT) }
            .getOrNull()
    }
}

/** Gagal memuat soal captcha karena server menolak (bukan gangguan jaringan). */
class CaptchaUnavailableException(
    override val message: String,
    val errorCode: String? = null,
) : Exception(message)
