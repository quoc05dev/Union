"use client";

import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { api, uploadImage, ApiError } from "@/lib/api/client";
import { disconnectWs } from "@/lib/ws/client";
import { useAuth } from "@/stores/auth";

type Me = {
  displayName: string; birthDate: string; gender: string; bio: string | null;
  blindMode: boolean; crushDiscoverable: boolean; cohort: string | null;
  campus: { code: string } | null; faculty: { id: number } | null;
  photos: { id: string; url: string }[]; interests: number[];
  modes: { mode: string; is_active: boolean }[];
};
type Catalog = { campuses: { code: string; name: string }[]; faculties: { id: number; name: string }[]; interests: { id: number; name: string }[] };

export default function MePage() {
  const qc = useQueryClient();
  const router = useRouter();
  const { user, logout } = useAuth();
  const me = useQuery({ queryKey: ["me"], queryFn: () => api<Me>("/me/profile") });
  const catalog = useQuery({ queryKey: ["catalog"], queryFn: () => api<Catalog>("/catalog") });
  const [error, setError] = useState("");
  const [info, setInfo] = useState("");

  async function save(patch: Record<string, unknown>) {
    setError("");
    try {
      const m = me.data!;
      await api("/me/profile", "PUT", {
        displayName: m.displayName, birthDate: m.birthDate, gender: m.gender,
        campusCode: m.campus?.code ?? "MK", facultyId: m.faculty?.id ?? null,
        cohort: m.cohort, bio: m.bio, blindMode: m.blindMode, crushDiscoverable: m.crushDiscoverable,
        ...patch,
      });
      qc.invalidateQueries({ queryKey: ["me"] });
      setInfo("Đã lưu.");
    } catch (e) {
      setError(e instanceof ApiError ? e.message : "Không lưu được");
    }
  }

  async function addPhoto(file: File | undefined) {
    if (!file) return;
    try {
      const tmpKey = await uploadImage(file, "PROFILE_PHOTO");
      await api("/me/photos", "POST", { tmpKey });
      qc.invalidateQueries({ queryKey: ["me"] });
    } catch (e) {
      setError(e instanceof ApiError ? e.message : "Không tải được ảnh");
    }
  }

  async function deleteAccount() {
    if (!confirm("Xóa tài khoản vĩnh viễn? Nếu đang có report mở, tài khoản sẽ bị ẩn tối đa 7 ngày trước khi xóa hẳn.")) return;
    await api("/me", "DELETE").catch(() => {});
    logout();
    router.push("/login");
  }

  async function reorder(from: number, to: number) {
    if (!me.data) return;
    const ids = me.data.photos.map((p) => p.id);
    const [moved] = ids.splice(from, 1);
    ids.splice(to, 0, moved);
    try {
      await api("/me/photos/order", "PUT", { ids });
      qc.invalidateQueries({ queryKey: ["me"] });
    } catch (e) {
      setError(e instanceof ApiError ? e.message : "Không sắp xếp được ảnh");
    }
  }

  if (me.isError) {
    return (
      <div className="page">
        <p className="form-error">
          Không tải được hồ sơ: {me.error instanceof ApiError ? me.error.message : "lỗi kết nối máy chủ"}.
        </p>
        <button className="ghost-btn" onClick={() => me.refetch()}>Thử lại</button>
      </div>
    );
  }
  if (me.isLoading || !me.data) return <p className="empty">Đang tải hồ sơ…</p>;
  const m = me.data;

  return (
    <div className="page">
      <div className="page-heading">
        <div><p className="eyebrow">HỒ SƠ</p><h1>Passport</h1>
          <p className="subheading">Hồ sơ của bạn — kiểm soát những gì người khác thấy.</p></div>
      </div>
      {error && <p className="form-error">{error}</p>}
      {info && <p className="info-line">{info}</p>}

      <div className="create-form">
        <div className="form-grid">
          <label className="field"><span>Tên hiển thị</span>
            <input defaultValue={m.displayName} onBlur={(e) => e.target.value !== m.displayName && save({ displayName: e.target.value })} /></label>
          <label className="field"><span>Ngày sinh</span><input type="date" defaultValue={m.birthDate} disabled /></label>
          <label className="field"><span>Giới tính</span>
            <select defaultValue={m.gender} onChange={(e) => save({ gender: e.target.value })}>
              <option value="FEMALE">Nữ</option><option value="MALE">Nam</option><option value="OTHER">Khác</option>
            </select></label>
          <label className="field"><span>Cơ sở</span>
            <select defaultValue={m.campus?.code ?? "MK"} onChange={(e) => save({ campusCode: e.target.value })}>
              {catalog.data?.campuses.map((c) => <option key={c.code} value={c.code}>{c.name}</option>)}
            </select></label>
          <label className="field"><span>Khoa</span>
            <select defaultValue={m.faculty?.id ?? ""} onChange={(e) => save({ facultyId: e.target.value ? Number(e.target.value) : null })}>
              <option value="">— Chọn khoa —</option>
              {catalog.data?.faculties.map((f) => <option key={f.id} value={f.id}>{f.name}</option>)}
            </select></label>
          <label className="field"><span>Khóa</span>
            <input defaultValue={m.cohort ?? ""} onBlur={(e) => save({ cohort: e.target.value })} /></label>
          <label className="field full"><span>Bio</span>
            <textarea defaultValue={m.bio ?? ""} onBlur={(e) => save({ bio: e.target.value })} maxLength={500} /></label>
          <label className="check full">
            <input type="checkbox" defaultChecked={m.blindMode} onChange={(e) => save({ blindMode: e.target.checked })} />
            <span>Blind Chat — người lạ chỉ thấy ảnh mờ</span>
          </label>
          <label className="check full">
            <input type="checkbox" defaultChecked={m.crushDiscoverable} onChange={(e) => save({ crushDiscoverable: e.target.checked })} />
            <span>Cho phép tìm thấy tôi trong Secret Crush</span>
          </label>
        </div>
      </div>

      <h3 className="section-title">Ảnh hồ sơ ({m.photos.length}/6)</h3>
      <div className="photo-grid">
        {m.photos.map((p, idx) => (
          <div key={p.id} className="photo-wrap">
            <img src={p.url} alt="" className="photo-thumb" />
            <button className="photo-del" onClick={async () => {
              try { await api(`/me/photos/${p.id}`, "DELETE"); qc.invalidateQueries({ queryKey: ["me"] }); }
              catch (e) { setError(e instanceof ApiError ? e.message : "Không xóa được"); }
            }}>✕</button>
            <div className="photo-move">
              {idx > 0 && <button title="Đưa lên" onClick={() => reorder(idx, idx - 1)}>↑</button>}
              {idx < m.photos.length - 1 && <button title="Đưa xuống" onClick={() => reorder(idx, idx + 1)}>↓</button>}
            </div>
          </div>
        ))}
        {m.photos.length < 6 && (
          <label className="photo-add">+ Thêm ảnh
            <input type="file" accept="image/jpeg,image/png,image/webp" hidden onChange={(e) => addPhoto(e.target.files?.[0])} />
          </label>
        )}
      </div>

      <h3 className="section-title">Chế độ kết nối</h3>
      {(["DATE", "BFF", "STUDY"] as const).map((mode) => (
        <label key={mode} className="mode-row">
          <input type="checkbox" defaultChecked={m.modes.find((x) => x.mode === mode)?.is_active ?? false}
            onChange={async (e) => {
              try {
                await api(`/me/modes/${mode}`, "PUT", { isActive: e.target.checked });
                qc.invalidateQueries({ queryKey: ["me"] });
              } catch (err) {
                setError(err instanceof ApiError ? err.message : "Không lưu được chế độ");
              }
            }} />
          <div><strong>{mode}</strong><span>{mode === "DATE" ? "Hẹn hò" : mode === "BFF" ? "Kết bạn" : "Bạn học"}</span></div>
        </label>
      ))}

      <h3 className="section-title">Sở thích</h3>
      <div className="chips">
        {catalog.data?.interests.map((i) => (
          <button key={i.id} className={m.interests.includes(i.id) ? "chip on" : "chip"} onClick={async () => {
            const next = m.interests.includes(i.id) ? m.interests.filter((x) => x !== i.id) : [...m.interests, i.id].slice(0, 10);
            try {
              await api("/me/interests", "PUT", { ids: next });
              qc.invalidateQueries({ queryKey: ["me"] });
            } catch (err) {
              setError(err instanceof ApiError ? err.message : "Không lưu được sở thích");
            }
          }}>{i.name}</button>
        ))}
      </div>

      <h3 className="section-title">Thông báo đẩy</h3>
      <PushSection />

      <h3 className="section-title">Tài khoản</h3>
      <div className="danger-zone">
        <button className="ghost-btn" onClick={() => { disconnectWs(); void api("/auth/logout", "POST", {}).catch(() => {}); logout(); router.push("/login"); }}>Đăng xuất</button>
        <button className="danger-btn" onClick={deleteAccount}>Xóa tài khoản vĩnh viễn</button>
        {user?.role === "ADMIN" && <span className="chip on">ADMIN</span>}
      </div>
    </div>
  );
}

