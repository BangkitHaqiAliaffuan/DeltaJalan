package com.jalankita.app.core.data

import com.google.android.gms.tasks.Task
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.GoogleAuthProvider
import com.jalankita.app.core.network.ApiErrorResponse
import com.jalankita.app.core.network.ApiService
import com.jalankita.app.core.network.CompleteGoogleOnboardingRequest
import com.jalankita.app.core.network.CompletePhoneRequest
import com.jalankita.app.core.network.ForgotPasswordRequest
import com.jalankita.app.core.network.GoogleLoginRequest
import com.jalankita.app.core.network.GoogleProfileDto
import com.jalankita.app.core.network.LoginRequest
import com.jalankita.app.core.network.PasswordResetRequest
import com.jalankita.app.core.network.RegisterRequest
import com.jalankita.app.core.network.RegisterResponse
import com.jalankita.app.core.network.ResendRegistrationRequest
import com.jalankita.app.core.network.UserDto
import com.jalankita.app.core.network.VerifyRegistrationRequest
import com.squareup.moshi.Moshi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import retrofit2.HttpException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Otentikasi Sanctum — token non-expiring.
 * Kontrak backend: 401 = kredensial salah ATAU token dicabut → paksa re-login.
 * Tidak ada refresh token; jangan retry otomatis saat 401.
 */
class UnauthorizedException(message: String = "Sesi berakhir, silakan login ulang.") :
    Exception(message)

