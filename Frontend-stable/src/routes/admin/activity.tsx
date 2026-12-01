import { createFileRoute } from "@tanstack/react-router";
import { Icon } from "@/components/jk/Icon";
import { AdminLayout } from "@/components/jk/AdminLayout";
import { AdminPageHeader } from "@/components/jk/admin/AdminPageHeader";
import { TablePagination } from "@/components/jk/admin/TablePagination";
import { EmptyState } from "@/components/jk/EmptyState";
import { Skeleton } from "@/components/jk/Skeleton";
import { requireAdmin } from "@/lib/adminGuard";
import { getToken } from "@/lib/auth";
import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { apiFetch } from "@/lib/api";

export const Route = createFileRoute("/admin/activity")({
  component: RouteComponent,
  beforeLoad: requireAdmin,
  ssr: false,
});

function RouteComponent() {
  return (
    <AdminLayout>
      <AdminActivity />
    </AdminLayout>
  );
}

/** Inisial dua huruf: "Budi Santoso" -> "BS", "Budi" -> "BU". */
function inisialDuaHuruf(nama: string | null): string {
  const kata = (nama ?? "").trim().split(/\s+/).filter(Boolean);
  if (kata.length === 0) return "S";
  if (kata.length === 1) return kata[0].slice(0, 2).toUpperCase();
  return (kata[0][0] + kata[kata.length - 1][0]).toUpperCase();
}