function PushSection() {
  const [status, setStatus] = useState("");
  const tokenKey = "union-fcm-token";

  async function enable() {
    if (typeof window === "undefined" || !("Notification" in window)) {
      setStatus("Trình duyệt không hỗ trợ thông báo.");
      return;
    }
    const permission = await Notification.requestPermission();
    if (permission !== "granted") {
      setStatus("Bạn đã từ chối quyền thông báo.");
      return;
    }
    const token = (window as unknown as { __unionFcmToken?: string }).__unionFcmToken ?? localStorage.getItem(tokenKey);
    if (!token) {
      // shortcut: Web Push needs the PWA service worker + Firebase web config (deferred in plan); Android shell can inject __unionFcmToken
      setStatus("Trình duyệt đã cho phép, nhưng Web Push chưa cấu hình (cần PWA/Firebase web). Bản Android sẽ tự cung cấp token.");
      return;
    }
    await api("/devices", "POST", { token, platform: "WEB" });
    localStorage.setItem(tokenKey, token);
    setStatus("Đã bật thông báo trên thiết bị này.");
  }

  async function disable() {
    const token = localStorage.getItem(tokenKey);
    if (token) await api(`/devices/${encodeURIComponent(token)}`, "DELETE").catch(() => {});
    localStorage.removeItem(tokenKey);
    setStatus("Đã tắt thông báo trên thiết bị này.");
  }

  return (
    <div className="admin-actions">
      <button className="ghost-btn" onClick={enable}>Bật thông báo trên thiết bị này</button>
      <button className="ghost-btn" onClick={disable}>Tắt</button>
      {status && <span className="auth-sub">{status}</span>}
    </div>
  );
}