@Singleton
class AuthRepository @Inject constructor(
    private val api: ApiService,
    private val tokenStore: TokenStore,
    private val moshi: Moshi,
    private val firebaseAuth: FirebaseAuth,
) {
    val token: Flow<String?> = tokenStore.token

    suspend fun isLoggedIn(): Boolean = !tokenStore.token.first().isNullOrBlank()

    /**
     * @throws UnauthorizedException bila 401 (kredensial salah).
     * @throws Exception untuk error lain (jaringan, validasi 422, throttle 429).
     */
    suspend fun login(email: String, password: String): UserDto {
        val res = try {
            api.login(LoginRequest(email.trim(), password))
        } catch (e: HttpException) {
            if (e.code() == 401) throw UnauthorizedException("Email atau kata sandi salah.")
            // 429 = batas laju (limiter per IP/akun atau kunci sementara). Body
            // memuat pesan Indonesia + retry_after; teruskan apa adanya agar
            // pengguna tahu harus menunggu, bukan melihat "HTTP 429".
            if (e.code() == 429) throw Exception(apiErrorMessage(e))
            throw e
        }
        val token = res.token
        val user = res.user
        if (!res.success || token.isNullOrBlank() || user == null) {
            throw Exception(res.message ?: "Login gagal, coba lagi.")
        }
        tokenStore.save(token, user.id.toString())
        return user
    }

    suspend fun logout() {
        try {
            api.logout()
        } catch (_: Exception) {
            // Logout server best-effort — token lokal tetap dibersihkan.
        }
        tokenStore.clear()
    }

    /**
     * Login Google dua tahap: Google ID token → Firebase ID token → backend.
     * Backend memverifikasi Firebase token, bukan Google token.
     */
    suspend fun loginWithGoogle(googleIdToken: String): GoogleLoginResult {
        val firebaseToken = try {
            firebaseIdToken(googleIdToken)
        } catch (e: Exception) {
            throw Exception(firebaseErrorMessage(e))
        }

        val res = try {
            api.googleLogin(GoogleLoginRequest(firebaseToken))
        } catch (e: HttpException) {
            throw Exception(apiErrorMessage(e))
        }

        val token = res.token
        val user = res.user
        if (res.success && !token.isNullOrBlank() && user != null) {
            tokenStore.save(token, user.id.toString())
            return GoogleLoginResult.Authenticated(user)
        }

        val onboardingToken = res.onboardingToken
        if (res.success && res.needsOnboarding && !onboardingToken.isNullOrBlank()) {
            val profile = res.profile ?: throw Exception("Profil Google tidak lengkap.")
            return GoogleLoginResult.NeedsOnboarding(
                onboardingToken = onboardingToken,
                profile = profile,
                isNewUser = res.isNewUser,
                missingFields = res.missingFields
                    ?: if (res.isNewUser) listOf("phone", "password") else listOf("phone"),
            )
        }

        throw Exception(res.message ?: "Login Google gagal. Coba lagi.")
    }

    /**
     * Selesaikan onboarding Google. Password hanya dikirim untuk akun baru;
     * akun lama tanpa phone cukup mengirim phone.
     *
     * Akun BARU tidak langsung jadi: backend mengirim OTP dan mengembalikan
     * [OnboardingResult.NeedsVerification]. Akun lama tetap langsung masuk.
     */
    suspend fun completeGoogleOnboarding(
        onboardingToken: String,
        phone: String,
        password: String? = null,
        passwordConfirmation: String? = null,
    ): OnboardingResult {
        val res = try {
            api.completeGoogleOnboarding(
                CompleteGoogleOnboardingRequest(
                    onboardingToken = onboardingToken,
                    phone = phone.trim(),
                    password = password,
                    passwordConfirmation = passwordConfirmation,
                ),
            )
        } catch (e: HttpException) {
            throw Exception(apiErrorMessage(e))
        }

        val token = res.token
        val user = res.user
        if (res.success && !token.isNullOrBlank() && user != null) {
            tokenStore.save(token, user.id.toString())
            return OnboardingResult.Authenticated(user)
        }

        val registrationToken = res.registrationToken
        if (res.success && res.needsVerification && !registrationToken.isNullOrBlank()) {
            // Jangan simpan token apa pun: sesi Sanctum belum ada di sini.
            return OnboardingResult.NeedsVerification(
                registrationToken = registrationToken,
                email = res.email.orEmpty(),
            )
        }

        throw Exception(res.message ?: "Gagal menyelesaikan pendaftaran.")
    }

    /**
     * Tukar kode OTP dengan sesi Sanctum — dipakai jalur daftar manual maupun
     * jalur Google (akun baru). Setara [login] dalam hal penyimpanan token.
     *
     * @throws UnauthorizedException tidak dipakai di sini; error OTP datang
     *   sebagai HttpException dengan `error_code` (lihat [apiErrorMessage]).
     */
    suspend fun verifyRegistration(registrationToken: String, code: String): UserDto {
        val res = try {
            api.verifyRegistration(
                VerifyRegistrationRequest(
                    registrationToken = registrationToken,
                    code = code.trim(),
                ),
            )
        } catch (e: HttpException) {
            throw Exception(apiErrorMessage(e))
        }

        val token = res.token
        val user = res.user
        if (!res.success || token.isNullOrBlank() || user == null) {
            throw Exception(res.message ?: "Verifikasi gagal, coba lagi.")
        }
        tokenStore.save(token, user.id.toString())
        return user
    }

    /**
     * Kirim ulang kode OTP. Token pendaftaran tidak berubah.
     *
     * Mengembalikan [ResendResult] alih-alih melempar: pemanggil perlu
     * MEMBEDAKAN penolakan cooldown server (server masih menghitung mundur)
     * dari kegagalan biasa. Tanpa itu, kegagalan jaringan akan ikut memicu
     * hitung mundur 60 detik di UI dan mengunci tombol tanpa alasan.
     */
    suspend fun resendRegistrationCode(registrationToken: String): ResendResult {
        val res = try {
            api.resendRegistration(ResendRegistrationRequest(registrationToken))
        } catch (e: HttpException) {
            // Body dibaca SEKALI — OkHttp menutup stream, panggilan kedua kosong.
            val parsed = apiError(e)
            val message = apiErrorMessage(parsed, e.code())

            return if (parsed?.errorCode == "OTP_RESEND_COOLDOWN") {
                ResendResult.Cooldown(message)
            } else {
                ResendResult.Failed(message)
            }
        }

        return if (res.success) {
            ResendResult.Sent(res.message ?: "Kode verifikasi baru telah dikirim.")
        } else {
            ResendResult.Failed(res.message ?: "Gagal mengirim ulang kode.")
        }
    }

    /** Lengkapi phone untuk sesi Sanctum lama (mis. login password sebelum aturan ini). */
    suspend fun completePhone(phone: String): UserDto {
        val res = try {
            api.completePhone(CompletePhoneRequest(phone.trim()))
        } catch (e: HttpException) {
            throw Exception(apiErrorMessage(e))
        }

        if (!res.success || res.user == null) {
            throw Exception(res.message ?: "Gagal menyimpan nomor telepon.")
        }
        return res.user
    }

    /**
     * POST /api/auth/password/forgot — minta kode reset kata sandi.
     *
     * Server selalu membalas sukses (anti-enumerasi); 429 `RESET_COOLDOWN`
     * membawa `retry_after` detik untuk memulai hitung mundur di UI.
     */
    suspend fun requestPasswordReset(email: String): PasswordResetRequestResult {
        val res = try {
            api.forgotPassword(ForgotPasswordRequest(email.trim()))
        } catch (e: HttpException) {
            // Body dibaca SEKALI — OkHttp menutup stream, panggilan kedua kosong.
            val parsed = apiError(e)
            val message = apiErrorMessage(parsed, e.code())

            return if (parsed?.errorCode == "RESET_COOLDOWN") {
                PasswordResetRequestResult.Cooldown(message, parsed.retryAfter)
            } else {
                PasswordResetRequestResult.Failed(message)
            }
        }

        return if (res.success) {
            PasswordResetRequestResult.Sent(res.message ?: "Kode reset telah dikirim. Periksa email Anda.")
        } else {
            PasswordResetRequestResult.Failed(res.message ?: "Gagal meminta kode reset.")
        }
    }

    /** POST /api/auth/password/reset — tukar kode dengan kata sandi baru. */
    suspend fun submitPasswordReset(
        email: String,
        code: String,
        password: String,
        passwordConfirmation: String,
    ): PasswordResetResult {
        val res = try {
            api.resetPassword(
                PasswordResetRequest(
                    email = email.trim(),
                    code = code.trim(),
                    password = password,
                    passwordConfirmation = passwordConfirmation,
                ),
            )
        } catch (e: HttpException) {
            return PasswordResetResult.Failed(apiErrorMessage(apiError(e), e.code()))
        }

        return if (res.success) {
            PasswordResetResult.Done(res.message ?: "Kata sandi diperbarui. Silakan masuk kembali.")
        } else {
            PasswordResetResult.Failed(res.message ?: "Gagal memperbarui kata sandi.")
        }
    }

    private suspend fun firebaseIdToken(googleIdToken: String): String {
        if (googleIdToken.isBlank()) {
            throw Exception("Token Google tidak tersedia.")
        }

        return try {
            val credential = GoogleAuthProvider.getCredential(googleIdToken, null)
            val authResult = firebaseAuth.signInWithCredential(credential).awaitTask()
            val firebaseUser = authResult.user
                ?: throw Exception("Akun Firebase tidak ditemukan.")
            firebaseUser.getIdToken(false).awaitTask().token
                ?: throw Exception("Gagal mendapatkan token Firebase.")
        } finally {
            // Jangan tinggalkan sesi Firebase aktif; aplikasi memakai Sanctum.
            firebaseAuth.signOut()
        }
    }

    private fun apiErrorMessage(e: HttpException): String =
        apiErrorMessage(apiError(e), e.code())

    /**
     * Parse body error SATU KALI. `errorBody().string()` menutup stream, jadi
     * pemanggil kedua akan mendapat string kosong — selalu pakai hasil ini
     * alih-alih memanggil [apiError] lagi.
     */
    private fun apiError(e: HttpException): ApiErrorResponse? {
        val body = e.response()?.errorBody()?.string()

        return runCatching {
            moshi.adapter(ApiErrorResponse::class.java).fromJson(body ?: "")
        }.getOrNull()
    }

    private fun apiErrorMessage(parsed: ApiErrorResponse?, httpCode: Int): String {
        val fieldError = parsed?.errors?.values?.flatten()?.firstOrNull()
        val codeMessage = when (parsed?.errorCode) {
            "FIREBASE_TOKEN_INVALID" -> "Token Google tidak valid atau kedaluwarsa. Coba lagi."
            "FIREBASE_UNAVAILABLE" -> "Layanan Google sedang bermasalah. Coba beberapa saat lagi."
            "GOOGLE_WARGA_ONLY" -> "Akun Google hanya dapat digunakan untuk akun warga."
            "ACCOUNT_BANNED" -> "Akun telah dinonaktifkan. Hubungi administrator."
            "FIREBASE_UID_CONFLICT" -> "Akun ini sudah terhubung dengan akun Google lain."
            "ONBOARDING_EXPIRED" -> "Sesi pendaftaran sudah kedaluwarsa. Silakan login Google lagi."
            "PHONE_TAKEN" -> "Nomor telepon sudah terdaftar."
            "PHONE_ALREADY_SET" -> "Nomor telepon akun sudah terisi."
            "PHONE_REQUIRED" -> "Lengkapi nomor telepon terlebih dahulu."
            "ONBOARDING_CONFLICT" -> "Email atau nomor telepon sudah terdaftar."
            "REGISTRATION_CONFLICT" -> "Email atau nomor telepon sudah terdaftar."
            "OTP_INVALID" -> "Kode verifikasi salah."
            "OTP_EXPIRED" -> "Sesi pendaftaran sudah kedaluwarsa. Silakan daftar ulang."
            "OTP_ATTEMPTS_EXCEEDED" -> "Terlalu banyak percobaan. Silakan daftar ulang."
            "OTP_RESEND_COOLDOWN" -> "Tunggu sebentar sebelum meminta kode baru."
            "OTP_SEND_LIMIT" -> "Batas pengiriman kode tercapai. Silakan daftar ulang."
            "EMAIL_SEND_FAILED" -> "Kode verifikasi gagal dikirim. Silakan coba lagi."
            "RESET_INVALID" -> "Kode reset salah."
            "RESET_EXPIRED" -> "Kode reset tidak valid atau sudah kedaluwarsa. Minta kode baru."
            "RESET_ATTEMPTS_EXCEEDED" -> "Terlalu banyak percobaan. Minta kode baru."
            "RESET_COOLDOWN" -> "Tunggu sebentar sebelum meminta kode baru."
            "RESET_SEND_LIMIT" -> "Batas permintaan kode tercapai. Coba lagi nanti."
            "RESET_WARGA_ONLY" -> "Reset kata sandi hanya tersedia untuk akun warga."
            "TOO_MANY_ATTEMPTS" -> "Terlalu banyak percobaan. Coba lagi beberapa saat lagi."
            "MAIL_NOT_CONFIGURED" -> "Layanan email belum dikonfigurasi. Hubungi administrator."
            else -> null
        }

        return fieldError ?: codeMessage ?: parsed?.message
            ?: "Permintaan gagal ($httpCode)."
    }

    private fun firebaseErrorMessage(e: Throwable): String = when (e) {
        is FirebaseAuthException -> when (e.errorCode) {
            "ERROR_NETWORK_REQUEST_FAILED" ->
                "Tidak dapat terhubung ke Google. Periksa koneksi internet."
            "ERROR_INVALID_CREDENTIAL" ->
                "Akun Google tidak valid. Silakan coba lagi."
            "ERROR_USER_DISABLED" ->
                "Akun Google ini dinonaktifkan."
            else -> "Gagal masuk dengan Google. Coba lagi."
        }
        else -> e.message ?: "Gagal masuk dengan Google. Coba lagi."
    }

    /**
     * @throws UnauthorizedException bila token mati (401) — pemanggil wajib
     * mengarahkan ke layar login. Token lokal ikut dibersihkan di sini.
     */
    suspend fun me(): UserDto {
        val res = try {
            api.me()
        } catch (e: HttpException) {
            if (e.code() == 401) {
                tokenStore.clear()
                throw UnauthorizedException()
            }
            throw e
        }
        val user = res.user ?: throw Exception("Gagal memuat profil.")
        // Pemilik sesi dipastikan tersimpan: versi lama hanya menyimpan token,
        // dan tanpa `user_id` antrean offline tidak bisa dipisahkan per akun.
        // Setelah aturan fail-closed (temuan audit R2) item tanpa pemilik tidak
        // akan pernah terkirim, jadi jalur pulih ini wajib ada.
        runCatching { tokenStore.ensureUserId(user.id.toString()) }
        return user
    }

    suspend fun clearSession() = tokenStore.clear()

    /**
     * Langkah 1 daftar akun warga — POST /api/auth/register.
     * Mengembalikan [RegisterResult] (tanpa throw) agar UI bisa menampilkan
     * pesan error validasi per-field. Server selalu membuat role='warga'.
     *
     * Akun BELUM dibuat: sukses berarti OTP sudah dikirim, dan pemanggil harus
     * mengarahkan user ke layar OTP dengan token yang dikembalikan.
     */
    suspend fun register(
        name: String,
        email: String,
        phone: String,
        password: String,
        passwordConfirmation: String,
    ): RegisterResult {
        return try {
            val res = api.register(
                RegisterRequest(
                    name = name.trim(),
                    email = email.trim(),
                    phone = phone.trim(),
                    password = password,
                    passwordConfirmation = passwordConfirmation,
                ),
            )
            val token = res.registrationToken
            when {
                res.success && res.needsVerification && !token.isNullOrBlank() ->
                    RegisterResult.NeedsVerification(token, res.email.orEmpty())

                res.success -> RegisterResult.Error(
                    "Server belum mendukung verifikasi OTP. Perbarui backend/aplikasi lalu coba lagi.",
                )

                else -> {
                    val firstFieldError = res.errors?.values?.flatten()?.firstOrNull()
                    RegisterResult.Error(firstFieldError ?: res.message ?: "Registrasi gagal.")
                }
            }
        } catch (e: HttpException) {
            // Laravel 422 bisa tetap membawa body errors — parsir bila ada.
            val body = e.response()?.errorBody()?.string()
            val parsed = runCatching {
                moshi.adapter(RegisterResponse::class.java).fromJson(body ?: "")
            }.getOrNull()
            val msg = parsed?.errors?.values?.flatten()?.firstOrNull()
                ?: parsed?.message
                ?: "Registrasi gagal (${e.code()})."
            RegisterResult.Error(msg)
        } catch (e: Exception) {
            RegisterResult.Error(e.message ?: "Tidak dapat terhubung ke server.")
        }
    }
}

