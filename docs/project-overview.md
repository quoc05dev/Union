# Udate – Mô tả dự án

> **Mạng kết nối sinh viên trong trường (18+):** hẹn hò, kết bạn, tìm bạn học và chia sẻ chuyện trường trong một app. Bắt đầu tại **ĐH Kinh tế – Kỹ thuật Công nghiệp (UNETI)**.

---

## 1. Tầm nhìn

Trở thành nơi sinh viên **gặp được người thật, quanh mình, đúng lúc mình cần**, dù là người yêu, bạn thân, bạn học nhóm hay bạn đi chung xe. Hẹn hò chỉ là một phần, không phải toàn bộ sản phẩm.

## 2. Vấn đề

| Vấn đề | Hiện trạng |
| :-- | :-- |
| App hẹn hò (Tinder, Bumble) không hợp sinh viên | Người lạ khắp thành phố, nhiều tài khoản ảo, mang tiếng "app tìm người yêu", bị ngại khi người quen thấy. |
| Group / page Confession trên Facebook | Rác quảng cáo, cò trọ, lừa đảo; bài trôi sau vài giờ; không lọc được theo cơ sở/khoa/giờ rảnh; tương tác dễ bị bạn bè, gia đình nhìn thấy. |
| Muốn làm quen nhưng ngại mở lời | Thiếu "cái cớ" tự nhiên để bắt chuyện với người cùng trường. |
| Vòng đời app hẹn hò ngắn | Có người yêu là xóa app. |

## 3. Đối tượng

- **Chỉ dành cho người từ đủ 18 tuổi trở lên** (kiểm tra và chặn ngay tại bước tạo hồ sơ).
- **Giai đoạn đầu:** sinh viên UNETI ở 3 cơ sở **Minh Khai, Lĩnh Nam (Hà Nội) và Nam Định**, 18–24 tuổi.
- UNETI có cả khối Kinh tế lẫn Kỹ thuật nên tỷ lệ nam/nữ tương đối cân bằng ngay từ đầu.
- **Về sau:** mở rộng sang các trường lân cận (HUBT, Bách – Kinh – Xây, ĐH Mở…), các cụm đại học lớn và mạng lưới cựu sinh viên trẻ. *(Lưu ý: khi chưa bắt buộc xác thực thì trường học là thông tin tự khai báo kết hợp bộ lọc huy hiệu xác thực; chính sách này sẽ được rà soát lại khi mở đa trường).*

## 4. Giá trị cốt lõi

1. **Gần:** tập trung theo trường/cụm trường, lọc được theo cơ sở, khoa, khóa nên hẹn gặp thật rất dễ.
2. **Không áp lực:** Blind Chat (ảnh mờ, nói chuyện hợp mới mở) và Secret Crush (cả hai cùng chọn mới lộ, chống dò danh tính).
3. **Nhiều lý do để mở app:** không chỉ hẹn hò mà còn kết bạn, tìm bạn học, đọc confession, tìm người vừa lướt qua.
4. **Vào là dùng ngay:** đăng nhập Google 1 chạm, điền hồ sơ tối thiểu, dùng được ngay. **Không bắt chụp thẻ sinh viên.**

## 5. Tính năng – 4 trụ cột

| Tab | Tính năng | Vai trò |
| :-- | :-- | :-- |
| **Pulse** (Bảng tin) | Confession có thể ẩn danh, *Missed Connections* (tìm người vừa gặp), hỏi đáp, pass đồ, tìm ở ghép; lọc theo cơ sở | Kéo người dùng mở app mỗi ngày |
| **Connect** (Kết nối) | Swipe theo 3 chế độ **Date / BFF / Study**, Blind Chat, Secret Crush, chat 1-1 | Kết nối sâu, nguồn doanh thu chính |
| **Kèo & Map** (giai đoạn 2) | Tạo/tham gia kèo học nhóm, thể thao, đi ăn, đi chung xe giữa 2 cơ sở, Double Date 2-2; ghim trạng thái rảnh vài giờ | Chuyển từ online sang gặp mặt thật |
| **Passport** (Hồ sơ) | Ảnh, prompts, sở thích, huy hiệu xác thực email trường (tùy chọn), điểm uy tín | Xây dựng niềm tin |

## 6. Phạm vi MVP (10 tuần, 1 người)

