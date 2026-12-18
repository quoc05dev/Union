"use client";

import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { useEffect, useState, type ReactNode } from "react";
import { Bell, Compass, Heart, Home, MessageCircle, ShieldCheck, Users } from "lucide-react";
import { api } from "@/lib/api/client";
import { subscribeWs, disconnectWs } from "@/lib/ws/client";
import { labelOf } from "@/lib/notification-labels";
import { useAuth } from "@/stores/auth";

type Notification = { id: number; type: string; payload: Record<string, unknown>; read_at: string | null; created_at: string };

const NAV = [
  ["/pulse", "Pulse", Home],
  ["/connect", "Connect", Compass],
  ["/crush", "Crush", Heart],
  ["/chats", "Tin nhắn", MessageCircle],
  ["/me", "Passport", Users],
] as const;

export default function AppLayout({ children }: { children: ReactNode }) {
  const router = useRouter();
  const pathname = usePathname();
  const { user, hydrated, logout } = useAuth();
  const [notifications, setNotifications] = useState<Notification[]>([]);
  const [showBell, setShowBell] = useState(false);

  useEffect(() => {
    if (!hydrated) return;
    if (!user) {
      router.replace("/login");
      return;
    }
    if (!user.profileComplete) {
      router.replace("/onboarding");
      return;
    }
    void api<Notification[]>("/notifications").then(setNotifications).catch(() => {});
    const unsub = subscribeWs({
      onEvent: (e) => {
        const n = e as Notification;
        setNotifications((prev) => [n, ...prev].slice(0, 30));
      },
    });
    return () => {
      unsub();
    };
  }, [user, hydrated, router]);

  if (!hydrated || !user || !user.profileComplete) return null;
  const unread = notifications.filter((n) => !n.read_at).length;

  async function openBell() {
    setShowBell((v) => !v);
    if (!showBell) {
      await api("/notifications/read-all", "POST").catch(() => {});
      setNotifications((prev) => prev.map((n) => ({ ...n, read_at: n.read_at ?? new Date().toISOString() })));
    }
  }

  return (
    <div className="app-shell">
      <aside className="sidebar">
        <Link href="/pulse" className="brand"><span className="brand-mark">u</span><span>union</span></Link>
        <nav className="main-nav">
          <p className="nav-label">KHÔNG GIAN CỦA BẠN</p>
          {NAV.map(([href, label, Icon]) => (
            <Link key={href} href={href} className={pathname.startsWith(href) ? "nav-item active" : "nav-item"}>
              <Icon size={19} /><span>{label}</span>
            </Link>
          ))}
          {user.role !== "USER" && (
            <>
              <p className="nav-label space-top">QUẢN TRỊ</p>
              <Link href="/admin" className={pathname.startsWith("/admin") ? "nav-item active" : "nav-item"}>
                <ShieldCheck size={19} /><span>Quản trị</span>
              </Link>
            </>
          )}
        </nav>
        <div className="safety-card">
          <ShieldCheck size={18} />
          <div><strong>Không gian an toàn</strong><span>Block/Report luôn sẵn sàng ở mọi màn hình.</span></div>
        </div>
        <button className="settings-link" onClick={() => { disconnectWs(); void api("/auth/logout", "POST", {}).catch(() => {}); logout(); router.push("/login"); }}>
          Đăng xuất
        </button>
      </aside>

      <div className="content-area">
        <header className="topbar">
          <Link href="/pulse" className="mobile-brand"><span className="brand-mark">u</span>union</Link>
          <div className="top-actions">
            <div className="bell-wrap">
              <button className="icon-button notification" onClick={openBell}>
                <Bell size={19} />{unread > 0 && <i />}
              </button>
              {showBell && (
                <div className="bell-dropdown">
                  {notifications.length === 0 && <p className="empty">Chưa có thông báo.</p>}
                  {notifications.map((n) => (
                    <div key={n.id} className="bell-item">
                      <span>{labelOf(n.type)}</span>
                      {n.type === "ITS_ME" && typeof n.payload.postId === "string" && (
                        <Link href={`/pulse?approve=${n.payload.claimId}&post=${n.payload.postId}`}>Duyệt</Link>
                      )}
                      {n.type === "NEW_MESSAGE" && typeof n.payload.conversationId === "string" && (
                        <Link href={`/chats/${n.payload.conversationId}`}>Mở</Link>
                      )}
                    </div>
                  ))}
                  <Link href="/notifications" className="bell-footer" onClick={() => setShowBell(false)}>
                    Xem tất cả thông báo
                  </Link>
                </div>
              )}
            </div>
            <Link href="/me" className="avatar avatar-sun avatar-small">{user.id.slice(0, 2).toUpperCase()}</Link>
          </div>
        </header>
        {children}
      </div>

      <nav className="bottom-nav">
        {NAV.map(([href, label, Icon]) => (
          <Link key={href} href={href} className={pathname.startsWith(href) ? "active" : ""}>
            <Icon size={20} /><span>{label}</span>
          </Link>
        ))}
      </nav>
    </div>
  );
}

