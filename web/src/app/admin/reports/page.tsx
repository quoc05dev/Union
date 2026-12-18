"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { api } from "@/lib/api/client";
import { AdminGate, can, ReasonModal, TableStates, useMyPermissions, type ReasonConfirm } from "@/components/admin-kit";

type Report = {
  id: string; reporter_id: string | null; target_type: string; target_id: string;
  target_user_id: string | null; reason: string; detail: string | null; evidence_snapshot?: unknown;
  status: string; action_taken: string | null; created_at: string; targetPendingDeletion?: boolean;
};

export default function AdminReports() {
  return (
    <AdminGate perm="REPORT_HANDLE">
      <Reports />
    </AdminGate>
  );
}

function Reports() {
  const qc = useQueryClient();
  const me = useMyPermissions();
  const [status, setStatus] = useState("OPEN");
  const [selected, setSelected] = useState<Report | null>(null);
  const [reasonRequest, setReasonRequest] = useState<ReasonConfirm | null>(null);

  const reports = useQuery({
    queryKey: ["admin-reports", status],
    queryFn: () => api<Report[]>(`/admin/reports?status=${status}`),
  });
  const resolve = useMutation({
    mutationFn: ({ id, dismissed, action, reason }: { id: string; dismissed: boolean; action: string; reason?: string }) =>
      api(`/admin/reports/${id}/resolve`, "POST", { dismissed, action, reason }),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ["admin-reports"] });
      setSelected(null);
    },
  });

  async function open(id: string) {
    setSelected(await api<Report>(`/admin/reports/${id}`));
  }

  const isAdmin = me.data?.role === "ADMIN";

  return (
    <div className="page">
      <h1>Reports</h1>
      <div className="tabs">
        {["OPEN", "RESOLVED", "DISMISSED", ""].map((s) => (
          <button key={s} className={status === s ? "tab active" : "tab"} onClick={() => setStatus(s)}>
            {s || "Tất cả"}
          </button>
        ))}
      </div>
      <TableStates query={reports} empty="Không có report nào ở trạng thái này.">
        <div className="admin-table-wrap">
          <table className="admin-table">
            <thead><tr><th>Thời gian</th><th>Loại</th><th>Lý do</th><th>Trạng thái</th><th></th></tr></thead>
            <tbody>
              {reports.data?.map((r) => (
                <tr key={r.id} className={r.targetPendingDeletion ? "row-urgent" : ""}>
                  <td>{new Date(r.created_at).toLocaleString("vi-VN")}</td>
                  <td>{r.target_type}{r.targetPendingDeletion ? " ⚠️ chờ xóa" : ""}</td>
                  <td>{r.reason}</td><td>{r.status}</td>
                  <td><button className="follow-button" onClick={() => open(r.id)}>Xem</button></td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </TableStates>

      {selected && (
        <div className="modal-backdrop" onClick={() => setSelected(null)}>
          <div className="modal wide" onClick={(e) => e.stopPropagation()}>
            <h2>Report {selected.id.slice(0, 8)}</h2>
            <p>Đối tượng: {selected.target_type} · {selected.target_id} · Lý do: {selected.reason}</p>
            {selected.detail && <p>Chi tiết: {selected.detail}</p>}
            <p className="auth-sub">Tác giả ẩn danh (nếu có) chỉ hiện ở màn hình này và được ghi nhật ký.</p>
            <pre className="evidence">{JSON.stringify(selected.evidence_snapshot ?? "Đã xóa bằng chứng", null, 2)}</pre>
            {selected.status === "OPEN" && (
              <div className="admin-actions">
                <button className="ghost-btn" onClick={() => {
                  if (confirm("Bác bỏ report? Bằng chứng sẽ bị xóa và cờ giảm tốc sẽ được gỡ.")) {
                    resolve.mutate({ id: selected.id, dismissed: true, action: "DISMISSED", reason: "Bác bỏ report" });
                  }
                }}>Bác bỏ</button>
                <button className="ghost-btn" disabled={resolve.isPending}
                  onClick={() => resolve.mutate({ id: selected.id, dismissed: false, action: "HIDE_CONTENT", reason: "Ẩn nội dung vi phạm" })}>
                  Ẩn nội dung
                </button>
                {(isAdmin || can(me.data, "USER_SUSPEND")) && (
                  <button className="ghost-btn" onClick={() => setReasonRequest({
                    title: "Khóa tài khoản 7 ngày",
                    onConfirm: async (reason) => { await resolve.mutateAsync({ id: selected.id, dismissed: false, action: "SUSPEND_7D", reason }); },
                  })}>Khóa 7 ngày</button>
                )}
                {isAdmin && (
                  <button className="danger-btn" onClick={() => setReasonRequest({
                    title: "BAN vĩnh viễn", danger: true, hint: "Xóa toàn bộ dữ liệu và chặn đăng nhập lại.",
                    onConfirm: async (reason) => { await resolve.mutateAsync({ id: selected.id, dismissed: false, action: "BAN", reason }); },
                  })}>BAN</button>
                )}
              </div>
            )}
          </div>
        </div>
      )}
      {reasonRequest && <ReasonModal request={reasonRequest} onClose={() => setReasonRequest(null)} />}
    </div>
  );
}
