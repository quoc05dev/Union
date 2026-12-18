"use client";

import { useQuery } from "@tanstack/react-query";
import Link from "next/link";
import { api } from "@/lib/api/client";
import { AdminGate, TableStates } from "@/components/admin-kit";

type Stats = {
  openReports: number | null;
  pendingPosts: number | null;
  hiddenPosts: number | null;
  pendingDeletionCount?: number;
  pendingDeletion?: { id: string; deletion_requested_at: string; daysLeft: number }[];
};

export default function AdminHome() {
  return (
    <AdminGate>
      <Overview />
    </AdminGate>
  );
}

function Overview() {
  const stats = useQuery({ queryKey: ["admin-stats"], queryFn: () => api<Stats>("/admin/stats") });
  const cards = [
    stats.data?.openReports != null && ["/admin/reports", "Report đang mở", stats.data.openReports],
    stats.data?.pendingPosts != null && ["/admin/posts", "Bài chờ duyệt", stats.data.pendingPosts],
    stats.data?.hiddenPosts != null && ["/admin/posts?status=HIDDEN", "Bài bị ẩn", stats.data.hiddenPosts],
    stats.data?.pendingDeletionCount != null && ["/admin/users", "Tài khoản chờ xóa", stats.data.pendingDeletionCount],
  ].filter(Boolean) as [string, string, number][];

  return (
    <div className="page">
      <h1>Tổng quan quản trị</h1>
      <p className="subheading">Số liệu hiển thị theo quyền được giao của bạn.</p>
      <TableStates query={{ ...stats, data: stats.data ? [stats.data] : undefined }} empty="Chưa có số liệu.">
        <div className="stat-grid">
          {cards.map(([href, label, value]) => (
            <Link key={href} href={href} className="stat-card">
              <strong>{value}</strong>
              <span>{label}</span>
            </Link>
          ))}
        </div>
      </TableStates>
      {stats.data?.pendingDeletion && stats.data.pendingDeletion.length > 0 && (
        <>
          <h3 className="section-title">Tài khoản PENDING_DELETION (tối đa 7 ngày)</h3>
          <ul className="plain-list">
            {stats.data.pendingDeletion.map((p) => (
              <li key={p.id} className={p.daysLeft <= 2 ? "urgent" : ""}>
                {p.id.slice(0, 8)}… · yêu cầu {new Date(p.deletion_requested_at).toLocaleString("vi-VN")} · còn ~{p.daysLeft} ngày
              </li>
            ))}
          </ul>
        </>
      )}
    </div>
  );
}
