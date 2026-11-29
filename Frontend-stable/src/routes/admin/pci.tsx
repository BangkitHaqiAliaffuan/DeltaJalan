import { createFileRoute, Link } from "@tanstack/react-router";
import { Icon } from "@/components/jk/Icon";
import { AdminLayout } from "@/components/jk/AdminLayout";
import { AdminPageHeader } from "@/components/jk/admin/AdminPageHeader";
import { TableShell } from "@/components/jk/admin/TableShell";
import { TableEmptyRow, TableErrorRow, TableSkeletonRows } from "@/components/jk/admin/TableStates";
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
import { useState, useEffect } from "react";
import { useQuery } from "@tanstack/react-query";
import { PciCard } from "@/components/jk/PciCard";
import { pciColor, pciConditionLabel } from "@/lib/pci";
import { usePciOverview } from "@/hooks/useReportQueries";
import { apiFetch } from "@/lib/api";
import { formatDate } from "@/lib/format";

export const Route = createFileRoute("/admin/pci")({
  component: RouteComponent,
  beforeLoad: requireAdmin,
  ssr: false,
  head: () => ({ meta: [{ title: "PCI Dashboard — DeltaJalan" }] }),
});

interface KritisReport {
  id: string;
  report_code: string;
  road_name: string;
  district: string;
  latitude: string;
  longitude: string;
  pci_score: number;
  overall_severity: string;
  status: string;
  created_at: string;
  source: string;
}

function RouteComponent() {
  return (
    <AdminLayout>
      <AdminPciDashboard />
    </AdminLayout>
  );
}

