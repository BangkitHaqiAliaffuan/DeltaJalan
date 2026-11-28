import { createFileRoute } from "@tanstack/react-router";
import { Icon } from "@/components/jk/Icon";
import { AdminLayout } from "@/components/jk/AdminLayout";
import { ModalBase } from "@/components/jk/ModalBase";
import { AdminPageHeader } from "@/components/jk/admin/AdminPageHeader";
import { TableShell } from "@/components/jk/admin/TableShell";
import { TableEmptyRow, TableErrorRow, TableSkeletonRows } from "@/components/jk/admin/TableStates";
import { TablePagination } from "@/components/jk/admin/TablePagination";
import {
  TABLE_HEAD_ROW,
  TABLE_ROW,
  TD,
  TH_LEFT,
  TH_RIGHT,
} from "@/components/jk/admin/tableStyles";
import { requireAdmin } from "@/lib/adminGuard";
import { getToken } from "@/lib/auth";
import { useState } from "react";
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query";
import { apiFetch } from "@/lib/api";
import { toast } from "sonner";

export const Route = createFileRoute("/admin/users")({
  component: RouteComponent,
  beforeLoad: requireAdmin,
  ssr: false,
});

const ROLE_LABEL: Record<string, string> = {
  warga: "Warga",
  petugas: "Petugas",
  supervisor: "Supervisor",
  petugas_eksekusi: "Petugas Eksekusi",
  admin: "Admin",
};

const ROLE_VARIANTS: Record<string, string> = {
  admin: "bg-purple-50 text-purple-600 border border-purple-200",
  supervisor: "bg-blue-50 text-blue-600 border border-blue-200",
  petugas_eksekusi: "bg-orange-50 text-orange-600 border border-orange-200",
  petugas: "bg-emerald-50 text-emerald-600 border border-emerald-200",
  warga: "bg-slate-50 text-slate-600 border border-slate-200",
};

function RouteComponent() {
  return (
    <AdminLayout>
      <AdminUsers />
    </AdminLayout>
  );
}

