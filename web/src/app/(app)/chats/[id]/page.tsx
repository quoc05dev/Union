import { Suspense } from "react";
import ChatRoom from "./chat-room";

export const instant = false;

export default function Page({ params }: { params: Promise<{ id: string }> }) {
  return (
    <Suspense fallback={<p className="empty">Đang tải phòng chat…</p>}>
      <ChatRoom params={params} />
    </Suspense>
  );
}
