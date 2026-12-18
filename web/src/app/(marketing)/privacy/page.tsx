import Link from "next/link";
import type { Metadata } from "next";

export const metadata: Metadata = {
  title: "Chính sách dữ liệu cá nhân — Union",
  robots: { index: false, follow: false },
};

export default function PrivacyPage() {
  return (
    <main className="auth-shell">
      <div className="auth-card wide privacy">
        <Link href="/" className="brand"><span className="brand-mark">u</span><span>union</span></Link>
        <h1>Chính sách dữ liệu cá nhân</h1>
        <p className="auth-sub">Phiên bản 2026-12 · áp dụng từ khi bạn đồng ý lúc đăng nhập.</p>
        <h3>1. Dữ liệu thu thập</h3>
        <p>Email Google, tên hiển thị, ngày sinh (kiểm tra đủ 18 tuổi), giới tính, cơ sở/khoa/khóa, ảnh hồ sơ và nội dung bạn đăng. Không thu thập thẻ sinh viên, CCCD hay mã sinh viên. Mọi ảnh được xóa định vị EXIF/GPS trước khi lưu.</p>
        <h3>2. Mục đích xử lý</h3>
        <p>Vận hành tính năng kết nối (Connect, Secret Crush, Chat), bảng tin Pulse, bảo vệ an toàn cộng đồng (Block/Report, kiểm duyệt) và gửi thông báo.</p>
        <h3>3. Ẩn danh</h3>
        <p>Bài/bình luận ẩn danh không hiển thị danh tính với người dùng khác; thông báo liên quan không chứa thông tin nhận diện tác giả. Danh tính chỉ được cung cấp cho quản trị viên trong phạm vi xử lý report có ghi nhật ký.</p>
        <h3>4. Lưu trữ & xóa</h3>
        <p>Bạn có thể xóa tài khoản bất cứ lúc nào trong mục Passport. Tài khoản sạch được xóa ngay (ảnh và dữ liệu); tài khoản đang có report mở bị ẩn và xóa trong tối đa 7 ngày. Thông báo lưu 90 ngày; report đã xử lý lưu 12 tháng.</p>
        <h3>5. Bên thứ ba</h3>
        <p>Google (đăng nhập), Cloudflare R2 (ảnh, bucket private), Firebase (thông báo đẩy — không chứa nội dung tin nhắn). Máy chủ đặt tại Việt Nam; việc chuyển dữ liệu xuyên biên giới tuân thủ Luật 91/2025/QH15 và Nghị định 356/2025/NĐ-CP.</p>
        <h3>6. Quyền của bạn</h3>
        <p>Xem/chỉnh sửa hồ sơ ngay trong app; rút lại đồng ý bằng cách xóa tài khoản; yêu cầu bản sao dữ liệu qua email hỗ trợ. Phản hồi trong 02 ngày làm việc.</p>
        <p className="auth-sub">Liên hệ: support@union.vn</p>
      </div>
    </main>
  );
}
