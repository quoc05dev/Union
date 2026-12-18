"use client";

import { useRouter } from "next/navigation";
import { useState } from "react";
import { api, setAccessToken, ApiError } from "@/lib/api/client";
import { useAuth } from "@/stores/auth";

type LoginResult = {
  tokens: { accessToken: string; refreshToken: string };
  userId: string;
  role: string;
  profileComplete: boolean;
  permissions: string[];
};

export default function LoginPage() {
  const router = useRouter();
  const setUser = useAuth((s) => s.setUser);
  const [email, setEmail] = useState("");
  const [consent, setConsent] = useState(false);
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);

  async function devLogin() {
    setError("");
    if (!consent) {
      setError("Bạn cần đồng ý Chính sách dữ liệu để tiếp tục.");
      return;
    }
    setBusy(true);
    try {
      const result = await api<LoginResult>("/auth/google", "POST", {
        googleSub: "dev-" + email.trim().toLowerCase(),
        email: email.trim().toLowerCase(),
        consent: true,
        privacyVersion: "2026-12",
      });
      setAccessToken(result.tokens.accessToken);
      setUser({ id: result.userId, role: result.role, profileComplete: result.profileComplete, permissions: result.permissions });
      router.push(result.role === "ADMIN" ? "/admin" : result.profileComplete ? "/pulse" : "/onboarding");
    } catch (e) {
      setError(e instanceof ApiError ? e.message : "Không đăng nhập được");
    } finally {
      setBusy(false);
    }
  }

  return (
    <main className="auth-shell">
      <div className="auth-card">
        <div className="brand"><span className="brand-mark">u</span><span>union</span></div>
        <h1>Chào mừng trở lại</h1>
        <p className="auth-sub">Mạng kết nối sinh viên UNETI · chỉ dành cho người từ 18 tuổi.</p>

        <button className="google-btn" disabled title="Sẽ bật khi cấu hình GOOGLE_CLIENT_ID">
          <span className="g-icon">G</span> Đăng nhập bằng Google
        </button>
        <p className="auth-note">Google Sign-In sẽ được bật ở bước xác thực chính thức.</p>

        <div className="auth-divider"><span>hoặc chế độ thử nghiệm (dev)</span></div>

        <label className="field">
          <span>Email</span>
          <input type="email" value={email} onChange={(e) => setEmail(e.target.value)} placeholder="ban@uneti.edu.vn" />
        </label>
        <label className="check">
          <input type="checkbox" checked={consent} onChange={(e) => setConsent(e.target.checked)} />
          <span>Tôi đủ 18 tuổi và đồng ý <a href="/privacy" target="_blank">Chính sách dữ liệu cá nhân</a> (phiên bản 2026-12).</span>
        </label>
        {error && <p className="form-error">{error}</p>}
        <button className="create-button full" disabled={busy || !email} onClick={devLogin}>
          {busy ? "Đang xử lý…" : "Vào Union"}
        </button>
        <p className="auth-note"><a href="/loginadmin">Đăng nhập quản trị →</a></p>
      </div>
    </main>
  );
}