/** Hasil registrasi tanpa exception — UI menampilkan pesan yang tepat. */
sealed interface RegisterResult {
    /** OTP terkirim; lanjut ke layar verifikasi. */
    data class NeedsVerification(val registrationToken: String, val email: String) : RegisterResult

    data class Error(val message: String) : RegisterResult
}

/** Hasil kirim ulang kode OTP. */
sealed interface ResendResult {
    /** Kode baru terkirim. */
    data class Sent(val message: String) : ResendResult

    /** Server masih menghitung mundur — UI boleh menyalakan hitung mundurnya. */
    data class Cooldown(val message: String) : ResendResult

    /** Kegagalan lain (jaringan, token mati). Hitung mundur TIDAK direset. */
    data class Failed(val message: String) : ResendResult
}

/** Hasil penyelesaian onboarding Google. */
sealed interface OnboardingResult {
    /** Akun lama: sesi siap dipakai. */
    data class Authenticated(val user: UserDto) : OnboardingResult

    /** Akun baru: kode OTP sudah dikirim, akun dibuat setelah verifikasi. */
    data class NeedsVerification(val registrationToken: String, val email: String) : OnboardingResult
}

/** Hasil login Google: sesi siap dipakai, atau perlu onboarding phone/password. */
sealed interface GoogleLoginResult {
    data class Authenticated(val user: UserDto) : GoogleLoginResult

