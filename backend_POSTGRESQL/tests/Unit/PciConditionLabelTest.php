<?php

namespace Tests\Unit;

use App\Services\PciService;
use PHPUnit\Framework\TestCase;

/**
 * Penjaga pelabelan kondisi PCI.
 *
 * Bug nyata (1 Des 2026): PCI 85,4 ditampilkan sebagai "Kritis". Penyebabnya
 * kategori memakai RENTANG TERTUTUP (71–85, 86–100, ...) sedangkan skor PCI
 * punya dua desimal, sehingga 85,4 tidak cocok dengan kategori mana pun dan
 * jatuh ke fallback "Kritis". Kini dipakai ambang batas bawah.
 *
 * `PciService` murni (tanpa DB), jadi bisa diuji langsung.
 */
class PciConditionLabelTest extends TestCase
{
    private PciService $pci;

    protected function setUp(): void
    {
        parent::setUp();
        $this->pci = new PciService;
    }

    public function test_skor_desimal_di_celah_kategori_tidak_dianggap_kritis(): void
    {
        $this->assertSame('Rusak Ringan', $this->pci->conditionLabel(85.4), 'Kasus nyata: 85,4 bukan Kritis.');
        $this->assertSame('Rusak Ringan', $this->pci->conditionLabel(85.99));
        $this->assertSame('Rusak Sedang', $this->pci->conditionLabel(70.5));
        $this->assertSame('Rusak Berat', $this->pci->conditionLabel(55.5));
        $this->assertSame('Kritis', $this->pci->conditionLabel(40.5));
    }

    public function test_batas_kategori_tidak_berubah(): void
    {
        $this->assertSame('Baik', $this->pci->conditionLabel(100.0));
        $this->assertSame('Baik', $this->pci->conditionLabel(86.0));
        $this->assertSame('Rusak Ringan', $this->pci->conditionLabel(85.0));
        $this->assertSame('Rusak Ringan', $this->pci->conditionLabel(71.0));
        $this->assertSame('Rusak Sedang', $this->pci->conditionLabel(56.0));
        $this->assertSame('Rusak Berat', $this->pci->conditionLabel(41.0));
        $this->assertSame('Kritis', $this->pci->conditionLabel(40.0));
        $this->assertSame('Kritis', $this->pci->conditionLabel(0.0));
    }

    public function test_warna_mengikuti_label_baru(): void
    {
        $this->assertSame('#86efac', $this->pci->conditionColor(85.4));
        $this->assertSame('#22c55e', $this->pci->conditionColor(86.0));
        $this->assertSame('#ef4444', $this->pci->conditionColor(39.9));
    }
}
