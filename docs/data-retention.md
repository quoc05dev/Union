# Udate – Quy định xóa và lưu trữ dữ liệu

> Căn cứ pháp lý: **Luật Bảo vệ dữ liệu cá nhân 2025 (91/2025/QH15)** và **Nghị định 356/2025/NĐ-CP** (có hiệu lực từ `01/01/2026`). Thời hạn xử lý yêu cầu của chủ thể dữ liệu căn cứ theo Điều 5 Nghị định 356/2025/NĐ-CP.
> Lưu ý: Tài liệu kỹ thuật nội bộ, cần rà soát cùng tư vấn pháp lý trước khi mở rộng thương mại quy mô lớn.

---

## 1. Nguyên tắc cốt lõi

1. **Thu thập tối thiểu:** Chỉ thu thập dữ liệu cần cho tính năng đang vận hành. Không thu thập thẻ sinh viên, CCCD hay mã sinh viên.
2. **Có thời hạn rõ ràng:** Mọi loại dữ liệu đều có thời hạn lưu trữ xác định (Mục 3); hết hạn là xóa tự động.
3. **Giới hạn độ tuổi 18+:** Dịch vụ chỉ dành cho người từ đủ 18 tuổi trở lên. Chặn ngay tại bước tạo hồ sơ; nếu phát hiện tài khoản khai gian tuổi dưới 18 thì xóa ngay lập tức.
4. **Ghi nhận sự đồng ý:** Thời điểm đồng ý và phiên bản chính sách được lưu tại `users.consented_at` và `users.privacy_version`. Việc rút lại sự đồng ý đồng nghĩa với xóa tài khoản.
5. **Xóa thực sự (Hard Delete):** Xóa dữ liệu là xóa cả bản ghi trong PostgreSQL lẫn file ảnh trên Cloudflare R2. Có đúng **hai ngoại lệ** được giữ lại theo thời hạn nhằm ngăn tái phạm và xử lý hành vi xâm phạm người khác:
   - **(a) Danh sách cấm (`banned_accounts`):** chỉ giữ `google_sub`, lý do và thời điểm cấm đối với tài khoản bị khóa vĩnh viễn.
   - **(b) Hồ sơ báo cáo vi phạm (`reports`):** khi người gửi report tự xóa tài khoản, cột `reporter_id` được gỡ về `NULL` (khử liên kết tới người gửi), nhưng nội dung tố cáo và bằng chứng vi phạm của đối tượng bị báo cáo (`evidence_snapshot`) được giữ lại cho tới khi xử lý xong và hết thời hạn lưu trữ report ở Mục 3.

---

## 2. Quy trình xóa tài khoản

| Trường hợp | Cách xử lý kỹ thuật | Thời hạn |
| :-- | :-- | :-- |
| **Người dùng tự xóa (`DELETE /me`) – không có report đang mở** | Xác nhận rõ không thể hoàn tác. **(1)** Xóa toàn bộ ảnh trên R2 theo tiền tố `photos/{uid}/` và `posts/{uid}/` trước. **(2)** Xóa dòng `users` trong 1 transaction (tự động `CASCADE` xóa sạch hồ sơ, ảnh, swipe, match, crush, hội thoại, tin nhắn, bài viết, bình luận, block, thông báo của họ và thông báo của người khác có `actor_user_id = uid`, device token, refresh token; riêng các report mà họ đã gửi chuyển `reporter_id = NULL` để không làm mất báo cáo vi phạm đang chờ xử lý). **(3)** Ghi dòng `DELETE <user_id> <timestamp>` vào `deletions.log`. | Ngay lập tức |
| **Người dùng tự xóa (`DELETE /me`) – ĐANG CÓ report `OPEN` nhắm vào họ** | Chống hành vi quấy rối/lừa đảo rồi xóa tài khoản ngay để phi tang và đăng ký lại: **(1)** Thu hồi ngay mọi `refresh_tokens`, chuyển `users.status = 'PENDING_DELETION'`, ghi `deletion_requested_at = now()`, ẩn tức thì khỏi mọi API đọc của người dùng khác. **(2)** Đưa lên đầu hàng chờ Admin xử lý trong vòng tối đa **7 ngày**: nếu vô tội/nhắc nhở → chạy luồng xóa sạch ở trên; nếu vi phạm mức `BAN` → ghi `google_sub` vào `banned_accounts` rồi chạy luồng xóa sạch dữ liệu. Quá 7 ngày chưa xử lý → job tự động xóa sạch dữ liệu. | Ẩn ngay lập tức; xóa hẳn trong tối đa 7 ngày (trong hạn 20 ngày của NĐ 356) |
| **Yêu cầu qua email** | Xác minh yêu cầu được gửi từ đúng địa chỉ email gắn với tài khoản, sau đó thực hiện quy trình xóa như trên. | Phản hồi trong 02 ngày làm việc; hoàn tất trong 20 ngày |
| **Không hoạt động 12 tháng liên tục** | Job hằng ngày kiểm tra `profiles.last_active_at`, gửi email báo trước và đánh dấu `users.inactivity_notice_at`. Sau 30 ngày không đăng nhập lại → xóa sạch dữ liệu như trên. | Tự động theo job hằng ngày |
| **Bị Admin khóa vĩnh viễn (`BAN`)** | Ghi `(google_sub, reason, banned_by, banned_at)` vào `banned_accounts` + ghi `admin_audit_log`, xóa sạch ảnh R2, xóa dòng `users`, và ghi dòng `BAN <user_id> <google_sub> <timestamp> <reason>` vào `deletions.log` (để nếu phải khôi phục DB từ bản backup cũ thì lệnh cấm vẫn được nạp lại). | Ngay khi Admin ra quyết định |