**Có:**
- **Chỉ dùng Google Sign-In**, onboarding dưới 60 giây (đủ 18 tuổi, đồng ý chính sách dữ liệu, tên, giới tính, cơ sở, khoa, ít nhất 1 ảnh).
- Pulse: khi chưa đăng nhập chỉ hiện thẻ tiêu đề (không lộ chữ nào của bài ẩn danh) và cắt ngắn bài công khai kèm `noindex`; đăng bài/bình luận ẩn danh, reaction, Missed Connection khi đã có hồ sơ.
- Connect: feed theo chế độ, swipe, match, Blind Chat (mở ảnh khi cả hai đồng ý).
- Secret Crush (giới hạn lượt tạo mới theo ngày + thông báo tổng hợp 20:00 mỗi tối) + link mời chung qua Messenger/Zalo.
- Chat realtime 1-1, thông báo đẩy (không kèm nội dung tin nhắn trên màn hình khóa).
- Block, Report (lưu bản chụp bằng chứng `evidence_snapshot`), xóa tài khoản (`DELETE /me`), trang admin xử lý vi phạm có nhật ký kiểm duyệt.
- Huy hiệu xác thực qua email trường (**tùy chọn** – nằm đầu danh sách cắt giảm nếu trễ tiến độ hoặc UNETI chưa cấp email).

**Chưa làm:** Đăng ký email/mật khẩu, Kèo & Live Map (PostGIS), chat nhóm, gói trả phí, đi chung xe, Match Drop, AI gợi ý, bản iOS App Store riêng (người dùng iPhone dùng qua PWA có Web Push trên iOS 16.4+).

## 7. Nguyên tắc onboarding và an toàn

Người mới rất ghét phải chụp giấy tờ xác thực, nên Udate **giảm ma sát ở cửa nhưng kiểm soát chặt sau khi vào**:

| Cơ chế | Cách làm |
| :-- | :-- |
| Chỉ đăng nhập Google | Chặn đăng ký chiếm trước email của người khác và chặn tạo tài khoản clone miễn phí qua `+alias`. |
| Đủ 18 tuổi & có ảnh | Chặn dưới 18 tuổi ngay khi nhập ngày sinh; bắt buộc có ít nhất 1 ảnh mới được tương tác. |
| Huy hiệu & bộ lọc xác thực | Ai xác nhận email trường có dấu tích và được ưu tiên; người cần an toàn tự bật bộ lọc *"chỉ người đã xác thực"*. |
| Giới hạn tài khoản mới | Trong 3 ngày đầu: ít lượt like và tin nhắn chủ động hơn; bài đăng đầu tiên vào hàng chờ duyệt. |
| Report không bị vũ khí hóa | Đủ report (từ tài khoản ≥ 3 ngày) chỉ **tự động ẩn nội dung / giảm tốc gửi tin**; việc khóa tài khoản luôn do Admin quyết định. |
| Chống xóa acc trốn vi phạm | Tài khoản sạch bấm xóa được xóa ngay; tài khoản đang có report mở bị ẩn ngay và giữ tối đa 7 ngày để Admin xử lý trước khi xóa hoặc đưa vào danh sách cấm. |
| Bảo vệ mọi ảnh tải lên | Cả ảnh hồ sơ và ảnh bài viết đều kiểm tra kích thước chống tràn bộ nhớ, xóa định vị EXIF/GPS; ảnh mờ tạo ở server. |

## 8. Vì sao chọn Udate thay vì Facebook hay Tinder?

| | Facebook Group / Confession | Tinder / Bumble | **Udate** |
| :-- | :-- | :-- | :-- |
| Phạm vi | Lẫn cò trọ, quảng cáo, spam | Cả thành phố | **Tập trung theo trường/cụm trường + bộ lọc huy hiệu xác thực** |
| Riêng tư với người quen | Hiện lên newsfeed bạn bè, gia đình | Ngại bị bạn cùng lớp thấy | **Tách khỏi Facebook, có Blind Chat và Secret Crush** |
| Tìm đúng người, đúng lúc | Bài trôi, không lọc được | Chỉ có hẹn hò | **Lọc theo cơ sở/khoa, 3 chế độ, kèo theo giờ** |
| Lý do mở app hằng ngày | Đọc tin | Swipe | **Bảng tin trường + kết nối** |

> **Không thay thế Facebook mà dùng Facebook làm phễu:** link Secret Crush và thẻ tiêu đề bài Pulse (*"Confession mới tại Cơ sở Minh Khai · 18 bình luận"*) được chia sẻ lên group trường để kích thích tò mò kéo người dùng đăng nhập xem.

## 9. Mô hình doanh thu (từ tháng thứ 9 trở đi)

1. **Gói Plus** (khoảng 29k/tháng): xem ai đã thích mình, thêm lượt crush mỗi ngày, bộ lọc nâng cao.
2. **Đối tác quanh trường:** quán cà phê, trà sữa, quán ăn, sân thể thao trả phí để được gợi ý trong kèo và phát voucher.
3. **Tài trợ sự kiện:** nhãn hàng nhắm tới Gen Z tài trợ các đợt Match Drop (Valentine, chào tân sinh viên).

