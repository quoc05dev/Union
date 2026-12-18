"use client";

import { useQuery } from "@tanstack/react-query";
import Link from "next/link";
import { useEffect, useState } from "react";
import { api } from "@/lib/api/client";

const LAUNCH = new Date("2027-02-01T00:00:00+07:00");

export default function WaitlistPage() {
  const count = useQuery({
    queryKey: ["waitlist-count"],
    queryFn: () => api<{ count: number }>("/waitlist/count"),
    refetchInterval: 30_000,
  });
  const [email, setEmail] = useState("");
  const [done, setDone] = useState(false);
  const [error, setError] = useState("");
  const [left, setLeft] = useState("");

  useEffect(() => {
    const tick = () => {
      const ms = LAUNCH.getTime() - Date.now();
      if (ms <= 0) { setLeft("Đã mở cửa!"); return; }
      const d = Math.floor(ms / 86400000);
      const h = Math.floor((ms % 86400000) / 3600000);
      const m = Math.floor((ms % 3600000) / 60000);
      setLeft(`${d} ngày ${h} giờ ${m} phút`);
    };
    tick();
    const t = setInterval(tick, 30000);
    return () => clearInterval(t);
  }, []);

  async function join() {
    setError("");
    try {
      await api("/waitlist", "POST", { email });
      setDone(true);
    } catch {
      setError("Email không hợp lệ hoặc bị giới hạn lượt thử.");
    }
  }

  return (
    <main className="auth-shell">
      <div className="auth-card">
        <Link href="/" className="brand"><span className="brand-mark">u</span><span>union</span></Link>
        <h1>Waitlist UNETI</h1>
        <p className="auth-sub">Mở cửa đồng loạt sau: <strong>{left}</strong></p>
        <p className="count-line">🎓 {count.data?.count ?? 0} sinh viên đã đăng ký trước</p>
        {done ? (
          <p className="info-line">Đã ghi danh! Hẹn gặp bạn ngày mở cửa 🎉</p>
        ) : (
          <>
            <label className="field"><span>Email của bạn</span>
              <input type="email" value={email} onChange={(e) => setEmail(e.target.value)} placeholder="ban@uneti.edu.vn" /></label>
            {error && <p className="form-error">{error}</p>}
            <button className="create-button full" disabled={!email} onClick={join}>Ghi danh waitlist</button>
          </>
        )}
      </div>
    </main>
  );
}
