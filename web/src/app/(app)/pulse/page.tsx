"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useRouter, useSearchParams } from "next/navigation";
import { Suspense, useState } from "react";
import { Bookmark, Heart, MessageCircle, Plus } from "lucide-react";
import { api, uploadImage, ApiError } from "@/lib/api/client";
import { ReportButton } from "@/components/safety";
import { useAuth } from "@/stores/auth";

type Post = {
  id: string; type: string; campusCode: string | null; content?: string;
  commentCount: number; reactionCount: number; createdAt: string;
  anonymous?: boolean; authorDisplay?: string; authorId?: string; authorName?: string;
  authorAvatar?: string | null; locationTag?: string | null; seenAt?: string | null;
  reactedByMe?: boolean; media?: { id: string; url: string }[];
};

const TYPES = [
  ["", "Tất cả"], ["CONFESSION", "Confession"], ["MISSED_CONNECTION", "Missed Connection"],
  ["QUESTION", "Hỏi đáp"], ["MARKET", "Pass đồ"], ["ROOMMATE", "Ở ghép"],
] as const;

export default function PulsePage() {
  return <Suspense><PulseInner /></Suspense>;
}

function PulseInner() {
  const qc = useQueryClient();
  const router = useRouter();
  const params = useSearchParams();
  const user = useAuth((s) => s.user);
  const [campus, setCampus] = useState("");
  const [type, setType] = useState("");
  const [showForm, setShowForm] = useState(false);
  const [openComments, setOpenComments] = useState<string | null>(null);
  const [error, setError] = useState("");

  const approveClaim = params.get("approve");
  const approvePost = params.get("post");

  const feed = useQuery({
    queryKey: ["posts", campus, type],
    queryFn: () => api<Post[]>(`/posts?campus=${campus}&type=${type}&limit=20`),
  });

  const react = useMutation({
    mutationFn: (id: string) => api(`/posts/${id}/reactions`, "POST", { type: "LIKE" }),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["posts"] }),
  });

  const approve = useMutation({
    mutationFn: () => api(`/posts/${approvePost}/its-me/${approveClaim}/approve`, "POST"),
    onSuccess: () => { router.replace("/pulse"); qc.invalidateQueries({ queryKey: ["posts"] }); },
    onError: (e) => setError(e instanceof ApiError ? e.message : "Không duyệt được"),
  });

  return (
    <div className="page">
      <div className="page-heading">
        <div>
          <p className="eyebrow">BẢNG TIN TRƯỜNG</p>
          <h1>Pulse <span>✦</span></h1>
          <p className="subheading">Chuyện trường mình — ẩn danh an toàn, lọc theo cơ sở.</p>
        </div>
        <button className="create-button" onClick={() => setShowForm((v) => !v)}><Plus size={18} /> Tạo bài viết</button>
      </div>

      {approveClaim && approvePost && (
        <div className="spotlight">
          <div><strong>Có người bấm “Là mình đó!” trong bài của bạn.</strong><p>Duyệt để mở match và phòng chat.</p></div>
          <button onClick={() => approve.mutate()}>Duyệt kết nối</button>
        </div>
      )}
      {error && <p className="form-error">{error}</p>}

      {showForm && <CreatePost onDone={() => { setShowForm(false); qc.invalidateQueries({ queryKey: ["posts"] }); }} />}

      <div className="tabs">
        <select className="filter-select" value={campus} onChange={(e) => setCampus(e.target.value)}>
          <option value="">Mọi cơ sở</option><option value="MK">Minh Khai</option>
          <option value="LN">Lĩnh Nam</option><option value="ND">Nam Định</option>
        </select>
        {TYPES.map(([v, label]) => (
          <button key={v} className={type === v ? "tab active" : "tab"} onClick={() => setType(v)}>{label}</button>
        ))}
      </div>

      {feed.isLoading && <p className="empty">Đang tải bảng tin…</p>}
      {feed.isError && <p className="form-error">Không tải được bảng tin.</p>}
      {feed.data?.length === 0 && <p className="empty">Chưa có bài nào — hãy là người đầu tiên!</p>}

      {feed.data?.map((post) => (
        <article key={post.id} className={`post-card ${post.type === "CONFESSION" ? "lavender" : "peach"}`}>
          <div className="post-meta">
            <span className="post-tag">{post.type.replace("_", " ")}</span>
            <span>{post.campusCode ?? "UNETI"} · {new Date(post.createdAt).toLocaleString("vi-VN")}</span>
          </div>
          <h2>{post.content ? post.content.slice(0, 120) : "👀 Bài ẩn danh — đăng nhập để đọc"}</h2>
          {post.content && <p className="post-body">{post.content}</p>}
          {post.locationTag && <p className="post-body">📍 {post.locationTag}</p>}
          {post.media?.map((m) => <img key={m.id} src={m.url} alt="Ảnh bài viết" className="post-image" />)}
          <div className="post-footer">
            <span className="author">
              {post.authorAvatar && <img src={post.authorAvatar} alt="" className="tiny-avatar" />}
              {post.anonymous ? post.authorDisplay : post.authorName}
            </span>
            <div className="post-actions">
              <button className={post.reactedByMe ? "action liked" : "action"} onClick={() => react.mutate(post.id)}>
                <Heart size={17} fill={post.reactedByMe ? "currentColor" : "none"} /> {post.reactionCount}
              </button>
              <button className="action" onClick={() => setOpenComments(openComments === post.id ? null : post.id)}>
                <MessageCircle size={17} /> {post.commentCount}
              </button>
              {post.type === "MISSED_CONNECTION" && post.authorId !== user?.id && (
                <ItsMeButton postId={post.id} />
              )}
              <ReportButton targetType="POST" targetId={post.id} />
            </div>
          </div>
          {openComments === post.id && <Comments postId={post.id} />}
        </article>
      ))}
    </div>
  );
}

