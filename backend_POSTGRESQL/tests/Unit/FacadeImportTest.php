<?php

namespace Tests\Unit;

use PHPUnit\Framework\TestCase;

/**
 * Penjaga: facade Laravel harus diimpor (atau dipanggil dengan nama lengkap).
 *
 * Regresi nyata di produksi: `WargaReportController` memakai `Http::timeout()`
 * tanpa `use Illuminate\Support\Facades\Http;`. PHP lalu mencari
 * `App\Http\Controllers\Http` → fatal error → HTTP 500 pada setiap laporan
 * warga. Aplikasi Android membaca 5xx sebagai "jaringan putus", sehingga
 * laporan tersimpan sebagai "Laporan Disimpan Offline" padahal server hanya
 * kehilangan satu kelas. `NativeInspectionController` punya masalah sama pada
 * `Log::info()`.
 */
class FacadeImportTest extends TestCase
{
    private const FACADES = ['Http', 'Cache', 'Storage', 'Log', 'DB', 'Hash', 'Auth'];

    /**
     * Buang komentar dan literal string: pemakaian `Facade::` di dalam komentar
     * atau teks pesan bukan pemanggilan kode.
     */
    private function stripCommentsAndStrings(string $source): string
    {
        $out = '';

        foreach (token_get_all($source) as $token) {
            if (is_array($token)) {
                if (in_array($token[0], [T_COMMENT, T_DOC_COMMENT, T_CONSTANT_ENCAPSED_STRING, T_ENCAPSED_AND_WHITESPACE], true)) {
                    continue;
                }
                $out .= $token[1];

                continue;
            }

            $out .= $token;
        }

        return $out;
    }

    /** @return list<string> */
    private function phpFiles(string $directory): array
    {
        $files = glob($directory.'/*.php') ?: [];

        return array_values(array_filter($files, 'is_file'));
    }

    public function test_semua_facade_yang_dipakai_diimpor(): void
    {
        $root = dirname(__DIR__, 2);
        $directories = [
            $root.'/app/Http/Controllers',
            $root.'/app/Services',
            $root.'/app/Support',
            $root.'/app/Console/Commands',
        ];

        $problems = [];

        foreach ($directories as $directory) {
            foreach ($this->phpFiles($directory) as $file) {
                $raw = (string) file_get_contents($file);
                $code = $this->stripCommentsAndStrings($raw);
                $relative = str_replace($root.'/', '', $file);

                foreach (self::FACADES as $facade) {
                    // `(?<![\\\w])` melewati pemanggilan nama lengkap (\Log::info)
                    // yang memang tidak butuh import.
                    $used = preg_match('/(?<![\\\\\w])'.$facade.'::/', $code) === 1;
                    if (! $used) {
                        continue;
                    }

                    if (! str_contains($raw, 'use Illuminate\Support\Facades\\'.$facade.';')) {
                        $problems[] = $relative.' → '.$facade.':: tanpa import';
                    }
                }
            }
        }

        $this->assertSame([], $problems, implode("\n", $problems));
    }

    public function test_kelas_http_tersedia_untuk_controller_warga(): void
    {
        $source = (string) file_get_contents(
            dirname(__DIR__, 2).'/app/Http/Controllers/WargaReportController.php',
        );

        $this->assertStringContainsString(
            'use Illuminate\Support\Facades\Http;',
            $source,
            'MobileCLIP & YOLO memanggil Http::timeout(); tanpa import ini produksi 500.',
        );
    }
}
