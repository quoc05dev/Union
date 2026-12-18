import { Suspense } from "react";
import UserProfile from "./user-profile";

export const instant = false;

export default function Page({ params }: { params: Promise<{ id: string }> }) {
  return (
    <Suspense fallback={<p className="empty">Đang tải hồ sơ…</p>}>
      <UserProfile params={params} />
    </Suspense>
  );
}
