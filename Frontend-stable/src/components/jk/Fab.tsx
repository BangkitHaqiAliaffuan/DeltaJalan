import { Link } from "@tanstack/react-router";
import { Icon } from "./Icon";
import { useAuth } from "@/lib/AuthContext";
import { isNativePlatform } from "@/hooks/useLocationFromPhoto";

export default function Fab() {
  const { user } = useAuth();

  if (!user) return null;

  const isWarga = user.role === "warga";

  // Tombol tambah laporan hanya untuk warga: laporan kerusakan tidak lagi
  // dibuat petugas (temuan petugas dicatat lewat inspeksi).
  if (!isWarga) return null;
  if (!isNativePlatform()) return null;

  const to = "/warga/lapor";

  return (
    <Link
      to={to}
      className="fixed bottom-24 right-4 z-50 w-14 h-14 rounded-full flex items-center justify-center shadow-xl shadow-primary/30 transition-all active:scale-90 hover:scale-105 hover:bg-[#173bab] bg-primary"
    >
      <Icon name="add" className="!text-[28px] font-bold text-white" />
    </Link>
  );
}
