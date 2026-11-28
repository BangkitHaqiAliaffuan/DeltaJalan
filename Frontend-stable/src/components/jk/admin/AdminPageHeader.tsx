import { useLocation } from "@tanstack/react-router";
import type { ReactNode } from "react";
import { getAdminPageTitle } from "./adminNav";

/**
 * Header halaman admin.
 *
 * Judul diambil otomatis dari `PAGE_TITLES` supaya tidak dobel dengan app bar.
 * Aturan tampil:
 * - mobile (<768px): judul hanya di app bar (`AdminLayout`), halaman ini
 *   menampilkan deskripsi + aksi;
 * - desktop (>=768px): judul 24px tampil di sini, app bar menampilkan
 *   breadcrumb.
 */
export function AdminPageHeader({
  description,
  actions,
}: {
  description?: string;
  actions?: ReactNode;
}) {
  const { pathname } = useLocation();
  const title = getAdminPageTitle(pathname);

  return (
    <div className="mb-6 flex flex-wrap items-start justify-between gap-3">
      <div className="min-w-0">
        <h1 className="hidden md:block text-headline-md font-headline-md font-bold text-[#0F172A]">
          {title}
        </h1>
        {description && (
          <p className="mt-1 text-body-sm font-body-sm text-[#64748B]">{description}</p>
        )}
      </div>
      {actions && <div className="flex shrink-0 flex-wrap items-center gap-2">{actions}</div>}
    </div>
  );
}