function AdminActivity() {
  const token = getToken() ?? "";
  const [search, setSearch] = useState("");
  const [dariTanggal, setDariTanggal] = useState("");
  const [sampaiTanggal, setSampaiTanggal] = useState("");
  const [page, setPage] = useState(1);

  const params = new URLSearchParams();
  if (search) params.set("actor_name", search);
  // Backend sudah menerima `from`/`to` (StatusLogController::index).
  if (dariTanggal) params.set("from", dariTanggal);
  if (sampaiTanggal) params.set("to", sampaiTanggal);
  params.set("page", String(page));
  params.set("limit", "30");

  const logsQuery = useQuery({
    queryKey: ["admin-activity", search, dariTanggal, sampaiTanggal, page],
    queryFn: () =>
      apiFetch(`/api/activity?${params.toString()}`, {
        headers: { Authorization: `Bearer ${token}` },
      }).then((r) => r.json()),
    placeholderData: (prev: unknown) => prev as typeof logsQuery.data,
  });

  const resp = logsQuery.data as
    | {
        success?: boolean;
        data?: {
          id: string;
          report_id: string;
          report_code: string | null;
          road_name: string | null;
          district: string | null;
          old_status: string | null;
          new_status: string;
          actor_name: string | null;
          actor_role: string | null;
          notes: string | null;
          created_at: string;
        }[];
        total?: number;
        page?: number;
        last_page?: number;
      }
    | undefined;

  const logs = resp?.data ?? [];
  const lastPage = resp?.last_page ?? 1;
  const total = resp?.total ?? 0;
  const from = total === 0 ? 0 : (page - 1) * 30 + 1;
  const to = Math.min(page * 30, total);

  function formatAction(actor: string | null, newStatus: string, oldStatus: string | null): string {
    const name = actor ?? "System";
    const actions: Record<string, string> = {
      Disetujui: "menyetujui laporan",
      Ditolak: "menolak laporan",
      "Sedang Diperbaiki": "memulai perbaikan laporan",
      Selesai: "menyelesaikan laporan",
      Ditinjau: "meninjau laporan",
    };
    if (newStatus === "Menunggu Review" && !oldStatus) return `${name} membuat laporan baru`;
    return `${name} ${actions[newStatus] ?? `mengubah status ke "${newStatus}"`} laporan`;
  }

  return (
    <div>
      <AdminPageHeader description="Riwayat semua aktivitas pengguna dalam sistem" />

      <div className="rounded-xl border border-[#E2E8F0] bg-white">
        {/* Toolbar filter — pola sama dengan /admin/reports: semua kontrol satu
            tinggi (h-10 / md:h-9), border & focus ring identik, dan pencarian
            selebar baris (dulu hanya max-w-xs sehingga tampak menggantung). */}
        <div className="border-b border-[#E2E8F0] p-4 flex flex-col gap-3">
          <div className="relative">
            <Icon
              name="search"
              className="absolute left-3 top-1/2 -translate-y-1/2 text-[#94A3B8] !text-[18px]"
            />
            <input
              value={search}
              onChange={(e) => {
                setSearch(e.target.value);
                setPage(1);
              }}
              placeholder="Cari nama pengguna..."
              aria-label="Cari nama pengguna"
              className="w-full h-10 md:h-9 pl-9 pr-9 border border-[#E2E8F0] rounded-lg text-body-sm font-body-sm focus:outline-none focus:ring-2 focus:ring-[#1A4F8A]/20 focus:border-[#1A4F8A]"
            />
            {search && (
              <button
                type="button"
                onClick={() => {
                  setSearch("");
                  setPage(1);
                }}
                aria-label="Hapus pencarian"
                className="absolute right-2 top-1/2 -translate-y-1/2 w-6 h-6 grid place-items-center rounded-full text-[#64748B] hover:bg-[#F1F5F9]"
              >
                <Icon name="close" className="!text-[16px]" />
              </button>
            )}
          </div>

          <div className="grid grid-cols-2 gap-2 sm:flex sm:items-end sm:gap-3">
            <label className="flex flex-col gap-1 min-w-0 sm:w-44">
              <span className="text-label-sm font-label-sm text-[#64748B]">Dari tanggal</span>
              <input
                type="date"
                value={dariTanggal}
                max={sampaiTanggal || undefined}
                onChange={(e) => {
                  setDariTanggal(e.target.value);
                  setPage(1);
                }}
                aria-label="Dari tanggal"
                className="w-full h-10 md:h-9 px-3 border border-[#E2E8F0] rounded-lg text-body-sm font-body-sm text-[#0F172A] focus:outline-none focus:ring-2 focus:ring-[#1A4F8A]/20 focus:border-[#1A4F8A]"
              />
            </label>
            <label className="flex flex-col gap-1 min-w-0 sm:w-44">
              <span className="text-label-sm font-label-sm text-[#64748B]">Sampai tanggal</span>
              <input
                type="date"
                value={sampaiTanggal}
                min={dariTanggal || undefined}
                onChange={(e) => {
                  setSampaiTanggal(e.target.value);
                  setPage(1);
                }}
                aria-label="Sampai tanggal"
                className="w-full h-10 md:h-9 px-3 border border-[#E2E8F0] rounded-lg text-body-sm font-body-sm text-[#0F172A] focus:outline-none focus:ring-2 focus:ring-[#1A4F8A]/20 focus:border-[#1A4F8A]"
              />
            </label>
            {(search || dariTanggal || sampaiTanggal) && (
              <button
                type="button"
                onClick={() => {
                  setSearch("");
                  setDariTanggal("");
                  setSampaiTanggal("");
                  setPage(1);
                }}
                className="col-span-2 sm:col-span-1 h-10 md:h-9 px-3 inline-flex items-center justify-center gap-1.5 rounded-lg border border-[#E2E8F0] text-body-sm font-body-sm font-medium text-[#475569] hover:bg-[#F8FAFC] sm:self-end whitespace-nowrap"
              >
                <Icon name="refresh" className="!text-[16px]" />
                Reset filter
              </button>
            )}
          </div>
        </div>
        {logsQuery.isPending ? (
          <div className="space-y-3 p-4" aria-busy="true">
            {Array.from({ length: 5 }).map((_, index) => (
              <Skeleton key={index} height={56} />
            ))}
          </div>
        ) : logsQuery.isError ? (
          <EmptyState
            compact
            icon="cloud_off"
            title="Gagal memuat aktivitas"
            description="Periksa koneksi Anda, lalu coba lagi."
            action={{ label: "Coba Lagi", onClick: () => void logsQuery.refetch() }}
          />
        ) : logs.length === 0 ? (
          search || dariTanggal || sampaiTanggal ? (
            <EmptyState
              compact
              icon="search_off"
              title="Tidak ada hasil"
              description="Tidak ada aktivitas yang cocok dengan filter."
              action={{
                label: "Reset filter",
                onClick: () => {
                  setSearch("");
                  setDariTanggal("");
                  setSampaiTanggal("");
                  setPage(1);
                },
              }}
            />
          ) : (
            <EmptyState
              compact
              title="Belum ada aktivitas"
              description="Aktivitas pengguna akan tercatat di sini."
            />
          )
        ) : (
          <div className="divide-y divide-[#E2E8F0]">
            {logs.map((log) => (
              <div key={log.id} className="flex items-start gap-3 px-4 py-3 hover:bg-[#F8FAFC]">
                <div className="w-8 h-8 rounded-full bg-[#F1F5F9] flex items-center justify-center shrink-0 mt-0.5">
                  <span className="text-label-sm font-label-sm font-bold text-[#475569]">
                    {inisialDuaHuruf(log.actor_name)}
                  </span>
                </div>
                <div className="flex-1 min-w-0">
                  <p className="text-body-sm font-body-sm text-[#0F172A]">
                    {formatAction(log.actor_name, log.new_status, log.old_status)}
                    {log.report_code && (
                      <span className="font-id-code text-label-sm font-label-sm text-[#1A4F8A] ml-1">
                        {log.report_code}
                      </span>
                    )}
                  </p>
                  {log.notes && (
                    <p className="text-label-sm font-label-sm text-[#64748B] mt-0.5">{log.notes}</p>
                  )}
                  <p className="text-label-sm font-label-sm text-[#94A3B8] mt-0.5">
                    {log.created_at ? new Date(log.created_at).toLocaleString("id-ID") : "—"}
                  </p>
                </div>
              </div>
            ))}
          </div>
        )}
        {total > 0 && (
          <div className="border-t border-[#E2E8F0]">
            <TablePagination
              page={page}
              lastPage={lastPage}
              total={total}
              from={from}
              to={to}
              onPageChange={setPage}
              itemLabel="aktivitas"
            />
          </div>
        )}
      </div>
    </div>
  );
}
