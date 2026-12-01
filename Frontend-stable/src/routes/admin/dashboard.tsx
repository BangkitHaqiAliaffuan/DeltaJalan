import { createFileRoute } from "@tanstack/react-router";
import { Icon } from "@/components/jk/Icon";
import { AdminLayout } from "@/components/jk/AdminLayout";
import { requireAdmin } from "@/lib/adminGuard";
import { getCurrentUser, getToken } from "@/lib/auth";
import { useState, useEffect } from "react";
import { useQuery } from "@tanstack/react-query";
import { authFetch, usePciOverview } from "@/hooks/useReportQueries";
import { pciColor, pciConditionLabel } from "@/lib/pci";
import { TableShell } from "@/components/jk/admin/TableShell";
import { TableEmptyRow } from "@/components/jk/admin/TableStates";
import {
  TABLE_HEAD_ROW,
  TABLE_ROW,
  TD,
  TH_LEFT,
  TH_RIGHT,
} from "@/components/jk/admin/tableStyles";

export const Route = createFileRoute("/admin/dashboard")({
  component: RouteComponent,
  beforeLoad: requireAdmin,
  ssr: false,
  head: () => ({ meta: [{ title: "Dashboard Admin — DeltaJalan" }] }),
});

function RouteComponent() {
  return (
    <AdminLayout>
      <AdminDashboard />
    </AdminLayout>
  );
}

const BULAN_SINGKAT = [
  "",
  "Jan",
  "Feb",
  "Mar",
  "Apr",
  "Mei",
  "Jun",
  "Jul",
  "Agu",
  "Sep",
  "Okt",
  "Nov",
  "Des",
];
const BULAN_PANJANG = [
  "",
  "Januari",
  "Februari",
  "Maret",
  "April",
  "Mei",
  "Juni",
  "Juli",
  "Agustus",
  "September",
  "Oktober",
  "November",
  "Desember",
];

function MiniSparkline({
  data,
  color,
  className = "",
}: {
  data: number[];
  color: string;
  className?: string;
}) {
  const clean = data.filter((v) => typeof v === "number" && !isNaN(v));
  if (clean.length < 2) return null;
  const max = Math.max(...clean, 1);
  const min = Math.min(...clean);
  const range = max - min || 1;
  const w = 80;
  const h = 24;
  const points = clean
    .map((v, i) => {
      const x = (i / (clean.length - 1)) * w;
      const y = h - ((v - min) / range) * h;
      return `${x.toFixed(1)},${y.toFixed(1)}`;
    })
    .join(" ");
  const gradientId = `spark-${color.replace(/[^a-zA-Z0-9]/g, "")}`;
  return (
    <svg width={w} height={h} viewBox={`0 0 ${w} ${h}`} className={`shrink-0 ${className}`}>
      <defs>
        <linearGradient id={gradientId} x1="0" y1="0" x2="0" y2="1">
          <stop offset="0%" stopColor={color} stopOpacity="0.15" />
          <stop offset="100%" stopColor={color} stopOpacity="0.01" />
        </linearGradient>
      </defs>
      <path d={`M${points} L${w},${h} L0,${h} Z`} fill={`url(#${gradientId})`} />
      <polyline fill="none" stroke={color} strokeWidth="1.5" points={points} />
      <circle cx={w} cy={h - ((clean[clean.length - 1] - min) / range) * h} r="2" fill={color} />
    </svg>
  );
}

function getGreeting(client: boolean): string {
  if (!client) return "Selamat Pagi";
  const h = new Date().getHours();
  if (h < 12) return "Selamat Pagi";
  if (h < 15) return "Selamat Siang";
  if (h < 18) return "Selamat Sore";
  return "Selamat Malam";
}

function formatTanggal(client: boolean): string {
  if (!client) return "";
  const days = ["Minggu", "Senin", "Selasa", "Rabu", "Kamis", "Jumat", "Sabtu"];
  const d = new Date();
  return `${days[d.getDay()]}, ${d.getDate()} ${BULAN_PANJANG[d.getMonth() + 1]} ${d.getFullYear()}`;
}

function parseBulan(bulanStr: string): { month: number; label: string } {
  const parts = bulanStr.split("-");
  const m = parseInt(parts[1], 10);
  return { month: m, label: BULAN_SINGKAT[m] ?? bulanStr };
}

