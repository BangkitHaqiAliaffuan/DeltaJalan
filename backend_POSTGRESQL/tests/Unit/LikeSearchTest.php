<?php

namespace Tests\Unit;

use App\Support\LikeSearch;
use PHPUnit\Framework\TestCase;

/**
 * Escape wildcard LIKE: `%`/`_` dari pengguna tidak boleh berubah menjadi
 * wildcard (filter "cocokkan semua") dan panjang kata kunci dibatasi.
 */
class LikeSearchTest extends TestCase
{
    public function test_wildcard_di_escape(): void
    {
        $this->assertSame('\\%', LikeSearch::escape('%'));
        $this->assertSame('\\_', LikeSearch::escape('_'));
        $this->assertSame('jalan\\%porong', LikeSearch::escape('jalan%porong'));
        $this->assertSame('a\\\\b', LikeSearch::escape('a\\b'));
    }

    public function test_teks_biasa_tidak_berubah(): void
    {
        $this->assertSame('Jl. Raya Porong', LikeSearch::escape('Jl. Raya Porong'));
        $this->assertSame('', LikeSearch::escape(null));
    }

    public function test_panjang_dipotong(): void
    {
        $panjang = str_repeat('a', 500);

        $this->assertSame(LikeSearch::MAX_LENGTH, strlen(LikeSearch::escape($panjang)));
    }
}
