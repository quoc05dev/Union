"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { api, ApiError } from "@/lib/api/client";

type Person = { user_id: string; display_name: string; cohort: string | null; campus_code: string | null; faculty_name: string | null; avatar: string | null };
type MyCrush = { id: string; status: string; target: { display_name: string }[] };

export default function CrushPage() {
  const qc = useQueryClient();
  const [q, setQ] = useState("");
  const [error, setError] = useState("");
  const [info, setInfo] = useState("");
  const [invite, setInvite] = useState("");

  const hints = useQuery({ queryKey: ["crush-hints"], queryFn: () => api<{ pendingCount: number }>("/crushes/received/hints") });
  const mine = useQuery({ queryKey: ["crush-mine"], queryFn: () => api<MyCrush[]>("/crushes/mine") });
  const search = useQuery({
    queryKey: ["crush-search", q],
    queryFn: () => api<Person[]>(`/crushes/search?q=${encodeURIComponent(q)}`),
    enabled: q.length >= 2,
  });

  const send = useMutation({
    mutationFn: (targetUserId: string) => api<{ matched: boolean }>("/crushes", "POST", { targetUserId }),
    onSuccess: (d) => {
      setInfo(d.matched ? "🎉 Crush của bạn cũng thích bạn! Vào Tin nhắn để xem match." : "Đã gửi crush bí mật — chờ điều bất ngờ lúc 20:00 nhé.");
      setError("");
      qc.invalidateQueries({ queryKey: ["crush-mine"] });
      qc.invalidateQueries({ queryKey: ["crush-hints"] });
    },
    onError: (e) => { setError(e instanceof ApiError ? e.message : "Không gửi được"); setInfo(""); },
  });

  return (
    <div className="page">
      <div className="page-heading">
        <div><p className="eyebrow">BÍ MẬT</p><h1>Secret Crush 💌</h1>
          <p className="subheading">Tối đa 2 lượt/ngày · 3 crush đang chờ. Chỉ lộ khi cả hai cùng chọn.</p></div>
      </div>

      {(hints.data?.pendingCount ?? 0) > 0 && (
        <div className="spotlight"><div><strong>👀 Có {hints.data!.pendingCount} người đang crush bạn</strong>
          <p>Thả crush đúng người để mở match ngay lập tức.</p></div></div>
      )}

      <div className="search-row">
        <input value={q} onChange={(e) => setQ(e.target.value)} placeholder="Tìm theo tên trong trường… (≥ 2 ký tự)" />
        <button className="create-button" onClick={async () => {
          const r = await api<{ url: string }>("/crushes/invite-link");
          setInvite(r.url);
        }}>Link mời bạn bè</button>
      </div>
      {invite && <p className="info-line">Sao chép gửi qua Messenger/Zalo: <code>{invite}</code></p>}
      {error && <p className="form-error">{error}</p>}
      {info && <p className="info-line">{info}</p>}

      {search.data?.map((p) => (
        <div key={p.user_id} className="match-row">
          {p.avatar ? <img src={p.avatar} alt="" className="avatar" /> : <div className="avatar avatar-sun">{p.display_name.slice(0, 2)}</div>}
          <div className="person-info">
            <strong>{p.display_name}</strong>
            <span>{p.campus_code ?? "UNETI"}{p.faculty_name ? ` · ${p.faculty_name}` : ""}{p.cohort ? ` · ${p.cohort}` : ""}</span>
          </div>
          <button className="follow-button" disabled={send.isPending} onClick={() => send.mutate(p.user_id)}>💌</button>
        </div>
      ))}

      <h3 className="section-title">Crush bạn đã gửi</h3>
      {mine.data?.length === 0 && <p className="empty">Chưa có crush nào.</p>}
      {mine.data?.map((c) => (
        <div key={c.id} className="match-row">
          <div className="person-info">
            <strong>{c.target[0]?.display_name ?? "Người dùng"}</strong>
            <span>{c.status === "MATCHED" ? "🎉 Đã match" : "⏳ Đang chờ (hết hạn sau 30 ngày)"}</span>
          </div>
          {c.status === "PENDING" && (
            <button className="follow-button" onClick={async () => {
              await api(`/crushes/${c.id}`, "DELETE").catch(() => {});
              qc.invalidateQueries({ queryKey: ["crush-mine"] });
            }}>Hủy</button>
          )}
        </div>
      ))}
    </div>
  );
}
