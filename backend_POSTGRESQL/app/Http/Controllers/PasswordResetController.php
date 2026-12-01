<?php

namespace App\Http\Controllers;

use App\Mail\ResetPasswordMail;
use App\Rules\PasswordPolicy;
use App\Services\LoginThrottleService;
use App\Services\PasswordResetService;
use App\Support\ApiError;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\Log;
use Illuminate\Support\Facades\Mail;
use Illuminate\Validation\ValidationException;

/**
 * Reset kata sandi warga lewat kode email.
 *
 * Dua endpoint:
 *  - POST /api/auth/password/forgot  {email}  → selalu 200 generik
 *  - POST /api/auth/password/reset   {email, code, password, password_confirmation}
 *
 * Aturan yang sama dengan pendaftaran OTP: kode dikirim inline (bukan queue),
 * produksi dengan MAIL_MAILER=log ditolak keras agar tidak "sukses" palsu,
 * dan respons TIDAK membocorkan apakah email terdaftar.
 */
class PasswordResetController extends Controller
{
    /** Pesan seragam untuk semua hasil `forgot` (anti-enumerasi). */
    private const FORGOT_MESSAGE = 'Jika email terdaftar, kode reset telah dikirim. Periksa kotak masuk Anda.';

    public function forgot(Request $request, PasswordResetService $reset): JsonResponse
    {
        try {
            $request->validate([
                'email' => ['required', 'string', 'email', 'max:255'],
            ]);
        } catch (ValidationException $e) {
            return response()->json([
                'success' => false,
                'message' => 'Format email tidak valid.',
                'errors' => $e->errors(),
            ], 422);
        }

        // MAIL_MAILER=log di produksi = kegagalan senyap (kode hanya masuk log).
        // Diperiksa SEBELUM pencarian akun supaya statusnya sama untuk semua email.
        if (app()->environment('production') && config('mail.default') === 'log') {
            Log::error('Reset kata sandi: MAIL_MAILER=log di produksi — email tidak akan terkirim.');

            return ApiError::fail(
                'Layanan email belum dikonfigurasi. Hubungi administrator.',
                503,
                'MAIL_NOT_CONFIGURED',
            );
        }

        $email = $reset->normalize((string) $request->input('email'));

        // Batas dikenakan untuk SEMUA email (terdaftar atau tidak) agar 429/200
        // tidak bisa dipakai membedakan akun yang ada.
        $cooldown = $reset->cooldownRemaining($email);
        if ($cooldown > 0) {
            return ApiError::fail(
                'Tunggu '.$cooldown.' detik sebelum meminta kode baru.',
                429,
                'RESET_COOLDOWN',
                ['retry_after' => $cooldown],
            );
        }

        $perJam = (int) config('password_reset.max_sends_per_hour', 5);
        if ($perJam > 0 && $reset->hourlySends($email) >= $perJam) {
            return ApiError::fail(
                'Batas permintaan kode tercapai. Coba lagi nanti.',
                429,
                'RESET_SEND_LIMIT',
                ['retry_after' => 3600],
            );
        }

        // Dicatat sebelum kirim: kegagalan SMTP pun ikut dihitung agar tidak
        // bisa dipakai memicu pengiriman tanpa batas.
        $reset->registerSendAttempt($email);

        $user = $reset->findEligibleUser($email);

        if ($user === null) {
            // Tidak ada akun yang berhak (tidak terdaftar, bukan warga, banned,
            // email belum terverifikasi, atau email sintetis Telegram).
            return response()->json([
                'success' => true,
                'message' => self::FORGOT_MESSAGE,
            ]);
        }

        try {
            $code = $reset->start($user, $email);

            Mail::to((string) $user->email)->send(new ResetPasswordMail(
                code: $code,
                recipientName: (string) $user->name,
                ttlMinutes: (int) config('password_reset.otp_ttl_minutes', 15),
            ));
        } catch (\Throwable $e) {
            // Challenge dibuang: jangan tinggalkan kode hidup yang tidak pernah sampai.
            $reset->discard($email);

            Log::error('Reset kata sandi: gagal mengirim email.', [
                'error' => $e->getMessage(),
            ]);

            return ApiError::fail(
                'Kode reset gagal dikirim. Silakan coba lagi.',
                503,
                'EMAIL_SEND_FAILED',
            );
        }

        return response()->json([
            'success' => true,
            'message' => self::FORGOT_MESSAGE,
        ]);
    }

    public function reset(Request $request, PasswordResetService $reset, LoginThrottleService $throttle): JsonResponse
    {
        try {
            $validated = $request->validate([
                'email' => ['required', 'string', 'email', 'max:255'],
                'code' => ['required', 'string', 'digits:6'],
                // Sandi baru hasil reset harus memenuhi kebijakan yang sama
                // dengan pendaftaran; jalur reset tidak boleh jadi pintu belakang
                // untuk menyetel sandi lemah.
                'password' => PasswordPolicy::rules((string) $request->input('email')),
            ]);
        } catch (ValidationException $e) {
            return response()->json([
                'success' => false,
                'message' => 'Data yang dikirim tidak valid.',
                'errors' => $e->errors(),
            ], 422);
        }

        $email = $reset->normalize((string) $validated['email']);
        $user = $reset->verify($email, (string) $validated['code']);

        // Kondisi akun bisa berubah antara langkah 1 dan 2.
        if ($user->banned_at !== null) {
            $reset->discard($email);

            return ApiError::fail(
                'Akun telah dinonaktifkan. Hubungi administrator.',
                403,
                'ACCOUNT_BANNED',
            );
        }

        if ($user->role !== 'warga') {
            $reset->discard($email);

            return ApiError::fail(
                'Reset kata sandi hanya tersedia untuk akun warga.',
                403,
                'RESET_WARGA_ONLY',
            );
        }

        // Cast `password => hashed` di model yang melakukan hashing — jangan
        // memanggil Hash::make() lagi agar tidak double-hash.
        $user->forceFill(['password' => (string) $validated['password']])->save();

        // Penyerang yang memegang sesi lama harus kehilangan akses.
        $user->tokens()->delete();

        // Buka kunci login bila sebelumnya terkunci karena salah kata sandi.
        $throttle->clear($email);

        $reset->discard($email);

        Log::info('DeltaJalan: kata sandi warga direset lewat kode email.', [
            'user_id' => $user->id,
            'email' => $email,
            'ip' => $request->ip(),
            'user_agent' => substr((string) $request->userAgent(), 0, 255),
        ]);

        return response()->json([
            'success' => true,
            'message' => 'Kata sandi diperbarui. Silakan masuk kembali dengan kata sandi baru.',
        ]);
    }
}
