import { useCallback, useEffect, useRef, useState } from "react";
import { Icon } from "@/components/jk/Icon";
import { fetchCaptchaChallenge, type CaptchaChallenge } from "@/lib/captcha";

interface SimpleCaptchaFieldProps {
  /** Konteks backend: "warga_report" | "inspection_submit". */
  purpose: string;
  /** Token Sanctum (opsional) agar challenge diikat ke user yang login. */
  authToken?: string | null;
  /**
   * Naikkan nilainya (mis. setelah submit gagal) untuk memaksa soal baru.
   * Token captcha bersifat single-use, jadi setiap submit butuh soal baru.
   */
  resetSignal?: number;
  resetSignal?: number;
  disabled?: boolean;
  /** Dipanggil setiap token/jawaban berubah; `answer` kosong saat soal baru dimuat. */
  onChange: (state: { token: string; answer: string }) => void;
}

/**
 * Field captcha matematika (PNG dari backend) — pengganti Google reCAPTCHA v3.
 *
 * Pengguna hanya mengetik 1–2 digit angka dengan keyboard numerik, jadi ringan
 * dipakai di lapangan. Tidak ada script pihak ketiga yang perlu dimuat.
 */
export function SimpleCaptchaField({
  purpose,
  authToken,
  resetSignal = 0,
  disabled = false,
  onChange,
}: SimpleCaptchaFieldProps) {
  const [challenge, setChallenge] = useState<CaptchaChallenge | null>(null);
  const [answer, setAnswer] = useState("");
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);
  const onChangeRef = useRef(onChange);
  onChangeRef.current = onChange;

  const load = useCallback(async () => {
    setLoading(true);
    setLoadError(null);
    setAnswer("");
    try {
      const next = await fetchCaptchaChallenge(purpose, authToken);
      setChallenge(next);
      onChangeRef.current({ token: next.token, answer: "" });
    } catch (err) {
      setChallenge(null);
      setLoadError(err instanceof Error ? err.message : "Gagal memuat verifikasi keamanan.");
      onChangeRef.current({ token: "", answer: "" });
    } finally {
      setLoading(false);
    }
  }, [purpose, authToken]);

  // Muat soal pertama + muat ulang setiap kali resetSignal berubah.
  useEffect(() => {
    void load();
  }, [load, resetSignal]);

  // Soal baru selalu dimuat ulang lewat `resetSignal`: induk menaikkannya
  // ketika submit gagal dengan error_code captcha (lihat halaman lapor).

  const handleAnswer = (value: string) => {
    const digits = value.replace(/[^0-9-]/g, "").slice(0, 4);
    setAnswer(digits);
    onChangeRef.current({ token: challenge?.token ?? "", answer: digits });
  };

  return (
    <div className="rounded-xl border border-[#E2E8F0] bg-white p-4">
      <div className="flex items-center justify-between gap-2 mb-2">
        <label
          htmlFor="captcha-answer"
          className="text-sm font-semibold text-[#0F172A] flex items-center gap-1.5"
        >
          <Icon name="shield" className="!text-base text-[#475569]" />
          Verifikasi keamanan
        </label>
        <button
          type="button"
          onClick={() => void load()}
          disabled={disabled || loading}
          aria-label="Muat soal verifikasi baru"
          className="inline-flex items-center gap-1 text-xs font-semibold text-[#1e40af] disabled:opacity-50"
        >
          <Icon name="refresh" className="!text-base" />
          Soal baru
        </button>
      </div>

      <div className="flex items-center gap-3">
        <div className="shrink-0 h-14 w-[196px] rounded-lg border border-[#E2E8F0] bg-[#F1F5F9] flex items-center justify-center overflow-hidden">
          {loading ? (
            <span className="w-5 h-5 border-2 border-[#1e40af]/30 border-t-[#1e40af] rounded-full animate-spin" />
          ) : challenge ? (
            <img
              src={challenge.image}
              alt="Soal verifikasi keamanan"
              width={196}
              height={56}
              className="h-14 w-[196px] object-contain"
            />
          ) : (
            <button
              type="button"
              onClick={() => void load()}
              className="text-xs font-semibold text-[#1e40af] underline"
            >
              Muat soal
            </button>
          )}
        </div>

        <input
          id="captcha-answer"
          inputMode="numeric"
          autoComplete="off"
          pattern="[0-9-]*"
          placeholder="Jawaban"
          value={answer}
          disabled={disabled || loading || !challenge}
          onChange={(e) => handleAnswer(e.target.value)}
          className="h-12 w-28 rounded-lg border border-[#CBD5E1] px-3 text-center text-lg font-semibold text-[#0F172A] focus:border-[#1e40af] focus:outline-none focus:ring-2 focus:ring-[#1e40af]/20 disabled:bg-[#F1F5F9]"
        />
      </div>

      {loadError && <p className="mt-2 text-xs text-[#DC2626]">{loadError}</p>}
      {!loadError && !loading && challenge && (
        <p className="mt-2 text-xs text-[#475569]">
          Ketik hasil hitungan pada gambar. Verifikasi berlaku sekali pakai.
        </p>
      )}
    </div>
  );
}
