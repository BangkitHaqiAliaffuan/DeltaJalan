/**
 * Footer jumlah hasil + navigasi halaman.
 *
 * Aturan:
 * - `total === 0` → tidak dirender;
 * - `lastPage <= 1` → hanya teks jumlah, tanpa tombol mati "1 / 1";
 * - `lastPage > 1` → teks + tombol Sebelumnya/Selanjutnya.
 */
export interface TablePaginationProps {
  page: number;
  lastPage: number;
  total: number;
  from: number;
  to: number;
  onPageChange: (page: number) => void;
  /** "laporan" | "pengguna" | "aktivitas" */
  itemLabel: string;
}

export function TablePagination({
  page,
  lastPage,
  total,
  from,
  to,
  onPageChange,
  itemLabel,
}: TablePaginationProps) {
  if (total <= 0) return null;

  const buttonClass =
    "min-h-10 rounded-lg border border-[#E2E8F0] px-3 text-label-sm font-label-sm text-[#475569] transition-colors hover:bg-[#F8FAFC] disabled:cursor-not-allowed disabled:opacity-30";

  return (
    <div className="flex flex-wrap items-center justify-between gap-3 px-4 py-3">
      <p className="text-label-sm font-label-sm text-[#64748B]" aria-live="polite">
        Menampilkan {from}–{to} dari {total} {itemLabel}
      </p>
      {lastPage > 1 && (
        <div className="flex items-center gap-2">
          <button
            type="button"
            disabled={page <= 1}
            onClick={() => onPageChange(page - 1)}
            aria-label="Halaman sebelumnya"
            className={buttonClass}
          >
            Sebelumnya
          </button>
          <span className="text-label-sm font-label-sm text-[#64748B]">
            {page} / {lastPage}
          </span>
          <button
            type="button"
            disabled={page >= lastPage}
            onClick={() => onPageChange(page + 1)}
            aria-label="Halaman berikutnya"
            className={buttonClass}
          >
            Selanjutnya
          </button>
        </div>
      )}
    </div>
  );
}
