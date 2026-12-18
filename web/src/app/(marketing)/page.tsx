import Link from "next/link";

export default function Landing() {
  return (
    <main className="landing">
      <header className="landing-nav">
        <div className="brand"><span className="brand-mark">u</span><span>union</span></div>
        <nav>
          <Link href="/waitlist">Waitlist</Link>
          <Link href="/pulse">Bảng tin</Link>
          <Link href="/login" className="create-button">Đăng nhập</Link>
        </nav>
      </header>
      <section className="landing-hero">
        <p className="eyebrow">DÀNH CHO SINH VIÊN UNETI · 18+</p>
        <h1>Gặp đúng người,<br />ngay quanh trường mình.</h1>
        <p className="subheading">
          Hẹn hò, kết bạn, tìm bạn học và đọc chuyện trường — trong một app.
          Blind Chat không áp lực, Secret Crush không lộ danh tính, bảng tin ẩn danh an toàn.
        </p>
        <div className="landing-cta">
          <Link href="/login" className="create-button">Vào Union</Link>
          <Link href="/waitlist" className="ghost-btn">Đăng ký waitlist</Link>
        </div>
        <div className="landing-cards">
          <div className="post-card peach"><span className="post-tag">PULSE</span><h2>Bảng tin trường</h2><p className="post-body">Confession ẩn danh, hỏi đáp, pass đồ, tìm ở ghép — lọc theo cơ sở Minh Khai / Lĩnh Nam / Nam Định.</p></div>
          <div className="post-card lavender"><span className="post-tag">CONNECT</span><h2>Date · BFF · Study</h2><p className="post-body">Ba chế độ kết nối, Blind Chat mở ảnh khi cả hai sẵn sàng, Secret Crush chỉ lộ khi đôi bên cùng chọn.</p></div>
          <div className="post-card peach"><span className="post-tag">AN TOÀN</span><h2>Không gian an toàn</h2><p className="post-body">Block/Report mọi nơi, ẩn danh thật sự, ảnh xóa định vị GPS, không bắt xác thực thẻ sinh viên.</p></div>
        </div>
      </section>
      <footer className="landing-footer">
        <Link href="/privacy">Chính sách dữ liệu cá nhân</Link> · <span>Union — bắt đầu tại UNETI</span>
      </footer>
    </main>
  );
}
