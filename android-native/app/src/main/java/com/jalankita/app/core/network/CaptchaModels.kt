package com.jalankita.app.core.network

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

/**
 * `GET /api/captcha/challenge?purpose=...` — Simple Captcha mandiri.
 *
 * Server membalas soal sebagai PNG base64 (`data:image/png;base64,...`), jadi
 * teks soal tidak pernah ada di JSON. Kontrak: `CaptchaController::challenge`
 * + `App\Services\SimpleCaptchaService`.
 */
@JsonClass(generateAdapter = true)
data class CaptchaChallengeResponse(
    val success: Boolean = false,
    val message: String? = null,
    @Json(name = "error_code") val errorCode: String? = null,
    val data: CaptchaChallengeDto? = null,
)

@JsonClass(generateAdapter = true)
data class CaptchaChallengeDto(
    @Json(name = "captcha_token") val captchaToken: String,
    /** Data URL PNG base64 yang siap didekode menjadi `ImageBitmap`. */
    val image: String,
    /** Masa berlaku soal dalam detik (default server 300). */
    @Json(name = "expires_in") val expiresIn: Int = 300,
)
