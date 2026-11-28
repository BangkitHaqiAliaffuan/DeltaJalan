import { createFileRoute, Link, useNavigate } from "@tanstack/react-router";
import { Icon } from "@/components/jk/Icon";
import { AdminLayout } from "@/components/jk/AdminLayout";
import { ModalBase } from "@/components/jk/ModalBase";
import { AdminPageHeader } from "@/components/jk/admin/AdminPageHeader";
import { RowActionMenu } from "@/components/jk/admin/RowActionMenu";
import { TableShell } from "@/components/jk/admin/TableShell";
import { TableEmptyRow, TableErrorRow, TableSkeletonRows } from "@/components/jk/admin/TableStates";
import { TablePagination } from "@/components/jk/admin/TablePagination";
import {
  TABLE_HEAD_ROW,
  TABLE_ROW,
  TD,
  TD_NOWRAP,
  TH_LEFT,
  TH_RIGHT,
} from "@/components/jk/admin/tableStyles";
import { requireAdmin } from "@/lib/adminGuard";
import { getToken } from "@/lib/auth";
import { useEffect, useRef, useState } from "react";
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query";
import { ConfirmDialog } from "@/components/jk/ConfirmDialog";
import { apiFetch } from "@/lib/api";
import { pciColor } from "@/lib/pci";
import { formatDate, severityBadgeStyle, statusBadgeStyle } from "@/lib/format";
import { toast } from "sonner";

export const Route = createFileRoute("/admin/reports")({
  component: RouteComponent,
  beforeLoad: requireAdmin,
  ssr: false,
});

function RouteComponent() {
  return (
    <AdminLayout>
      <AdminReports />
    </AdminLayout>
  );
}