function ItsMeButton({ postId }: { postId: string }) {
  const [sent, setSent] = useState(false);
  return (
    <button className="action" disabled={sent} onClick={async () => {
      await api(`/posts/${postId}/its-me`, "POST", { message: "Là mình đó!" }).catch(() => {});
      setSent(true);
    }}>
      <Bookmark size={17} /> {sent ? "Đã gửi" : "Là mình đó!"}
    </button>
  );
}

function Comments({ postId }: { postId: string }) {
  const qc = useQueryClient();
  const [text, setText] = useState("");
  const [anon, setAnon] = useState(true);
  const comments = useQuery({
    queryKey: ["comments", postId],
    queryFn: () => api<{ id: string; content: string; anonymous: boolean; authorDisplay?: string; authorName?: string }[]>(`/posts/${postId}/comments`),
  });
  const send = useMutation({
    mutationFn: () => api(`/posts/${postId}/comments`, "POST", { content: text, anonymous: anon }),
    onSuccess: () => { setText(""); qc.invalidateQueries({ queryKey: ["comments", postId] }); qc.invalidateQueries({ queryKey: ["posts"] }); },
  });
  return (
    <div className="comments">
      {comments.data?.map((c) => (
        <div key={c.id} className="comment-row">
          <p><strong>{c.anonymous ? c.authorDisplay : c.authorName}</strong>: {c.content}</p>
          <ReportButton targetType="COMMENT" targetId={c.id} />
        </div>
      ))}
      <div className="comment-form">
        <input value={text} onChange={(e) => setText(e.target.value)} placeholder="Viết bình luận…" maxLength={1000} />
        <label className="check"><input type="checkbox" checked={anon} onChange={(e) => setAnon(e.target.checked)} /><span>Ẩn danh</span></label>
        <button className="create-button" disabled={!text || send.isPending} onClick={() => send.mutate()}>Gửi</button>
      </div>
    </div>
  );
}

function CreatePost({ onDone }: { onDone: () => void }) {
  const [form, setForm] = useState({ type: "QUESTION", content: "", anonymous: false, campusCode: "MK", locationTag: "" });
  const [files, setFiles] = useState<File[]>([]);
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);

  async function submit() {
    setBusy(true);
    setError("");
    try {
      const tmpKeys: string[] = [];
      for (const f of files.slice(0, 4)) tmpKeys.push(await uploadImage(f, "POST_MEDIA"));
      await api("/posts", "POST", { ...form, seenAt: form.type === "MISSED_CONNECTION" ? new Date().toISOString() : null, tmpKeys });
      onDone();
    } catch (e) {
      setError(e instanceof ApiError ? e.message : "Không đăng được bài");
      setBusy(false);
    }
  }

  return (
    <div className="create-form">
      <div className="form-grid">
        <label className="field"><span>Thể loại</span>
          <select value={form.type} onChange={(e) => setForm({ ...form, type: e.target.value })}>
            {TYPES.filter(([v]) => v).map(([v, l]) => <option key={v} value={v}>{l}</option>)}
          </select></label>
        <label className="field"><span>Cơ sở</span>
          <select value={form.campusCode} onChange={(e) => setForm({ ...form, campusCode: e.target.value })}>
            <option value="MK">Minh Khai</option><option value="LN">Lĩnh Nam</option><option value="ND">Nam Định</option>
          </select></label>
        <label className="field full"><span>Nội dung</span>
          <textarea value={form.content} onChange={(e) => setForm({ ...form, content: e.target.value })} maxLength={5000} /></label>
        {form.type === "MISSED_CONNECTION" && (
          <label className="field full"><span>Địa điểm gặp</span>
            <input value={form.locationTag} onChange={(e) => setForm({ ...form, locationTag: e.target.value })} placeholder="Thư viện tầng 3 - MK" /></label>
        )}
        <label className="check full">
          <input type="checkbox" checked={form.anonymous || form.type === "CONFESSION" || form.type === "MISSED_CONNECTION"}
            disabled={form.type === "CONFESSION" || form.type === "MISSED_CONNECTION"}
            onChange={(e) => setForm({ ...form, anonymous: e.target.checked })} />
          <span>Đăng ẩn danh (Confession/Missed Connection luôn ẩn danh)</span>
        </label>
        <label className="field full"><span>Ảnh (tối đa 4)</span>
          <input type="file" accept="image/jpeg,image/png,image/webp" multiple onChange={(e) => setFiles(Array.from(e.target.files ?? []))} /></label>
      </div>
      {error && <p className="form-error">{error}</p>}
      <button className="create-button" disabled={busy || !form.content} onClick={submit}>{busy ? "Đang đăng…" : "Đăng bài"}</button>
    </div>
  );
}
