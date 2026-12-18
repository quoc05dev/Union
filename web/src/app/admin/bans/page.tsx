"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api/client";
import { AdminGate, TableStates } from "@/components/admin-kit";

type BanRow = { google_sub: string; google_sub_full: string; reason: string; banned_at: string };

export default function AdminBans() {
  return (
    <AdminGate>
      <Bans />
    </AdminGate>
  );
}

function Bans() {
  const qc = useQueryClient();
  const bans = useQuery({ queryKey: ["admin-bans"], queryFn: () => api<BanRow[]>("/admin/bans") });
  const unban = useMutation({
    mutationFn: (googleSub: string) => api(`/admin/bans/${encodeURIComponent(googleSub)}`, "DELETE"),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["admin-bans"] }),
  });

  return (
    <div className="page">
      <h1>Danh sách cấm</h1>
      <p className="subheading">
        Chỉ lưu định danh tối thiểu. Nhắc rà soát định kỳ mỗi 12 tháng theo quy định lưu trữ dữ liệu.
      </p>
      <TableStates query={bans} empty="Không có tài khoản nào bị cấm.">
        <div className="admin-table-wrap">
          <table className="admin-table">
            <thead><tr><th>Google sub (che bớt)</th><th>Lý do</th><th>Thời điểm cấm</th><th></th></tr></thead>
            <tbody>
              {bans.data?.map((b) => (
                <tr key={b.google_sub_full}>
                  <td>{b.google_sub}</td>
                  <td>{b.reason}</td>
                  <td>{new Date(b.banned_at).toLocaleString("vi-VN")}</td>
                  <td>
                    <button className="ghost-btn" disabled={unban.isPending}
                      onClick={() => confirm(`Gỡ cấm ${b.google_sub}? Họ có thể đăng ký lại.`) && unban.mutate(b.google_sub_full)}>
                      Gỡ cấm
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </TableStates>
    </div>
  );
}