> **Vì sao xóa R2 trước, PostgreSQL sau?** Để tránh bỏ sót file ảnh cá nhân mồ côi trên R2 nếu bước sau gặp lỗi. Nếu xóa R2 xong mà kết nối DB gặp sự cố hiếm gặp, người dùng thấy thông báo lỗi và bấm xóa lại (thao tác xóa theo tiền tố trên R2 là idempotent).

> **Cơ sở pháp lý cho hai ngoại lệ ở Mục 1.5 (`banned_accounts` và `reports` đã gỡ `reporter_id`):** Dự kiến áp dụng theo điểm a khoản 1 Điều 19 Luật Bảo vệ dữ liệu cá nhân 2025 (xử lý dữ liệu trong trường hợp khẩn cấp/cần thiết để bảo vệ quyền và lợi ích hợp pháp của chủ thể dữ liệu khác trước hành vi quấy rối, lừa đảo). Cần xác nhận thêm với tư vấn pháp lý khi vận hành chính thức.

---

## 3. Thời hạn lưu trữ từng loại dữ liệu

| Dữ liệu | Thời hạn lưu trữ | Cơ chế xóa |
| :-- | :-- | :-- |
| Hồ sơ, ảnh, swipe, match, crush đang chờ, hội thoại, tin nhắn, bài viết, bình luận, block | Đến khi tài khoản bị xóa | `ON DELETE CASCADE` từ `users` + xóa tiền tố R2 |
| Tài khoản ở trạng thái `PENDING_DELETION` | Tối đa 7 ngày kể từ `deletion_requested_at` | Admin giải quyết report hoặc job hằng ngày tự xóa |
| Secret Crush đã hết hạn (`EXPIRED`) hoặc đã hủy (`CANCELLED`) | 90 ngày kể từ khi hết hạn/hủy | Job dọn dẹp hằng ngày |
| Refresh token đã hết hạn hoặc đã thu hồi | 30 ngày | Job dọn dẹp hằng ngày |
| Thông báo trong app (`notifications`) | 90 ngày | Job dọn dẹp hằng ngày |
| Report đã xử lý (`RESOLVED` / `DISMISSED`, bao gồm cả `evidence_snapshot`) | 12 tháng kể từ `handled_at` (riêng `evidence_snapshot` của report bị bác bỏ `DISMISSED` xóa ngay khi đóng report) | Job dọn dẹp hằng ngày |
| Device token (`device_tokens`) | Đến khi đăng xuất hoặc FCM báo token không còn hiệu lực | Xóa khi logout / khi gửi FCM nhận lỗi `UNREGISTERED` |
| Danh sách cấm (`banned_accounts`) | Trong thời gian lệnh cấm còn hiệu lực (Admin rà soát định kỳ mỗi 12 tháng) | Admin gỡ cấm |
| Nhật ký thao tác quản trị (`admin_audit_log`) | 12 tháng | Job dọn dẹp hằng ngày |
| OTP, rate-limit, quota ngày, presence, cache ứng viên | 60 giây – 24 giờ theo bảng TTL trong [architecture.md](./architecture.md) | Redis TTL tự xóa |
| Ảnh tải tạm trong `tmp/` trên R2 | 24 giờ | Quy tắc Object Lifecycle của bucket R2 |
| Nhật ký truy cập Caddy | 30 ngày | `logrotate` trên VPS |
| Lỗi ứng dụng trên Sentry | Theo chu kỳ lưu mặc định của gói Sentry (`send-default-pii: false`) | Sentry tự xóa |
| Bản sao lưu DB (`udate-backups`) | Bản giờ giữ 24 giờ; bản 00:00 hằng đêm giữ 14 ngày | Quy tắc dọn tự động / R2 lifecycle |
| Nhật ký xóa tài khoản (`deletions.log`) | 14 ngày (khớp chính xác vòng đời bản sao lưu DB dài nhất) | Cắt tự động theo ngày |

