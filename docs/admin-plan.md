# Plan trang Quản trị (`/admin`) — Union

> Phạm vi: Giai đoạn 1 (UNETI). Nguồn quy tắc: [architecture.md §4.7–4.8, §5](./architecture.md), [data-retention.md](./data-retention.md), Q19 và Q34 trong [decisions.md](./decisions.md).

## 1. Mục tiêu

Khu quản trị cần làm tốt 4 việc, theo thứ tự ưu tiên:

1. **Xử lý report** trong vòng 24h (tài khoản `PENDING_DELETION` chỉ được giữ tối đa 7 ngày).
2. **Duyệt bài Pulse** đang `PENDING` (acc < 3 ngày / có SĐT, link) và xem lại bài bị tự ẩn `HIDDEN`.
3. **Quản lý người dùng**: khóa tạm, mở khóa, cấm, gỡ cấm, cấp/thu quyền quản trị viên.
4. **Truy vết**: mọi thao tác nhạy cảm đều có trong `admin_audit_log`.

Không làm ở giai đoạn 1: biểu đồ thống kê phức tạp, phạm vi quyền theo từng cơ sở, đọc tin nhắn ngoài phạm vi report.

## 2. Ba vai trò (giống cách Facebook quản trị nhóm)

| Vai trò | `users.role` | Là ai | Cách có được |
| :-- | :-- | :-- | :-- |
| **Người dùng** | `USER` | Sinh viên dùng app bình thường | Mặc định khi đăng ký |
| **Quản trị viên** | `MODERATOR` | **Vẫn là người dùng** (có hồ sơ, swipe, chat, đăng bài như thường) nhưng được Admin giao **một số quyền cụ thể** | Admin cấp trong `/admin/moderators` |
| **Admin** | `ADMIN` | Cấp cao nhất, **có mọi quyền** | Prod: chạy SQL tay (xem §2.3). Dev: tick ô Admin ở `/login` |

### 2.1 Danh sách quyền có thể giao cho Quản trị viên

Admin chọn từng quyền khi cấp cho mỗi người (không phải gói cố định):

| Mã quyền | Cho phép |
| :-- | :-- |
| `POST_REVIEW` | Duyệt / từ chối bài Pulse đang `PENDING` |
| `CONTENT_HIDE` | Ẩn / hiện lại bài viết và bình luận (kể cả xem lại bài `HIDDEN`) |
| `REPORT_HANDLE` | Xem và xử lý report **nội dung**: bác bỏ hoặc ẩn nội dung. Xem được danh tính tác giả ẩn danh trong màn hình report (luôn ghi audit) |
| `PHOTO_REMOVE` | Gỡ ảnh hồ sơ vi phạm |
| `USER_SUSPEND` | Khóa tạm **tối đa 7 ngày** và mở khóa sớm |
| `GROUP_MANAGE` | *(Dự phòng)* Quản trị Nhóm/CLB — chỉ có hiệu lực khi tính năng Nhóm ra mắt |

### 2.2 Ma trận quyền

| Hành động | Người dùng | Quản trị viên | Admin |
| :-- | :-: | :-: | :-: |
| Dùng app (hồ sơ, swipe, chat, Pulse, report, block) | ✅ | ✅ | ✅ |
| Duyệt bài `PENDING` | — | nếu có `POST_REVIEW` | ✅ |
| Ẩn / hiện bài, bình luận | — | nếu có `CONTENT_HIDE` | ✅ |
| Xử lý report nội dung | — | nếu có `REPORT_HANDLE` | ✅ |
| Gỡ ảnh hồ sơ | — | nếu có `PHOTO_REMOVE` | ✅ |
| Khóa tạm ≤ 7 ngày / mở khóa | — | nếu có `USER_SUSPEND` | ✅ |
| Khóa tạm > 7 ngày | — | — | ✅ |
| **BAN vĩnh viễn / gỡ cấm** | — | — | ✅ |
| **Cấp / thu quyền, đổi vai trò** | — | — | ✅ |
| Xem toàn bộ nhật ký audit | — | chỉ thao tác của chính mình | ✅ |

