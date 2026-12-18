# Union – Quy trình vận hành & khôi phục sự cố (Runbook)

> Mục tiêu cho giai đoạn UNETI (tới ~3.000–5.000 người dùng):
> - **RPO (Dữ liệu mất tối đa):** 1 giờ.
> - **RTO (Thời gian khôi phục dịch vụ):** khoảng 1 giờ.

---

## 1. Tài sản bắt buộc phải nằm ngoài VPS

| Tài sản | Nơi lưu trữ | Mục đích |
| :-- | :-- | :-- |
| Mã nguồn ứng dụng & cấu hình hạ tầng (`docker-compose.yml`, `Caddyfile`) | GitHub (bật 2FA + lưu mã khôi phục) | Build image theo `GIT_SHA` & dựng lại VPS |
| Bản sao lưu PostgreSQL (`pg_dump -Fc` mỗi giờ: bản theo giờ giữ 24h, bản `00:00` hằng đêm giữ 14 ngày) | Bucket Cloudflare R2 riêng: `union-backups` (khác khóa truy cập với bucket `union-media`) | Khôi phục khi lỗi dữ liệu hoặc mất VPS |
| File `deletions.log` (ghi nối tiếp các dòng `DELETE <user_id> <ts>`, `BAN <user_id> <google_sub> <ts> <reason>`, `UNBAN <google_sub> <ts>`) | Đồng bộ lên `union-backups` cùng mỗi lần chạy backup mỗi giờ | Xóa lại tài khoản đã xóa và **nạp lại đúng các lệnh cấm/gỡ cấm** nếu phải quay về bản backup cũ (Mục 6) |
| Toàn bộ biến môi trường bí mật (`.env`, khóa R2, JWT secret, Google OAuth secret, JSON Firebase Admin) | Trình quản lý mật khẩu cá nhân (Bitwarden / 1Password) | Khởi tạo lại môi trường nhanh, an toàn |
| Ảnh người dùng | Bucket R2 `union-media` | Tồn tại độc lập với VPS |

---

## 2. Khôi phục khi lỗi dữ liệu (xóa nhầm, bug ghi hỏng dữ liệu)

> Lưu ý: Kiểm tra đúng tên user/database thực tế trong `.env` (dưới đây giả định user là `union_app` và database là `union_db` — không đặt tên DB là `union` trần vì trùng từ khóa SQL `UNION`).

1. **Dừng API ngay** để chặn phát sinh ghi mới:
   ```bash
   docker compose stop api
   ```
2. Tải file dump gần nhất trước thời điểm xảy ra lỗi (`union-YYYYMMDDHH.dump`) và file `deletions.log` mới nhất từ bucket `union-backups` về VPS.
3. Nếu còn database tạm từ lần diễn tập/sự cố trước (`union_restore` hoặc `union_broken`) thì kiểm tra và dọn trước, sau đó nạp bản sao lưu vào database mới:
   ```bash
   docker compose cp ./union-YYYYMMDDHH.dump db:/tmp/restore.dump
   docker compose exec db createdb -U union_app union_restore
   docker compose exec db pg_restore -U union_app -d union_restore --no-owner /tmp/restore.dump
   docker compose exec db psql -U union_app -d union_restore -c "SELECT count(*) FROM users;"
   ```
4. Đối chiếu số lượng bản ghi hợp lý, sau đó hoán đổi tên database:
   ```bash
   docker compose exec db psql -U union_app -d postgres -c "SELECT pg_terminate_backend(pid) FROM pg_stat_activity WHERE datname = 'union_db' AND pid <> pg_backend_pid();"
   docker compose exec db psql -U union_app -d postgres -c "ALTER DATABASE union_db RENAME TO union_broken;"
   docker compose exec db psql -U union_app -d postgres -c "ALTER DATABASE union_restore RENAME TO union_db;"
   ```
5. Thực hiện **bắt buộc Mục 6** trước khi mở lại lưu lượng (hoặc chạy ngay trong DB `union_db` vừa đổi tên), rồi khởi động lại API:
   ```bash
   docker compose up -d api
   ```
6. Giữ `union_broken` tối đa 24–48 giờ để đối chiếu nguyên nhân bug (nếu cần), sau đó `DROP DATABASE union_broken;` để không tồn đọng dữ liệu cá nhân cũ.

---

## 3. Khôi phục khi mất toàn bộ VPS

1. Thuê VPS mới cùng cấu hình (Ubuntu LTS, 2–4GB RAM), cài Docker & Docker Compose, cấu hình tường lửa chỉ mở cổng `22`, `80`, `443`.
2. Clone cấu hình triển khai và nạp lại file `.env` từ trình quản lý mật khẩu (đổi mật khẩu DB/Redis nếu nghi ngờ VPS cũ bị xâm nhập).
3. Kéo đúng image theo `GIT_SHA` đang chạy ổn định, bật `db` và `redis` lên trước:
   ```bash
   docker compose up -d db redis
   ```
4. Tải bản dump mới nhất từ `union-backups` và nạp dữ liệu theo Mục 2, chạy **Mục 6**, rồi bật toàn bộ stack:
   ```bash
   docker compose up -d
   ```