---

## 4. Phân quyền truy cập dữ liệu & chuyển dữ liệu xuyên biên giới

Theo khoản 2 Điều 4 Nghị định 356/2025/NĐ-CP, việc truy cập dữ liệu được giới hạn nghiêm ngặt:

| Vai trò | Được phép xem | Bị chặn xem |
| :-- | :-- | :-- |
| **Người dùng** | Dữ liệu của chính mình; ảnh gốc của người khác **chỉ khi** thỏa điều kiện `canSeeOriginal`. | Email, ngày sinh chính xác của người khác; đường dẫn ảnh gốc khi chưa mở khóa; danh tính tác giả bài/bình luận ẩn danh. |
| **Admin / Moderator (`/admin`)** | Nội dung bị report kèm ngữ cảnh liên quan; danh tính tác giả bài ẩn danh **chỉ bên trong màn hình xử lý report**. | Tin nhắn riêng tư không nằm trong phạm vi bị report; refresh token. |
| **Mã nguồn Backend** | Mỗi module chỉ truy cập gói `internal/` của chính mình, giao tiếp liên module qua interface ở gói gốc (ép bằng `spring-modulith-core` `ApplicationModules.verify()`). | Truy vấn chéo repository hoặc lớp trong `internal/` của module khác. |

- Mọi hành động nhạy cảm của Admin (mở xem chi tiết report ẩn danh, ẩn bài, gỡ ảnh, khóa tạm, cấm vĩnh viễn) đều bắt buộc ghi vào `admin_audit_log`.
- Thông báo đẩy qua FCM không bao giờ chứa nội dung tin nhắn chat.

### Danh mục bên thứ ba xử lý/lưu trữ dữ liệu (chuyển dữ liệu xuyên biên giới)

| Dịch vụ | Dữ liệu tiếp nhận | Biện pháp bảo vệ |
| :-- | :-- | :-- |
| **Google OAuth & FCM** | Định danh đăng nhập Google; device token & tiêu đề thông báo chung | Không gửi nội dung tin nhắn riêng tư qua FCM |
| **Cloudflare R2** | Ảnh hồ sơ, ảnh bài viết, bản sao lưu DB | Bucket `private`, chỉ truy cập qua signed URL ngắn hạn hoặc khóa nội bộ |
| **Resend / Brevo** | Email trường (khi nhận OTP xác thực huy hiệu) & email thông báo hệ thống | Chỉ gửi email giao dịch, không chia sẻ danh sách marketing |
| **Sentry** | Stacktrace lỗi kỹ thuật | Bật `send-default-pii: false`, lọc bỏ header `Authorization` và cookie |
| **Vercel** *(nếu dùng ở giai đoạn beta)* | Lưu lượng truy cập giao diện web | Chuyển về VPS trước khi thu phí thương mại |

> **Nghĩa vụ hồ sơ:** Trước khi mở chính thức cho người dùng thật (hoặc trong vòng 60 ngày kể từ ngày đầu tiên phát sinh chuyển dữ liệu cá nhân xuyên biên giới theo Điều 20 Luật 2025 và Điều 17, 18 Nghị định 356/2025/NĐ-CP), cần hoàn thiện và nộp Hồ sơ đánh giá tác động chuyển dữ liệu cá nhân xuyên biên giới (và Hồ sơ đánh giá tác động xử lý dữ liệu cá nhân theo quy định).

---

## 5. Thực thi quyền của chủ thể dữ liệu (MVP)

| Quyền của người dùng | Cách đáp ứng ở MVP | Thời hạn tối đa (NĐ 356/2025) |
| :-- | :-- | :-- |
| Xem và nhận bản sao dữ liệu của mình | Gửi yêu cầu qua email hỗ trợ từ đúng email tài khoản; Admin xuất dữ liệu JSON và gửi lại (sẽ tự động hóa thành nút tải trực tiếp khi lượng yêu cầu tăng). | Phản hồi trong 02 ngày làm việc; cung cấp trong 10 ngày |
| Chỉnh sửa thông tin cá nhân | Người dùng sửa trực tiếp ngay trong màn hình Hồ sơ. | Tức thời |
| Rút lại sự đồng ý / phản đối xử lý | Thực hiện thông qua chức năng Xóa tài khoản (`DELETE /me`). | Phản hồi trong 02 ngày làm việc; hoàn tất trong 15 ngày |
| Xóa dữ liệu | Tự bấm `DELETE /me` trong app hoặc gửi email yêu cầu (Mục 2). | Phản hồi trong 02 ngày làm việc; hoàn tất trong 20 ngày |
