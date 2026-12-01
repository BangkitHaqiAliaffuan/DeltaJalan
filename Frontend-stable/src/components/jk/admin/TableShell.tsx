import { useCallback, useEffect, useRef, useState, type ReactNode } from "react";

export interface TableShellProps {
  /** aria-label untuk <table>. */
  label: string;
  toolbar?: ReactNode;
  footer?: ReactNode;
  /** true saat refetch/filter berubah; menampilkan indikator halus. */
  isFetching?: boolean;
  /** Lebar minimum tabel (px) agar kolom tidak memipih di mobile. */
  minWidth?: number;
  /** Tanpa kartu pembungkus (dipakai di dalam kartu yang sudah ada). */
  bare?: boolean;
  children: ReactNode;
}

/**
 * Kartu tabel admin: toolbar, area scroll horizontal, penanda geser, footer.
 *
 * Penanda gradien hanya muncul bila tabel benar-benar lebih lebar dari
 * container dan belum digeser ke ujung kanan.
 */
export function TableShell({
  label,
  toolbar,
  footer,
  isFetching = false,
  minWidth,
  bare = false,
  children,
}: TableShellProps) {
  const scrollRef = useRef<HTMLDivElement>(null);
  const tableRef = useRef<HTMLTableElement>(null);
  const [canScrollRight, setCanScrollRight] = useState(false);

  const updateHint = useCallback(() => {
    const element = scrollRef.current;
    if (!element) return;
    setCanScrollRight(element.scrollWidth - element.clientWidth - element.scrollLeft > 1);
  }, []);

  useEffect(() => {
    const scrollElement = scrollRef.current;
    const tableElement = tableRef.current;
    if (!scrollElement || !tableElement) return;

    updateHint();
    if (typeof ResizeObserver === "undefined") return;

    const observer = new ResizeObserver(updateHint);
    observer.observe(scrollElement);
    observer.observe(tableElement);
    return () => observer.disconnect();
  }, [updateHint]);

  return (
    <div className={bare ? "" : "rounded-xl border border-[#E2E8F0] bg-white"}>
      {toolbar && <div className="border-b border-[#E2E8F0] p-4">{toolbar}</div>}
      <div className="relative">
        <div
          ref={scrollRef}
          onScroll={updateHint}
          tabIndex={0}
          role="region"
          aria-label={`${label}, dapat digeser`}
          aria-busy={isFetching}
          className="overflow-x-auto focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-inset focus-visible:ring-[#1A4F8A]/30 [container-type:inline-size]"
        >
          <table
            ref={tableRef}
            aria-label={label}
            className={`w-full text-body-sm font-body-sm transition-opacity duration-200 ${
              isFetching ? "opacity-60" : ""
            }`}
            style={minWidth ? { minWidth } : undefined}
          >
            {children}
          </table>
        </div>
        {canScrollRight && (
          <div
            aria-hidden="true"
            className="pointer-events-none absolute inset-y-0 right-0 w-8 bg-gradient-to-l from-white to-transparent"
          />
        )}
      </div>
      {footer && <div className="border-t border-[#E2E8F0]">{footer}</div>}
    </div>
  );
}
