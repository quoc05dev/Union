"use client";

import { useQuery, useQueryClient } from "@tanstack/react-query";
import Link from "next/link";
import { api } from "@/lib/api/client";
import { labelOf } from "@/lib/notification-labels";

type Notification = { id: number; type: string; payload: Record<string, unknown>; read_at: string | null; created_at: string };

export default function NotificationsPage() {
  const qc = useQueryClient();
  const list = useQuery({ queryKey: ["notifications-page"], queryFn: () => api<Notification[]>("/notifications") });

  async function readAll() {
    await api("/notifications/read-all", "POST").catch(() => {});
    qc.invalidateQueries({ queryKey: ["notifications-page"] });
  }

  return (
    <div className="page">
      <div className="page-heading">
        <div><p className="eyebrow">CẬP NHẬT</p><h1>Thông báo</h1></div>
        <button className="ghost-btn" onClick={readAll}>Đánh dấu đã đọc</button>
      </div>
      {list.isLoading && <p className="empty">Đang tải…</p>}
      {list.isError && (
        <div><p className="form-error">Không tải được thông báo.</p>
          <button className="ghost-btn" onClick={() => list.refetch()}>Thử lại</button></div>
      )}
      {list.data?.length === 0 && <p className="empty">Chưa có thông báo.</p>}
      {list.data?.map((n) => (
        <div key={n.id} className={n.read_at ? "match-row" : "match-row unread-row"}>
          <div className="person-info">
            <strong>{labelOf(n.type)}</strong>
            <span>{new Date(n.created_at).toLocaleString("vi-VN")}</span>
          </div>
          {n.type === "NEW_MESSAGE" && typeof n.payload.conversationId === "string" && (
            <Link className="follow-button" href={`/chats/${n.payload.conversationId}`}>Mở</Link>
          )}
          {n.type === "ITS_ME" && typeof n.payload.postId === "string" && (
            <Link className="follow-button" href={`/pulse?approve=${n.payload.claimId}&post=${n.payload.postId}`}>Duyệt</Link>
          )}
        </div>
      ))}
    </div>
  );
}
