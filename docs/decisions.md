# Udate – Danh sách quyết định thiết kế (ADR Log)

> Quy ước: Quyết định mới thêm nối tiếp vào cuối bảng. Khi một quyết định cũ thay đổi, không xóa dòng cũ mà ghi chú rõ *"Được thay thế/bổ sung bởi Qxx"* để giữ lịch sử tư duy của dự án.

---

## 1. Các quyết định nền tảng ban đầu

| # | Quyết định | Lý do | Khi nào xem lại |
| :-- | :-- | :-- | :-- |
| Q01 | Kiến trúc Modular Monolith: 1 backend Spring Boot, 1 PostgreSQL | Đủ tải cho vài chục nghìn sinh viên; 1 người vận hành và debug cực nhanh. | Khi cần chạy từ ≥ 2 instance hoặc tách riêng module xử lý media/chat. |
| Q02 | Không bắt xác thực thẻ sinh viên khi mới vào *(cập nhật cách đăng nhập tại Q18)* | Tránh làm rớt người dùng mới ở phễu đầu vào; không phải lưu trữ giấy tờ tùy thân nhạy cảm. | Khi tỷ lệ tài khoản người ngoài trường tăng cao hoặc mở liên trường. |
| Q03 | Access token JWT 15 phút + Refresh token 30 ngày lưu hash, xoay vòng có ân hạn đa tab **15 giây** (`rt:grace`) và thu hồi theo `family_id` nếu dùng lại sau 15 giây | Không bị văng phiên khi người dùng mở 2 tab cùng lúc, nhưng vẫn thu hồi được cả chuỗi phiên nếu token bị đánh cắp thật. | Khi bổ sung cơ chế Passkey / đăng nhập khác. |
| Q04 | Ảnh tải thẳng lên R2 `tmp/` qua presigned URL, backend xử lý hậu kỳ, chỉ trả signed URL TTL 1 giờ | Không nghẽn băng thông backend; bucket luôn `private`, không lộ link ảnh vĩnh viễn. | Khi lưu lượng xử lý ảnh làm tăng CPU của API container. |
| Q05 | Backend quyết định cấp link ảnh rõ hay ảnh mờ qua hàm `canSeeOriginal` | Chặn tuyệt đối việc bật DevTools xem trộm ảnh gốc trong chế độ Blind Chat. | Khi thêm loại nội dung ẩn mới (ví dụ voice/video). |
| Q06 | Chỉ mở phòng chat 1-1 sau khi hai bên đã Match | Chặn tin nhắn rác và quấy rối từ người lạ chưa đồng thuận kết nối. | Khi làm tính năng hỏi mua đồ/nhắn tin chợ sinh viên ở giai đoạn sau. |
| Q07 | Chuẩn hóa `matches.user_a < user_b` + `UNIQUE(user_a, user_b, mode)` | Chống tạo trùng match khi hai người quẹt thích nhau cùng một tích tắc (race condition). | Khi bổ sung ghép nhóm nhiều người (Double Date 2-2). |
| Q08 | `messages.id` dùng `BIGSERIAL` kèm `client_msg_id` duy nhất theo người gửi | Phân trang cursor cực nhanh, giữ đúng thứ tự và không nhân đôi tin nhắn khi mạng di động chập chờn. | — |
| Q09 | Lưu enum dưới dạng `VARCHAR + CHECK` thay vì PostgreSQL native `ENUM` | Dễ mở rộng giá trị mới bằng migration nhẹ và khớp tự nhiên với JPA `EnumType.STRING`. | — |
| Q10 | Bài/bình luận ẩn danh vẫn lưu `author_id` ở DB nhưng tuyệt đối không xuất hiện trong DTO và `notifications.payload` | Vẫn xử lý được hành vi vi phạm pháp luật/quấy rối mà người dùng thường không thể truy ngược tác giả. | — |
| Q11 | Chặn (`Block`) ẩn hai chiều ở mọi nơi (kể cả cache feed) và chuyển match hiện có thành `UNMATCHED` | Đảm bảo trải nghiệm an toàn tức thì cho người chặn. | Mỗi khi thêm tính năng hiển thị danh sách người dùng mới. |
| Q12 | Huy hiệu xác thực email trường là tự nguyện; 1 email trường chỉ gắn tối đa 1 tài khoản | Tạo lớp tin cậy và bộ lọc `verified_only` cho ai cần mà không ép tất cả người dùng. | Tắt tính năng nếu trường chưa cấp email cho sinh viên. |
| Q13 | Secret Crush chỉ chọn người đã có trên app; người chưa dùng app được kéo vào qua link mời chung | Không phải thu thập hay lưu mã hóa mã sinh viên của người chưa đồng ý dùng dịch vụ. | Khi trường có cơ chế xác thực chính thức bắt buộc. |
| Q14 | Redis giữ dữ liệu tạm (OTP, rate-limit, quota ngày, presence, cache UUID ứng viên) với `noeviction` + fallback riêng cho key phụ | Không đánh rơi OTP/rate-limit; các key phụ (`feed:candidates`, `presence`) bọc `try/catch` để nếu Redis đầy bộ nhớ thì tự đọc DB chứ không làm chết API chính. | Khi bán lượt trả phí lẻ cần lưu bền vững trong PostgreSQL. |
| Q15 | WebSocket STOMP dùng simple broker trong Spring Boot + hẹn giờ đóng phiên tại `jwt.exp` và khi tài khoản bị khóa/đăng xuất | Không để kết nối chỉ ngồi nghe tồn tại vô thời hạn sau khi access token hết hạn hoặc sau khi user bị `SUSPENDED`/`BAN`. | Khi scale ngang ≥ 2 instance backend thì chuyển sang broker relay. |
| Q16 | Mọi truy vấn đọc dữ liệu người khác đi qua hàm lọc chung `excludeBlockedAndInactive` | Tránh quên lọc người bị block hoặc tài khoản đang bị khóa/chờ xóa ở API mới. | Mỗi khi thêm module mới. |
| Q17 | Sinh TypeScript API client tự động từ OpenAPI (`springdoc` → `orval`) | Đồng bộ kiểu dữ liệu Backend – Frontend, đỡ viết tay DTO hai lần cho 1 người làm. | — |

