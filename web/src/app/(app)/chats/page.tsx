"use client";

import { useQuery } from "@tanstack/react-query";
import Link from "next/link";
import { api } from "@/lib/api/client";

type Conversation = {
  id: string; last_message_at: string | null; unread: number;
  other: { user_id: string; display_name: string; blind_mode: boolean }[];
  lastMessage: { content: string; type: string; created_at: string }[];
};

export default function ChatsPage() {
  const chats = useQuery({
    queryKey: ["conversations"],
    queryFn: () => api<Conversation[]>("/conversations"),
    refetchInterval: 15_000,
  });

  return (
    <div className="page">
      <div className="page-heading">
        <div><p className="eyebrow">TRÒ CHUYỆN</p><h1>Tin nhắn</h1>
          <p className="subheading">Chỉ chat với người đã match — an toàn, riêng tư.</p></div>
      </div>
      {chats.isLoading && <p className="empty">Đang tải…</p>}
      {chats.data?.length === 0 && <p className="empty">Chưa có hội thoại — vào Connect hoặc Crush để match nhé.</p>}
      {chats.data?.map((c) => (
        <Link key={c.id} href={`/chats/${c.id}`} className="chat-row">
          <div className="avatar avatar-coral">{(c.other[0]?.display_name ?? "?").slice(0, 2).toUpperCase()}</div>
          <div className="person-info">
            <strong>{c.other[0]?.display_name ?? "Người dùng"}</strong>
            <span>{c.lastMessage[0]?.content?.slice(0, 60) ?? "Hai bạn đã match — gửi lời chào!"}</span>
          </div>
          {c.unread > 0 && <b className="nav-count">{c.unread}</b>}
        </Link>
      ))}
    </div>
  );
}
