import { EmptyState } from "@/components/jk/EmptyState";
import { SkeletonTableRow } from "@/components/jk/Skeleton";

/** Baris skeleton tabel; header tabel tetap terlihat agar tidak ada layout shift. */
export function TableSkeletonRows({ cols, rows = 5 }: { cols: number; rows?: number }) {
  return (
    <>
      {Array.from({ length: rows }).map((_, index) => (
        <SkeletonTableRow key={index} cols={cols} />
      ))}
    </>
  );
}

/** Baris kosong di dalam <tbody>, memakai EmptyState bersama. */
export function TableEmptyRow({
  colSpan,
  icon = "inbox",
  title,
  description,
  action,
}: {
  colSpan: number;
  icon?: string;
  title: string;
  description?: string;
  action?: { label: string; onClick?: () => void; href?: string };
}) {
  return (
    <tr>
      <td colSpan={colSpan} className="p-0">
        <EmptyState compact icon={icon} title={title} description={description} action={action} />
      </td>
    </tr>
  );
}

/** Baris galat di dalam <tbody> dengan tombol coba lagi. */
export function TableErrorRow({
  colSpan,
  onRetry,
  title = "Gagal memuat data",
  description = "Periksa koneksi Anda, lalu coba lagi.",
}: {
  colSpan: number;
  onRetry: () => void;
  title?: string;
  description?: string;
}) {
  return (
    <tr>
      <td colSpan={colSpan} className="p-0">
        <EmptyState
          compact
          icon="cloud_off"
          title={title}
          description={description}
          action={{ label: "Coba Lagi", onClick: onRetry }}
        />
      </td>
    </tr>
  );
}