function AdminPciDashboard() {
  const token = getToken() ?? "";
  const [isClient, setIsClient] = useState(false);
  useEffect(() => {
    setIsClient(true);
  }, []);

  // Sama seperti dashboard admin: satu hook, satu queryKey, satu bentuk data.
  // Dulu halaman ini menyimpan respons mentah `{success,data}` di kunci yang
  // sama dengan dashboard (`{districts,kabupaten}`), sehingga cache saling
  // menimpa dan tabel/kartu PCI tampil kosong.
  const overviewQuery = usePciOverview(token);

  const kritisQuery = useQuery({
    queryKey: ["admin-pci-kritis"],
    queryFn: () =>
      apiFetch("/api/pci/kritis?limit=50", {
        headers: { Authorization: `Bearer ${token}` },
      }).then((r) => r.json()),
    refetchInterval: 120_000,
  });

  const overviewData = overviewQuery.data;
  const kritisData = kritisQuery.data?.data as KritisReport[] | undefined;
  const kab = overviewData?.kabupaten ?? null;
  const districts = overviewData?.districts ?? [];

  const isLoading = overviewQuery.isPending || kritisQuery.isPending;

  return (
    <div>
      <AdminPageHeader description="Indeks Kondisi Jalan (Pavement Condition Index) Kab. Sidoarjo" />

      {isLoading ? (
        <div className="grid grid-cols-1 md:grid-cols-2 gap-4 mb-6">
          {[1, 2].map((i) => (
            <div key={i} className="bg-white border border-[#E2E8F0] rounded-xl p-4">
              <div className="h-4 w-24 bg-[#E2E8F0] rounded animate-pulse mb-2" />
              <div className="h-8 w-20 bg-[#E2E8F0] rounded animate-pulse" />
            </div>
          ))}
        </div>
      ) : kab && kab.total_laporan > 0 ? (
        <div className="grid grid-cols-1 md:grid-cols-2 gap-4 mb-6">
          <PciCard score={Number(kab.avg_pci ?? 0)} />
          <div className="bg-white border border-[#E2E8F0] rounded-xl p-4 flex flex-col justify-center gap-2">
            <div className="flex items-center gap-3">
              <div className="w-10 h-10 rounded-full bg-red-50 flex items-center justify-center">
                <Icon name="warning" className="!text-[20px] text-red-600" />
              </div>
              <div>
                <p className="text-label-sm font-label-sm text-[#64748B]">
                  Laporan Kritis (PCI &le; 40)
                </p>
                <p className="text-headline-md font-headline-md font-bold text-[#E11D48]">
                  {(kab.kritis ?? 0).toLocaleString()}
                </p>
              </div>
            </div>
            <div className="flex items-center gap-3 mt-2">
              <div className="w-10 h-10 rounded-full bg-blue-50 flex items-center justify-center">
                <Icon name="description" className="!text-[20px] text-[#1A4F8A]" />
              </div>
              <div>
                <p className="text-label-sm font-label-sm text-[#64748B]">
                  Total Laporan dengan PCI
                </p>
                <p className="text-headline-md font-headline-md font-bold text-[#0F172A]">
                  {kab.total_laporan.toLocaleString()}
                </p>
              </div>
            </div>
          </div>
        </div>
      ) : (
        <div className="bg-white border border-[#E2E8F0] rounded-xl p-4 mb-6 text-center">
          <p className="text-body-sm font-body-sm font-semibold text-[#475569]">
            {overviewQuery.isError ? "Gagal memuat data PCI" : "Belum ada data PCI"}
          </p>
          <p className="text-label-sm font-label-sm text-[#64748B] mt-1 mb-3">
            {overviewQuery.isError
              ? "Tidak dapat terhubung ke server."
              : "Nilai PCI muncul setelah laporan selesai dianalisis AI."}
          </p>
          <button
            onClick={() => overviewQuery.refetch()}
            className="px-3 py-1.5 bg-[#1e40af] text-white rounded-lg text-label-sm font-label-sm font-semibold"
          >
            Coba Lagi
          </button>
        </div>
      )}

      <div className="mb-6">
        <TableShell
          label="PCI per kecamatan"
          minWidth={640}
          isFetching={overviewQuery.isFetching && !overviewQuery.isPending}
          toolbar={
            <h2 className="text-body-md font-body-md font-bold text-[#0F172A]">Per Kecamatan</h2>
          }
        >
          <thead>
            <tr className={TABLE_HEAD_ROW}>
              <th scope="col" className={TH_LEFT}>
                Kecamatan
              </th>
              <th scope="col" className={`${TH_RIGHT} whitespace-nowrap`}>
                Rata-rata PCI
              </th>
              <th scope="col" className={TH_RIGHT}>
                Min
              </th>
              <th scope="col" className={TH_RIGHT}>
                Max
              </th>
              <th scope="col" className={TH_RIGHT}>
                Total
              </th>
              <th scope="col" className={TH_RIGHT}>
                Kritis
              </th>
            </tr>
          </thead>
          <tbody>
            {overviewQuery.isPending ? (
              <TableSkeletonRows cols={6} rows={5} />
            ) : overviewQuery.isError ? (
              <TableErrorRow colSpan={6} onRetry={() => overviewQuery.refetch()} />
            ) : districts.length === 0 ? (
              <TableEmptyRow
                colSpan={6}
                title="Belum ada data PCI"
                description="Data PCI per kecamatan akan muncul setelah laporan dianalisis."
              />
            ) : (
              districts.map((d) => (
                <tr key={d.district} className={TABLE_ROW}>
                  <td className={`${TD} text-[#0F172A] font-medium`}>{d.district}</td>
                  <td className={`${TD} text-right`}>
                    <span
                      className="text-body-sm font-body-sm font-semibold"
                      style={{ color: pciColor(d.avg_pci) }}
                    >
                      {Number(d.avg_pci).toFixed(1)}
                    </span>
                    <span className="ml-1.5 text-label-sm font-label-sm text-[#64748B]">
                      ({pciConditionLabel(d.avg_pci)})
                    </span>
                  </td>
                  <td className={`${TD} text-right text-[#64748B]`}>
                    {Number(d.min_pci).toFixed(1)}
                  </td>
                  <td className={`${TD} text-right text-[#64748B]`}>
                    {Number(d.max_pci).toFixed(1)}
                  </td>
                  <td className={`${TD} text-right text-[#0F172A]`}>{d.total}</td>
                  <td className={`${TD} text-right`}>
                    <span
                      className={`text-label-sm font-label-sm font-semibold px-2 py-0.5 rounded ${d.kritis > 0 ? "bg-red-50 text-red-700" : "text-[#64748B]"}`}
                    >
                      {d.kritis}
                    </span>
                  </td>
                </tr>
              ))
            )}
          </tbody>
        </TableShell>
      </div>

      <TableShell
        label="Laporan kritis"
        minWidth={820}
        isFetching={kritisQuery.isFetching && !kritisQuery.isPending}
        toolbar={
          <h2 className="text-body-md font-body-md font-bold text-[#0F172A]">
            Laporan Kritis (PCI &le; 40)
          </h2>
        }
      >
        <thead>
          <tr className={TABLE_HEAD_ROW}>
            <th scope="col" className={`${TH_LEFT} whitespace-nowrap`}>
              Kode
            </th>
            <th scope="col" className={TH_LEFT}>
              Ruas Jalan
            </th>
            <th scope="col" className={TH_LEFT}>
              Kecamatan
            </th>
            <th scope="col" className={`${TH_RIGHT} whitespace-nowrap`}>
              PCI
            </th>
            <th scope="col" className={TH_RIGHT}>
              Status
            </th>
            <th scope="col" className={`${TH_RIGHT} whitespace-nowrap`}>
              Tanggal
            </th>
            <th scope="col" className={TH_RIGHT}>
              Aksi
            </th>
          </tr>
        </thead>
        <tbody>
          {kritisQuery.isPending ? (
            <TableSkeletonRows cols={7} rows={5} />
          ) : kritisQuery.isError ? (
            <TableErrorRow colSpan={7} onRetry={() => kritisQuery.refetch()} />
          ) : !kritisData || kritisData.length === 0 ? (
            <TableEmptyRow
              colSpan={7}
              title="Tidak ada laporan kritis"
              description="Semua laporan yang dianalisis memiliki PCI di atas 40."
            />
          ) : (
            kritisData.map((r) => (
              <tr key={r.id} className={TABLE_ROW}>
                <td
                  className={`${TD_NOWRAP} font-id-code text-label-sm font-label-sm font-semibold`}
                >
                  <Link
                    to="/detail-report"
                    search={{ reportId: r.id }}
                    className="text-[#1A4F8A] hover:underline"
                    title={`Buka ${r.report_code}`}
                  >
                    {r.report_code}
                  </Link>
                </td>
                <td className={`${TD} text-[#0F172A]`}>{r.road_name}</td>
                <td className={`${TD} text-[#64748B]`}>{r.district}</td>
                <td className={`${TD} text-right`}>
                  <span
                    className="text-body-sm font-body-sm font-bold"
                    style={{ color: pciColor(r.pci_score) }}
                  >
                    {Number(r.pci_score).toFixed(1)}
                  </span>
                </td>
                <td className={`${TD} text-right`}>{r.status}</td>
                <td className={`${TD_NOWRAP} text-right text-[#64748B]`}>
                  {formatDate(r.created_at, { short: true })}
                </td>
                <td className={`${TD} text-right`}>
                  <Link
                    to="/detail-report"
                    search={{ reportId: r.id }}
                    className="inline-flex min-h-10 items-center gap-1 rounded-lg border border-[#E2E8F0] px-2.5 py-1 text-label-sm font-label-sm font-semibold text-[#1A4F8A] transition-colors hover:bg-[#E8F0FA]"
                  >
                    <Icon name="open_in_new" className="!text-[14px]" />
                    Tinjau Laporan
                  </Link>
                </td>
              </tr>
            ))
          )}
        </tbody>
      </TableShell>
    </div>
  );
}
