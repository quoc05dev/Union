import Link from "next/link";
import type { Metadata } from "next";

export const metadata: Metadata = {
  title: "Bạn được mời vào Union",
  robots: { index: false, follow: false },
};

export const instant = false;

export default async function InvitePage({ params }: { params: Promise<{ code: string }> }) {
  await params;
  return (
    <main className="auth-shell">
      <div className="auth-card">
        <Link href="/" className="brand"><span className="brand-mark">u</span><span>union</span></Link>
        <h1>Có người muốn kết nối với bạn 💌</h1>
        <p className="auth-sub">
          Union — mạng kết nối sinh viên UNETI: hẹn hò, kết bạn, tìm bạn học và bảng tin trường.
          Link mời này không lưu bất kỳ thông tin nào của bạn.
        </p>
        <Link href="/login" className="create-button full">Tham gia Union</Link>
      </div>
    </main>
  );
}
