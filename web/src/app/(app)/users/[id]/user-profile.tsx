"use client";

import { useQuery } from "@tanstack/react-query";
import { use } from "react";
import { ShieldCheck } from "lucide-react";
import { api } from "@/lib/api/client";
import { BlockButton, ReportButton } from "@/components/safety";

type PublicProfile = {
  userId: string; displayName: string; age: number; gender: string; bio: string | null;
  verified: boolean; blindMode: boolean; cohort: string | null;
  campus: { name: string } | null; faculty: { name: string } | null;
  photos: { id: string; url: string; position: number }[];
  interests: number[];
};

export default function UserProfile({ params }: { params: Promise<{ id: string }> }) {
  const { id } = use(params);
  const profile = useQuery({ queryKey: ["user", id], queryFn: () => api<PublicProfile>(`/users/${id}`) });
  const interests = useQuery({
    queryKey: ["catalog"],
    queryFn: () => api<{ interests: { id: number; name: string }[] }>("/catalog"),
  });

  if (profile.isLoading) return <p className="empty">Đang tải hồ sơ…</p>;
  if (profile.isError) {
    return (
      <div className="page">
        <p className="form-error">Không xem được hồ sơ này (có thể đã bị chặn hoặc không tồn tại).</p>
        <button className="ghost-btn" onClick={() => profile.refetch()}>Thử lại</button>
      </div>
    );
  }
  const p = profile.data!;
  const interestNames = interests.data?.interests.filter((i) => p.interests.includes(i.id)).map((i) => i.name) ?? [];

  return (
    <div className="page">
      <div className="page-heading">
        <div>
          <p className="eyebrow">HỒ SƠ SINH VIÊN</p>
          <h1>{p.displayName}, {p.age} {p.verified && <ShieldCheck size={20} className="verified" />}</h1>
          <p className="subheading">
            {p.campus?.name ?? "UNETI"}{p.faculty?.name ? ` · ${p.faculty.name}` : ""}{p.cohort ? ` · ${p.cohort}` : ""}
          </p>
        </div>
        <div className="admin-actions">
          <BlockButton userId={p.userId} />
          <ReportButton targetType="USER" targetId={p.userId} small={false} />
        </div>
      </div>
      {p.blindMode && <p className="blind-note">🔒 Người này bật Blind Chat — ảnh chỉ rõ khi cả hai mở khóa.</p>}
      {p.bio && <p className="post-body">{p.bio}</p>}
      <div className="chips">{interestNames.map((n) => <span key={n} className="chip">{n}</span>)}</div>
      <div className="photo-grid">
        {p.photos.map((ph) => <img key={ph.id} src={ph.url} alt="Ảnh hồ sơ" className="photo-thumb" />)}
      </div>
    </div>
  );
}