### 2.3 Quy tắc an toàn

- **Kiểm tra quyền từ DB mỗi request**, không nhét danh sách quyền vào JWT. Admin thu quyền là có hiệu lực ngay, không phải chờ access token 15 phút hết hạn. (JWT chỉ mang `role` để hiện/ẩn menu.)
- Quản trị viên **chỉ thao tác được lên tài khoản `USER`** — không đụng tới quản trị viên khác hay Admin. Không ai tự khóa / tự đổi quyền của chính mình.
- **Tránh xung đột lợi ích:** quản trị viên không xử lý report mà mình là người gửi hoặc là người bị report, không duyệt bài của chính mình.
- **Không hiện huy hiệu "Quản trị viên" công khai** trong app ở giai đoạn 1, tránh bị nhắm tới quấy rối hoặc xin xỏ.
- Hạ quản trị viên về `USER` → xóa toàn bộ quyền đã cấp. Admin **không thể bị hạ cấp qua UI**; muốn đổi Admin phải chạy SQL tay (ghi vào [runbook.md](./runbook.md)):
  ```sql
  update users set role = 'ADMIN' where email = '...';
  ```
- Cấp quyền, thu quyền, đổi vai trò đều ghi `admin_audit_log` (`GRANT_PERMISSION`, `REVOKE_PERMISSION`, `CHANGE_ROLE`).

### 2.4 Onboarding

- **Admin** không bắt buộc onboarding: đăng nhập xong vào thẳng `/admin`.
- **Quản trị viên** là người dùng nên vẫn phải có hồ sơ như mọi người; vào khu quản trị qua mục "Quản trị" trên sidebar của app.

## 3. Dữ liệu

Migration `V4__moderator_permissions.sql`:

```sql
CREATE TABLE moderator_permissions (
    user_id     UUID        NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    permission  VARCHAR(30) NOT NULL
        CHECK (permission IN ('POST_REVIEW','CONTENT_HIDE','REPORT_HANDLE','PHOTO_REMOVE','USER_SUSPEND','GROUP_MANAGE')),
    granted_by  UUID        REFERENCES users(id) ON DELETE SET NULL,
    granted_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, permission)
);
```

`users.role` đã có sẵn `CHECK (role IN ('USER','MODERATOR','ADMIN'))`, không cần đổi.

## 4. Backend

- Bean `@perm` dùng trong `@PreAuthorize`, ví dụ `@PreAuthorize("@perm.has('POST_REVIEW')")`:
  - `ADMIN` → luôn `true`.
  - `MODERATOR` → tra `moderator_permissions` (cache Redis 30s, xóa cache ngay khi Admin sửa quyền).
  - `USER` → `false`.
- Endpoint chỉ dành cho Admin vẫn dùng `hasRole('ADMIN')`.
- Kiểm tra "đối tượng phải là `USER`" và "không tự xử lý chính mình" đặt trong service, không phải ở controller.
- `POST /auth/google` và `GET /me/permissions` trả thêm `permissions: string[]` để web dựng menu.

## 5. Bố cục & điều hướng

- Khung `.app-shell` dùng chung. Sidebar khu quản trị **chỉ hiện mục mà người đó có quyền**; trang không có quyền thì hiện "Bạn không có quyền truy cập" (backend vẫn trả `403`).
- Layout `/admin` **luôn render `{children}`**; kiểm tra quyền nằm trong client guard bên trong (tránh lỗi Next 16.5 "segment dropped from rendering").
- Mỗi bảng có đủ 4 trạng thái: đang tải · rỗng · **lỗi (mã 401/403/500 + nút thử lại)** · có dữ liệu.
- Hành động phá hủy (BAN, gỡ ảnh, khóa) luôn qua hộp xác nhận **bắt nhập lý do**, ghi vào `admin_audit_log.reason`.