*(Lưu ý hạ tầng: khi bắt đầu thu tiền thương mại, chuyển frontend Next.js từ Vercel Free về chạy chung trên VPS với Caddy).*

## 10. Công nghệ

| Thành phần | Công nghệ |
| :-- | :-- |
| Backend | Spring Boot 3 (Java 21), Modular Monolith (kiểm tra ranh giới bằng Spring Modulith test) |
| Web / App | Next.js (PWA cho Web & iOS 16.4+) + Capacitor (Android); cân nhắc Expo khi mở rộng |
| Dữ liệu | PostgreSQL 16 (thêm PostGIS ở giai đoạn 2), Redis (`noeviction`) |
| Ảnh & Sao lưu | Cloudflare R2 (`udate-media` private + `udate-backups` sao lưu mỗi giờ) |
| Realtime / Push | WebSocket STOMP, Firebase Cloud Messaging |
| Hạ tầng | 1 VPS chạy Docker Compose, Caddy, GitHub Actions, Uptime Kuma, Sentry (tắt PII) |

Tài liệu chi tiết: [architecture.md](./architecture.md) · [schema.sql](./schema.sql) · [data-retention.md](./data-retention.md) · [runbook.md](./runbook.md) · [decisions.md](./decisions.md)

## 11. Lộ trình

| Giai đoạn | Thời gian | Nội dung | Mục tiêu |
| :-- | :-- | :-- | :-- |
| MVP | Tháng 1 – 2.5 (10 tuần) | Tính năng mục 6 (có danh sách cắt giảm dự phòng) + test bảo mật cốt lõi, diễn tập khôi phục DB, test kín 50–100 SV | App chạy ổn định, an toàn |
| Ra mắt UNETI | Tháng 3–4 | Hoàn tất hồ sơ pháp lý dữ liệu, gom waitlist, ra mắt đồng loạt vào dịp đầu kỳ/lễ | 1.500–3.000 người dùng |
| Gặp mặt thật | Tháng 5–8 | Kèo & Map (PostGIS), Double Date, điểm uy tín; tuyển thêm 2–3 cộng sự | 5.000+ người dùng |
| Kiếm tiền và mở rộng | Tháng 9–12 | Chuyển web về VPS, mở gói Plus, đối tác quán, mở sang các trường lân cận | Có doanh thu đầu tiên |
| Mở rộng | Năm 2 | Phát hành iOS App Store riêng, mở nhiều cụm trường, chế độ cựu sinh viên trẻ | 100.000+ người dùng |

## 12. Chỉ số theo dõi

- **Onboarding:** tỷ lệ hoàn thành hồ sơ ≥ 70%, thời gian trung bình dưới 60 giây.
- **Cân bằng:** tỷ lệ người dùng nữ ≥ 40%.
- **Mức độ dùng:** người dùng hằng ngày / hằng tháng ≥ 20%; giữ chân sau 30 ngày ≥ 25%.
- **Kết nối:** số match mỗi người mỗi tuần; tỷ lệ match có trao đổi tin nhắn qua lại.
- **An toàn:** số report trên 1.000 người dùng; thời gian xử lý report dưới 24 giờ; diễn tập khôi phục sao lưu 1 lần/tháng.

## 13. Rủi ro và cách giảm thiểu

| Rủi ro | Cách giảm thiểu |
| :-- | :-- |
| App vắng lúc mới ra mắt | Gom waitlist rồi mở đồng loạt; Pulse có nội dung trước khi mở Connect. |
| Tài khoản ảo / người ngoài trường / clone phá hoại | Chỉ đăng nhập Google, đủ 18 tuổi, bắt buộc có ảnh, giới hạn tài khoản < 3 ngày, report chỉ tự ẩn bài chứ không tự khóa người, giữ 7 ngày xử lý nếu kẻ bị report bấm xóa tài khoản. |
| Người dùng nữ bị làm phiền | Block/report ở mọi màn hình, bộ lọc `verified_only`, Blind Chat, giới hạn tin nhắn khởi tạo. |
| Làm một mình bị quá tải | Ưu tiên Web PWA + Android trước (chưa ôm iOS native), dùng test tự động cho 4 vùng nhạy cảm nhất, tuyển cộng sự từ tháng thứ 5. |
| Pháp lý & dữ liệu cá nhân | Không thu thập giấy tờ tùy thân, xóa GPS mọi ảnh, ghi nhận sự đồng ý, tuân thủ **Luật Bảo vệ dữ liệu cá nhân 2025 (91/2025/QH15)** và **Nghị định 356/2025/NĐ-CP** (xem [data-retention.md](./data-retention.md)). |
