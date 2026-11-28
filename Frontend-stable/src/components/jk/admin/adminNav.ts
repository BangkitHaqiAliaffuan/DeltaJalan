/**
 * Konfigurasi navigasi panel admin.
 *
 * Dipindah dari `AdminLayout.tsx` agar judul halaman bisa dipakai bersama oleh
 * app bar (mobile) dan `AdminPageHeader` (desktop) tanpa duplikasi string.
 */

/** Judul halaman per rute admin. */
export const PAGE_TITLES: Record<string, string> = {
  "/admin/dashboard": "Dashboard",
  "/admin/users": "Manajemen User",
  "/admin/teams": "Tim Satgas",
  "/admin/reports": "Semua Laporan",
  "/admin/pci": "PCI Dashboard",
  "/admin/export": "Export Laporan",
  "/admin/activity": "Aktivitas Sistem",
  "/admin/config": "Pengaturan Sistem",
};

/** Rute tak dikenal (mis. sub-halaman baru) tetap menampilkan "Admin". */
export function getAdminPageTitle(pathname: string): string {
  return PAGE_TITLES[pathname] ?? "Admin";
}

export interface AdminMenuItem {
  icon: string;
  label: string;
  to: string;
}

export interface AdminMenuGroup {
  section: string;
  items: AdminMenuItem[];
}

export const ADMIN_MENU: AdminMenuGroup[] = [
  {
    section: "Manajemen",
    items: [
      { icon: "dashboard", label: "Dashboard", to: "/admin/dashboard" },
      { icon: "people", label: "User", to: "/admin/users" },
      { icon: "groups", label: "Tim Satgas", to: "/admin/teams" },
      { icon: "description", label: "Laporan", to: "/admin/reports" },
    ],
  },
  {
    section: "Pemantauan",
    items: [{ icon: "road", label: "PCI", to: "/admin/pci" }],
  },
  {
    section: "Sistem",
    items: [
      { icon: "file_download", label: "Export", to: "/admin/export" },
      { icon: "history", label: "Aktivitas", to: "/admin/activity" },
      { icon: "settings", label: "Pengaturan", to: "/admin/config" },
    ],
  },
];
