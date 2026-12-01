package com.jalankita.app.feature.auth

/**
 * Cermin klien dari `App\Rules\PasswordPolicy` (backend).
 *
 * Fungsi: memberi umpan balik cepat dan pesan Indonesia yang sama sebelum
 * request dikirim, supaya pengguna tidak menunggu round-trip hanya untuk
 * mendapat 422. **Ini bukan kontrol keamanan** — APK bisa dimodifikasi, jadi
 * penegak aturan yang sebenarnya tetap server. Bila aturan server berubah,
 * ubah di sini juga agar pesannya konsisten.
 *
 * Perbedaan yang disengaja: pemeriksaan kebocoran (HaveIBeenPwned) hanya ada di
 * server, karena butuh jaringan dan tidak boleh memblokir alur offline.
 *
 * Aturan:
 *  1. minimal 12 karakter;
 *  2. maksimal 72 byte UTF-8 (bcrypt memotong input di 72 byte);
 *  3. memuat huruf besar, huruf kecil, angka, dan simbol;
 *  4. tidak diawali/diakhiri spasi atau memuat karakter kontrol;
 *  5. tidak memuat nama atau email pengguna (potongan ≥3 karakter);
 *  6. bukan kata sandi umum.
 */
object PasswordPolicy {

    const val MIN_LENGTH = 12

    /** Bcrypt memotong input pada 72 byte — karakter setelahnya tidak bermakna. */
    const val MAX_BYTES = 72

    /** Sama dengan daftar di server (huruf kecil semua). */
    private val BLOCKLIST = setOf(
        "password", "password123", "passw0rd", "password1234", "password12345",
        "qwerty123456", "qwertyuiop", "123456789012", "1234567890123",
        "12345678901234", "111111111111", "aaaaaaaaaaaa", "administrator",
        "admin1234567", "adminsidoarjo", "sidoarjo2024", "sidoarjo2025",
        "sidoarjo2026", "deltajalan", "deltajalan123", "jalankita",
        "jalankita123", "kitaselalu", "sayangibukota", "indonesia123",
        "rahasia12345", "katasandi123", "katasandi1234", "bismillah123",
        "jakarta12345",
    )

    /**
     * @return pesan kesalahan siap tampil, atau `null` bila kata sandi lolos.
     */
    fun evaluate(password: String, email: String? = null, name: String? = null): String? {
        if (password.isEmpty()) return "Kata sandi tidak boleh kosong."

        if (password.length < MIN_LENGTH) {
            return "Kata sandi minimal $MIN_LENGTH karakter."
        }

        if (password.toByteArray(Charsets.UTF_8).size > MAX_BYTES) {
            return "Kata sandi terlalu panjang: maksimal $MAX_BYTES byte (sekitar $MAX_BYTES karakter ASCII)."
        }

        if (password != password.trim() || password.any { it.code < 0x20 || it.code == 0x7F }) {
            return "Kata sandi tidak boleh diawali/diakhiri spasi atau memuat karakter kontrol."
        }

        val missing = buildList {
            if (password.none { it.isUpperCase() }) add("huruf besar")
            if (password.none { it.isLowerCase() }) add("huruf kecil")
            if (password.none { it.isDigit() }) add("angka")
            if (password.none { !it.isLetterOrDigit() && !it.isWhitespace() }) add("simbol")
        }
        if (missing.isNotEmpty()) {
            return "Kata sandi harus memuat ${missing.joinToString(", ")}."
        }

        val lower = password.lowercase()
        if (lower in BLOCKLIST) {
            return "Kata sandi terlalu umum dan mudah ditebak. Gunakan kombinasi lain."
        }

        if (identityTokens(email, name).any { lower.contains(it) }) {
            return "Kata sandi tidak boleh memuat nama atau email Anda."
        }

        return null
    }

    /** Potongan identitas ≥3 karakter yang tidak boleh muncul di kata sandi. */
    private fun identityTokens(email: String?, name: String?): List<String> {
        val tokens = mutableListOf<String>()

        email?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }?.let { mail ->
            tokens += mail
            mail.substringBefore('@').takeIf { it.isNotEmpty() }?.let { local ->
                tokens += local
                tokens += words(local)
            }
        }

        name?.let { tokens += words(it.lowercase()) }

        return tokens.filter { it.length >= 3 }.distinct()
    }

    private fun words(value: String): List<String> =
        value.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length >= 3 }
}
