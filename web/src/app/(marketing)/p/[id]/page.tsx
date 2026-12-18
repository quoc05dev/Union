import Link from "next/link";
import { headers } from "next/headers";
import type { Metadata } from "next";

const API = process.env.NEXT_PUBLIC_API_URL ?? "http://localhost:8080";

export const instant = false;

type GuestPost = {
  id: string; type: string; campusCode: string | null; content?: string;
  commentCount: number; reactionCount: number; createdAt: string;
};

async function fetchPost(id: string): Promise<GuestPost | null> {
  const h = await headers();
  const clientIp = (h.get("x-forwarded-for") ?? "").split(",")[0].trim();
  const res = await fetch(`${API}/posts/${id}`, {
    headers: {
      "X-SSR-Token": process.env.SSR_TOKEN ?? "dev-ssr-token",
      ...(clientIp ? { "X-Client-IP": clientIp } : {}),
    },
    cache: "no-store",
  });
  if (!res.ok) return null;
  const json = await res.json();
  return json.ok ? json.data : null;
}

export async function generateMetadata({ params }: { params: Promise<{ id: string }> }): Promise<Metadata> {
  const { id } = await params;
  const post = await fetchPost(id);
  const title = post
    ? post.content
      ? `${post.content.slice(0, 80)} — Union`
      : `👀 ${post.type === "CONFESSION" ? "Confession ẩn danh" : "Missed Connection"} tại UNETI (${post.campusCode ?? "UNETI"}) · ${post.commentCount} bình luận`
    : "Union";
  return {
    title,
    description: "Đăng nhập Google 1 chạm để đọc và trò chuyện cùng sinh viên UNETI.",
    robots: { index: false, follow: false },
    openGraph: { title, description: "Union — mạng kết nối sinh viên UNETI", type: "article" },
  };
}

export default async function SharePage({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  const post = await fetchPost(id);

  return (
    <main className="auth-shell">
      <div className="auth-card">
        <Link href="/" className="brand"><span className="brand-mark">u</span><span>union</span></Link>
        {!post && <p className="empty">Bài viết không tồn tại hoặc đã bị ẩn.</p>}
        {post && !post.content && (
          <>
            <h1>👀 {post.type === "CONFESSION" ? "Confession ẩn danh" : "Missed Connection"} tại UNETI</h1>
            <p className="auth-sub">Cơ sở {post.campusCode ?? "UNETI"} · {post.commentCount} bình luận · {post.reactionCount} lượt thích</p>
            <p className="auth-sub">Nội dung chỉ hiển thị với thành viên đã đăng nhập để bảo vệ tác giả ẩn danh.</p>
          </>
        )}
        {post?.content && (
          <>
            <h1>Bài viết từ UNETI</h1>
            <p className="post-body">{post.content}</p>
          </>
        )}
        <Link href="/login" className="create-button full">Đăng nhập Google 1 chạm để đọc tiếp</Link>
      </div>
    </main>
  );
}
