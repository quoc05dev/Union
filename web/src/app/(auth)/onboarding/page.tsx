"use client";

import { useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import { api, uploadImage, ApiError } from "@/lib/api/client";
import { useAuth } from "@/stores/auth";

type Catalog = {
  campuses: { id: number; code: string; name: string }[];
  faculties: { id: number; name: string }[];
  interests: { id: number; name: string; category: string }[];
};

export default function OnboardingPage() {
  const router = useRouter();
  const { user, hydrated, setUser } = useAuth();
  const [step, setStep] = useState(1);
  const [catalog, setCatalog] = useState<Catalog | null>(null);
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);

  const [form, setForm] = useState({
    displayName: "", birthDate: "", gender: "FEMALE", campusCode: "MK",
    facultyId: "", cohort: "K17", bio: "", blindMode: false,
  });
  const [photos, setPhotos] = useState<{ id: string; url: string }[]>([]);
  const [modes, setModes] = useState({ DATE: true, BFF: true, STUDY: false });

  useEffect(() => {
    if (!hydrated) return;
    if (!user) {
      router.replace("/login");
      return;
    }
    void api<Catalog>("/catalog").then(setCatalog).catch(() => {});
  }, [user, hydrated, router]);

  async function saveProfile() {
    setError("");
    setBusy(true);
    try {
      await api("/me/profile", "PUT", {
        ...form,
        facultyId: form.facultyId ? Number(form.facultyId) : null,
      });
      setStep(2);
    } catch (e) {
      setError(e instanceof ApiError ? e.message : "Không lưu được hồ sơ");
    } finally {
      setBusy(false);
    }
  }

  async function onPickPhoto(file: File | undefined) {
    if (!file) return;
    setError("");
    try {
      const tmpKey = await uploadImage(file, "PROFILE_PHOTO");
      const photo = await api<{ id: string; url: string }>("/me/photos", "POST", { tmpKey });
      setPhotos((p) => [...p, photo]);
    } catch (e) {
      setError(e instanceof ApiError ? e.message : "Không tải được ảnh");
    }
  }

  async function finish() {
    setBusy(true);
    setError("");
    try {
      for (const [mode, active] of Object.entries(modes)) {
        await api(`/me/modes/${mode}`, "PUT", { isActive: active });
      }
      if (user) setUser({ ...user, profileComplete: true });
      router.push("/pulse");
    } catch (e) {
      setError(e instanceof ApiError ? e.message : "Không hoàn tất được");
      setBusy(false);
    }
  }

  return (
    <main className="auth-shell">
      <div className="auth-card wide">
        <div className="brand"><span className="brand-mark">u</span><span>union</span></div>
        <div className="steps">
          <span className={step >= 1 ? "on" : ""}>1 · Thông tin</span>
          <span className={step >= 2 ? "on" : ""}>2 · Ảnh</span>
          <span className={step >= 3 ? "on" : ""}>3 · Chế độ</span>
        </div>

        {step === 1 && (
          <div className="form-grid">
            <label className="field"><span>Tên hiển thị</span>
              <input value={form.displayName} onChange={(e) => setForm({ ...form, displayName: e.target.value })} maxLength={50} /></label>
            <label className="field"><span>Ngày sinh (đủ 18 tuổi)</span>
              <input type="date" value={form.birthDate} onChange={(e) => setForm({ ...form, birthDate: e.target.value })} /></label>
            <label className="field"><span>Giới tính</span>
              <select value={form.gender} onChange={(e) => setForm({ ...form, gender: e.target.value })}>
                <option value="FEMALE">Nữ</option><option value="MALE">Nam</option><option value="OTHER">Khác</option>
              </select></label>
            <label className="field"><span>Cơ sở</span>
              <select value={form.campusCode} onChange={(e) => setForm({ ...form, campusCode: e.target.value })}>
                {catalog?.campuses.map((c) => <option key={c.code} value={c.code}>{c.name}</option>)}
              </select></label>
            <label className="field"><span>Khoa</span>
              <select value={form.facultyId} onChange={(e) => setForm({ ...form, facultyId: e.target.value })}>
                <option value="">— Chọn khoa —</option>
                {catalog?.faculties.map((f) => <option key={f.id} value={f.id}>{f.name}</option>)}
              </select></label>
            <label className="field"><span>Khóa</span>
              <input value={form.cohort} onChange={(e) => setForm({ ...form, cohort: e.target.value })} placeholder="K17" /></label>
            <label className="field full"><span>Bio (tùy chọn)</span>
              <textarea value={form.bio} onChange={(e) => setForm({ ...form, bio: e.target.value })} maxLength={500} /></label>
            <label className="check full">
              <input type="checkbox" checked={form.blindMode} onChange={(e) => setForm({ ...form, blindMode: e.target.checked })} />
              <span>Bật Blind Chat — người lạ chỉ thấy ảnh mờ cho tới khi cả hai mở khóa</span>
            </label>
            {error && <p className="form-error full">{error}</p>}
            <button className="create-button full" disabled={busy || !form.displayName || !form.birthDate} onClick={saveProfile}>
              Tiếp tục →
            </button>
          </div>
        )}

        {step === 2 && (
          <div>
            <p className="auth-sub">Tải ít nhất 1 ảnh (tối đa 6). Ảnh được xóa định vị GPS và xử lý an toàn.</p>
            <div className="photo-grid">
              {photos.map((p) => <img key={p.id} src={p.url} alt="Ảnh hồ sơ" className="photo-thumb" />)}
              {photos.length < 6 && (
                <label className="photo-add">
                  + Thêm ảnh
                  <input type="file" accept="image/jpeg,image/png,image/webp" hidden onChange={(e) => onPickPhoto(e.target.files?.[0])} />
                </label>
              )}
            </div>
            {error && <p className="form-error">{error}</p>}
            <button className="create-button full" disabled={photos.length === 0} onClick={() => setStep(3)}>Tiếp tục →</button>
          </div>
        )}

        {step === 3 && (
          <div>
            <p className="auth-sub">Chọn chế độ kết nối bạn muốn dùng (có thể đổi sau).</p>
            {(["DATE", "BFF", "STUDY"] as const).map((m) => (
              <label key={m} className="mode-row">
                <input type="checkbox" checked={modes[m]} onChange={(e) => setModes({ ...modes, [m]: e.target.checked })} />
                <div>
                  <strong>{m === "DATE" ? "💘 Date — hẹn hò" : m === "BFF" ? "🤝 BFF — kết bạn" : "📚 Study — bạn học"}</strong>
                  <span>{m === "DATE" ? "Tìm người hẹn hò trong trường" : m === "BFF" ? "Tìm bạn thân cùng sở thích" : "Tìm bạn ôn thi, học nhóm"}</span>
                </div>
              </label>
            ))}
            {error && <p className="form-error">{error}</p>}
            <button className="create-button full" disabled={busy || !Object.values(modes).some(Boolean)} onClick={finish}>
              {busy ? "Đang hoàn tất…" : "Vào Union 🎉"}
            </button>
          </div>
        )}
      </div>
    </main>
  );
}