function AdminUsers() {
  const qc = useQueryClient();
  const token = getToken() ?? "";
  const [search, setSearch] = useState("");
  const [roleFilter, setRoleFilter] = useState("");
  const [page, setPage] = useState(1);
  const [banTarget, setBanTarget] = useState<{ id: number; name: string; banned: boolean } | null>(
    null,
  );
  const [deleteId, setDeleteId] = useState<number | null>(null);

  const params = new URLSearchParams();
  if (search) params.set("q", search);
  if (roleFilter) params.set("role", roleFilter);
  params.set("limit", "20");
  params.set("page", String(page));

  const usersQuery = useQuery({
    queryKey: ["admin-users", search, roleFilter, page],
    queryFn: () =>
      apiFetch(`/api/users?${params.toString()}`, {
        headers: { Authorization: `Bearer ${token}` },
      }).then((r) => r.json()),
  });

  const users: {
    id: number;
    name: string;
    email: string;
    role: string;
    role_label: string;
    wilayah: string | null;
    nip: string | null;
    team_id: number | null;
    team_name: string | null;
    banned_at: string | null;
  }[] = usersQuery.data?.data ?? [];

  const totalUsers: number = usersQuery.data?.total ?? users.length;
  const lastPage: number = usersQuery.data?.last_page ?? 1;
  const from = totalUsers === 0 ? 0 : (page - 1) * 20 + 1;
  const to = Math.min(page * 20, totalUsers);
  const hasFilter = Boolean(search || roleFilter);

  const banMut = useMutation({
    mutationFn: async ({ id, ban }: { id: number; ban: boolean }) => {
      const res = await apiFetch(`/api/users/${id}/ban`, {
        method: "POST",
        headers: { "Content-Type": "application/json", Authorization: `Bearer ${token}` },
        body: JSON.stringify({ ban }),
      });
      if (!res.ok) {
        const body = await res.json().catch(() => null);
        throw new Error(body?.message ?? "Gagal memperbarui status pengguna.");
      }
      return res.json().catch(() => null);
    },
    onSuccess: () => {
      toast.success("Status pengguna diperbarui.");
      qc.invalidateQueries({ queryKey: ["admin-users"] });
      setBanTarget(null);
    },
    onError: (error: Error) => toast.error(error.message),
  });

  const deleteMut = useMutation({
    mutationFn: async (id: number) => {
      const res = await apiFetch(`/api/users/${id}`, {
        method: "DELETE",
        headers: { Authorization: `Bearer ${token}` },
      });
      if (!res.ok) {
        const body = await res.json().catch(() => null);
        throw new Error(body?.message ?? "Gagal menghapus pengguna.");
      }
      return res.json().catch(() => null);
    },
    onSuccess: () => {
      toast.success("Pengguna berhasil dihapus.");
      qc.invalidateQueries({ queryKey: ["admin-users"] });
      setDeleteId(null);
    },
    onError: (error: Error) => toast.error(error.message),
  });

  return (
    <div>
      <AdminPageHeader description="Kelola akun pengguna sistem" />

      <TableShell
        label="Daftar pengguna"
        minWidth={720}
        isFetching={usersQuery.isFetching && !usersQuery.isPending}
        footer={
          <TablePagination
            page={page}
            lastPage={lastPage}
            total={totalUsers}
            from={from}
            to={to}
            onPageChange={setPage}
            itemLabel="pengguna"
          />
        }
        toolbar={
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
                  setPage(1);
                }}
                placeholder="Cari nama atau email..."
                aria-label="Cari pengguna"
                className="w-full h-10 md:h-9 pl-9 pr-3 border border-[#E2E8F0] rounded-lg text-body-sm font-body-sm focus:outline-none focus:ring-2 focus:ring-[#1A4F8A]/20 focus:border-[#1A4F8A]"
              />
            </div>
            <select
              value={roleFilter}
              onChange={(e) => {
                setRoleFilter(e.target.value);
                setPage(1);
              }}
              aria-label="Filter role"
              className="h-10 md:h-9 px-3 border border-[#E2E8F0] rounded-lg text-body-sm font-body-sm focus:outline-none focus:ring-2 focus:ring-[#1A4F8A]/20"
            >
              <option value="">Semua Role</option>
              <option value="petugas">Petugas Satgas</option>
              <option value="supervisor">Supervisor</option>
              <option value="admin">Admin</option>
              <option value="warga">Warga</option>
            </select>
          </div>
        }
      >
        <thead>
          <tr className={TABLE_HEAD_ROW}>
            <th scope="col" className={TH_LEFT}>
              Nama
            </th>
            <th scope="col" className={TH_LEFT}>
              Email
            </th>
            <th scope="col" className={TH_LEFT}>
              Role
            </th>
            <th scope="col" className={TH_LEFT}>
              Wilayah / Tim Satgas
            </th>
            <th scope="col" className={TH_LEFT}>
              Status
            </th>
            <th scope="col" className={TH_RIGHT}>
              Aksi
            </th>
          </tr>
        </thead>
        <tbody>
          {usersQuery.isPending ? (
            <TableSkeletonRows cols={6} rows={5} />
          ) : usersQuery.isError ? (
            <TableErrorRow
              colSpan={6}
              onRetry={() => usersQuery.refetch()}
              title="Gagal memuat data pengguna"
            />
          ) : users.length === 0 ? (
            hasFilter ? (
              <TableEmptyRow
                colSpan={6}
                icon="search_off"
                title="Tidak ada hasil"
                description="Tidak ada pengguna yang cocok dengan filter. Coba ubah atau reset filter."
                action={{
                  label: "Reset filter",
                  onClick: () => {
                    setSearch("");
                    setRoleFilter("");
                    setPage(1);
                  },
                }}
              />
            ) : (
              <TableEmptyRow
                colSpan={6}
                title="Belum ada pengguna"
                description="Akun pengguna akan muncul di sini."
              />
            )
          ) : (
            users.map((u) => {
              const isBanned = u.banned_at != null;
              return (
                <tr key={u.id} className={`${TABLE_ROW} ${isBanned ? "opacity-60" : ""}`}>
                  <td className={TD}>
                    <span className="font-medium text-[#0F172A]">{u.name}</span>
                  </td>
                  <td className={`${TD} text-[#64748B]`}>{u.email}</td>
                  <td className={TD}>
                    <span
                      className={`text-label-sm font-label-sm font-semibold px-2 py-0.5 rounded ${ROLE_VARIANTS[u.role] ?? "bg-gray-50 text-gray-600"}`}
                    >
                      {ROLE_LABEL[u.role] ?? u.role}
                    </span>
                  </td>
                  <td className={`${TD} text-[#64748B]`}>{u.wilayah ?? u.team_name ?? "-"}</td>
                  <td className={TD}>
                    {isBanned ? (
                      <span className="text-label-sm font-label-sm font-semibold px-2 py-0.5 rounded bg-red-50 text-red-600">
                        Dinonaktifkan
                      </span>
                    ) : (
                      <span className="text-label-sm font-label-sm font-semibold px-2 py-0.5 rounded bg-emerald-50 text-emerald-600">
                        Aktif
                      </span>
                    )}
                  </td>
                  <td className={`${TD} text-right`}>
                    <div className="flex items-center justify-end gap-1">
                      {isBanned ? (
                        <button
                          onClick={() => setBanTarget({ id: u.id, name: u.name, banned: false })}
                          aria-label={`Aktifkan kembali akun ${u.name}`}
                          className="inline-flex h-10 w-10 items-center justify-center rounded-lg text-[#16A34A] transition-colors hover:bg-emerald-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#1A4F8A] focus-visible:ring-offset-2"
                        >
                          <Icon name="check_circle" className="!text-[18px]" />
                        </button>
                      ) : (
                        <button
                          onClick={() => setBanTarget({ id: u.id, name: u.name, banned: true })}
                          aria-label={`Nonaktifkan akun ${u.name}`}
                          className="inline-flex h-10 w-10 items-center justify-center rounded-lg text-[#E11D48] transition-colors hover:bg-red-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#1A4F8A] focus-visible:ring-offset-2"
                        >
                          <Icon name="block" className="!text-[18px]" />
                        </button>
                      )}
                      <button
                        onClick={() => setDeleteId(u.id)}
                        aria-label={`Hapus akun ${u.name}`}
                        className="inline-flex h-10 w-10 items-center justify-center rounded-lg text-[#E11D48] transition-colors hover:bg-red-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#1A4F8A] focus-visible:ring-offset-2"
                      >
                        <Icon name="delete" className="!text-[18px]" />
                      </button>
                    </div>
                  </td>
                </tr>
              );
            })
          )}
        </tbody>
      </TableShell>

      {banTarget !== null && (
        <ModalBase
          onClose={() => !banMut.isPending && setBanTarget(null)}
          icon={banTarget.banned ? "block" : "check_circle"}
          badge="KONFIRMASI"
          title={banTarget.banned ? "Nonaktifkan User" : "Aktifkan User"}
          footer={
            <div className="flex gap-2 w-full">
              <button
                onClick={() => setBanTarget(null)}
                disabled={banMut.isPending}
                className="flex-1 h-11 border border-[#E2E8F0] rounded-lg text-body-sm font-body-sm font-semibold text-[#64748B] hover:bg-[#F8FAFC] disabled:opacity-50"
              >
                Batal
              </button>
              <button
                onClick={() => banMut.mutate({ id: banTarget.id, ban: banTarget.banned })}
                disabled={banMut.isPending}
                className={`flex-1 h-11 text-white rounded-lg text-body-sm font-body-sm font-semibold disabled:opacity-50 flex items-center justify-center gap-1 ${
                  banTarget.banned
                    ? "bg-[#E11D48] hover:bg-[#C11A3E]"
                    : "bg-[#16A34A] hover:bg-[#15803D]"
                }`}
              >
                {banMut.isPending && (
                  <span className="w-3.5 h-3.5 border-2 border-white/30 border-t-white rounded-full animate-spin" />
                )}
                {banTarget.banned ? "Nonaktifkan" : "Aktifkan"}
              </button>
            </div>
          }
        >
          <p className="text-body-sm font-body-sm text-[#475569] leading-relaxed">
            {banTarget.banned
              ? `Yakin ingin menonaktifkan akun "${banTarget.name}"? User tidak akan bisa login lagi.`
              : `Yakin ingin mengaktifkan kembali akun "${banTarget.name}"?`}
          </p>
        </ModalBase>
      )}

      {deleteId !== null && (
        <ModalBase
          onClose={() => !deleteMut.isPending && setDeleteId(null)}
          icon="delete"
          badge="KONFIRMASI"
          title="Hapus User"
          footer={
            <div className="flex gap-2 w-full">
              <button
                onClick={() => setDeleteId(null)}
                disabled={deleteMut.isPending}
                className="flex-1 h-11 border border-[#E2E8F0] rounded-lg text-body-sm font-body-sm font-semibold text-[#64748B] hover:bg-[#F8FAFC] disabled:opacity-50"
              >
                Batal
              </button>
              <button
                onClick={() => deleteMut.mutate(deleteId)}
                disabled={deleteMut.isPending}
                className="flex-1 h-11 bg-[#E11D48] text-white rounded-lg text-body-sm font-body-sm font-semibold hover:bg-[#C11A3E] disabled:opacity-50 flex items-center justify-center gap-1"
              >
                {deleteMut.isPending && (
                  <span className="w-3.5 h-3.5 border-2 border-white/30 border-t-white rounded-full animate-spin" />
                )}
                Hapus
              </button>
            </div>
          }
        >
          <p className="text-body-sm font-body-sm text-[#475569] leading-relaxed">
            Yakin ingin menghapus user ini? Tindakan ini tidak dapat dibatalkan.
          </p>
        </ModalBase>
      )}
    </div>
  );
}
