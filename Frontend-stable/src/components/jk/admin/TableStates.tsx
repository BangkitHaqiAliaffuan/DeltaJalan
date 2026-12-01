import type { ReactNode } from "react";
import { EmptyState } from "@/components/jk/EmptyState";
import { SkeletonTableRow } from "@/components/jk/Skeleton";

/**
 * Pembungkus isi baris status (kosong/galat) di dalam `<tbody>`.
 *
 * Tabel admin memakai `minWidth` (mis. 820 px) agar kolom tetap terbaca di
 * layar sempit, tetapi baris status ikut melebar selebar tabel. Karena isinya
 * di tengah kotak 820 px — sedangkan yang terlihat hanya ~390 px — teks
 * "Tidak ada laporan kritis" beserta deskripsinya tampak bergeser ke kanan
 * dan terpotong.
 *
 * `sticky left-0` menempelkan baris ke tepi kiri area gulir, dan `w-[100cqw]`
 * (container query dari `TableShell`) membuat lebarnya sama dengan area yang
 * benar-benar terlihat, sehingga judul + deskripsi tetap di tengah layar.
 * Bila peramban tidak mendukung container query, lebar kembali mengikuti sel
 * (perilaku lama) — tidak ada yang rusak.
 */
function TableStatusCell({ colSpan, children }: { colSpan: number; children: ReactNode }) {
  return (
    <tr>
      <td colSpan={colSpan} className="p-0">
        <div className="sticky left-0 w-[100cqw] max-w-full">{children}</div>
      </td>
    </tr>
  );
}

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
    <TableStatusCell colSpan={colSpan}>
      <EmptyState compact icon={icon} title={title} description={description} action={action} />
    </TableStatusCell>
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
    <TableStatusCell colSpan={colSpan}>
      <EmptyState
        compact
        icon="cloud_off"
        title={title}
        description={description}
        action={{ label: "Coba Lagi", onClick: onRetry }}
      />
    </TableStatusCell>
  );
}