---

## 2. Các quyết định bổ sung từ đợt rà soát bảo mật & vận hành (12/2026)

| # | Quyết định | Lý do | Hệ quả & khi nào xem lại |
| :-- | :-- | :-- | :-- |
| Q18 | **MVP chỉ dùng Google Sign-In** (kiểm tra đủ chữ ký, `iss`, `aud`, `exp`, `email_verified = true`), bỏ đăng ký mật khẩu | Ngăn đăng ký chiếm trước Gmail của người khác, chặn clone `+alias`, và bớt việc code luồng quên mật khẩu. | Thêm Sign in with Apple khi phát hành app iOS native lên App Store. |
| Q19 | Report đạt ngưỡng chỉ ẩn bài hoặc bật cờ Redis `throttle:reported:{uid}` (24h); khóa tạm có `suspended_until` + API hoàn tác (`unsuspend`, `DELETE /admin/bans`); `reporter_id` dùng `ON DELETE SET NULL` kèm `evidence_snapshot` | Chống report hội đồng khóa nhầm người, có đường hoàn tác cho Admin, và giữ được bằng chứng xử lý kẻ quấy rối kể cả khi nạn nhân xóa tài khoản rời app. | Admin cần kiểm tra hàng chờ report mỗi ngày. |
| Q20 | Dịch vụ **chỉ dành cho người từ đủ 18 tuổi**; kiểm tra ngay lúc tạo hồ sơ và ràng buộc `age_min >= 18` | Bảo vệ người chưa thành niên ở tính năng hẹn hò và tuân thủ quy định xử lý dữ liệu cá nhân. | — |
| Q21 | Xem thử Pulse khi chưa đăng nhập: gắn `noindex`, **loại bỏ cả `content`, `location_tag`, `seen_at`, `media` của bài ẩn danh**, chỉ cắt ngắn ~140 ký tự bài công khai; SSR Vercel truyền IP qua `X-SSR-Token` + `X-Client-IP` | Không lộ bất kỳ chi tiết nhận diện thời gian/địa điểm/con người nào ở bài ẩn danh, và không gom nhầm toàn bộ khách xem qua Vercel vào chung một bucket IP. | — |
| Q22 | Upload ảnh vào `tmp/{uid}/{uuid}`, kiểm tra tiền tố `uid` + `HEAD ≤ 8MB`, giới hạn giải mã đồng thời bằng `Semaphore(2)` + subsampling, xóa EXIF/GPS và chặn xóa tấm ảnh hồ sơ cuối cùng | Chặn dùng chéo file tạm, chặn đỉnh bộ nhớ bitmap làm tràn `-Xmx768m` khi nhiều người tải ảnh cùng lúc, không sót GPS và không có hồ sơ rỗng ảnh trên feed. | — |
| Q23 | Xóa tài khoản (`DELETE /me`): xóa cứng ngay nếu sạch; **nếu đang có report `OPEN` thì chuyển `PENDING_DELETION` (ẩn ngay, giữ tối đa 7 ngày chờ Admin xử lý)** | Ngăn kẻ quấy rối/lừa đảo bấm xóa tài khoản ngay sau khi gây chuyện để phi tang bằng chứng rồi đăng nhập lại bằng đúng Gmail đó 5 giây sau, mà vẫn đảm bảo thời hạn xóa trong khung 20 ngày của Nghị định 356/2025. | — |
| Q24 | Lưu bảng danh sách cấm tối giản `banned_accounts(google_sub, reason, banned_at)` sau khi xóa dữ liệu người bị cấm vĩnh viễn | Nếu xóa trắng hoàn toàn không giữ dấu vết định danh OAuth thì lệnh cấm vĩnh viễn vô tác dụng. | Rà soát danh sách mỗi 12 tháng và xác nhận cùng tư vấn pháp lý. |
| Q25 | Thông báo đẩy (FCM) không bao giờ chứa nội dung tin nhắn chat hay thông tin nhận diện tác giả ẩn danh | Ngăn lộ tin nhắn nhạy cảm trên màn hình khóa điện thoại và không đẩy nội dung trò chuyện riêng tư qua hạ tầng bên thứ ba. | — |
| Q26 | Secret Crush giới hạn theo **số lượt tạo mới mỗi ngày** (hủy không hoàn lượt) + thông báo tổng hợp cố định lúc **20:00 mỗi tối** ở mức trường | Chặn chọn-hủy liên tục để dò từng người trong khoa, triệt tiêu khả năng canh thời gian người ngồi cạnh và không cần code bộ hẹn giờ trễ cho từng lượt crush. | — |
| Q27 | Mọi listener gửi FCM/Email/WS sau thao tác ghi DB phải dùng `@TransactionalEventListener(phase = AFTER_COMMIT)` + `@Async` | Lỗi mạng hoặc độ trễ từ dịch vụ bên ngoài không bao giờ làm rollback lượt match hay giữ kết nối DB quá lâu. | — |
| Q28 | Dùng `spring-modulith-core` (scope `test`) chạy `ApplicationModules.verify()` kết hợp quy ước gói con `internal/` | Thực sự ép buộc được việc ẩn repository/entity nội bộ bằng test mà không phát sinh overhead lúc chạy thật. | Khi hệ thống có giao dịch phân tán thực sự cần Outbox. |
| Q29 | Sao lưu `pg_dump` **mỗi giờ** kèm `deletions.log` (ghi cả `DELETE`, `BAN`, `UNBAN`); mọi container có `restart: unless-stopped`, Caddy giữ volume `caddy_data`; image gắn tag `GIT_SHA` | VPS reboot tự sống lại, không đụng giới hạn chứng chỉ Let's Encrypt, rollback nhanh và khôi phục DB cũ không làm sống lại tài khoản đã xóa hoặc mất lệnh cấm. | Khi DB vượt vài chục GB thì chuyển sang WAL archiving (pgBackRest). |
| Q30 | Bỏ PostGIS, cột tọa độ và các bảng Phase 2 (`hangouts`…) khỏi migration `V1__init.sql` | Giữ V1 gọn, chuẩn PostgreSQL 16 thuần, tránh phải sửa đi sửa lại các ràng buộc `CHECK` trước khi thực sự thiết kế chi tiết Phase 2. | Tạo `V2__hangouts.sql` khi bắt đầu làm giai đoạn 2. |
| Q31 | Lịch MVP 10 tuần (có danh sách cắt giảm định trước) để luôn giữ test tự động cho 4 vùng rủi ro cao nhất: Auth, `canSeeOriginal`, DTO ẩn danh, và Block | Nếu trễ tiến độ thì cắt module huy hiệu email trường / nút *"Là mình đó!"* / prompts, tuyệt đối không cắt test bảo mật. | Mở rộng thêm test thanh toán khi làm gói Plus. |
| Q32 | Giai đoạn MVP phát hành **Web PWA + Android** trước (iPhone cài qua PWA có Web Push trên iOS 16.4+); chuyển web về VPS trước khi thu phí | Tiết kiệm \$99/năm phí Apple Developer + chi phí máy Mac khi chưa kiểm chứng xong nhu cầu tại UNETI; tuân thủ điều khoản phi thương mại của Vercel Free. | Phát hành bản iOS App Store riêng khi UNETI đạt tăng trưởng ổn định. |