function AdminReports() {
  const token = getToken() ?? "";
  const navigate = useNavigate();
  const qc = useQueryClient();
  const [search, setSearch] = useState("");
  const [statusFilter, setStatusFilter] = useState("");
  const [uptdFilter, setUptdFilter] = useState("");
  const [pciFilter, setPciFilter] = useState("");
  const [page, setPage] = useState(1);
  const [confirmDeleteId, setConfirmDeleteId] = useState<string | null>(null);
  const [statusModal, setStatusModal] = useState<{
    id: string;
    code: string;
    current: string;
  } | null>(null);
  const [statusLoading, setStatusLoading] = useState(false);
  const [selectedIds, setSelectedIds] = useState<Set<string>>(new Set());
  const [bulkModal, setBulkModal] = useState<"approve" | "tolak" | null>(null);
  const [bulkAlasan, setBulkAlasan] = useState("");
  const [bulkLoading, setBulkLoading] = useState(false);

  // Seleksi hanya berlaku untuk halaman/filter yang sedang terlihat.
  useEffect(() => {
    setSelectedIds(new Set());
  }, [page, search, statusFilter, uptdFilter, pciFilter]);

  const deleteMutation = useMutation({
    mutationFn: async (id: string) => {
      const res = await apiFetch(`/api/admin/reports/${id}`, {
        method: "DELETE",
        headers: { Authorization: `Bearer ${token}` },
      });
      if (!res.ok) {
        const body = await res.json().catch(() => null);
        throw new Error(body?.message ?? "Gagal menghapus laporan.");
      }
      return res.json().catch(() => null);
    },
    onSuccess: () => {
      toast.success("Laporan berhasil dihapus.");
      qc.invalidateQueries({ queryKey: ["admin-reports"] });
      setConfirmDeleteId(null);
    },
    onError: (error: Error) => {
      toast.error(error.message);
    },
  });

  const params = new URLSearchParams();
  if (search) params.set("q", search);
  if (statusFilter) params.set("status", statusFilter);
  if (uptdFilter) params.set("uptd_id", uptdFilter);
  if (pciFilter) params.set("pci", pciFilter);
  params.set("page", String(page));
  params.set("limit", "20");

  const reportsQuery = useQuery({
    queryKey: ["admin-reports", search, statusFilter, uptdFilter, pciFilter, page],
    queryFn: () =>
      apiFetch(`/api/reports?${params.toString()}`, {
        headers: { Authorization: `Bearer ${token}` },
      }).then((r) => r.json()),
    placeholderData: (prev: unknown) => prev as typeof reportsQuery.data,
    refetchInterval: 30_000,
  });

  const teamsQuery = useQuery({
    queryKey: ["admin-teams-dropdown"],
    queryFn: () =>
      apiFetch("/api/teams?limit=100", { headers: { Authorization: `Bearer ${token}` } }).then(
        (r) => r.json(),
      ),
  });

  const resp = reportsQuery.data as
    | {
        success?: boolean;
        data?: {
          id: string;
          report_code: string;
          reporter_name: string;
          road_name: string;
          district: string;
          overall_severity: string;
          pci_score: number | null;
          status: string;
          assigned_team_name: string | null;
          created_at: string;
        }[];
        total?: number;
        page?: number;
        last_page?: number;
      }
    | undefined;

  const reports = resp?.data ?? [];
  const total = resp?.total ?? 0;
  const lastPage = resp?.last_page ?? 1;
  const from = total === 0 ? 0 : (page - 1) * 20 + 1;
  const to = Math.min(page * 20, total);

  const teams: { id: number; name: string }[] = teamsQuery.data?.data ?? [];
  const hasFilter = Boolean(search || statusFilter || uptdFilter || pciFilter);
  const selectAllRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    if (selectAllRef.current) {
      selectAllRef.current.indeterminate =
        selectedIds.size > 0 && selectedIds.size < reports.length;
    }
  }, [selectedIds, reports.length]);

  function toggleSelect(id: string) {
    setSelectedIds((prev) => {
      const next = new Set(prev);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });
  }

  function toggleSelectAll() {
    if (selectedIds.size === reports.length) {
      setSelectedIds(new Set());
    } else {
      setSelectedIds(new Set(reports.map((r) => r.id)));
    }
  }

  async function handleBulkApprove() {
    setBulkLoading(true);
    try {
      const res = await apiFetch("/api/reports/bulk-approve", {
        method: "POST",
        headers: { "Content-Type": "application/json", Authorization: `Bearer ${token}` },
        body: JSON.stringify({ ids: Array.from(selectedIds) }),
      });
      if (!res.ok) {
        const body = await res.json().catch(() => null);
        throw new Error(body?.message ?? "Gagal menyetujui laporan.");
      }
      toast.success(`${selectedIds.size} laporan disetujui.`);
      setSelectedIds(new Set());
      setBulkModal(null);
      qc.invalidateQueries({ queryKey: ["admin-reports"] });
    } catch (error) {
      toast.error(error instanceof Error ? error.message : "Gagal menyetujui laporan.");
    } finally {
      setBulkLoading(false);
    }
  }

  async function handleBulkTolak() {
    if (!bulkAlasan.trim()) return;
    setBulkLoading(true);
    try {
      const res = await apiFetch("/api/reports/bulk-tolak", {
        method: "POST",
        headers: { "Content-Type": "application/json", Authorization: `Bearer ${token}` },
        body: JSON.stringify({ ids: Array.from(selectedIds), alasan: bulkAlasan }),
      });
      if (!res.ok) {
        const body = await res.json().catch(() => null);
        throw new Error(body?.message ?? "Gagal menolak laporan.");
      }
      toast.success(`${selectedIds.size} laporan ditolak.`);
      setSelectedIds(new Set());
      setBulkAlasan("");
      setBulkModal(null);
      qc.invalidateQueries({ queryKey: ["admin-reports"] });
    } catch (error) {
      toast.error(error instanceof Error ? error.message : "Gagal menolak laporan.");
    } finally {
      setBulkLoading(false);
    }
  }

  function handleFilterChange() {
    if (page !== 1) setPage(1);
  }

  function resetFilters() {
    setSearch("");
    setStatusFilter("");
    setUptdFilter("");
    setPciFilter("");
    setPage(1);
  }

  return (
    <div>
      <AdminPageHeader description="Lihat dan kelola seluruh laporan kerusakan jalan" />

      <TableShell
        label="Daftar laporan"
        minWidth={860}
        isFetching={reportsQuery.isPlaceholderData}
        footer={
          <TablePagination
            page={page}
            lastPage={lastPage}
            total={total}
            from={from}
            to={to}
            onPageChange={setPage}
            itemLabel="laporan"
          />
        }
        toolbar={
          <div className="flex flex-col gap-3">
            <div className="flex flex-col gap-3 sm:flex-row">
              <div className="relative flex-1">
                <Icon
                  name="search"
                  className="absolute left-3 top-1/2 -translate-y-1/2 text-[#94A3B8] !text-[18px]"
                />
                <input
                  value={search}
                  onChange={(e) => {
                    setSearch(e.target.value);
                    handleFilterChange();
                  }}
                  placeholder="Cari kode, jalan, atau pelapor..."
                  aria-label="Cari laporan"
                  className="w-full h-10 md:h-9 pl-9 pr-3 border border-[#E2E8F0] rounded-lg text-body-sm font-body-sm focus:outline-none focus:ring-2 focus:ring-[#1A4F8A]/20 focus:border-[#1A4F8A]"
                />
              </div>
              <select
                value={statusFilter}
                onChange={(e) => {
                  setStatusFilter(e.target.value);
                  handleFilterChange();
                }}
                aria-label="Filter status"
                className="h-10 md:h-9 px-3 border border-[#E2E8F0] rounded-lg text-body-sm font-body-sm"
              >
                <option value="">Semua Status</option>
                <option value="Menunggu Review">Menunggu Review</option>
                <option value="Disetujui">Disetujui</option>
                <option value="Sedang Diperbaiki">Sedang Diperbaiki</option>
                <option value="Selesai">Selesai</option>
                <option value="Ditolak">Ditolak</option>
              </select>
              <select
                value={pciFilter}
                onChange={(e) => {
                  setPciFilter(e.target.value);
                  handleFilterChange();
                }}
                aria-label="Filter PCI"
                className="h-10 md:h-9 px-3 border border-[#E2E8F0] rounded-lg text-body-sm font-body-sm"
              >
                <option value="">Semua PCI</option>
                <option value="kritis">Kritis (&le;40)</option>
                <option value="sedang">Sedang (41-70)</option>
                <option value="baik">Baik (71-100)</option>
              </select>
              <select
                value={uptdFilter}
                onChange={(e) => {
                  setUptdFilter(e.target.value);
                  handleFilterChange();
                }}
                aria-label="Filter tim satgas"
                className="h-10 md:h-9 px-3 border border-[#E2E8F0] rounded-lg text-body-sm font-body-sm"
              >
                <option value="">Semua Tim Satgas</option>
                <option value="0">Belum Assign</option>
                {teams.map((u) => (
                  <option key={u.id} value={u.id}>
                    {u.name}
                  </option>
                ))}
              </select>
            </div>
            {selectedIds.size > 0 && (
              <div className="flex flex-wrap items-center gap-2 rounded-lg bg-[#EEF2FF] px-3 py-2">
                <span className="text-label-sm font-label-sm font-semibold text-[#1A4F8A]">
                  {selectedIds.size} laporan dipilih
                </span>
                <div className="hidden flex-1 sm:block" />
                <button
                  onClick={() => setBulkModal("approve")}
                  disabled={bulkLoading}
                  className="inline-flex shrink-0 items-center gap-1 rounded-lg bg-[#1A4F8A] px-3 py-2 text-label-sm font-label-sm font-semibold text-white transition-colors hover:bg-[#0F3A6A] disabled:opacity-40"
                >
                  <Icon name="check" className="!text-[14px]" />
                  Setujui
                </button>
                <button
                  onClick={() => setBulkModal("tolak")}
                  disabled={bulkLoading}
                  className="inline-flex shrink-0 items-center gap-1 rounded-lg border border-[#FECACA] bg-[#FFF5F5] px-3 py-2 text-label-sm font-label-sm font-semibold text-[#DC2626] transition-colors hover:bg-[#FEF2F2] disabled:opacity-40"
                >
                  <Icon name="close" className="!text-[14px]" />
                  Tolak
                </button>
                <button
                  onClick={() => setSelectedIds(new Set())}
                  disabled={bulkLoading}
                  className="shrink-0 rounded-lg px-3 py-2 text-label-sm font-label-sm font-semibold text-[#64748B] transition-colors hover:bg-[#E2E8F0]"
                >
                  Batal
                </button>
              </div>
            )}
          </div>
        }
      >
        <thead>
          <tr className={TABLE_HEAD_ROW}>
            <th scope="col" className="w-12 py-3 px-2 text-center">
              <input
                ref={selectAllRef}
                type="checkbox"
                checked={reports.length > 0 && selectedIds.size === reports.length}
                onChange={toggleSelectAll}
                aria-label="Pilih semua laporan di halaman ini"
                className="accent-[#1A4F8A] w-4 h-4"
              />
            </th>
            <th scope="col" className={`${TH_LEFT} whitespace-nowrap`}>
              Kode
            </th>
            <th scope="col" className={`${TH_LEFT} min-w-[180px]`}>
              Ruas Jalan
            </th>
            <th scope="col" className={TH_LEFT}>
              Severity
            </th>
            <th scope="col" className={`${TH_LEFT} hidden lg:table-cell`}>
              PCI
            </th>
            <th scope="col" className={TH_LEFT}>
              Status
            </th>
            <th scope="col" className={TH_LEFT}>
              Tim Satgas
            </th>
            <th scope="col" className={`${TH_LEFT} whitespace-nowrap`}>
              Tanggal
            </th>
            <th scope="col" className={TH_RIGHT}>
              Aksi
            </th>
          </tr>
        </thead>
        <tbody>
          {reportsQuery.isPending ? (
            <TableSkeletonRows cols={9} rows={5} />
          ) : reportsQuery.isError ? (
            <TableErrorRow colSpan={9} onRetry={() => reportsQuery.refetch()} />
          ) : reports.length === 0 ? (
            hasFilter ? (
              <TableEmptyRow
                colSpan={9}
                icon="search_off"
                title="Tidak ada hasil"
                description="Tidak ada laporan yang cocok dengan filter. Coba ubah atau reset filter."
                action={{ label: "Reset filter", onClick: resetFilters }}
              />
            ) : (
              <TableEmptyRow
                colSpan={9}
                title="Belum ada laporan"
                description="Laporan kerusakan jalan akan muncul di sini."
              />
            )
          ) : (
            reports.map((r) => (
              <tr
                key={r.id}
                className={`${TABLE_ROW} ${selectedIds.has(r.id) ? "bg-blue-50/50" : ""}`}
              >
                <td className="w-12 py-3 px-2 text-center">
                  <input
                    type="checkbox"
                    checked={selectedIds.has(r.id)}
                    onChange={() => toggleSelect(r.id)}
                    aria-label={`Pilih laporan ${r.report_code}`}
                    className="accent-[#1A4F8A] w-4 h-4"
                  />
                </td>
                <td
                  className={`${TD_NOWRAP} font-id-code text-label-sm font-label-sm font-semibold text-[#0F172A]`}
                >
                  {r.report_code}
                </td>
                <td className={`${TD} text-[#0F172A]`}>
                  {r.road_name}
                  {/* Kecamatan menyatu di bawah nama jalan agar kolom berkurang satu. */}
                  <span className="block text-label-sm font-label-sm text-[#94A3B8] lg:hidden">
                    {r.district}
                  </span>
                </td>
                <td className={TD}>
                  <span
                    className={`text-label-sm font-label-sm font-semibold px-2 py-0.5 rounded ${severityBadgeStyle(r.overall_severity)}`}
                  >
                    {r.overall_severity}
                  </span>
                </td>
                <td className={`${TD} hidden lg:table-cell`}>
                  {r.pci_score != null ? (
                    <span
                      className="text-label-sm font-label-sm font-semibold"
                      style={{ color: pciColor(r.pci_score) }}
                    >
                      {r.pci_score.toFixed(0)}
                    </span>
                  ) : (
                    <span className="text-label-sm font-label-sm text-[#94A3B8]">—</span>
                  )}
                </td>
                <td className={TD}>
                  <span
                    className={`text-label-sm font-label-sm font-semibold px-2 py-0.5 rounded ${statusBadgeStyle(r.status)}`}
                  >
                    {r.status}
                  </span>
                </td>
                <td className={`${TD} text-[#64748B]`}>{r.assigned_team_name ?? "—"}</td>
                <td className={`${TD_NOWRAP} text-[#64748B]`}>
                  {formatDate(r.created_at, { short: true })}
                </td>
                <td className={`${TD} text-right`}>
                  <div className="flex items-center justify-end gap-1">
                    <Link
                      to="/detail-report"
                      search={{ reportId: r.id }}
                      aria-label={`Lihat detail laporan ${r.report_code}`}
                      className="inline-flex h-10 w-10 items-center justify-center rounded-lg text-[#475569] transition-colors hover:bg-[#F1F5F9] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#1A4F8A] focus-visible:ring-offset-2"
                    >
                      <Icon name="open_in_new" className="!text-[18px]" />
                    </Link>
                    <RowActionMenu
                      label={`Aksi laporan ${r.report_code}`}
                      items={[
                        {
                          key: "edit",
                          label: "Edit",
                          icon: "edit",
                          onSelect: () =>
                            navigate({ to: "/edit-report", search: { reportId: r.id } }),
                        },
                        {
                          key: "status",
                          label: "Ubah Status",
                          icon: "swap_horiz",
                          onSelect: () =>
                            setStatusModal({
                              id: r.id,
                              code: r.report_code,
                              current: r.status,
                            }),
                        },
                        {
                          key: "delete",
                          label: "Hapus",
                          icon: "delete",
                          tone: "danger",
                          dividerBefore: true,
                          onSelect: () => setConfirmDeleteId(r.id),
                        },
                      ]}
                    />
                  </div>
                </td>
              </tr>
            ))
          )}
        </tbody>
      </TableShell>

      <ConfirmDialog
        open={confirmDeleteId !== null}
        title="Hapus Laporan"
        message={`Yakin ingin menghapus laporan ini? Tindakan ini tidak dapat dibatalkan.`}
        confirmText="Ya, Hapus"
        onConfirm={() => {
          if (confirmDeleteId) deleteMutation.mutate(confirmDeleteId);
        }}
        onCancel={() => setConfirmDeleteId(null)}
        confirmLoading={deleteMutation.isPending}
      />

      {statusModal && (
        <StatusChangeModal
          id={statusModal.id}
          code={statusModal.code}
          current={statusModal.current}
          token={token}
          loading={statusLoading}
          onLoading={setStatusLoading}
          onClose={() => {
            setStatusModal(null);
            if (!statusLoading) qc.invalidateQueries({ queryKey: ["admin-reports"] });
          }}
          onDone={() => {
            setStatusModal(null);
            qc.invalidateQueries({ queryKey: ["admin-reports"] });
          }}
        />
      )}

      {/* ── Bulk Approve Confirm ── */}
      <ConfirmDialog
        open={bulkModal === "approve"}
        title="Setujui Laporan"
        message={`Setujui ${selectedIds.size} laporan yang dipilih?`}
        confirmText="Ya, Setujui"
        confirmLoading={bulkLoading}
        onConfirm={handleBulkApprove}
        onCancel={() => setBulkModal(null)}
        icon="check"
        confirmClassName="flex-1 px-4 py-2.5 text-body-sm font-body-sm font-bold text-white bg-[#1A4F8A] rounded-xl hover:bg-[#0F3A6A] disabled:opacity-40 transition-all flex items-center justify-center gap-1.5"
      />

      {/* ── Bulk Tolak Modal ── */}
      {bulkModal === "tolak" && (
        <ModalBase
          onClose={() => {
            if (!bulkLoading) setBulkModal(null);
          }}
          icon="close"
          badge="TOLAK LAPORAN"
          title="Tolak Laporan"
          footer={
            <div className="flex items-center gap-3 w-full">
              <button
                onClick={() => setBulkModal(null)}
                disabled={bulkLoading}
                className="flex-1 h-11 border border-[#E2E8F0] rounded-lg text-body-sm font-body-sm font-semibold text-[#64748B] hover:bg-[#F8FAFC] disabled:opacity-40 transition-colors"
              >
                Batal
              </button>
              <button
                onClick={handleBulkTolak}
                disabled={!bulkAlasan.trim() || bulkLoading}
                className="flex-1 h-11 bg-[#E11D48] text-white rounded-lg text-body-sm font-body-sm font-semibold hover:bg-[#BE123C] disabled:opacity-40 transition-all flex items-center justify-center gap-1"
              >
                {bulkLoading ? (
                  <span className="w-4 h-4 border-2 border-white/30 border-t-white rounded-full animate-spin" />
                ) : (
                  "Tolak"
                )}
              </button>
            </div>
          }
        >
          <p className="text-body-sm font-body-sm text-[#64748B] mb-3">
            Tolak {selectedIds.size} laporan yang dipilih. Sertakan alasan penolakan.
          </p>
          <textarea
            value={bulkAlasan}
            onChange={(e) => setBulkAlasan(e.target.value)}
            placeholder="Alasan penolakan..."
            rows={3}
            disabled={bulkLoading}
            className="w-full px-3 py-2 border border-[#E2E8F0] rounded-lg text-body-sm font-body-sm resize-none focus:outline-none focus:ring-2 focus:ring-[#1A4F8A]/20 focus:border-[#1A4F8A] disabled:opacity-40"
          />
        </ModalBase>
      )}
    </div>
  );
}