## 6. Các màn hình

| Màn hình | Ai thấy | Nội dung |
| :-- | :-- | :-- |
| `/admin` — Tổng quan | Mọi quản trị viên + Admin | Thẻ số theo quyền: report `OPEN`, bài `PENDING`, bài `HIDDEN`, tài khoản `PENDING_DELETION` (đỏ khi còn ≤ 2 ngày). Bấm thẻ → màn hình đã lọc |
| `/admin/reports` | `REPORT_HANDLE`, Admin | Tab `OPEN` / `RESOLVED` / `DISMISSED` / Tất cả. Report nhắm vào tài khoản `PENDING_DELETION` xếp đầu. Chi tiết hiện `evidence_snapshot` dễ đọc; danh tính tác giả ẩn danh chỉ hiện ở đây (ghi `VIEW_REPORT`). Nút: Bác bỏ · Ẩn nội dung · Khóa 7 ngày (cần `USER_SUSPEND`) · BAN (chỉ Admin) |
| `/admin/posts` *(mới)* | `POST_REVIEW` / `CONTENT_HIDE`, Admin | Tab `PENDING` · `HIDDEN`. Mỗi bài kèm lý do vào hàng chờ (acc mới / SĐT / link / từ khóa / đủ 3 report) và tuổi tài khoản tác giả. Nút: Duyệt · Từ chối · Hiện lại |
| `/admin/users` | `USER_SUSPEND` / `PHOTO_REMOVE`, Admin | Tìm theo email / tên, lọc trạng thái. Drawer chi tiết: ảnh (nút gỡ), report liên quan, lịch sử audit. Nút: Khóa 1/3/7 ngày (Admin thêm 30 ngày) · Mở khóa · BAN (Admin) |
| `/admin/moderators` *(mới)* | **Chỉ Admin** | Danh sách quản trị viên + quyền của từng người dạng checkbox. Nút "Thêm quản trị viên" (tìm user theo email) và "Hạ về người dùng" |
| `/admin/bans` *(mới)* | **Chỉ Admin** | Bảng `banned_accounts` (che bớt `google_sub`), nút Gỡ cấm, nhắc rà soát 12 tháng |
| `/admin/audit-logs` | Admin: tất cả · Quản trị viên: của mình | Lọc theo hành động / người làm / đối tượng, phân trang |

## 7. API

| Trạng thái | Endpoint | Quyền |
| :-- | :-- | :-- |
| Có, đổi quyền | `GET /admin/reports` · `GET /admin/reports/{id}` · `POST /admin/reports/{id}/resolve` | `REPORT_HANDLE` (action `SUSPEND_7D` cần thêm `USER_SUSPEND`, `BAN` cần Admin) |
| Có, đổi quyền | `GET /admin/users` · `POST /admin/users/{id}/suspend` · `POST /admin/users/{id}/unsuspend` | `USER_SUSPEND` (> 7 ngày cần Admin) |
| Có, đổi quyền | `DELETE /admin/photos/{id}` | `PHOTO_REMOVE` |
| Có, đổi quyền | `GET /admin/audit-logs` | Admin: tất cả · Quản trị viên: lọc theo `admin_id = mình` |
| Có, giữ nguyên | `POST /admin/users/{id}/ban` · `DELETE /admin/bans/{googleSub}` | Admin |
| Mới | `GET /admin/stats` | Quản trị viên bất kỳ (số liệu theo quyền) |
| Mới | `GET /admin/posts?status=` · `POST /admin/posts/{id}/approve` · `POST /admin/posts/{id}/reject` | `POST_REVIEW` |
| Mới | `POST /admin/posts/{id}/hide` · `POST /admin/posts/{id}/unhide` · `POST /admin/comments/{id}/hide` | `CONTENT_HIDE` |
| Mới | `GET /admin/users/{id}` | `USER_SUSPEND` hoặc `PHOTO_REMOVE` |
| Mới | `GET /admin/moderators` · `PUT /admin/users/{id}/role` (`{role, permissions[]}`) | Admin |
| Mới | `GET /admin/bans` | Admin |
| Mới | `GET /me/permissions` | Người đã đăng nhập |

