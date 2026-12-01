<?php

namespace App\Support;

/**
 * Generator gambar PNG sederhana untuk soal matematika captcha tanpa ekstensi GD.
 *
 * Memakai PNG indexed-color (color type 3) + zlib `gzcompress()` yang selalu
 * tersedia di PHP 8.3, sehingga identik di Docker produksi, host lokal, dan CI.
 */
final class MathCaptchaPng
{
    private const WIDTH = 196;

    private const HEIGHT = 56;

    /**
     * Font bitmap 5x7 (tiap baris adalah 5-bit mask, bit MSB = kolom kiri).
     *
     * @var array<string, list<int>>
     */
    private const FONT = [
        '0' => [0b01110, 0b10001, 0b10011, 0b10101, 0b11001, 0b10001, 0b01110],
        '1' => [0b00100, 0b01100, 0b00100, 0b00100, 0b00100, 0b00100, 0b01110],
        '2' => [0b01110, 0b10001, 0b00001, 0b00110, 0b01000, 0b10000, 0b11111],
        '3' => [0b11110, 0b00001, 0b00001, 0b01110, 0b00001, 0b00001, 0b11110],
        '4' => [0b00010, 0b00110, 0b01010, 0b10010, 0b11111, 0b00010, 0b00010],
        '5' => [0b11111, 0b10000, 0b10000, 0b11110, 0b00001, 0b00001, 0b11110],
        '6' => [0b01110, 0b10000, 0b10000, 0b11110, 0b10001, 0b10001, 0b01110],
        '7' => [0b11111, 0b00001, 0b00010, 0b00100, 0b01000, 0b01000, 0b01000],
        '8' => [0b01110, 0b10001, 0b10001, 0b01110, 0b10001, 0b10001, 0b01110],
        '9' => [0b01110, 0b10001, 0b10001, 0b01111, 0b00001, 0b00001, 0b01110],
        '+' => [0b00000, 0b00100, 0b00100, 0b11111, 0b00100, 0b00100, 0b00000],
        '-' => [0b00000, 0b00000, 0b00000, 0b11111, 0b00000, 0b00000, 0b00000],
        '=' => [0b00000, 0b00000, 0b11111, 0b00000, 0b11111, 0b00000, 0b00000],
        '?' => [0b01110, 0b10001, 0b00001, 0b00110, 0b00100, 0b00000, 0b00100],
        ' ' => [0b00000, 0b00000, 0b00000, 0b00000, 0b00000, 0b00000, 0b00000],
    ];

    /**
     * Render ekspresi matematika (mis. "7 + 5 = ?") menjadi biner PNG.
     */
    public static function render(string $expression): string
    {
        $width = self::WIDTH;
        $height = self::HEIGHT;

        // 0 = latar terang (#F1F5F9), 1 = noise tipis (#CBD5E1),
        // 2 = garis bantu (#94A3B8), 3 = teks utama (#0F172A), 4 = teks aksen (#1E40AF)
        $canvas = array_fill(0, $width * $height, 0);

        // Titik noise acak lembut agar pola piksel tidak identik antar request.
        for ($i = 0; $i < 85; $i++) {
            $nx = random_int(1, $width - 2);
            $ny = random_int(1, $height - 2);
            $canvas[$ny * $width + $nx] = 1;
            $canvas[$ny * $width + ($nx + 1)] = 1;
        }

        // Dua garis tipis diagonal ber-kontras rendah.
        for ($line = 0; $line < 2; $line++) {
            self::drawLine(
                $canvas,
                $width,
                $height,
                random_int(0, 24),
                random_int(6, $height - 6),
                random_int($width - 24, $width - 1),
                random_int(6, $height - 6),
                $line === 0 ? 1 : 2,
            );
        }

        $chars = str_split($expression);
        $scale = 3;
        $glyphW = 5 * $scale;
        $glyphH = 7 * $scale;

        $totalWidth = 0;
        $advances = [];
        foreach ($chars as $ch) {
            $adv = $ch === ' ' ? 7 : ($glyphW + random_int(2, 4));
            $advances[] = $adv;
            $totalWidth += $adv;
        }

        $cursorX = max(8, intdiv($width - $totalWidth, 2));
        $baseY = intdiv($height - $glyphH, 2);

        foreach ($chars as $idx => $ch) {
            $bitmap = self::FONT[$ch] ?? self::FONT[' '];
            $offsetY = $ch === ' ' ? 0 : random_int(-3, 3);
            $colorIdx = in_array($ch, ['+', '-', '='], true) ? 4 : 3;

            self::drawGlyph($canvas, $width, $height, $bitmap, $cursorX, $baseY + $offsetY, $scale, $colorIdx);
            $cursorX += $advances[$idx];
        }

        return self::encodePng($canvas, $width, $height);
    }

    /** @param array<int, int> $canvas */
    private static function drawGlyph(
        array &$canvas,
        int $width,
        int $height,
        array $bitmap,
        int $startX,
        int $startY,
        int $scale,
        int $colorIdx,
    ): void {
        foreach ($bitmap as $row => $mask) {
            for ($col = 0; $col < 5; $col++) {
                if ((($mask >> (4 - $col)) & 1) === 0) {
                    continue;
                }
                for ($sy = 0; $sy < $scale; $sy++) {
                    for ($sx = 0; $sx < $scale; $sx++) {
                        $px = $startX + ($col * $scale) + $sx;
                        $py = $startY + ($row * $scale) + $sy;
                        if ($px >= 0 && $px < $width && $py >= 0 && $py < $height) {
                            $canvas[$py * $width + $px] = $colorIdx;
                        }
                    }
                }
            }
        }
    }

    /** @param array<int, int> $canvas */
    private static function drawLine(
        array &$canvas,
        int $width,
        int $height,
        int $x0,
        int $y0,
        int $x1,
        int $y1,
        int $colorIdx,
    ): void {
        $steps = max(abs($x1 - $x0), abs($y1 - $y0), 1);
        for ($i = 0; $i <= $steps; $i++) {
            $x = (int) round($x0 + (($x1 - $x0) * $i / $steps));
            $y = (int) round($y0 + (($y1 - $y0) * $i / $steps));
            if ($x >= 0 && $x < $width && $y >= 0 && $y < $height) {
                $canvas[$y * $width + $x] = $colorIdx;
            }
        }
    }

    /** @param array<int, int> $canvas */
    private static function encodePng(array $canvas, int $width, int $height): string
    {
        $raw = '';
        for ($y = 0; $y < $height; $y++) {
            $raw .= "\x00"; // Filter type 0 (None)
            $offset = $y * $width;
            for ($x = 0; $x < $width; $x++) {
                $raw .= chr($canvas[$offset + $x]);
            }
        }

        $palette = pack(
            'C*',
            241, 245, 249, // 0: #F1F5F9
            203, 213, 225, // 1: #CBD5E1
            148, 163, 184, // 2: #94A3B8
            15, 23, 42,    // 3: #0F172A
            30, 64, 175,   // 4: #1E40AF
        );

        $ihdr = pack('NNCCCCC', $width, $height, 8, 3, 0, 0, 0);
        $idat = gzcompress($raw, 6);

        return "\x89PNG\r\n\x1a\n"
            .self::chunk('IHDR', $ihdr)
            .self::chunk('PLTE', $palette)
            .self::chunk('IDAT', $idat !== false ? $idat : '')
            .self::chunk('IEND', '');
    }

    private static function chunk(string $type, string $data): string
    {
        $crc = crc32($type.$data);

        return pack('N', strlen($data)).$type.$data.pack('N', $crc);
    }
}