function AdminDashboard() {
  const [isClient, setIsClient] = useState(false);
  const [showAllStats, setShowAllStats] = useState(false);
  useEffect(() => {
    setIsClient(true);
  }, []);
  const user = getCurrentUser();
  const token = getToken() ?? "";

  const statsQuery = useQuery({
    queryKey: ["admin-stats"],
    queryFn: () =>
      authFetch<{
        total: number;
        menunggu_review: number;
        disetujui: number;
        ditolak: number;
        hasil_ai: number;
        ditugaskan: number;
        sedang_diperbaiki: number;
        selesai: number;
        rusak_berat: number;
        rusak_sedang: number;
        rusak_ringan: number;
        /** Penyelesaian fisik bulan berjalan (basis `perbaikan_selesai_at`). */
        selesai_bulan_ini: number;
        /** Tren penyelesaian 6 bulan terakhir — sama basisnya dengan di atas. */
        selesai_trend: { bulan: string; total: number }[];
        monthly_trend: {
          bulan: string;
          total: number;
          menunggu_review: number;
          disetujui: number;
          ditolak: number;
          sedang_diperbaiki: number;
          selesai: number;
          rusak_berat: number;
        }[];
      }>("/api/reports/stats", token),
    refetchInterval: 60_000,
  });

  const uptdQuery = useQuery({
    queryKey: ["admin-stats-uptd"],
    queryFn: () =>
      authFetch<
        {
          team_id: string;
          team_name: string;
          wilayah: string;
          total: number;
          sedang_diperbaiki: number;
          selesai: number;
        }[]
      >("/api/reports/stats-by-team", token),
    refetchInterval: 120_000,
  });

  // Satu hook bersama dengan /admin/pci dan dashboard supervisor. Sebelumnya
  // halaman ini memakai queryKey ["admin-pci-overview"] dengan bentuk data
  // berbeda dari /admin/pci (di sini sudah dibuka `json.data`, di sana respons
  // mentah `{success,data}`), sehingga cache saling menimpa: panel PCI tampil
  // kosong (atau blank) setelah halaman lain membuka kunci yang sama.
  const pciOverviewQuery = usePciOverview(token);

  const stats = statsQuery.data;
  const uptdList = uptdQuery.data;
  const pciOverview = pciOverviewQuery.data;
  const pciKab = pciOverview?.kabupaten ?? null;
  const pciDistricts = pciOverview?.districts ?? [];
  const isLoading = statsQuery.isPending || uptdQuery.isPending;
  const hasError = statsQuery.isError || uptdQuery.isError;

  const monthlyTrend = stats?.monthly_trend ?? [];
  const maxTotal = monthlyTrend.length > 0 ? Math.max(...monthlyTrend.map((m) => m.total)) : 1;

  const nowDt = new Date();
  const currentMonthStr = `${nowDt.getFullYear()}-${String(nowDt.getMonth() + 1).padStart(2, "0")}`;
  const bulanIni = monthlyTrend.find((m) => m.bulan === currentMonthStr);

  // Kartu "Selesai Bulan Ini" memakai tanggal PENYELESAIAN, bukan bulan
  // pembuatan laporan. Sebelumnya angkanya diambil dari `monthly_trend.selesai`
  // (dikelompokkan menurut `created_at`), sehingga laporan yang dibuat bulan
  // lalu tetapi tuntas bulan ini tidak terhitung dan kartunya tampak kosong.
  const selesaiTrend = stats?.selesai_trend ?? [];
  const selesaiBulanIni = stats?.selesai_bulan_ini ?? 0;
  const totalBulanIni = bulanIni?.total ?? 0;
  // Pembilang (tuntas bulan ini, basis `perbaikan_selesai_at`) dan penyebut
  // (laporan masuk bulan ini, basis `created_at`) berasal dari kohort berbeda;
  // pakai nilai terbesar sebagai penyebut supaya bilah tidak pernah >100%.
  const penyebutSelesai = Math.max(totalBulanIni, selesaiBulanIni);
  const persenSelesai =
    penyebutSelesai > 0 ? Math.round((selesaiBulanIni / penyebutSelesai) * 100) : 0;

  /** Delta bulan terakhir vs bulan sebelumnya untuk deret angka apa pun. */
  function trendDelta(deret: number[]): { pct: string; up: boolean } | null {
    if (deret.length < 2) return null;
    const cv = deret[deret.length - 1] ?? 0;
    const pv = deret[deret.length - 2] ?? 0;
    if (pv === 0) return null;
    const diff = ((cv - pv) / pv) * 100;
    return { pct: `${Math.abs(diff).toFixed(1)}%`, up: diff >= 0 };
  }

  // ── Helpers for primary card sparklines & deltas ──
  function monthDelta(
    key:
      | "total"
      | "menunggu_review"
      | "disetujui"
      | "ditolak"
      | "sedang_diperbaiki"
      | "selesai"
      | "rusak_berat",
  ): { pct: string; up: boolean } | null {
    const cur = monthlyTrend[monthlyTrend.length - 1];
    const prev = monthlyTrend[monthlyTrend.length - 2];
    if (!cur || !prev) return null;
    const cv = cur[key] as number;
    const pv = prev[key] as number;
    if (pv === 0) return null;
    const diff = ((cv - pv) / pv) * 100;
    return { pct: `${Math.abs(diff).toFixed(1)}%`, up: diff >= 0 };
  }

  if (isLoading) {
    return (
      <div>
        <section className="bg-gradient-to-br from-[#1e40af] to-[#2e68d8] px-4 md:px-6 py-6 -mx-4 -mt-4 md:-mx-6 md:-mt-6 mb-6">
          <div className="h-7 w-60 bg-white/20 rounded animate-pulse mb-2" />
          <div className="h-5 w-48 bg-white/20 rounded animate-pulse" />
        </section>
        <div className="grid grid-cols-2 md:grid-cols-4 gap-3 mt-4 md:mt-6 mb-6">
          {[1, 2, 3, 4].map((i) => (
            <div key={i} className="bg-white border border-[#E2E8F0] rounded-xl p-3.5">
              <div className="h-3 w-20 bg-[#E2E8F0] rounded animate-pulse mb-2" />
              <div className="h-7 w-14 bg-[#E2E8F0] rounded animate-pulse mb-2" />
              <div className="h-5 w-full bg-[#E2E8F0] rounded animate-pulse" />
            </div>
          ))}
        </div>
      </div>
    );
  }

  if (hasError) {
    return (
      <div className="flex flex-col items-center justify-center py-16 text-center">
        <Icon name="error" className="!text-[48px] text-[#E11D48] mb-4" />
        <h2 className="font-headline-sm text-headline-sm font-bold text-[#0F172A] mb-2">
          Gagal Memuat Data
        </h2>
        <p className="font-body-md text-body-md text-[#475569] mb-4">
          Tidak dapat terhubung ke server.
        </p>
        <button
          onClick={() => {
            statsQuery.refetch();
            uptdQuery.refetch();
          }}
          className="px-4 py-2 bg-[#1e40af] text-white rounded-lg font-label-md text-label-md"
        >
          Coba Lagi
        </button>
      </div>
    );
  }

  return (
    <div>
      <section className="bg-gradient-to-br from-[#1e40af] to-[#2e68d8] px-4 md:px-6 py-6 text-white -mx-4 -mt-4 md:-mx-6 md:-mt-6 mb-6">
        <div className="flex items-start justify-between">
          <div>
            {/* Sapaan hero bukan judul halaman: <h1> sudah dipegang app bar
                (mobile) supaya hanya satu <h1> per breakpoint. */}
            <h2 className="text-xl font-bold tracking-tight">
              {getGreeting(isClient)}, {user?.name ?? "Admin"}
            </h2>
            <p className="text-sm text-blue-200 mt-1">
              Ringkasan data laporan kerusakan jalan Kab. Sidoarjo
            </p>
            <p className="text-xs text-blue-300 mt-0.5">{formatTanggal(isClient)}</p>
          </div>
          <span className="px-2.5 py-1 bg-white/15 text-label-sm font-semibold text-blue-200 uppercase tracking-wide rounded-full">
            Admin
          </span>
        </div>
      </section>

      {/* ── Primary KPI Row (4 cards, always visible) ── */}
      {/* mt: jarak aman dari hero sapaan di atasnya; hero memakai margin negatif
          (-mx/-mt) agar menyentuh tepi tanpa menarik kartu ke atas. */}
      <div className="grid grid-cols-2 md:grid-cols-4 gap-3 mt-4 md:mt-6 mb-4">
        {[
          {
            label: "Total Laporan",
            value: stats?.total ?? 0,
            icon: "description",
            color: "#1e40af",
            sparkline: monthlyTrend.map((m) => m.total),
            delta: monthDelta("total"),
          },
          {
            label: "Selesai Bulan Ini",
            value: selesaiBulanIni,
            icon: "check_circle",
            color: "#059669",
            sparkline: selesaiTrend.map((t) => t.total),
            delta: trendDelta(selesaiTrend.map((t) => t.total)),
          },
          {
            label: "Menunggu Review",
            value: stats?.menunggu_review ?? 0,
            icon: "rate_review",
            color: "#D97706",
            sparkline: monthlyTrend.map((m) => m.menunggu_review),
            delta: monthDelta("menunggu_review"),
          },
          {
            label: "Rusak Berat",
            value: stats?.rusak_berat ?? 0,
            icon: "report",
            color: "#E11D48",
            sparkline: monthlyTrend.map((m) => m.rusak_berat),
            delta: monthDelta("rusak_berat"),
          },
        ].map((card) => (
          <div
            key={card.label}
            className="bg-white border border-[#E2E8F0] rounded-xl p-3.5 flex flex-col gap-1.5 transition-all duration-200 hover:border-[#CBD5E1] hover:shadow-sm"
          >
            <div className="flex items-center justify-between">
              <div className="flex items-center gap-1.5 min-w-0">
                <Icon
                  name={card.icon}
                  className={`!text-[16px] shrink-0`}
                  style={{ color: card.color }}
                />
                <span className="text-label-sm font-label-sm font-medium text-[#64748B] truncate">
                  {card.label}
                </span>
              </div>
              {card.delta && (
                <span
                  className={`text-label-sm font-label-sm font-semibold flex items-center gap-0.5 shrink-0 ${card.delta.up ? "text-[#059669]" : "text-[#E11D48]"}`}
                >
                  <Icon
                    name={card.delta.up ? "trending_up" : "trending_down"}
                    className="!text-[12px]"
                  />
                  {card.delta.pct}
                </span>
              )}
            </div>
            <span
              className="text-headline-md font-headline-md font-bold tracking-tight leading-none"
              style={{ color: card.color }}
            >
              {card.value.toLocaleString()}
            </span>
            {card.sparkline && (
              <div className="flex justify-end -mb-1 -mr-1">
                <MiniSparkline data={card.sparkline} color={card.color} />
              </div>
            )}
          </div>
        ))}
      </div>

      {/* ── Secondary Stats Toggle ── */}
      <button
        onClick={() => setShowAllStats((v) => !v)}
        className="w-full flex items-center justify-center gap-1.5 py-2 text-label-sm font-label-sm font-medium text-[#64748B] hover:text-[#1A4F8A] transition-colors mb-1"
      >
        <Icon name={showAllStats ? "expand_less" : "expand_more"} className="!text-[16px]" />
        {showAllStats ? "Sembunyikan" : "Lihat Semua Statistik"}
      </button>

      {/* ── Secondary Stats (expandable) ── */}
      {showAllStats && (
        <div className="grid grid-cols-2 md:grid-cols-3 gap-2 mb-6 animate-in fade-in slide-in-from-top-1 duration-200">
          {[
            {
              label: "Disetujui",
              value: stats?.disetujui ?? 0,
              icon: "thumb_up",
              color: "#2563EB",
            },
            {
              label: "Sedang Diperbaiki",
              value: stats?.sedang_diperbaiki ?? 0,
              icon: "build",
              color: "#F97316",
            },
            {
              label: "Selesai (total)",
              value: stats?.selesai ?? 0,
              icon: "check_circle",
              color: "#059669",
            },
            {
              label: "Ditugaskan",
              value: stats?.ditugaskan ?? 0,
              icon: "assignment",
              color: "#8B5CF6",
            },
            {
              label: "Hasil AI",
              value: stats?.hasil_ai ?? 0,
              icon: "auto_awesome",
              color: "#06B6D4",
            },
            {
              label: "Rusak Sedang",
              value: stats?.rusak_sedang ?? 0,
              icon: "warning_amber",
              color: "#F97316",
            },
            {
              label: "Rusak Ringan",
              value: stats?.rusak_ringan ?? 0,
              icon: "info",
              color: "#F59E0B",
            },
            { label: "Ditolak", value: stats?.ditolak ?? 0, icon: "block", color: "#E11D48" },
          ].map((card) => (
            <div
              key={card.label}
              className="bg-white border border-[#E2E8F0] rounded-lg px-3 py-2.5 flex items-center gap-2.5 transition-colors hover:border-[#CBD5E1]"
            >
              <div
                className="w-8 h-8 rounded-lg flex items-center justify-center shrink-0"
                style={{ backgroundColor: `${card.color}12` }}
              >
                <Icon name={card.icon} className="!text-[15px]" style={{ color: card.color }} />
              </div>
              <div className="min-w-0">
                <span
                  className="text-body-md font-body-md font-bold leading-none block"
                  style={{ color: card.color }}
                >
                  {card.value.toLocaleString()}
                </span>
                <span className="text-label-sm font-label-sm text-[#64748B] leading-tight block">
                  {card.label}
                </span>
              </div>
            </div>
          ))}
        </div>
      )}

      <div className="grid grid-cols-1 lg:grid-cols-3 gap-4 mb-6">
        <div
          className="lg:col-span-2 bg-white border border-[#E2E8F0] rounded-xl p-4 overflow-hidden"
          style={{ boxShadow: "0 1px 3px rgba(0,0,0,0.04)" }}
        >
          <h2 className="font-headline-sm text-headline-sm font-bold text-[#0F172A] mb-4">
            Tren Laporan 6 Bulan
          </h2>
          <div className="flex items-end gap-2" style={{ height: "180px" }}>
            {monthlyTrend.map((m) => {
              const parsed = parseBulan(m.bulan);
              const lainnya = Math.max(0, m.total - m.selesai - m.rusak_berat);
              const hSelesai = (m.selesai / maxTotal) * 100;
              const hProses = (lainnya / maxTotal) * 100;
              const hBerat = (m.rusak_berat / maxTotal) * 100;
              return (
                <div
                  key={m.bulan}
                  className="flex-1 flex flex-col items-center gap-1 h-full justify-end"
                >
                  <div
                    className="w-full flex flex-col items-center justify-end rounded-t"
                    style={{ height: `${Math.max(hSelesai + hProses + hBerat, 2)}%` }}
                  >
                    <div
                      className="w-full bg-[#E11D48] rounded-t"
                      style={{ height: `${hBerat}%`, minHeight: hBerat > 0 ? 4 : 0 }}
                      title={`Rusak Berat: ${m.rusak_berat}`}
                    />
                    <div
                      className="w-full bg-[#F59E0B]"
                      style={{ height: `${hProses}%`, minHeight: hProses > 0 ? 4 : 0 }}
                      title={`Sedang Diperbaiki: ${m.sedang_diperbaiki}`}
                    />
                    <div
                      className="w-full bg-[#10B981]"
                      style={{ height: `${hSelesai}%`, minHeight: hSelesai > 0 ? 4 : 0 }}
                      title={`Selesai: ${m.selesai}`}
                    />
                  </div>
                  <span className="font-label-sm text-label-sm text-[#64748B]">{parsed.label}</span>
                </div>
              );
            })}
          </div>
          <div className="flex items-center gap-4 mt-3 pt-3 border-t border-[#E2E8F0]">
            {[
              { color: "bg-[#10B981]", label: "Selesai" },
              { color: "bg-[#F59E0B]", label: "Dalam Proses" },
              { color: "bg-[#E11D48]", label: "Rusak Berat" },
            ].map((l) => (
              <span
                key={l.label}
                className="flex items-center gap-1.5 font-label-sm text-label-sm text-[#475569]"
              >
                <span className={`w-2.5 h-2.5 rounded ${l.color}`} />
                {l.label}
              </span>
            ))}
          </div>
        </div>

        <div
          className="bg-white border border-[#E2E8F0] rounded-xl p-4"
          style={{ boxShadow: "0 1px 3px rgba(0,0,0,0.04)" }}
        >
          <h2 className="font-headline-sm text-headline-sm font-bold text-[#0F172A] mb-4">
            Ringkasan
          </h2>
          <div className="space-y-4">
            <div>
              <p className="font-label-sm text-label-sm text-[#64748B] mb-1">
                Laporan Masuk Bulan Ini
              </p>
              <p className="font-headline-lg text-headline-lg font-bold text-[#0F172A] leading-none mb-1">
                {totalBulanIni.toLocaleString()}
              </p>
              <p className="font-label-sm text-label-sm text-[#10B981] font-semibold">
                {selesaiBulanIni.toLocaleString()} pekerjaan tuntas bulan ini
              </p>
            </div>
            <div>
              <div className="flex items-baseline justify-between mb-1">
                <p className="font-label-sm text-label-sm text-[#64748B]">Tingkat Penyelesaian</p>
                <p className="font-label-sm text-label-sm font-bold text-[#0F172A]">
                  {persenSelesai}%
                </p>
              </div>
              <div
                className="h-2 w-full rounded-full bg-[#E2E8F0] overflow-hidden"
                role="progressbar"
                aria-valuenow={persenSelesai}
                aria-valuemin={0}
                aria-valuemax={100}
                aria-label="Tingkat penyelesaian laporan bulan ini"
              >
                <div
                  className="h-full rounded-full bg-[#10B981] transition-all"
                  style={{ width: `${persenSelesai}%` }}
                />
              </div>
              <p className="font-label-sm text-label-sm text-[#94A3B8] mt-1">
                {selesaiBulanIni.toLocaleString()} tuntas · {totalBulanIni.toLocaleString()} laporan
                masuk bulan ini
              </p>
            </div>
          </div>
        </div>
      </div>

      <div
        className="bg-white border border-[#E2E8F0] rounded-xl"
        style={{ boxShadow: "0 1px 3px rgba(0,0,0,0.04)" }}
      >
        <div className="bg-white border border-[#E2E8F0] rounded-xl mb-4">
          <div className="px-4 py-4 border-b border-[#E2E8F0]">
            <h2 className="font-headline-sm text-headline-sm font-bold text-[#0F172A]">
              Indeks Kondisi Jalan (PCI)
            </h2>
          </div>
          <div className="p-4">
            {pciOverviewQuery.isPending ? (
              <div className="flex gap-3">
                {[1, 2, 3].map((i) => (
                  <div key={i} className="flex-1 h-20 bg-[#F1F5F9] rounded-lg animate-pulse" />
                ))}
              </div>
            ) : pciOverviewQuery.isError ? (
              <div className="text-center py-4">
                <p className="text-body-sm font-body-sm text-[#64748B] mb-3">
                  Gagal memuat data PCI
                </p>
                <button
                  onClick={() => pciOverviewQuery.refetch()}
                  className="px-3 py-1.5 bg-[#1e40af] text-white rounded-lg text-label-sm font-label-sm font-semibold"
                >
                  Coba Lagi
                </button>
              </div>
            ) : pciKab && pciKab.total_laporan > 0 ? (
              <>
                <div className="grid grid-cols-3 gap-3 mb-4">
                  <div className="bg-[#F0FDF4] rounded-lg p-3.5">
                    <span className="text-label-sm font-label-sm text-[#059669] font-medium">
                      Rata-rata PCI
                    </span>
                    <div className="flex items-baseline gap-2 mt-1">
                      <span
                        className="text-headline-lg-mobile font-headline-lg-mobile font-bold"
                        style={{ color: pciColor(pciKab.avg_pci) }}
                      >
                        {Number(pciKab.avg_pci).toFixed(1)}
                      </span>
                      <span
                        className="text-label-sm font-label-sm font-medium"
                        style={{ color: pciColor(pciKab.avg_pci) }}
                      >
                        {pciConditionLabel(pciKab.avg_pci)}
                      </span>
                    </div>
                  </div>
                  <div className="bg-[#FEF2F2] rounded-lg p-3.5">
                    <span className="text-label-sm font-label-sm text-[#DC2626] font-medium">
                      Kritis (PCI ≤ 40)
                    </span>
                    <div className="text-headline-lg-mobile font-headline-lg-mobile font-bold text-[#DC2626] mt-1">
                      {pciKab.kritis}
                    </div>
                  </div>
                  <div className="bg-[#EFF6FF] rounded-lg p-3.5">
                    <span className="text-label-sm font-label-sm text-[#2563EB] font-medium">
                      Total dengan PCI
                    </span>
                    <div className="text-headline-lg-mobile font-headline-lg-mobile font-bold text-[#2563EB] mt-1">
                      {pciKab.total_laporan}
                    </div>
                  </div>
                </div>
                {pciDistricts.length > 0 && (
                  <details className="group">
                    <summary className="text-label-sm font-label-sm text-[#64748B] cursor-pointer hover:text-[#0F172A] font-medium">
                      Lihat per Kecamatan
                    </summary>
                    <div className="mt-3 overflow-x-auto">
                      <table className="w-full">
                        <thead>
                          <tr className="bg-[#F8FAFC] border-b border-[#E2E8F0]">
                            <th className="text-left px-3 py-2 text-label-sm font-label-sm font-semibold text-[#64748B] uppercase">
                              Kecamatan
                            </th>
                            <th className="text-right px-3 py-2 text-label-sm font-label-sm font-semibold text-[#64748B] uppercase">
                              Rata-rata PCI
                            </th>
                            <th className="text-right px-3 py-2 text-label-sm font-label-sm font-semibold text-[#64748B] uppercase">
                              Total
                            </th>
                            <th className="text-right px-3 py-2 text-label-sm font-label-sm font-semibold text-[#64748B] uppercase">
                              Kritis
                            </th>
                          </tr>
                        </thead>
                        <tbody>
                          {pciDistricts.map((d) => (
                            <tr
                              key={d.district}
                              className="border-b border-[#E2E8F0] last:border-b-0 hover:bg-[#F8FAFC]"
                            >
                              <td className="px-3 py-2.5 text-label-sm font-label-sm text-[#0F172A] font-medium">
                                {d.district}
                              </td>
                              <td
                                className="px-3 py-2.5 text-right text-label-sm font-label-sm font-semibold"
                                style={{ color: pciColor(d.avg_pci) }}
                              >
                                {Number(d.avg_pci).toFixed(1)} — {pciConditionLabel(d.avg_pci)}
                              </td>
                              <td className="px-3 py-2.5 text-right text-label-sm font-label-sm text-[#475569]">
                                {d.total}
                              </td>
                              <td className="px-3 py-2.5 text-right text-label-sm font-label-sm font-semibold text-[#DC2626]">
                                {d.kritis}
                              </td>
                            </tr>
                          ))}
                        </tbody>
                      </table>
                    </div>
                  </details>
                )}
              </>
            ) : (
              <div className="text-center py-6">
                <p className="text-body-sm font-body-sm font-semibold text-[#475569]">
                  Belum ada data PCI
                </p>
                <p className="text-label-sm font-label-sm text-[#64748B] mt-1">
                  Nilai PCI muncul setelah laporan selesai dianalisis AI.
                </p>
              </div>
            )}
          </div>
        </div>

        <div className="px-4 py-4 border-b border-[#E2E8F0]">
          <h2 className="font-headline-sm text-headline-sm font-bold text-[#0F172A]">
            Kinerja Tim Satgas
          </h2>
        </div>
        <TableShell label="Kinerja tim satgas" minWidth={480} bare>
          <thead>
            <tr className={TABLE_HEAD_ROW}>
              <th scope="col" className={TH_LEFT}>
                Tim
              </th>
              <th scope="col" className={`${TH_RIGHT} whitespace-nowrap`}>
                Total
              </th>
              <th scope="col" className={`${TH_RIGHT} whitespace-nowrap`}>
                Diproses
              </th>
              <th scope="col" className={`${TH_RIGHT} whitespace-nowrap`}>
                Selesai
              </th>
            </tr>
          </thead>
          <tbody>
            {(uptdList ?? []).length === 0 ? (
              <TableEmptyRow
                colSpan={4}
                icon="groups"
                title="Belum ada data Tim Satgas"
                description="Buat tim terlebih dahulu agar kinerja per tim bisa dipantau di sini."
                action={{ label: "Buat Tim Baru", href: "/admin/teams" }}
              />
            ) : (
              (uptdList ?? []).map((item) => (
                <tr key={item.team_id} className={TABLE_ROW}>
                  <td className={`${TD} px-4 py-3.5`}>
                    <span className="font-body-sm text-body-sm font-semibold text-[#0F172A]">
                      {item.team_name}
                    </span>
                  </td>
                  <td
                    className={`${TD} px-4 py-3.5 text-right font-body-sm text-body-sm text-[#0F172A] font-medium`}
                  >
                    {item.total.toLocaleString()}
                  </td>
                  <td
                    className={`${TD} px-4 py-3.5 text-right font-body-sm text-body-sm text-[#F97316] font-medium`}
                  >
                    {item.sedang_diperbaiki}
                  </td>
                  <td
                    className={`${TD} px-4 py-3.5 text-right font-body-sm text-body-sm text-[#10B981] font-medium`}
                  >
                    {item.selesai}
                  </td>
                </tr>
              ))
            )}
          </tbody>
        </TableShell>
      </div>
    </div>
  );
}
