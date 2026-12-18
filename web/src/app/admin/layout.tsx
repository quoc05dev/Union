"use client";

import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { useEffect, type ReactNode } from "react";
import { Ban, Compass, FileClock, Flag, LayoutDashboard, LogOut, ScrollText, ShieldCheck, Users } from "lucide-react";
import { api } from "@/lib/api/client";
import { can, useMyPermissions } from "@/components/admin-kit";
import { useAuth } from "@/stores/auth";

type Item = [string, string, typeof Flag, (me: ReturnType<typeof useMyPermissions>["data"]) => boolean];

const ITEMS: Item[] = [
  ["/admin", "Tổng quan", LayoutDashboard, (me) => !!me && me.role !== "USER"],
  ["/admin/reports", "Reports", Flag, (me) => can(me, "REPORT_HANDLE")],
  ["/admin/posts", "Bài chờ duyệt", FileClock, (me) => can(me, "POST_REVIEW") || can(me, "CONTENT_HIDE")],
  ["/admin/users", "Người dùng", Users, (me) => can(me, "USER_SUSPEND") || can(me, "PHOTO_REMOVE")],
  ["/admin/moderators", "Quản trị viên", ShieldCheck, (me) => me?.role === "ADMIN"],
  ["/admin/bans", "Danh sách cấm", Ban, (me) => me?.role === "ADMIN"],
  ["/admin/audit-logs", "Nhật ký", ScrollText, (me) => !!me && me.role !== "USER"],
];

export default function AdminLayout({ children }: { children: ReactNode }) {
  const router = useRouter();
  const pathname = usePathname();
  const { user, hydrated, logout } = useAuth();
  const me = useMyPermissions();

  useEffect(() => {
    if (hydrated && !user) router.replace("/loginadmin");
  }, [user, hydrated, router]);

  async function doLogout() {
    await api("/auth/logout", "POST", {}).catch(() => {});
    logout();
    router.push("/login");
  }

  if (!hydrated) return <p className="empty" style={{ padding: 24 }}>Đang kiểm tra quyền…</p>;
  if (!user) return null;

  const visible = ITEMS.filter(([, , , allowed]) => allowed(me.data));

  return (
    <div className="app-shell">
      <aside className="sidebar">
        <Link href="/admin" className="brand"><span className="brand-mark">u</span><span>union admin</span></Link>
        <nav className="main-nav" aria-label="Điều hướng quản trị">
          <p className="nav-label">QUẢN TRỊ</p>
          {visible.map(([href, label, Icon]) => (
            <Link key={href} href={href} className={pathname === href ? "nav-item active" : "nav-item"}>
              <Icon size={19} /><span>{label}</span>
            </Link>
          ))}
          <p className="nav-label space-top">ỨNG DỤNG</p>
          <Link href="/pulse" className="nav-item"><Compass size={19} /><span>Về app</span></Link>
        </nav>
        <button className="settings-link" onClick={doLogout}>Đăng xuất</button>
      </aside>
      <div className="content-area">{children}</div>
      <nav className="bottom-nav">
        {visible.slice(0, 4).map(([href, label, Icon]) => (
          <Link key={href} href={href} className={pathname === href ? "active" : ""}>
            <Icon size={20} /><span>{label}</span>
          </Link>
        ))}
        <button onClick={doLogout}><LogOut size={20} /><span>Thoát</span></button>
      </nav>
    </div>
  );
}
