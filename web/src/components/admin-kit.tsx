"use client";

import { useQuery, type UseQueryResult } from "@tanstack/react-query";
import { useState, type ReactNode } from "react";
import { api } from "@/lib/api/client";

export type MyPermissions = { role: string; permissions: string[] };

export function useMyPermissions(): UseQueryResult<MyPermissions> {
  return useQuery({ queryKey: ["my-permissions"], queryFn: () => api<MyPermissions>("/me/permissions") });
}

export function can(me: MyPermissions | undefined, permission: string) {
  if (!me) return false;
  return me.role === "ADMIN" || (me.role === "MODERATOR" && me.permissions.includes(permission));
}

export function AdminGate({ perm, children }: { perm?: string | string[]; children: ReactNode }) {
  const q = useMyPermissions();
  if (q.isLoading) return <p className="empty">Đang kiểm tra quyền…</p>;
  if (q.isError) {
    return (
      <div>
        <p className="form-error">Không kiểm tra được quyền truy cập (phiên hết hạn hoặc chưa đăng nhập).</p>
        <button className="ghost-btn" onClick={() => q.refetch()}>Thử lại</button>
      </div>
    );
  }
  const needed = perm == null ? [] : Array.isArray(perm) ? perm : [perm];
  const ok = q.data && q.data.role !== "USER" && (needed.length === 0 || needed.some((p) => can(q.data, p)));
  if (!ok) return <p className="empty">Bạn không có quyền truy cập trang này.</p>;
  return <>{children}</>;
}

export function TableStates({
  query, empty, children,
}: {
  query: { isLoading: boolean; isError: boolean; data?: unknown; refetch: () => void };
  empty: string;
  children: ReactNode;
}) {
  if (query.isLoading) return <p className="empty">Đang tải…</p>;
  if (query.isError) {
    return (
      <div>
        <p className="form-error">Không tải được dữ liệu (401/403/500).</p>
        <button className="ghost-btn" onClick={() => query.refetch()}>Thử lại</button>
      </div>
    );
  }
  const isEmpty = query.data == null || (Array.isArray(query.data) && query.data.length === 0);
  if (isEmpty) return <p className="empty">{empty}</p>;
  return <>{children}</>;
}

export type ReasonConfirm = {
  title: string;
  hint?: string;
  danger?: boolean;
  onConfirm: (reason: string) => Promise<void>;
};

export function ReasonModal({ request, onClose }: { request: ReasonConfirm; onClose: () => void }) {
  const [reason, setReason] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  return (
    <div className="modal-backdrop" onClick={onClose}>
      <div className="modal" onClick={(e) => e.stopPropagation()}>
        <h2>{request.title}</h2>
        {request.hint && <p className="auth-sub">{request.hint}</p>}
        <label className="field"><span>Lý do (bắt buộc, ghi vào nhật ký)</span>
          <input value={reason} onChange={(e) => setReason(e.target.value)} autoFocus />
        </label>
        {error && <p className="form-error">{error}</p>}
        <div className="admin-actions">
          <button className="ghost-btn" onClick={onClose}>Hủy</button>
          <button className={request.danger ? "danger-btn" : "create-button"} disabled={!reason.trim() || busy}
            onClick={async () => {
              setBusy(true);
              setError("");
              try {
                await request.onConfirm(reason.trim());
                onClose();
              } catch (e) {
                setError(e instanceof Error ? e.message : "Thao tác thất bại");
                setBusy(false);
              }
            }}>
            {busy ? "Đang xử lý…" : "Xác nhận"}
          </button>
        </div>
      </div>
    </div>
  );
}
