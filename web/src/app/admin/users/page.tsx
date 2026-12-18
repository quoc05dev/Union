"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { api } from "@/lib/api/client";
import { AdminGate, ReasonModal, TableStates, useMyPermissions, type ReasonConfirm } from "@/components/admin-kit";

type UserRow = {
  id: string; email: string; role: string; status: string;
  suspended_until: string | null; display_name: string | null; created_at: string;
};
type UserDetail = {
  user: UserRow & { bio: string | null; is_verified: boolean };
  photos: { id: string; url: string; status: string }[];
  reports: { id: string; target_type: string; reason: string; status: string; created_at: string }[];
  audit: { id: number; action: string; reason: string | null; createdAt?: string; created_at?: string }[];
};

export default function AdminUsers() {
  return (
    <AdminGate perm={["USER_SUSPEND", "PHOTO_REMOVE"]}>
      <Users />
    </AdminGate>
  );
}

function Users() {
  const qc = useQueryClient();
  const me = useMyPermissions();
  const isAdmin = me.data?.role === "ADMIN";
  const [q, setQ] = useState("");
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [reasonRequest, setReasonRequest] = useState<ReasonConfirm | null>(null);

  const users = useQuery({
    queryKey: ["admin-users", q],
    queryFn: () => api<UserRow[]>(`/admin/users?q=${encodeURIComponent(q)}`),
  });
  const detail = useQuery({
    queryKey: ["admin-user", selectedId],
    queryFn: () => api<UserDetail>(`/admin/users/${selectedId}`),
    enabled: !!selectedId,
  });
  const act = useMutation({
    mutationFn: ({ id, action, body }: { id: string; action: string; body?: unknown }) =>
      api(`/admin/users/${id}/${action}`, "POST", body ?? {}),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ["admin-users"] });
      qc.invalidateQueries({ queryKey: ["admin-user"] });
    },
  });
  const removePhoto = useMutation({
    mutationFn: (photoId: string) => api(`/admin/photos/${photoId}`, "DELETE"),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["admin-user"] }),
  });

  return (
    <div className="page">
      <h1>Người dùng</h1>
      <div className="search-row">
        <input value={q} onChange={(e) => setQ(e.target.value)} placeholder="Tìm theo email / tên…" />
      </div>
      <TableStates query={users} empty="Không có người dùng khớp tìm kiếm.">
        <div className="admin-table-wrap">
          <table className="admin-table">
            <thead><tr><th>Email</th><th>Tên</th><th>Role</th><th>Trạng thái</th><th></th></tr></thead>
            <tbody>
              {users.data?.map((u) => (
                <tr key={u.id}>
                  <td>{u.email}</td><td>{u.display_name ?? "—"}</td><td>{u.role}</td>
                  <td>{u.status}{u.suspended_until ? ` (đến ${new Date(u.suspended_until).toLocaleDateString("vi-VN")})` : ""}</td>
                  <td><button className="follow-button" onClick={() => setSelectedId(u.id)}>Chi tiết</button></td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </TableStates>

      {selectedId && (
        <div className="create-form detail-panel">
          <div className="detail-head">
            <h3 className="section-title">Chi tiết người dùng</h3>
            <button className="ghost-btn" onClick={() => setSelectedId(null)}>Đóng</button>
          </div>
          <TableStates query={detail} empty="Không có dữ liệu.">
            {detail.data && (
              <>
                <p>
                  <strong>{detail.data.user.display_name ?? "—"}</strong> · {detail.data.user.email} · {detail.data.user.role} · {detail.data.user.status}
                  {detail.data.user.suspended_until && ` (khóa đến ${new Date(detail.data.user.suspended_until).toLocaleString("vi-VN")})`}
                </p>
                <div className="admin-actions">
                  {!isAdmin && detail.data.user.role !== "USER" ? (
                    <p className="auth-sub">Quản trị viên chỉ thao tác được trên tài khoản người dùng.</p>
                  ) : (
                    <>
                      {[1, 3, 7].map((d) => (
                        <button key={d} className="ghost-btn" disabled={act.isPending}
                          onClick={() => act.mutate({ id: selectedId, action: "suspend", body: { days: d } })}>Khóa {d} ngày</button>
                      ))}
                      {isAdmin && (
                        <button className="ghost-btn" disabled={act.isPending}
                          onClick={() => act.mutate({ id: selectedId, action: "suspend", body: { days: 30 } })}>Khóa 30 ngày</button>
                      )}
                      <button className="ghost-btn" disabled={act.isPending}
                        onClick={() => act.mutate({ id: selectedId, action: "unsuspend" })}>Mở khóa</button>
                      {isAdmin && (
                        <button className="danger-btn" onClick={() => setReasonRequest({
                          title: "BAN vĩnh viễn", danger: true, hint: "Xóa toàn bộ dữ liệu và chặn đăng nhập lại.",
                          onConfirm: async (reason) => { await act.mutateAsync({ id: selectedId, action: "ban", body: { reason } }); },
                        })}>BAN</button>
                      )}
                    </>
                  )}
                </div>
                <h4>Ảnh hồ sơ</h4>
                <div className="photo-grid">
                  {detail.data.photos.filter((p) => p.status === "ACTIVE").map((p) => (
                    <div key={p.id} className="photo-wrap">
                      <img src={p.url} alt="" className="photo-thumb" />
                      <button className="photo-del" title="Gỡ ảnh" disabled={removePhoto.isPending}
                        onClick={() => confirm("Gỡ ảnh này?") && removePhoto.mutate(p.id)}>✕</button>
                    </div>
                  ))}
                  {detail.data.photos.length === 0 && <p className="empty">Chưa có ảnh.</p>}
                </div>
                <h4>Report liên quan</h4>
                {detail.data.reports.length === 0 ? <p className="empty">Không có report.</p> : (
                  <ul className="plain-list">
                    {detail.data.reports.map((r) => (
                      <li key={r.id}>{new Date(r.created_at).toLocaleString("vi-VN")} · {r.target_type} · {r.reason} · {r.status}</li>
                    ))}
                  </ul>
                )}
                <h4>Lịch sử thao tác</h4>
                {detail.data.audit.length === 0 ? <p className="empty">Chưa có thao tác.</p> : (
                  <ul className="plain-list">
                    {detail.data.audit.map((a) => <li key={a.id}>{a.action} · {a.reason ?? "—"}</li>)}
                  </ul>
                )}
              </>
            )}
          </TableStates>
        </div>
      )}
      {reasonRequest && <ReasonModal request={reasonRequest} onClose={() => setReasonRequest(null)} />}
    </div>
  );
}