    data class NeedsOnboarding(
        val onboardingToken: String,
        val profile: GoogleProfileDto,
        val isNewUser: Boolean,
        val missingFields: List<String>,
    ) : GoogleLoginResult
}

/** Bridge Task Google Play Services tanpa menambah coroutines-play-services. */
private suspend fun <T> Task<T>.awaitTask(): T = suspendCancellableCoroutine { cont ->
    addOnCompleteListener { task ->
        if (!cont.isActive) return@addOnCompleteListener
        val error = task.exception
        when {
            task.isCanceled -> cont.resumeWithException(
                Exception("Permintaan Google dibatalkan."),
            )
            error != null -> cont.resumeWithException(error)
            else -> {
                val result = task.result
                if (result != null) cont.resume(result)
                else cont.resumeWithException(Exception("Respons Google kosong."))
            }
        }
    }
}

/** Peran yang dikenali backend (AuthController + seeder). */
object UserRole {
    const val PETUGAS = "petugas"
    const val SUPERVISOR = "supervisor"
    const val ADMIN = "admin"
    const val WARGA = "warga"

    /** Label ramah untuk ditampilkan di UI. */
    fun label(role: String?): String = when (role) {
        PETUGAS -> "Petugas"
        SUPERVISOR -> "Supervisor"
        ADMIN -> "Admin"
        WARGA -> "Warga"
        else -> role ?: "Pengguna"
    }
}

/** Hasil permintaan kode reset kata sandi. */
sealed interface PasswordResetRequestResult {
    /** Kode terkirim (atau email tidak terdaftar — server sengaja tidak membedakan). */
    data class Sent(val message: String) : PasswordResetRequestResult

    /** Masih dalam cooldown / batas kirim. `retryAfterSeconds` = dari server (bisa null). */
    data class Cooldown(val message: String, val retryAfterSeconds: Int?) : PasswordResetRequestResult

    /** Kegagalan lain (jaringan, mailer mati). */
    data class Failed(val message: String) : PasswordResetRequestResult
}

/** Hasil penggantian kata sandi. */
sealed interface PasswordResetResult {
    data class Done(val message: String) : PasswordResetResult

    data class Failed(val message: String) : PasswordResetResult
}