const ALL_STATUSES = [
  "Menunggu Review",
  "Hasil AI",
  "Disetujui",
  "Ditolak",
  "Sedang Diperbaiki",
  "Selesai",
];

function StatusChangeModal({
  id,
  code,
  current,
  token,
  loading,
  onLoading,
  onClose,
  onDone,
}: {
  id: string;
  code: string;
  current: string;
  token: string;
  loading: boolean;
  onLoading: (v: boolean) => void;
  onClose: () => void;
  onDone: () => void;
}) {
  const [selected, setSelected] = useState("");
  const [error, setError] = useState("");

  async function handleSave() {
    if (!selected || selected === current) return;
    onLoading(true);
    setError("");
    try {
      const res = await fetch(`/api/admin/reports/${id}/status`, {
        method: "POST",
        headers: { "Content-Type": "application/json", Authorization: `Bearer ${token}` },
        body: JSON.stringify({ status: selected }),
      });
      const j = await res.json();
      if (!res.ok) {
        setError(j.message ?? "Gagal mengubah status.");
        onLoading(false);
        return;
      }
      onDone();
    } catch {
      setError("Terjadi kesalahan jaringan.");
      onLoading(false);
    }
  }

  return (
    <ModalBase
      onClose={onClose}
      icon="swap_horiz"
      badge="UBAH STATUS"
      title="Ubah Status Laporan"
      footer={
        <div className="flex items-center gap-3 w-full">
          <button
            onClick={onClose}
            disabled={loading}
            className="flex-1 h-11 border border-[#E2E8F0] rounded-lg text-body-sm font-body-sm font-semibold text-[#64748B] hover:bg-[#F8FAFC] disabled:opacity-40 transition-colors"
          >
            Batal
          </button>
          <button
            onClick={handleSave}
            disabled={!selected || loading}
            className="flex-1 h-11 bg-[#1A4F8A] text-white rounded-lg text-body-sm font-body-sm font-semibold hover:bg-[#0F3A6A] disabled:opacity-40 transition-all flex items-center justify-center gap-1"
          >
            {loading ? (
              <span className="w-4 h-4 border-2 border-white/30 border-t-white rounded-full animate-spin" />
            ) : (
              "Simpan"
            )}
          </button>
        </div>
      }
    >
      <p className="text-body-sm font-body-sm text-[#64748B] mb-1">
        {code} — Status saat ini: <span className="font-semibold text-[#0F172A]">{current}</span>
      </p>
      <div className="flex flex-col gap-2">
        {ALL_STATUSES.filter((s) => s !== current).map((s) => (
          <label
            key={s}
            className={`flex items-center gap-3 px-3 py-2.5 rounded-xl border cursor-pointer transition-colors ${selected === s ? "border-[#1A4F8A] bg-[#F0F4FF]" : "border-[#E2E8F0] hover:bg-[#F8FAFC]"}`}
          >
            <input
              type="radio"
              name="status"
              value={s}
              checked={selected === s}
              onChange={(e) => setSelected(e.target.value)}
              className="accent-[#1A4F8A]"
            />
            <span className="text-body-sm font-body-sm font-medium text-[#0F172A]">{s}</span>
          </label>
        ))}
      </div>
      {error && <p className="text-label-sm font-label-sm text-[#E11D48]">{error}</p>}
    </ModalBase>
  );
}
