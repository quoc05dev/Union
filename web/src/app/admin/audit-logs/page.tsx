"use client";

import { useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { api } from "@/lib/api/client";
import { AdminGate, TableStates } from "@/components/admin-kit";

type Log = { id: number; adminId: string; action: string; targetType: string; targetId: string; reason: string | null; createdAt: string };

export default function AdminAuditLogs() {
  return (
    <AdminGate>
      <AuditLogs />
    </AdminGate>
  );
}

function AuditLogs() {
  const [action, setAction] = useState("");
  const logs = useQuery({
    queryKey: ["admin-audit", action],
    queryFn: () => api<Log[]>(`/admin/audit-logs${action ? `?action=${encodeURIComponent(action)}` : ""}`),
  });
  return (
    <div className="page">
      <h1>Nhật ký quản trị</h1>
      <p className="subheading">Admin thấy toàn bộ; quản trị viên chỉ thấy thao tác của chính mình.</p>
      <div className="search-row">
        <input value={action} onChange={(e) => setAction(e.target.value)} placeholder="Lọc theo hành động (vd: RESOLVE_REPORT)…" />
      </div>
      <TableStates query={logs} empty="Chưa có thao tác quản trị nào.">
        <div className="admin-table-wrap">
          <table className="admin-table">
            <thead><tr><th>Thời gian</th><th>Người làm</th><th>Hành động</th><th>Đối tượng</th><th>Lý do</th></tr></thead>
            <tbody>
              {logs.data?.map((l) => (
                <tr key={l.id}>
                  <td>{new Date(l.createdAt).toLocaleString("vi-VN")}</td>
                  <td>{l.adminId?.slice(0, 8)}</td><td>{l.action}</td>
                  <td>{l.targetType}:{(l.targetId ?? "").slice(0, 12)}</td><td>{l.reason ?? "—"}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </TableStates>
    </div>
  );
}
