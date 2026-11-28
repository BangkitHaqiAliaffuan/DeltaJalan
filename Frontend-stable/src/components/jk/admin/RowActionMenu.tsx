import {
  useCallback,
  useEffect,
  useId,
  useLayoutEffect,
  useRef,
  useState,
  type KeyboardEvent,
} from "react";
import { useLocation } from "@tanstack/react-router";
import { Icon } from "@/components/jk/Icon";
import { Portal } from "@/components/jk/Portal";

export type RowActionTone = "default" | "danger";

export interface RowActionItem {
  key: string;
  label: string;
  icon: string;
  tone?: RowActionTone;
  disabled?: boolean;
  /** Tampilkan garis pemisah sebelum item ini. */
  dividerBefore?: boolean;
  onSelect: () => void;
}

export interface RowActionMenuProps {
  /** aria-label tombol trigger, mis. "Aksi laporan LP-2026-001". */
  label: string;
  items: RowActionItem[];
  /** default "end" (rata kanan trigger). */
  align?: "start" | "end";
  /** default 176px. */
  width?: number;
}

const GAP = 4;
const MARGIN = 8;
const ITEM_HEIGHT = 44;

interface MenuPosition {
  left: number;
  top?: number;
  bottom?: number;
  maxHeight: number;
}

/**
 * Menu aksi baris tabel.
 *
 * Dirender lewat `Portal` + `position: fixed` agar tidak terpotong oleh
 * `overflow-x-auto` pada wrapper tabel. Posisi dihitung ulang dari
 * `getBoundingClientRect()` setiap kali dibuka, dengan flip vertikal dan
 * clamp horizontal. Menu ditutup saat scroll, resize, Escape, klik luar,
 * atau perpindahan rute.
 */