Thao tác ghi đều gọi `AdminService.log(...)`. Bỏ ghi audit cho thao tác chỉ xem danh sách (`LIST_*`, `VIEW_AUDIT_LOGS`), giữ `VIEW_REPORT` vì có thể lộ danh tính ẩn danh.

## 8. Thứ tự làm

| Bước | Việc | Ước lượng |
| :-- | :-- | :-- |
| 1 | **Sửa lỗi đang chặn**: `devRole` cho user đã tồn tại · Admin bỏ qua onboarding · audit-logs camelCase · trạng thái lỗi trên các bảng · `evidence_snapshot` trả JSON · layout luôn render `{children}` | 0,5 ngày |
| 2 | **Phân quyền**: migration V4, bean `@perm`, gắn lại quyền cho endpoint cũ, `GET /me/permissions`, quy tắc "chỉ tác động `USER`" | 1 ngày |
| 3 | Khung khu quản trị (sidebar theo quyền + guard) | 0,5 ngày |
| 4 | `/admin/posts` + API duyệt / ẩn bài | 1 ngày |
| 5 | `/admin/moderators` (cấp / thu quyền) | 0,5 ngày |
| 6 | Chi tiết người dùng + gỡ ảnh + chọn số ngày khóa | 1 ngày |
| 7 | `/admin/bans` + `/admin` tổng quan | 0,5 ngày |
| 8 | Lọc / phân trang audit log | 0,5 ngày |

Tổng khoảng **5,5 ngày**.

**Cắt nếu trễ (theo thứ tự):** bước 8 → tổng quan (bước 7) → drawer chi tiết user (bước 6, giữ nút gỡ ảnh trong modal report). Bước 1–5 không được cắt: không có hàng chờ duyệt thì bài `PENDING` của tài khoản mới kẹt vĩnh viễn, và không có phân quyền thì không giao việc được cho quản trị viên.

## 9. Test bắt buộc

- [ ] `USER` gọi mọi `/admin/**` → `403`.
- [ ] Quản trị viên chỉ có `POST_REVIEW`: duyệt bài được, gọi `/admin/reports` hoặc `suspend` → `403`.
- [ ] Admin thu quyền → request kế tiếp của quản trị viên đó bị `403` ngay (không chờ token hết hạn).
- [ ] Quản trị viên khóa quản trị viên khác / Admin / chính mình → `403`; khóa > 7 ngày → `403`; gọi `ban` → `403`.
- [ ] Quản trị viên xử lý report do chính mình gửi hoặc nhắm vào mình → `403`.
- [ ] Mỗi thao tác ghi (resolve, suspend, unsuspend, ban, unban, gỡ ảnh, duyệt/từ chối/ẩn bài, cấp/thu quyền) sinh đúng 1 dòng `admin_audit_log` có `reason`.
- [ ] Bác bỏ report → `evidence_snapshot = null` và cờ `throttle:reported:{uid}` bị xóa.
- [ ] Resolve report cuối cùng của user `PENDING_DELETION` → user bị xóa cứng.
- [ ] Duyệt bài `PENDING` → bài xuất hiện trên `GET /posts`; từ chối → không xuất hiện.
- [ ] Dev login: user đã tồn tại tick Admin → token mang `ROLE_ADMIN`.

## 10. Để sau

- Phạm vi quyền theo cơ sở (quản trị viên chỉ xử lý MK / LN / ND) — thêm cột `campus_id` vào `moderator_permissions` khi có quản trị viên ở nhiều cơ sở.
- Huy hiệu quản trị viên công khai và quyền `GROUP_MANAGE` — làm cùng tính năng Nhóm/CLB.
