"use client";

import { useQuery, useQueryClient } from "@tanstack/react-query";
import Link from "next/link";
import { use, useEffect, useRef, useState } from "react";
import { api } from "@/lib/api/client";
import { subscribeWs, sendChat } from "@/lib/ws/client";
import { BlockButton, ReportButton } from "@/components/safety";
import { useAuth } from "@/stores/auth";

type Message = { id: number; sender_id: string | null; type: string; content: string; created_at: string };
type Match = { id: string; conversationId: string; is_blind: boolean; revealed_at: string | null; other?: { user_id: string } };

export default function ChatRoom({ params }: { params: Promise<{ id: string }> }) {
  const { id } = use(params);
  const user = useAuth((s) => s.user);
  const qc = useQueryClient();
  const [text, setText] = useState("");
  const [live, setLive] = useState<Message[]>([]);
  const bottom = useRef<HTMLDivElement>(null);

  const messages = useQuery({
    queryKey: ["messages", id],
    queryFn: () => api<Message[]>(`/conversations/${id}/messages?limit=50`),
  });
  const matches = useQuery({ queryKey: ["matches"], queryFn: () => api<Match[]>("/matches") });
  const match = matches.data?.find((m) => m.conversationId === id);

  useEffect(() => {
    return subscribeWs({
      onMessage: (m) => {
        const msg = m as Message & { conversationId: string };
        if (msg.conversationId === id) {
          setLive((prev) => [...prev, msg]);
          void api(`/conversations/${id}/read`, "POST", { lastMessageId: msg.id }).catch(() => {});
        }
        qc.invalidateQueries({ queryKey: ["conversations"] });
      },
      onAck: () => qc.invalidateQueries({ queryKey: ["messages", id] }),
    });
  }, [id, qc]);

  useEffect(() => {
    bottom.current?.scrollIntoView({ behavior: "smooth" });
  }, [messages.data, live]);

  useEffect(() => {
    const last = messages.data?.[messages.data.length - 1];
    if (last) void api(`/conversations/${id}/read`, "POST", { lastMessageId: last.id }).catch(() => {});
  }, [messages.data, id]);

  const all = [...(messages.data ?? []), ...live.filter((l) => !messages.data?.some((m) => m.id === l.id))];

  function submit() {
    if (!text.trim()) return;
    sendChat(id, text.trim());
    setText("");
  }

  return (
    <div className="page chat-page">
      <div className="chat-header">
        <Link href="/chats" className="ghost-btn">←</Link>
        <strong>Phòng chat</strong>
        {match?.is_blind && !match.revealed_at && (
          <button className="follow-button" onClick={async () => {
            await api(`/matches/${match.id}/reveal`, "POST").catch(() => {});
            qc.invalidateQueries({ queryKey: ["matches"] });
          }}>🔓 Mở ảnh</button>
        )}
        {match?.is_blind && match.revealed_at && <span className="chip">Đã mở ảnh</span>}
        {match?.other?.user_id && (
          <span className="admin-actions" style={{ marginLeft: "auto" }}>
            <Link href={`/users/${match.other.user_id}`} className="ghost-btn">Hồ sơ</Link>
            <BlockButton userId={match.other.user_id} onChange={() => qc.invalidateQueries({ queryKey: ["matches"] })} />
          </span>
        )}
      </div>
      {match?.is_blind && !match.revealed_at && (
        <p className="blind-note">Blind Chat: mỗi người gửi ≥ 10 tin hoặc cả hai cùng bấm mở ảnh để mở khóa.</p>
      )}
      <div className="messages">
        {all.map((m) => (
          m.type === "SYSTEM" ? (
            <div key={m.id} className="msg system">{m.content}</div>
          ) : m.sender_id === user?.id ? (
            <div key={m.id} className="msg mine">{m.content}</div>
          ) : (
            <div key={m.id} className="msg-row">
              <div className="msg">{m.content}</div>
              <ReportButton targetType="MESSAGE" targetId={String(m.id)} />
            </div>
          )
        ))}
        <div ref={bottom} />
      </div>
      <div className="chat-input">
        <input value={text} onChange={(e) => setText(e.target.value)} placeholder="Nhập tin nhắn…"
          onKeyDown={(e) => e.key === "Enter" && submit()} maxLength={2000} />
        <button className="create-button" onClick={submit}>Gửi</button>
      </div>
    </div>
  );
}
