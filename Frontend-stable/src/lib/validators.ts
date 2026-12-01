const PHONE_REGEX = /^(?:\+62|62|0)8[1-9][0-9]{6,9}$/;

export interface PhoneValidationResult {
  valid: boolean;
  normalized: string;
  error: string | null;
}

export function validateIndonesianPhone(input: string): PhoneValidationResult {
  const cleaned = input.replace(/[\s\-().]/g, "");

  if (!cleaned) {
    return { valid: false, normalized: cleaned, error: "Nomor telepon tidak boleh kosong." };
  }

  if (!PHONE_REGEX.test(cleaned)) {
    return {
      valid: false,
      normalized: cleaned,
      error: "Format nomor telepon tidak valid. Gunakan format: 08xxxxxxxxxx atau +628xxxxxxxxxx.",
    };
  }

  let normalized = cleaned;
  if (normalized.startsWith("+62")) normalized = "0" + normalized.slice(3);
  else if (normalized.startsWith("62")) normalized = "0" + normalized.slice(2);

  return { valid: true, normalized, error: null };
}

const NAME_REGEX = /^[A-Za-zÀ-ÖØ-öø-ÿ '.-]{2,100}$/;

export interface NameValidationResult {
  valid: boolean;
  normalized: string;
  error: string | null;
}

export function validateNamaLengkap(input: string): NameValidationResult {
  const trimmed = input.trim();

  if (!trimmed) {
    return { valid: false, normalized: trimmed, error: "Nama lengkap tidak boleh kosong." };
  }

  if (trimmed.length < 2) {
    return { valid: false, normalized: trimmed, error: "Nama lengkap minimal 2 karakter." };
  }

  if (trimmed.length > 100) {
    return { valid: false, normalized: trimmed, error: "Nama lengkap maksimal 100 karakter." };
  }

  if (!NAME_REGEX.test(trimmed)) {
    return {
      valid: false,
      normalized: trimmed,
      error: "Nama lengkap hanya boleh mengandung huruf, spasi, titik, dan tanda hubung.",
    };
  }

  if (/^[ '.-]/.test(trimmed) || /[ '.-]$/.test(trimmed)) {
    return {
      valid: false,
      normalized: trimmed,
      error:
        "Nama lengkap tidak boleh diawali atau diakhiri dengan spasi, titik, atau tanda hubung.",
    };
  }

  if (!/[A-Za-zÀ-ÖØ-öø-ÿ]/.test(trimmed)) {
    return {
      valid: false,
      normalized: trimmed,
      error: "Nama lengkap harus mengandung minimal satu huruf.",
    };
  }

  return { valid: true, normalized: trimmed, error: null };
}

/**
 * Kebijakan kata sandi — cermin App\Rules\PasswordPolicy di backend.
 *
 * Hanya untuk umpan balik cepat: penegak aturan sebenarnya adalah server.
 * Pemeriksaan kebocoran (HaveIBeenPwned) hanya tersedia di server.
 */
export const PASSWORD_MIN_LENGTH = 12;
export const PASSWORD_MAX_BYTES = 72;

const PASSWORD_BLOCKLIST = new Set([
  "password",
  "password123",
  "passw0rd",
  "password1234",
  "password12345",
  "qwerty123456",
  "qwertyuiop",
  "123456789012",
  "1234567890123",
  "12345678901234",
  "111111111111",
  "aaaaaaaaaaaa",
  "administrator",
  "admin1234567",
  "adminsidoarjo",
  "sidoarjo2024",
  "sidoarjo2025",
  "sidoarjo2026",
  "deltajalan",
  "deltajalan123",
  "jalankita",
  "jalankita123",
  "kitaselalu",
  "sayangibukota",
  "indonesia123",
  "rahasia12345",
  "katasandi123",
  "katasandi1234",
  "bismillah123",
  "jakarta12345",
]);

function identityTokens(email?: string, name?: string): string[] {
  const tokens: string[] = [];
  const words = (value: string) =>
    value.split(/[^\p{L}\p{N}]+/u).filter((word) => word.length >= 3);

  const mail = (email ?? "").trim().toLowerCase();
  if (mail) {
    tokens.push(mail);
    const local = mail.split("@")[0] ?? "";
    if (local) {
      tokens.push(local);
      tokens.push(...words(local));
    }
  }

  tokens.push(...words((name ?? "").toLowerCase()));

  return Array.from(new Set(tokens.filter((token) => token.length >= 3)));
}

/** @returns pesan kesalahan, atau null bila kata sandi lolos. */
export function validatePassword(password: string, email?: string, name?: string): string | null {
  if (!password) return "Kata sandi tidak boleh kosong.";

  if (Array.from(password).length < PASSWORD_MIN_LENGTH) {
    return `Kata sandi minimal ${PASSWORD_MIN_LENGTH} karakter.`;
  }

  if (new TextEncoder().encode(password).length > PASSWORD_MAX_BYTES) {
    return `Kata sandi terlalu panjang: maksimal ${PASSWORD_MAX_BYTES} byte (sekitar ${PASSWORD_MAX_BYTES} karakter ASCII).`;
  }

  const adaKarakterKontrol = Array.from(password).some((karakter) => {
    const kode = karakter.codePointAt(0) ?? 0;

    return kode < 0x20 || kode === 0x7f;
  });

  if (password !== password.trim() || adaKarakterKontrol) {
    return "Kata sandi tidak boleh diawali/diakhiri spasi atau memuat karakter kontrol.";
  }

  const missing: string[] = [];
  if (!/\p{Lu}/u.test(password)) missing.push("huruf besar");
  if (!/\p{Ll}/u.test(password)) missing.push("huruf kecil");
  if (!/\p{N}/u.test(password)) missing.push("angka");
  if (!/[^\p{L}\p{N}\s]/u.test(password)) missing.push("simbol");
  if (missing.length > 0) {
    return `Kata sandi harus memuat ${missing.join(", ")}.`;
  }

  const lower = password.toLowerCase();
  if (PASSWORD_BLOCKLIST.has(lower)) {
    return "Kata sandi terlalu umum dan mudah ditebak. Gunakan kombinasi lain.";
  }

  if (identityTokens(email, name).some((token) => lower.includes(token))) {
    return "Kata sandi tidak boleh memuat nama atau email Anda.";
  }

  return null;
}
