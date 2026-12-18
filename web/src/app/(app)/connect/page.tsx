"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import Link from "next/link";
import { useState } from "react";
import { Heart, ShieldCheck, X } from "lucide-react";
import { api, ApiError } from "@/lib/api/client";

type Card = {
  user_id: string; display_name: string; age: number; gender: string; bio: string | null;
  is_verified: boolean; blind_mode: boolean; campus_name: string | null; faculty_name: string | null;
  cohort: string | null; photos: { id: string; url: string }[]; interests: { id: number; name: string }[];
};
type Match = {
  id: string; mode: string; is_blind: boolean; revealed_at: string | null; conversationId: string;
  other: Card;
};

const MODES = [["DATE", "💘 Date"], ["BFF", "🤝 BFF"], ["STUDY", "📚 Study"]] as const;

export default function ConnectPage() {
  const qc = useQueryClient();
  const [mode, setMode] = useState<string>("DATE");
  const [index, setIndex] = useState(0);
  const [matchInfo, setMatchInfo] = useState<{ matchId: string; conversationId: string } | null>(null);
  const [error, setError] = useState("");

  const feed = useQuery({
    queryKey: ["feed", mode],
    queryFn: () => api<Card[]>(`/connect/feed?mode=${mode}`),
  });
  const matches = useQuery({ queryKey: ["matches"], queryFn: () => api<Match[]>("/matches") });

  const swipe = useMutation({
    mutationFn: (vars: { targetId: string; direction: string }) =>
      api<{ matched: boolean; matchId?: string; conversationId?: string }>("/connect/swipes", "POST", { ...vars, mode }),
    onSuccess: (data) => {
      if (data.matched && data.matchId && data.conversationId) {
        setMatchInfo({ matchId: data.matchId, conversationId: data.conversationId });
        qc.invalidateQueries({ queryKey: ["matches"] });
      }
      setIndex((i) => i + 1);
      qc.invalidateQueries({ queryKey: ["feed", mode] });
    },
    onError: (e) => setError(e instanceof ApiError ? e.message : "Không quẹt được"),
  });

  const card = feed.data?.[index];

  return (
    <div className="page">
      <div className="page-heading">
        <div><p className="eyebrow">KẾT NỐI</p><h1>Connect</h1>
          <p className="subheading">Quẹt để kết nối — chỉ người cùng trường, đúng chế độ bạn chọn.</p></div>
      </div>
      <div className="tabs">
        {MODES.map(([m, label]) => (
          <button key={m} className={mode === m ? "tab active" : "tab"} onClick={() => { setMode(m); setIndex(0); }}>{label}</button>
        ))}
      </div>
      {error && <p className="form-error">{error}</p>}

      {feed.isLoading && <p className="empty">Đang tìm người phù hợp…</p>}
      {!feed.isLoading && !card && <p className="empty">Hết ứng viên hôm nay — thử chế độ khác hoặc quay lại sau nhé.</p>}

      {card && (
        <div className="swipe-card">
          {card.photos[0] && <img src={card.photos[0].url} alt={card.display_name} className="swipe-photo" />}
          <div className="swipe-info">
            <h2>{card.display_name}, {card.age} {card.is_verified && <ShieldCheck size={16} className="verified" />}</h2>
            <p>{card.campus_name ?? "UNETI"}{card.faculty_name ? ` · ${card.faculty_name}` : ""}{card.cohort ? ` · ${card.cohort}` : ""}</p>
            {card.bio && <p className="post-body">{card.bio}</p>}
            <div className="chips">{card.interests.map((i) => <span key={i.id} className="chip">{i.name}</span>)}</div>
            {card.blind_mode && <p className="blind-note">🔒 Blind Chat — ảnh sẽ rõ khi cả hai mở khóa</p>}
          </div>
          <div className="swipe-actions">
            <button className="swipe-btn pass" disabled={swipe.isPending} onClick={() => swipe.mutate({ targetId: card.user_id, direction: "PASS" })}><X size={22} /></button>
            <button className="swipe-btn like" disabled={swipe.isPending} onClick={() => swipe.mutate({ targetId: card.user_id, direction: "LIKE" })}><Heart size={22} /></button>
            <button className="swipe-btn super" disabled={swipe.isPending} onClick={() => swipe.mutate({ targetId: card.user_id, direction: "SUPER" })}>⭐</button>
          </div>
        </div>
      )}

      {matchInfo && (
        <div className="modal-backdrop" onClick={() => setMatchInfo(null)}>
          <div className="modal" onClick={(e) => e.stopPropagation()}>
            <h2>🎉 Hai bạn đã match!</h2>
            <p>Gửi lời chào đầu tiên để mở khóa câu chuyện.</p>
            <Link className="create-button full" href={`/chats/${matchInfo.conversationId}`}>Nhắn tin ngay</Link>
            <button className="ghost-btn" onClick={() => setMatchInfo(null)}>Tiếp tục quẹt</button>
          </div>
        </div>
      )}

      <h3 className="section-title">Match của bạn</h3>
      {matches.data?.length === 0 && <p className="empty">Chưa có match nào.</p>}
      <div className="match-list">
        {matches.data?.map((m) => (
          <div key={m.id} className="match-row">
            {m.other.photos[0] && <img src={m.other.photos[0].url} alt="" className="avatar" />}
            <div className="person-info">
              <strong>{m.other.display_name}</strong>
              <span>{m.mode}{m.is_blind ? (m.revealed_at ? " · đã mở ảnh" : " · Blind") : ""}</span>
            </div>
            {m.is_blind && !m.revealed_at && (
              <RevealButton matchId={m.id} />
            )}
            <Link className="follow-button" href={`/chats/${m.conversationId}`}>💬</Link>
            <button className="follow-button" title="Unmatch" onClick={async () => {
              await api(`/matches/${m.id}`, "DELETE").catch(() => {});
              qc.invalidateQueries({ queryKey: ["matches"] });
            }}>✕</button>
          </div>
        ))}
      </div>
    </div>
  );
}

function RevealButton({ matchId }: { matchId: string }) {
  const qc = useQueryClient();
  const [msg, setMsg] = useState("");
  return (
    <button className="follow-button" title="Mở ảnh" onClick={async () => {
      const r = await api<{ revealed: boolean }>(`/matches/${matchId}/reveal`, "POST").catch(() => null);
      setMsg(r?.revealed ? "Đã mở!" : "Chờ người kia");
      qc.invalidateQueries({ queryKey: ["matches"] });
    }}>{msg || "🔓"}</button>
  );
}
