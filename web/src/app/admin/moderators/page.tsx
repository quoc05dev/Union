"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { api } from "@/lib/api/client";
import { AdminGate, TableStates } from "@/components/admin-kit";

type Moderator = { id: string; email: string; role: string; display_name: string | null; permissions: string[] };
type UserRow = { id: string; email: string; role: string; display_name: string | null };

const ALL_PERMISSIONS = ["POST_REVIEW", "CONTENT_HIDE", "REPORT_HANDLE", "PHOTO_REMOVE", "USER_SUSPEND"];

export default function AdminModerators() {
  return (
    <AdminGate>
      <Moderators />
    </AdminGate>
  );
}

function Moderators() {
  const qc = useQueryClient();
  const [search, setSearch] = useState("");
  const [selected, setSelected] = useState<UserRow | null>(null);
  const [draft, setDraft] = useState<string[]>([]);
  const [error, setError] = useState("");

  const mods = useQuery({ queryKey: ["admin-moderators"], queryFn: () => api<Moderator[]>("/admin/moderators") });
  const users = useQuery({
    queryKey: ["admin-users", search],
    queryFn: () => api<UserRow[]>(`/admin/users?q=${encodeURIComponent(search)}`),
    enabled: search.length >= 2,
  });
  const changeRole = useMutation({
    mutationFn: ({ id, role, permissions }: { id: string; role: string; permissions: string[] }) =>
      api(`/admin/users/${id}/role`, "PUT", { role, permissions, reason: "Cấp/thu quyền quản trị viên" }),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ["admin-moderators"] });
      qc.invalidateQueries({ queryKey: ["my-permissions"] });
      qc.invalidateQueries({ queryKey: ["admin-users"] });
      setSelected(null);
      setSearch("");
    },
    onError: (e) => setError(e instanceof Error ? e.message : "Không đổi được vai trò"),
  });
  const toggleDraft = (p: string) =>
    setDraft((d) => (d.includes(p) ? d.filter((x) => x !== p) : [...d, p]));

  return (
    <div className="page">
      <h1>Quản trị viên</h1>
      <p className="subheading">Cấp từng quyền cho sinh viên tin cậy. Thu quyền có hiệu lực ngay request kế tiếp.</p>
      {error && <p className="form-error">{error}</p>}

      <h3 className="section-title">Thêm / sửa quyền</h3>
      <div className="search-row">
        <input value={search} onChange={(e) => setSearch(e.target.value)} placeholder="Tìm user theo email / tên…" />
      </div>
      {selected ? (
        <div className="create-form">
          <strong>{selected.display_name ?? selected.email} ({selected.email})</strong>
          <div className="chips">
            {ALL_PERMISSIONS.map((p) => (
              <button key={p} className={draft.includes(p) ? "chip on" : "chip"} onClick={() => toggleDraft(p)}>{p}</button>
            ))}
          </div>
          <div className="admin-actions">
            <button className="create-button" disabled={changeRole.isPending}
              onClick={() => changeRole.mutate({ id: selected.id, role: "MODERATOR", permissions: draft })}>
              Lưu quyền quản trị viên
            </button>
            <button className="ghost-btn" onClick={() => setSelected(null)}>Hủy</button>
          </div>
        </div>
      ) : (
        search.length >= 2 && (
          <TableStates query={users} empty="Không tìm thấy người dùng.">
            {users.data?.map((u) => (
              <div key={u.id} className="match-row">
                <div className="person-info"><strong>{u.display_name ?? "—"}</strong><span>{u.email} · {u.role}</span></div>
                <button className="follow-button" onClick={() => { setSelected(u); setDraft([]); }}>Chọn</button>
              </div>
            ))}
          </TableStates>
        )
      )}

      <h3 className="section-title">Danh sách quản trị viên</h3>
      <TableStates query={mods} empty="Chưa có quản trị viên nào.">
        <div className="admin-table-wrap">
          <table className="admin-table">
            <thead><tr><th>Email</th><th>Tên</th><th>Vai trò</th><th>Quyền</th><th></th></tr></thead>
            <tbody>
              {mods.data?.map((m) => (
                <tr key={m.id}>
                  <td>{m.email}</td><td>{m.display_name ?? "—"}</td><td>{m.role}</td>
                  <td>{m.permissions.join(", ") || "—"}</td>
                  <td>
                    {m.role === "MODERATOR" && (
                      <button className="ghost-btn" onClick={() => {
                        if (confirm(`Hạ ${m.email} về người dùng và xóa mọi quyền?`)) {
                          changeRole.mutate({ id: m.id, role: "USER", permissions: [] });
                        }
                      }}>Hạ về người dùng</button>
                    )}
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
