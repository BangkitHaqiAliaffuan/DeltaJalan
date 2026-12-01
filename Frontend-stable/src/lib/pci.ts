const CONDITION_COLORS: Record<string, string> = {
  Baik: "#22c55e",
  "Rusak Ringan": "#86efac",
  "Rusak Sedang": "#eab308",
  "Rusak Berat": "#f97316",
  Kritis: "#ef4444",
  "Belum Dianalisis": "#6b7280",
};

export function pciColor(score: number | null | undefined): string {
  return CONDITION_COLORS[pciConditionLabel(score)] ?? "#6b7280";
}

/**
 * Label kondisi dari skor PCI.
 *
 * Memakai AMBANG BATAS, bukan rentang tertutup (86–100 · 71–85 · 56–70 ·
 * 41–55 · 0–40). Dengan rentang, skor berdesimal seperti 85,4 tidak masuk
 * kategori mana pun dan jatuh ke "Kritis" — keluhan nyata: PCI 85,4 tampil
 * sebagai Kritis.
 *
 * Skor kosong TIDAK berarti kritis: laporan yang belum dianalisis AI harus
 * tampil "Belum Dianalisis", bukan label merah.
 */
export function pciConditionLabel(score: number | null | undefined): string {
  if (score == null || Number.isNaN(Number(score))) return "Belum Dianalisis";
  const v = Number(score);
  if (v >= 86) return "Baik";
  if (v >= 71) return "Rusak Ringan";
  if (v >= 56) return "Rusak Sedang";
  if (v >= 41) return "Rusak Berat";
  return "Kritis";
}

export function pciBgColor(score: number): string {
  const label = pciConditionLabel(score);
  const map: Record<string, string> = {
    Baik: "bg-green-100 text-green-800",
    "Rusak Ringan": "bg-green-50 text-green-700",
    "Rusak Sedang": "bg-yellow-50 text-yellow-800",
    "Rusak Berat": "bg-orange-50 text-orange-800",
    Kritis: "bg-red-50 text-red-800",
  };
  return map[label] ?? "bg-gray-100 text-gray-800";
}

export function pciDotColor(score: number): string {
  const label = pciConditionLabel(score);
  const map: Record<string, string> = {
    Baik: "bg-green-500",
    "Rusak Ringan": "bg-green-400",
    "Rusak Sedang": "bg-yellow-500",
    "Rusak Berat": "bg-orange-500",
    Kritis: "bg-red-500 animate-pulse",
  };
  return map[label] ?? "bg-gray-400";
}
