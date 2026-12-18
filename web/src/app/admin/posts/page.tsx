"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { api } from "@/lib/api/client";
import { AdminGate, can, ReasonModal, TableStates, useMyPermissions, type ReasonConfirm } from "@/components/admin-kit";

type AdminPost = {
  id: string; type: string; is_anonymous: boolean; status: string; content: string;
  reaction_count: number; comment_count: number; created_at: string; author_id: string;
  author_created_at: string; pendingReasons: string[];
};

export default function AdminPosts() {
  return (
    <AdminGate perm={["POST_REVIEW", "CONTENT_HIDE"]}>
      <Posts />
    </AdminGate>
  );
}

function Posts() {
  const qc = useQueryClient();
  const me = useMyPermissions();
  const [status, setStatus] = useState("PENDING");
  const [reasonRequest, setReasonRequest] = useState<ReasonConfirm | null>(null);
  const posts = useQuery({
    queryKey: ["admin-posts", status],
    queryFn: () => api<AdminPost[]>(`/admin/posts?status=${status}`),
  });
  const act = useMutation({
    mutationFn: ({ id, action, reason }: { id: string; action: string; reason?: string }) =>
      api(`/admin/posts/${id}/${action}`, "POST", reason ? { reason } : {}),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["admin-posts"] }),
  });

  return (
    <div className="page">
      <h1>Bài chờ duyệt</h1>
      <div className="tabs">
        {["PENDING", "HIDDEN"].map((s) => (
          <button key={s} className={status === s ? "tab active" : "tab"} onClick={() => setStatus(s)}>
            {s === "PENDING" ? "Chờ duyệt" : "Đã ẩn"}
          </button>
        ))}
      </div>
      <TableStates query={posts} empty="Không có bài nào ở trạng thái này.">
        <div className="admin-table-wrap">
          <table className="admin-table">
            <thead><tr><th>Loại</th><th>Nội dung</th><th>Lý do vào hàng chờ</th><th>Thời gian</th><th>Thao tác</th></tr></thead>
            <tbody>
              {posts.data?.map((p) => (
                <tr key={p.id}>
                  <td>{p.type}{p.is_anonymous ? " · ẩn danh" : ""}</td>
                  <td className="cell-content">{p.content.slice(0, 160)}</td>
                  <td>{p.pendingReasons.length ? p.pendingReasons.join(", ") : "—"}</td>
                  <td>{new Date(p.created_at).toLocaleString("vi-VN")}</td>
                  <td className="admin-actions">
                    {status === "PENDING" && can(me.data, "POST_REVIEW") && (
                      <>
                        <button className="follow-button" disabled={act.isPending} onClick={() => act.mutate({ id: p.id, action: "approve" })}>Duyệt</button>
                        <button className="danger-btn" onClick={() => setReasonRequest({
                          title: "Từ chối bài viết", danger: true,
                          onConfirm: async (reason) => { await act.mutateAsync({ id: p.id, action: "reject", reason }); },
                        })}>Từ chối</button>
                      </>
                    )}
                    {status === "HIDDEN" && can(me.data, "CONTENT_HIDE") && (
                      <button className="follow-button" disabled={act.isPending} onClick={() => act.mutate({ id: p.id, action: "unhide" })}>Hiện lại</button>
                    )}
                    {status === "PENDING" && !can(me.data, "POST_REVIEW") && can(me.data, "CONTENT_HIDE") && (
                      <button className="danger-btn" onClick={() => setReasonRequest({
                        title: "Ẩn bài viết", danger: true,
                        onConfirm: async () => { await act.mutateAsync({ id: p.id, action: "hide" }); },
                      })}>Ẩn</button>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </TableStates>
      {reasonRequest && <ReasonModal request={reasonRequest} onClose={() => setReasonRequest(null)} />}
    </div>
  );
}
