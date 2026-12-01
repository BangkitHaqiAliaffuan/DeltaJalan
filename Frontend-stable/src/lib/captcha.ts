import { API_BASE_URL } from "@/lib/aiStore";

/**
 * Simple Captcha mandiri (backend `App\Services\SimpleCaptchaService`).
 *
 * Server mengirim soal sebagai PNG base64 — teks soal tidak pernah ada di JSON,
 * jadi klien hanya perlu menampilkan gambar + mengirim `captcha_token` dan
 * `captcha_answer`. Menggantikan Google reCAPTCHA v3 yang butuh script
 * pihak ketiga dan membuat lapor offline di Android tidak konsisten.
 */

export const CAPTCHA_PURPOSE_WARGA = "warga_report";
export const CAPTCHA_PURPOSE_INSPECTION = "inspection_submit";

/** Kode `error_code` backend yang berarti "soal perlu dimuat ulang". */
const CAPTCHA_ERROR_CODES = new Set([
  "CAPTCHA_REQUIRED",
  "CAPTCHA_INVALID",
  "CAPTCHA_EXPIRED",
  "CAPTCHA_ATTEMPTS_EXCEEDED",
]);

export interface CaptchaChallenge {
  token: string;
  /** Data URL siap pakai untuk `<img src>`. */
  image: string;
  expiresIn: number;
}

/**
 * Ambil soal baru. `token` (Sanctum) opsional: bila dikirim, challenge diikat
 * ke user tersebut sehingga tidak bisa dipakai akun lain.
 */
export async function fetchCaptchaChallenge(
  purpose: string = CAPTCHA_PURPOSE_WARGA,
  token?: string | null,
): Promise<CaptchaChallenge> {
  const url = `${API_BASE_URL}/captcha/challenge?purpose=${encodeURIComponent(purpose)}`;
  const res = await fetch(url, {
    headers: token ? { Authorization: `Bearer ${token}` } : undefined,
  });

  const json = await res.json().catch(() => null);
  const data = json?.data;

  if (!res.ok || !json?.success || !data?.captcha_token || !data?.image) {
    throw new Error(json?.message ?? "Gagal memuat verifikasi keamanan.");
  }

  return {
    token: String(data.captcha_token),
    image: String(data.image),
    expiresIn: Number(data.expires_in ?? 300),
  };
}

/** True bila error_code dari respons submit berasal dari captcha. */
export function isCaptchaError(errorCode: string | null | undefined): boolean {
  return errorCode ? CAPTCHA_ERROR_CODES.has(errorCode) : false;
}
