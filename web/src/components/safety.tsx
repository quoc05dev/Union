"use client";

import { useState } from "react";
import { Flag, ShieldBan } from "lucide-react";
import { api, ApiError } from "@/lib/api/client";

export const REPORT_REASONS = [
  ["FAKE", "Tài khoản giả mạo"],
  ["HARASSMENT", "Quấy rối / xúc phạm"],
  ["SEXUAL", "Nội dung khiêu dâm"],
  ["SPAM", "Spam / quảng cáo"],
  ["SCAM", "Lừa đảo"],
  ["UNDERAGE", "Nghi dưới 18 tuổi"],
  ["OTHER", "Khác"],
] as const;

export function ReportModal({ targetType, targetId, onClose }: {
  targetType: "USER" | "PHOTO" | "POST" | "COMMENT" | "MESSAGE";
  targetId: string;
  onClose: () => void;
}) {
  const [reason, setReason] = useState<string>("HARASSMENT");
  const [detail, setDetail] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [done, setDone] = useState(false);

  async function submit() {
    setBusy(true);
    setError("");
    try {
      await api("/reports", "POST", { targetType, targetId, reason, detail: detail || null });
      setDone(true);
    } catch (e) {
      setError(e instanceof ApiError ? e.message : "Không gửi được báo cáo");
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <div className="modal" onClick={(e) => e.stopPropagation()}>
        {done ? (
          <>
            <h2>Đã gửi báo cáo</h2>
            <p className="auth-sub">Đội quản trị sẽ xem xét. Cảm ơn bạn đã giúp cộng đồng an toàn hơn.</p>
            <button className="create-button full" onClick={onClose}>Đóng</button>
          </>
        ) : (
          <>
            <h2>Báo cáo nội dung</h2>
            <label className="field"><span>Lý do</span>
              <select value={reason} onChange={(e) => setReason(e.target.value)}>
                {REPORT_REASONS.map(([value, label]) => <option key={value} value={value}>{label}</option>)}
              </select>
            </label>
            <label className="field"><span>Chi tiết (tùy chọn)</span>
              <textarea value={detail} onChange={(e) => setDetail(e.target.value)} maxLength={1000} />
            </label>
            {error && <p className="form-error">{error}</p>}
            <div className="admin-actions">
              <button className="ghost-btn" onClick={onClose}>Hủy</button>
              <button className="danger-btn" disabled={busy} onClick={submit}>{busy ? "Đang gửi…" : "Gửi báo cáo"}</button>
            </div>
          </>
        )}
      </div>
    </div>
  );
}

export function ReportButton({ targetType, targetId, small = true }: {
  targetType: "USER" | "PHOTO" | "POST" | "COMMENT" | "MESSAGE";
  targetId: string;
  small?: boolean;
}) {
  const [open, setOpen] = useState(false);
  return (
    <>
      <button className={small ? "action" : "ghost-btn"} title="Báo cáo" onClick={() => setOpen(true)}>
        <Flag size={small ? 16 : 18} />{!small && " Báo cáo"}
      </button>
      {open && <ReportModal targetType={targetType} targetId={targetId} onClose={() => setOpen(false)} />}
    </>
  );
}

export function BlockButton({ userId, onChange }: { userId: string; onChange?: () => void }) {
  const [blocked, setBlocked] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");

  async function toggle() {
    if (!blocked && !confirm("Chặn người này? Hai bạn sẽ không thấy nhau ở feed, crush và chat; match hiện có sẽ bị hủy.")) return;
    setBusy(true);
    setError("");
    try {
      if (blocked) {
        await api(`/blocks/${userId}`, "DELETE");
      } else {
        await api("/blocks", "POST", { userId });
      }
      setBlocked(!blocked);
      onChange?.();
    } catch (e) {
      setError(e instanceof ApiError ? e.message : "Thao tác thất bại");
    } finally {
      setBusy(false);
    }
  }

  return (
    <span className="block-btn-wrap">
      <button className={blocked ? "ghost-btn" : "danger-btn"} disabled={busy} onClick={toggle}>
        <ShieldBan size={15} /> {blocked ? "Bỏ chặn" : "Chặn"}
      </button>
      {error && <span className="form-error"> {error}</span>}
    </span>
  );
}
