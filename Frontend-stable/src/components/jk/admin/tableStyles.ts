/**
 * Kelas tabel bersama untuk seluruh panel admin.
 *
 * Disimpan di file `.ts` (bukan komponen) agar bisa diimpor tanpa membuat
 * komponen baru. Tailwind tetap memindai file ini karena `styles.css` memakai
 * `@source "../src"`.
 */

export const TH_BASE =
  "py-3 px-4 font-semibold text-[#475569] uppercase text-label-sm tracking-wider";

export const TH_LEFT = `text-left ${TH_BASE}`;
export const TH_RIGHT = `text-right ${TH_BASE}`;
export const TH_CENTER = `text-center ${TH_BASE}`;

export const TD = "py-3 px-4 align-middle";
export const TD_NOWRAP = `${TD} whitespace-nowrap`;

export const TABLE_HEAD_ROW = "border-b border-[#E2E8F0] bg-[#F1F5F9]";
export const TABLE_ROW = "border-b border-[#E2E8F0] last:border-0 hover:bg-[#F8FAFC]";
