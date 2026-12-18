"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { ShieldCheck } from "lucide-react";
import { api, setAccessToken, ApiError } from "@/lib/api/client";
import { useAuth } from "@/stores/auth";

type LoginResult = {
  tokens: { accessToken: string; refreshToken: string };
  userId: string;
  role: string;
  profileComplete: boolean;
  permissions: string[];
};

export default function AdminLoginPage() {
  const router = useRouter();
  const setUser = useAuth((s) => s.setUser);
  const [email, setEmail] = useState("");
  const [consent, setConsent] = useState(false);
  const [devGrant, setDevGrant] = useState(true);
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);

  async function submit() {
    setError("");
    if (!consent) {
      setError("Bạn cần đồng ý Chính sách dữ liệu để tiếp tục.");
      return;
    }
    setBusy(true);
    try {
      const result = await api<LoginResult>("/auth/loginadmin", "POST", {
        googleSub: "dev-" + email.trim().toLowerCase(),
        email: email.trim().toLowerCase(),
        consent: true,
        privacyVersion: "2026-12",
        devRole: devGrant ? "ADMIN" : undefined,
      });
      setAccessToken(result.tokens.accessToken);
      setUser({ id: result.userId, role: result.role, profileComplete: result.profileComplete, permissions: result.permissions });
      router.push("/admin");
    } catch (e) {
      setError(e instanceof ApiError ? e.message : "Không đăng nhập được");
    } finally {
      setBusy(false);
    }
  }

  return (
    <main className="auth-shell">
      <div className="auth-card">
        <div className="brand"><span className="brand-mark">u</span><span>union admin</span></div>
        <h1><ShieldCheck size={22} className="verified" /> Đăng nhập quản trị</h1>
        <p className="auth-sub">Khu vực dành riêng cho Admin và Quản trị viên. Chỉ tài khoản ADMIN được cấp phiên.</p>

        <button className="google-btn" disabled title="Sẽ bật khi cấu hình GOOGLE_CLIENT_ID">
          <span className="g-icon">G</span> Đăng nhập bằng Google
        </button>
        <p className="auth-note">Google Sign-In sẽ được bật ở bước xác thực chính thức.</p>

        <div className="auth-divider"><span>hoặc chế độ thử nghiệm (dev)</span></div>

        <label className="field">
          <span>Email quản trị</span>
          <input type="email" value={email} onChange={(e) => setEmail(e.target.value)} placeholder="admin@uneti.edu.vn" />
        </label>
        <label className="check">
          <input type="checkbox" checked={consent} onChange={(e) => setConsent(e.target.checked)} />
          <span>Tôi đủ 18 tuổi và đồng ý <a href="/privacy" target="_blank">Chính sách dữ liệu cá nhân</a> (phiên bản 2026-12).</span>
        </label>
        <label className="check">
          <input type="checkbox" checked={devGrant} onChange={(e) => setDevGrant(e.target.checked)} />
          <span>Cấp quyền Admin cho tài khoản này (chỉ hoạt động ở dev)</span>
        </label>
        {error && <p className="form-error">{error}</p>}
        <button className="create-button full" disabled={busy || !email} onClick={submit}>
          {busy ? "Đang xử lý…" : "Vào khu quản trị"}
        </button>
        <p className="auth-note"><Link href="/login">← Đăng nhập dành cho người dùng</Link></p>
      </div>
    </main>
  );
}