export function RowActionMenu({ label, items, align = "end", width = 176 }: RowActionMenuProps) {
  const [open, setOpen] = useState(false);
  const [menuNode, setMenuNode] = useState<HTMLDivElement | null>(null);
  const [position, setPosition] = useState<MenuPosition | null>(null);
  const triggerRef = useRef<HTMLButtonElement>(null);
  const itemRefs = useRef<Array<HTMLButtonElement | null>>([]);
  const menuId = useId();
  const { pathname } = useLocation();

  const close = useCallback((returnFocus = false) => {
    setOpen(false);
    setPosition(null);
    setMenuNode(null);
    if (returnFocus) triggerRef.current?.focus();
  }, []);

  const openMenu = useCallback(() => {
    setPosition(null);
    setOpen(true);
  }, []);

  // Tutup saat rute berubah (mis. setelah memilih "Edit").
  useEffect(() => {
    close();
  }, [pathname, close]);

  // Hitung posisi setelah menu benar-benar ter-mount di portal.
  useLayoutEffect(() => {
    if (!open || !menuNode) return;
    const trigger = triggerRef.current;
    if (!trigger) return;

    const rect = trigger.getBoundingClientRect();
    const menuHeight = menuNode.scrollHeight;
    const spaceBelow = window.innerHeight - rect.bottom - GAP - MARGIN;
    const spaceAbove = rect.top - GAP - MARGIN;
    const placement = menuHeight > spaceBelow && spaceAbove > spaceBelow ? "top" : "bottom";

    let left = align === "end" ? rect.right - width : rect.left;
    left = Math.min(Math.max(MARGIN, left), Math.max(MARGIN, window.innerWidth - width - MARGIN));

    setPosition({
      left,
      maxHeight: Math.max(80, placement === "bottom" ? spaceBelow : spaceAbove),
      ...(placement === "bottom"
        ? { top: rect.bottom + GAP }
        : { bottom: window.innerHeight - rect.top + GAP }),
    });
  }, [open, menuNode, align, width]);

  // Fokus ke item pertama yang aktif setelah posisi siap.
  useEffect(() => {
    if (!open || !position) return;
    const firstEnabled = itemRefs.current.findIndex((node) => node && !node.disabled);
    if (firstEnabled >= 0) itemRefs.current[firstEnabled]?.focus();
  }, [open, position]);

  // Tutup pada klik luar, Escape, scroll, dan resize.
  useEffect(() => {
    if (!open) return;

    function handlePointerDown(event: MouseEvent | TouchEvent) {
      const target = event.target as Node | null;
      if (!target) return;
      if (menuNode?.contains(target) || triggerRef.current?.contains(target)) return;
      close();
    }

    function handleKeyDown(event: globalThis.KeyboardEvent) {
      if (event.key === "Escape") {
        event.stopPropagation();
        close(true);
      }
    }

    function handleViewportChange() {
      close();
    }

    document.addEventListener("mousedown", handlePointerDown);
    document.addEventListener("touchstart", handlePointerDown, { passive: true });
    document.addEventListener("keydown", handleKeyDown);
    window.addEventListener("scroll", handleViewportChange, { capture: true, passive: true });
    window.addEventListener("resize", handleViewportChange);
    return () => {
      document.removeEventListener("mousedown", handlePointerDown);
      document.removeEventListener("touchstart", handlePointerDown);
      document.removeEventListener("keydown", handleKeyDown);
      window.removeEventListener("scroll", handleViewportChange, { capture: true });
      window.removeEventListener("resize", handleViewportChange);
    };
  }, [open, menuNode, close]);

  function handleMenuKeyDown(event: KeyboardEvent<HTMLDivElement>) {
    const nodes = itemRefs.current.filter((node): node is HTMLButtonElement => node !== null);
    if (nodes.length === 0) return;
    const currentIndex = nodes.indexOf(document.activeElement as HTMLButtonElement);

    if (event.key === "ArrowDown" || event.key === "ArrowUp") {
      event.preventDefault();
      const step = event.key === "ArrowDown" ? 1 : -1;
      let nextIndex = currentIndex;
      for (let i = 0; i < nodes.length; i += 1) {
        nextIndex = (nextIndex + step + nodes.length) % nodes.length;
        if (!nodes[nextIndex].disabled) break;
      }
      nodes[nextIndex]?.focus();
    } else if (event.key === "Home") {
      event.preventDefault();
      nodes.find((node) => !node.disabled)?.focus();
    } else if (event.key === "End") {
      event.preventDefault();
      [...nodes]
        .reverse()
        .find((node) => !node.disabled)
        ?.focus();
    } else if (event.key === "Tab") {
      close();
    }
  }

  if (items.length === 0) return null;

  return (
    <>
      <button
        ref={triggerRef}
        type="button"
        onClick={() => (open ? close(true) : openMenu())}
        aria-haspopup="menu"
        aria-expanded={open}
        aria-controls={open ? menuId : undefined}
        aria-label={label}
        className="inline-flex h-10 w-10 items-center justify-center rounded-lg text-[#475569] transition-colors hover:bg-[#F1F5F9] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#1A4F8A] focus-visible:ring-offset-2"
      >
        <Icon name="more_vert" className="!text-[20px]" />
      </button>

      {open && (
        <Portal>
          <div
            ref={setMenuNode}
            id={menuId}
            role="menu"
            aria-label={label}
            onKeyDown={handleMenuKeyDown}
            style={{
              position: "fixed",
              left: position?.left ?? 0,
              top: position?.top,
              bottom: position?.bottom,
              width,
              maxHeight: position?.maxHeight,
              visibility: position ? "visible" : "hidden",
              zIndex: 9999,
            }}
            className="overflow-y-auto rounded-xl border border-[#E2E8F0] bg-white py-1 text-body-sm font-body-sm shadow-xl"
          >
            {items.map((item, index) => (
              <div key={item.key}>
                {item.dividerBefore && <hr className="my-1 border-[#E2E8F0]" />}
                <button
                  ref={(node) => {
                    itemRefs.current[index] = node;
                  }}
                  type="button"
                  role="menuitem"
                  aria-disabled={item.disabled || undefined}
                  disabled={item.disabled}
                  onClick={() => {
                    if (item.disabled) return;
                    close(true);
                    item.onSelect();
                  }}
                  style={{ minHeight: ITEM_HEIGHT }}
                  className={`flex w-full items-center gap-2 px-3 py-2 text-left transition-colors focus:outline-none focus-visible:bg-[#F1F5F9] disabled:cursor-not-allowed disabled:opacity-40 ${
                    item.tone === "danger"
                      ? "text-[#E11D48] hover:bg-[#FFF1F2]"
                      : "text-[#0F172A] hover:bg-[#F8FAFC]"
                  }`}
                >
                  <Icon
                    name={item.icon}
                    className={`!text-[18px] ${item.tone === "danger" ? "" : "text-[#64748B]"}`}
                  />
                  {item.label}
                </button>
              </div>
            ))}
          </div>
        </Portal>
      )}
    </>
  );
}
