<?php

namespace App\Support;

/**
 * Helper pencarian teks untuk query `LIKE`/`ILIKE`.
 *
 * Laravel mengikat nilai LIKE sebagai parameter, jadi tidak ada SQL injection.
 * Yang tetap menjadi masalah adalah *wildcard injection*: pengguna dapat
 * mengirim `q=%` (atau `a_b`) sehingga filter berubah menjadi "cocokkan semua"
 * dan query memindai seluruh tabel. Nilai juga dipotong agar panjangnya tidak
 * dapat dipakai membebani database (`q` sepanjang puluhan MB).
 */
final class LikeSearch
{
    /** Panjang maksimum kata kunci pencarian yang diterima. */
    public const MAX_LENGTH = 100;

    /**
     * Nilai siap dipakai sebagai `%{$value}%` dengan escape `\` sebagai
     * karakter escape LIKE (perilaku default PostgreSQL).
     */
    public static function escape(?string $value): string
    {
        $value = mb_substr((string) $value, 0, self::MAX_LENGTH);

        // Urutan penting: escape backslash lebih dulu agar hasil escape
        // wildcard tidak ikut di-escape ulang.
        return str_replace(
            ['\\', '%', '_'],
            ['\\\\', '\\%', '\\_'],
            $value,
        );
    }
}