5. Cập nhật bản ghi DNS `A` của `api.union.vn` (và domain web nếu chạy chung VPS) trỏ sang IP VPS mới; Caddy sẽ tự động xin lại chứng chỉ TLS.

---

## 4. Rollback khi bản phát hành mới gây lỗi

1. Đổi biến `GIT_SHA` trong `.env` (hoặc tham số deploy) về mã commit ổn định ngay trước đó, sau đó chạy:
   ```bash
   docker compose up -d api
   ```
2. **Quy tắc migration bắt buộc để rollback không cần đụng DB:** Một bản phát hành chỉ được phép **thêm bảng, thêm cột nullable/có default, thêm index**. Tuyệt đối không xóa hoặc đổi tên cột đang được bản code liền trước sử dụng trong cùng một đợt deploy (việc dọn cột cũ luôn lùi sang đợt deploy tiếp theo).
3. Chỉ khi bản lỗi đã trót ghi hỏng dữ liệu quan trọng thì mới kết hợp khôi phục DB theo Mục 2.

---

## 5. Xử lý các tình huống sự cố khác

| Sự cố | Cách xử lý |
| :-- | :-- |
| **Redis bị khởi động lại hoặc mất dữ liệu** | Không cần khôi phục từ backup. OTP đang chờ sẽ hết hiệu lực (người dùng bấm gửi lại), quota lượt like/crush trong ngày được đặt lại. Đảm bảo Redis luôn chạy với `--maxmemory-policy noeviction`. |
| **Nghi ngờ hoặc phát hiện lộ dữ liệu cá nhân** | **(1) Cô lập ngay:** Đổi `JWT_SECRET` và chạy `UPDATE refresh_tokens SET revoked_at = now();` để đăng xuất mọi phiên; xoay vòng toàn bộ khóa R2/DB; tạm dừng API nếu lỗ hổng chưa được vá. **(2) Khoanh vùng:** Xác định loại dữ liệu, số người bị ảnh hưởng, khoảng thời gian. **(3) Nghĩa vụ thông báo pháp lý:** Lập biên bản và thông báo cho cơ quan chuyên trách bảo vệ dữ liệu cá nhân trong vòng **72 giờ** kể từ khi phát hiện (Điều 23 Luật Bảo vệ dữ liệu cá nhân 2025). **(4) Thông báo người dùng:** Gửi email/thông báo cho những người bị ảnh hưởng và cập nhật bài học vào tài liệu kiến trúc. |
| **Mất quyền truy cập thiết bị cá nhân của Admin** | Dùng mã khôi phục 2FA trong trình quản lý mật khẩu từ máy phụ để thu hồi khóa SSH cũ trên VPS, đổi token GitHub và thu hồi phiên Google. |

---

## 6. Checklist bắt buộc ngay sau MỌI lần khôi phục Database

Không được bỏ qua bước này để đảm bảo tuân thủ quyền xóa dữ liệu và an toàn phiên đăng nhập:

1. **Thực thi lại các yêu cầu xóa tài khoản và lệnh cấm (`deletions.log`):**
   - Đọc theo đúng thứ tự thời gian tất cả các dòng trong `deletions.log` có mốc thời gian muộn hơn thời điểm tạo bản backup vừa nạp:
     - Dòng `DELETE <uid> <ts>`: xóa lại tiền tố R2 `photos/{uid}/`, `posts/{uid}/` và chạy `DELETE FROM users WHERE id = '<uid>';`.
     - Dòng `BAN <uid> <google_sub> <ts> <reason>`: xóa R2 + `DELETE FROM users WHERE id = '<uid>';` và nạp lại lệnh cấm `INSERT INTO banned_accounts (google_sub, reason, banned_at) VALUES (...) ON CONFLICT (google_sub) DO NOTHING;`.
     - Dòng `UNBAN <google_sub> <ts>`: chạy `DELETE FROM banned_accounts WHERE google_sub = '<google_sub>';`.
2. **Thu hồi toàn bộ refresh token** (vì các token đã đăng xuất sau thời điểm backup có thể sống lại trong DB cũ):
   ```sql
   UPDATE refresh_tokens SET revoked_at = now() WHERE revoked_at IS NULL;
   ```
3. **Kiểm tra khói (Smoke Test) 4 luồng chính:** Đăng nhập Google → Xem feed & ảnh mờ/rõ → Gửi tin nhắn WebSocket → Tạo bài viết thử.
4. Nếu có khoảng dữ liệu bị mất đáng kể (ví dụ tin nhắn trong 30–60 phút cuối), đăng thông báo minh bạch cho người dùng.

---

## 7. Lịch diễn tập định kỳ

- **Trước ngày mở thử nghiệm kín tại UNETI:** Diễn tập khôi phục bản backup lên môi trường thử ít nhất 1 lần từ đầu đến cuối.
- **Định kỳ hằng tháng** và **sau mỗi lần nâng cấp PostgreSQL / thay đổi lớn về schema**: Thực hiện diễn tập nạp thử bản dump mới nhất vào container tạm để chắc chắn file backup không bị hỏng ngầm.
- *Nhật ký diễn tập gần nhất:* Chưa thực hiện (sẽ cập nhật ở Tuần 10 của lộ trình MVP).
