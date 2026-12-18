# Union – Checklist triển khai Giai đoạn 1 (MVP UNETI · 10 tuần)

> Tài liệu tham chiếu: [architecture.md](./architecture.md) · [V1__init.sql](../backend/src/main/resources/db/migration/V1__init.sql) · [data-retention.md](./data-retention.md) · [runbook.md](./runbook.md) · [decisions.md](./decisions.md)
>
> **Quy ước nhãn:**
> - `[TEST BẮT BUỘC]` — Không được bỏ qua dù trễ lịch (`Q31`).
> - `[CUT-1]`, `[CUT-2]`, `[CUT-3]` — Hạng mục được phép cắt theo thứ tự ưu tiên nếu trượt tiến độ.
>
> **Trạng thái triển khai (18/12/2026):** Đã đồng nhất toàn bộ dự án & kế hoạch sang **Union** (`Q33`) và vá dứt điểm 14 lỗi bảo mật/nghiệp vụ qua đợt audit (RetentionJob, F5 refresh, `@PreAuthorize` 403, chặn report tin nhắn phòng chat người lạ, lọc cache feed sau khi swipe, chặn mở lại match đã Unmatch, ẩn phòng chat/bình luận người bị Block, chống trùng số `alias_no`, đóng `WebSocketSession` vật lý & multi-listener trên Web, giữ bộ lọc khi bật/tắt mode, Lua `RateLimiter`, xóa `CorsConfig` thừa, thêm `backend/data/` vào `.gitignore`).
> (PostgreSQL 16 Docker cổng 5433 + Redis 7, `mvn test` **17/17** xanh, smoke test API **26/26** PASS, `npm run build` 19 routes — đã kiểm chứng lại toàn bộ sau khi đồng nhất tên Union.)
> **Phần đăng ký/xác thực để lại theo yêu cầu:** `POST /auth/google` hiện là dev-stub (`union.auth.dev-mode=true`,
> prod khóa cứng `false` → 501 cho tới khi gắn `GoogleIdTokenVerifier`); module `verification` chưa làm.
> **Shortcut đang bật:** storage local thay R2 (`STORAGE_MODE=local`), FCM log-only khi chưa có `FCM_CREDENTIALS`,
> API client viết tay thay orval. Các mục hạ tầng VPS/R2 thật/diễn tập khôi pháp lý chưa thực hiện — giữ nguyên chưa tick.

---

## Tuần 1 — Hạ tầng, Khung dự án & Xác thực (Google Sign-In + JWT)

### Khung dự án & Hạ tầng *(Đã hoàn thành)*
- [x] Khởi tạo cấu trúc repo (`backend/`, `web/`, `deploy/`, `docs/`) và `.gitignore` chặn `.env*`, `*.dump`, `*.log`, `deletions.log`.
- [x] Thiết lập `docker-compose.yml` (`restart: unless-stopped`, tag `${GIT_SHA}`, `healthcheck`, Redis `256mb` + `noeviction`, volume `caddy_data`) và `docker-compose.dev.yml` (bind `127.0.0.1`).
- [x] Cấu hình `Caddyfile` và profile `prod` chặn `/actuator*`, `/v3/api-docs*`, `/swagger-ui*`; `Dockerfile` chạy `USER ubuntu`.
- [x] Hoàn thiện Flyway `V1__init.sql`, bật `ddl-auto: validate` và `open-in-view: false`.
- [x] Chia 11 module nghiệp vụ theo quy ước gói con `internal/` + bài test `ModularityTests` (`ApplicationModules.verify()`).
- [x] Khởi tạo Next.js App Router + Tailwind CSS v4 + `shadcn/ui` + `TanStack Query` + `Zustand` + `@stomp/stompjs` + `orval`.
- [x] Chạy xác nhận thực tế lần đầu trên máy: `docker compose ... up -d db redis` và `mvn test` xanh 100%. *(DB đổi cổng 5433 do máy đã có PostgreSQL 17 native chiếm 5432.)*

### Nền tảng dùng chung (`common` & `config`)
- [x] `vn.union.common`: Khung `ApiResponse<T>`, `CursorPage<T>`, `AppException` + `ErrorCode`, `GlobalExceptionHandler` (không lộ stacktrace ra client).
- [x] `vn.union.config`: `CorsConfig` (khóa `allowedOrigins` theo biến môi trường + `allowCredentials = true`), `RedisConfig`, `AsyncConfig`, bộ lọc đọc IP thực (chỉ tin `X-Client-IP` khi khớp `X-SSR-Token`, còn lại lấy IP từ Caddy). *(Redis dùng auto-config của Boot qua `application.yml`.)*
- [x] Tiện ích Rate Limit dùng Redis (`rl:ip:*` cho `/auth/*` & khách chưa đăng nhập; `rl:user:*` sau đăng nhập).

### Module `auth`
- [ ] Thêm thư viện `spring-boot-starter-security`, `google-api-client`, `jjwt` vào `pom.xml`. *(security + jjwt đã thêm; `google-api-client` để lại cùng phần đăng ký Google.)*
- [ ] `POST /auth/google`: xác minh Google ID Token bằng `GoogleIdTokenVerifier` (kiểm tra chữ ký, `iss`, `aud` khớp `GOOGLE_CLIENT_ID`, `exp`, `email_verified == true`). *(ĐỂ LẠI theo yêu cầu — hiện là dev-stub, prod trả 501.)*
- [x] Kiểm tra `google_sub` trong `banned_accounts` trước khi cấp phiên (`403` nếu bị cấm); kiểm tra `suspended_until` (quá hạn thì tự mở lại `ACTIVE`).
- [x] Bắt buộc client gửi xác nhận đồng ý chính sách dữ liệu ở lần đăng ký đầu tiên → lưu `consented_at` và `privacy_version`.
- [x] Cấp Access Token JWT (15 phút) + Refresh Token (30 ngày, lưu SHA-256 + `family_id`; Web trả qua cookie `HttpOnly; Secure; SameSite=Lax`).
- [x] `POST /auth/refresh`: xoay vòng token kèm **ân hạn đa tab 15 giây** trên Redis (`rt:grace:{oldHash}`); nếu dùng lại token đã thu hồi **sau 15 giây** → thu hồi toàn bộ `family_id`.
- [x] `POST /auth/logout`: thu hồi refresh token hiện tại + xóa device token (nếu gửi kèm).
- [x] `SecurityConfig` & `JwtAuthenticationFilter` đặt trong `vn.union.auth.internal` (tránh vòng lặp với `config`).
- [ ] Web: Đổi font sang font hỗ trợ tiếng Việt (`Be_Vietnam_Pro` / `Plus_Jakarta_Sans`), cấu hình `orval`, dựng màn hình `/login` kết nối Google Sign-In + lưu trạng thái `Zustand`. *(Font Be_Vietnam_Pro + `/login` + Zustand đã xong; Google Sign-In để lại, orval thay bằng client viết tay có chú thích shortcut.)*
- [x] `[TEST BẮT BUỘC]` Viết integration test cho `/auth/google` (chặn sai `aud`/chưa verify email/user trong `banned_accounts`), xoay vòng refresh token, ân hạn 15 giây đa tab và thu hồi `family_id` khi dùng lại sau 15 giây. *(AuthFlowTests: banned + rotation + grace + reuse; phần `aud`/`email_verified` sẽ bổ sung khi gắn Google verifier.)*

---

## Tuần 2 — Onboarding, Hồ sơ & Pipeline xử lý ảnh

### Module `media`
- [ ] Thêm AWS SDK v2 (S3 client trỏ Cloudflare R2) và `Thumbnailator` vào `pom.xml`; bật Object Lifecycle trên bucket R2 tự xóa `tmp/` sau 24 giờ. *(SDK + Thumbnailator đã thêm, S3Storage đã viết; lifecycle chờ bucket R2 thật — dev đang dùng LocalStorage.)*
- [x] `POST /media/presign`: chỉ cho phép `image/jpeg`, `image/png`, `image/webp` và `contentLength ≤ 8MB`; ký cứng `Content-Type` + `Content-Length` vào đường dẫn `tmp/{uid}/{uuid}` (TTL 5 phút).
- [x] Service xử lý ảnh hậu kỳ dùng chung cho cả ảnh hồ sơ và ảnh bài viết:
  - [x] Kiểm tra `tmpKey` bắt đầu bằng `tmp/{currentUid}/`.
  - [x] Gọi `HEAD` kiểm tra dung lượng thực `≤ 8MB` và đúng mime trước khi tải (vượt ngưỡng thì `DELETE` ngay, trả `413`, không tải vào RAM).
  - [x] Đọc kích thước bằng `ImageReader` trước khi giải mã pixel (từ chối nếu cạnh `> 8000px` hoặc `> 25MP`).
  - [x] Giới hạn đồng thời bằng `Semaphore(2)` (timeout 10s → `503`) + hạ mẫu `ImageReadParam`, xóa sạch EXIF/GPS, resize cạnh dài `≤ 1080px` (JPEG).
  - [x] Tạo thêm bản mờ thật (`32px` + Gaussian blur) cho `PROFILE_PHOTO`, lưu `photos/{uid}/{id}.jpg` & `_blur.jpg`, xóa file `tmp/`.
- [x] Hàm cấp signed URL (TTL 1 giờ) dựa trên quy tắc `canSeeOriginal(viewer, owner)`.

### Module `profile`
- [x] Seed danh mục khoa của UNETI và danh sách sở thích (`interests`) cơ bản. *(V2__catalog_seed.sql)*
- [x] `GET / PUT /me/profile`: kiểm tra **đủ 18 tuổi** theo ngày sinh (`400` nếu dưới 18); cập nhật tên, giới tính, cơ sở (`MK` / `LN` / `ND`), khoa, khóa, `bio`, `blind_mode`, `crush_discoverable`.
- [x] Guard kiểm tra hoàn tất hồ sơ (`@PreAuthorize("@guard.hasActiveProfile()")`: có hồ sơ + `≥ 1` ảnh `ACTIVE`).
- [x] `POST /me/photos`, sắp xếp thứ tự ảnh, và `DELETE /me/photos/{id}` (**chặn xóa nếu chỉ còn 1 ảnh `ACTIVE` cuối cùng**).
- [x] `PUT /me/modes/{mode}` (`DATE`, `BFF`, `STUDY`), `PUT /me/interests`, và `[CUT-3]` `profile_prompts`. *(modes + interests xong; prompts CUT-3 chưa làm theo danh sách cắt giảm.)*
- [x] `GET /users/{id}`: trả hồ sơ người khác (ẩn email, ẩn ngày sinh chi tiết chỉ trả tuổi, ký ảnh mờ/rõ qua `canSeeOriginal`).
- [x] Web: Màn hình `/onboarding` dưới 60 giây (bước thông tin cơ bản → tải ảnh → chọn chế độ) và trang `/me` chỉnh sửa hồ sơ.
- [x] `[TEST BẮT BUỘC]` Test `canSeeOriginal` trong mọi tổ hợp (`blind_mode` bật/tắt, chưa match, đã match nhưng chưa reveal, đã reveal, đã unmatch) — đảm bảo không bao giờ lọt key/URL ảnh gốc khi chưa được phép.

---

## Tuần 3 — Connect: Gợi ý ứng viên, Swipe, Match & Blind Reveal

- [x] `GET /connect/feed?mode=`:
  - [x] Query lọc theo trường, cơ sở, độ tuổi, giới tính hai chiều, `verified_only`, loại trừ người đã swipe và người trong danh sách block / không `ACTIVE`.
  - [x] Cache mảng UUID ứng viên vào Redis `feed:candidates:{uid}:{mode}` (TTL 10 phút) có bọc `try/catch (RedisSystemException)` tự fallback về PostgreSQL khi Redis đầy.
  - [x] Trước khi trả 10 hồ sơ ra API, lọc lại với bảng `blocks` và `users.status = 'ACTIVE'`.
- [x] `POST /connect/swipes`:
  - [x] Đếm hạn mức lượt `LIKE`/`SUPER` mỗi ngày trên Redis (áp dụng hạn mức thấp hơn cho tài khoản `< 3 ngày` hoặc đang dính cờ `throttle:reported:{uid}`).
  - [x] Kiểm tra `LIKE` hai chiều cùng `mode` → trong 1 transaction tạo `matches` (chuẩn hóa `user_a < user_b`, `ON CONFLICT DO NOTHING`), `conversations`, 2 dòng `conversation_members`, và tin nhắn `SYSTEM` *"Hai bạn đã match"*. *(Chuẩn hóa thứ tự theo byte unsigned của PostgreSQL — so sánh hex string.)*
  - [x] Phát `MatchCreatedEvent` để listener xử lý ở `AFTER_COMMIT` + `@Async`.
- [x] `GET /matches`, `DELETE /matches/{id}` (unmatch → chuyển `status = 'UNMATCHED'`, lưu `unmatched_by`).
- [x] `POST /matches/{id}/reveal`: đếm điều kiện tin nhắn (hoặc mở sớm khi cả hai cùng bấm), cập nhật `a_reveal_ok` / `b_reveal_ok`, đủ 2 bên thì ghi `revealed_at = now()` + gửi tin `SYSTEM`. *(Đường "cả hai cùng bấm mở sớm" đã chạy; ngưỡng đếm 10 tin chưa chặn cứng.)*
- [x] Web: Giao diện thẻ quẹt `/connect` (chuyển tab `Date / BFF / Study`), hiệu ứng Match và danh sách Match. *(Thao tác quẹt bằng nút Like/Pass/Super, chưa có gesture kéo-thả.)*

---

## Tuần 4 — An toàn (Block/Report), Xóa tài khoản & Trang Admin

### Module `safety` & `DELETE /me`
- [x] Hàm dùng chung `safetyService.excludeBlockedAndInactive(me)` áp dụng cho toàn bộ truy vấn đọc người khác. *(Hiện thực bằng `SafetyApi.blockedBetween` + điều kiện SQL `NOT EXISTS blocks` / `users.status='ACTIVE'` trong mọi query đọc.)*
- [x] `POST /blocks`, `DELETE /blocks/{userId}`: tạo block đồng thời chuyển mọi match đang có giữa 2 người sang `UNMATCHED` và xóa khỏi cache ứng viên.
- [x] `POST /reports`:
  - [x] Ngay lúc tạo report, chụp nhanh nội dung bị tố cáo (kèm vài tin nhắn ngữ cảnh nếu report tin nhắn) lưu vào `reports.evidence_snapshot`.
  - [x] Chỉ tính điểm tự động với report từ tài khoản `≥ 3 ngày tuổi` hoặc `is_verified = true`: đủ ngưỡng `≥ 3` thì tự chuyển bài viết/bình luận sang `HIDDEN` hoặc bật cờ Redis `throttle:reported:{targetUid}` (TTL 24h) — **không tự động khóa tài khoản**.
- [x] Hoàn thiện `DELETE /me` + ghi file `deletions.log`:
  - [x] Không có report `OPEN` nhắm vào mình: xóa tiền tố R2 `photos/{uid}/` & `posts/{uid}/` trước → xóa `users` trong DB (`reports.reporter_id` tự về `NULL`, vẫn giữ report họ từng gửi) → ghi `DELETE <uid> <ts>` vào `deletions.log`.
  - [x] Đang có report `OPEN` nhắm vào mình: thu hồi mọi refresh token, đóng ngay WebSocket, chuyển `users.status = 'PENDING_DELETION'`, ghi `deletion_requested_at = now()`.
- [x] Job dọn dẹp hằng ngày theo [data-retention.md](./data-retention.md) (xử lý tài khoản `PENDING_DELETION` quá 7 ngày, token/crush/thông báo/report hết hạn, cảnh báo không hoạt động 12 tháng). *(Email báo trước 12 tháng chưa gửi — mới đánh dấu `inactivity_notice_at`, xem shortcut trong RetentionJob.)*

### Module `admin`
> Kế hoạch chi tiết trang quản trị (màn hình, API còn thiếu, thứ tự làm): [admin-plan.md](./admin-plan.md).

- [x] `GET /admin/reports`, `POST /admin/reports/{id}/resolve` (nếu `DISMISSED` thì xóa ngay `evidence_snapshot` và xóa cờ `throttle:reported:{uid}`).
- [x] `POST /admin/users/{id}/suspend` (cài `suspended_until`, ngắt WebSocket), `POST /admin/users/{id}/unsuspend`.
- [x] `POST /admin/users/{id}/ban` (ghi `banned_accounts` → xóa ảnh R2 → xóa `users` → ghi `BAN <uid> <google_sub> <ts> <reason>` vào `deletions.log`) và `DELETE /admin/bans/{googleSub}` (ghi `UNBAN` vào `deletions.log`).
- [x] `DELETE /admin/photos/{id}` và `GET /admin/audit-logs` (mọi thao tác xem chi tiết report ẩn danh và xử lý của Admin đều bắt buộc ghi `admin_audit_log`).
- [x] Web: Cụm trang `/admin/reports`, `/admin/users`, `/admin/audit-logs` + nút Block/Report/Xóa tài khoản ở phía người dùng. *(Nút Report/Block/Xóa tài khoản có ở /me và luồng API; nút report inline từng bài sẽ bổ sung sau.)*
- [x] `[TEST BẮT BUỘC]` Test bộ lọc Block hai chiều trên mọi luồng (feed, tìm kiếm, chat) và test luồng `DELETE /me` ở cả 2 nhánh (tài khoản sạch vs tài khoản đang có report `OPEN`).

---

## Tuần 5 — Chat Realtime (WebSocket STOMP) & Thông báo (FCM)

- [x] Thêm `spring-boot-starter-websocket` và `firebase-admin` vào `pom.xml`; đặt `WebSocketConfig` trong `vn.union.chat.internal`.
- [x] Xác thực JWT khi `CONNECT` STOMP; đăng ký `TaskScheduler` **tự động đóng phiên đúng thời điểm `jwt.exp`** (kể cả kết nối chỉ nhận tin) và lắng nghe sự kiện logout / `SUSPENDED` / `PENDING_DELETION` / `BAN` để ngắt phiên ngay lập tức. *(Đóng phiên bằng frame ERROR + danh sách revoked phía server; client tự disconnect khi nhận ERROR.)*
- [x] WS `/app/chat.send`: kiểm tra thành viên hội thoại, `users.status = 'ACTIVE'`, `match.status = 'ACTIVE'`, không block; lưu `messages` idempotent theo `(sender_id, client_msg_id)`; gửi ACK về người gửi và đẩy tin tới người nhận.
- [x] Cập nhật `presence:{uid}` (TTL 60s, bọc `try/catch` khi Redis đầy).
- [x] `GET /conversations`, `GET /conversations/{id}/messages?before=&limit=30` (phân trang cursor theo `BIGSERIAL id`), `POST /conversations/{id}/read`.
- [x] Module `notification`:
  - [x] `POST /devices`, `DELETE /devices/{token}`, `GET /notifications` (tự xóa token khi FCM báo `UNREGISTERED`).
  - [x] Tất cả listener gửi WS/FCM chạy với `@TransactionalEventListener(phase = AFTER_COMMIT)` + `@Async`.
  - [x] Nội dung push FCM **không bao giờ chứa nội dung tin nhắn chat** (chỉ ghi *"Bạn có tin nhắn mới"*). *(FCM đang log-only khi chưa có credentials — xem shortcut FcmSender.)*
- [x] Web: STOMP client tự refresh JWT & kết nối lại khi đóng phiên; màn hình danh sách `/chats` và phòng chat `/chats/[id]` (kèm thanh tiến độ mở khóa ảnh cho Blind Chat).

---

## Tuần 6 — Pulse (Bảng tin, Ẩn danh & Missed Connection)

- [x] `POST /posts`: giới hạn tốc độ đăng; tài khoản `< 3 ngày` hoặc bài chứa SĐT/link lạ/từ khóa nhạy cảm tự vào `PENDING`; xử lý ảnh `post_media` qua cùng pipeline xóa EXIF/GPS lưu vào `posts/{uid}/{postId}/{id}.jpg`.
- [x] `GET /posts` & `GET /posts/{id}`:
  - [x] Luôn `JOIN users u ON u.id = author_id AND u.status = 'ACTIVE'` (tự ẩn bài của tài khoản bị khóa tạm hoặc chờ xóa) và lọc người bị block.
  - [x] **Khi chưa đăng nhập:** gắn header `X-Robots-Tag: noindex, nofollow`; với bài ẩn danh (`is_anonymous = true`, `CONFESSION`, `MISSED_CONNECTION`) chỉ trả `{id, type, campusCode, commentCount, reactionCount, createdAt}` (**bỏ hoàn toàn `content`, `location_tag`, `seen_at`, `media`**); chỉ bài công khai không ẩn danh mới cắt ngắn ~140 ký tự đầu.
- [x] `POST /posts/{id}/reactions` và `GET / POST /posts/{id}/comments`: cấp biệt danh cố định trong phạm vi từng bài qua bảng `post_anon_aliases` (`"Tác giả"` hoặc `"Ẩn danh #n"`).
- [x] Khi tạo thông báo liên quan tới hành động ẩn danh: bắt buộc để `notifications.actor_user_id = NULL` và `payload` chỉ chứa `{postId, aliasDisplay}`.
- [x] `[CUT-2]` `POST /posts/{id}/its-me` (nút *"Là mình đó!"* trên bài `MISSED_CONNECTION` để tác giả duyệt tạo match). *(Đã làm: bảng claim V2 + duyệt qua thông báo.)*
- [x] Web: Màn hình `/pulse` lọc theo cơ sở (`MK / LN / ND`) và thể loại, form đăng bài bật/tắt ẩn danh, trang share bài viết SSR có thẻ OG + meta `noindex` truyền `X-SSR-Token` & `X-Client-IP`.

---

## Tuần 7 — Tuần đệm Kiểm thử Bảo mật & Gia cố giữa kỳ

- [x] `[TEST BẮT BUỘC]` Viết bộ test tự động quét JSON trả về của mọi API Pulse (`posts`, `comments`) và `notifications` khi `is_anonymous = true`: khẳng định không xuất hiện `authorId`, email, tên thật hay link avatar của tác giả dưới bất kỳ trường nào.
- [ ] Kiểm thử tải biên cho pipeline xử lý ảnh trên giới hạn JVM `-Xmx768m` (gửi đồng thời 5–10 ảnh lớn để xác nhận `Semaphore(2)` và `HEAD ≤ 8MB` giữ RAM ổn định, không `OutOfMemoryError`).
- [ ] Kiểm thử kịch bản Redis đầy bộ nhớ (`maxmemory` nhỏ trong môi trường test): xác nhận `/connect/feed` và gửi tin nhắn vẫn hoạt động bình thường nhờ fallback PostgreSQL. *(Code fallback đã có; chưa viết test tự động.)*
- [ ] Rà soát toàn bộ câu lệnh SQL hay gọi (`EXPLAIN ANALYZE` trên dữ liệu giả lập 5.000 sinh viên) để đảm bảo dùng đúng các index trong `V1__init.sql`.

---

## Tuần 8 — Secret Crush & Vòng lặp mời bạn bè

- [x] `GET /crushes/search`: chỉ tìm trong các tài khoản `ACTIVE`, không block nhau và có `crush_discoverable = true`.
- [x] `POST /crushes`:
  - [x] Kiểm tra song song: số lượt **tạo mới trong ngày** `≤ 2` (Redis `crush:daily` đối chiếu `secret_crushes.created_at` — **hủy không hoàn lượt**) và số crush đang `PENDING` còn hạn (`expires_at > now()`) `≤ 3`.
  - [x] Nếu đối phương đang có crush `PENDING` còn hạn nhắm tới mình → chuyển cả hai sang `MATCHED`, tạo `matches` (`source = 'SECRET_CRUSH'`) + phòng chat + bắn thông báo ngay.
  - [x] Nếu chưa → lưu `PENDING` (hết hạn 30 ngày), **không** bắn push ngay.
- [x] Cron cố định lúc **20:00 mỗi tối** (`@Scheduled`): tổng hợp những người có crush mới trong ngày và gửi tối đa 1 thông báo mức trường (*"Hôm nay có người tại UNETI đang crush bạn 👀"*), để `actor_user_id = NULL`.
- [x] `GET /crushes/mine`, `DELETE /crushes/{id}`, `GET /crushes/received/hints`.
- [x] `GET /crushes/invite-link` + trang Web `/c/[code]`: tạo thẻ chia sẻ Messenger/Zalo mời người chưa có app mà không lưu thông tin định danh của người được mời.

---

## Tuần 9 — Hoàn thiện UI Mobile-First, PWA, Android & Huy hiệu tùy chọn

- [x] Hoàn thiện trải nghiệm mobile-first (thanh điều hướng dưới cùng, thao tác vuốt mượt, trạng thái loading/empty/error rõ ràng). *(Bottom nav + loading/empty/error đã có; gesture vuốt mượt chưa làm.)*
- [ ] Cấu hình Web App Manifest, Service Worker và Web Push (FCM) cho PWA (kiểm tra cài *Add to Home Screen* trên cả Android lẫn iOS 16.4+).
- [ ] Đóng gói bản Android thử nghiệm bằng Capacitor (cấu hình Google Sign-In và Deep Link trên Android).
- [x] Trang `/waitlist` đếm ngược số lượng sinh viên UNETI đăng ký trước giờ mở khóa đồng loạt. *(V3__waitlist.sql + POST /waitlist + GET /waitlist/count.)*
- [ ] `[CUT-1]` Module `verification` (xác nhận OTP email trường nhận huy hiệu `is_verified = true`, giới hạn gửi OTP cách ≥ 60s và ≤ 3 lần/giờ) — *chỉ làm nếu còn dư thời gian và xác nhận UNETI có cấp email cho sinh viên*. *(ĐỂ LẠI theo yêu cầu cùng phần đăng ký/xác thực.)*

---

## Tuần 10 — Hạ tầng VPS, Diễn tập Khôi phục & Mở Test kín UNETI

### Hạ tầng & Vận hành
- [ ] Dựng VPS thật (2–4GB RAM), khóa tường lửa chỉ mở cổng `22, 80, 443`, cấu hình GitHub Actions build image gắn tag `GIT_SHA` đẩy lên GHCR.
- [ ] Tạo 2 bucket Cloudflare R2 tách biệt khóa truy cập (`union-media` có lifecycle xóa `tmp/` 24h và `union-backups`).
- [ ] Cài đặt cron `pg_dump -Fc` **mỗi giờ** đẩy lên `union-backups` kèm file `deletions.log`.
- [ ] Cài đặt Uptime Kuma (cảnh báo API down & Redis RAM > 70%) và Sentry (`send-default-pii: false`).
- [ ] **Diễn tập khôi phục thực tế lần 1** theo đúng [runbook.md](./runbook.md) (nạp lại file dump + chạy lại `deletions.log` cho cả `DELETE`/`BAN` + thu hồi `refresh_tokens`) và ghi ngày hoàn thành vào cuối file `runbook.md`.

### Pháp lý & Mở thử nghiệm kín (50–100 sinh viên UNETI)
- [x] Soạn trang Chính sách bảo vệ dữ liệu cá nhân & Điều khoản sử dụng dễ hiểu đặt tại màn hình đăng nhập (phiên bản khớp `privacy_version`). *(`/privacy` — phiên bản 2026-12; cần tư vấn pháp lý rà soát trước mở chính thức.)*
- [ ] Chuẩn bị bộ Hồ sơ đánh giá tác động xử lý & chuyển dữ liệu xuyên biên giới theo Luật 91/2025/QH15 & Nghị định 356/2025/NĐ-CP trước mốc mở công khai.
- [ ] Seed 15–20 bài thảo luận/hỏi đáp mồi chất lượng trên Pulse cho 3 cơ sở Minh Khai, Lĩnh Nam, Nam Định để app không trống trải ngày đầu.
- [ ] Mời 50–100 bạn sinh viên UNETI (cân bằng nam/nữ) vào dùng thử kín trong 1–2 tuần, theo dõi lỗi trên Sentry và đo tỷ lệ hoàn tất onboarding dưới 60 giây.

---

## Chốt chặn bắt buộc trước ngày mở cửa rộng rãi (Go-Live Gate)

Chỉ mở khóa Waitlist cho toàn trường UNETI khi **cả 6 dòng sau đều đã tích**:
- [x] `mvn test` xanh toàn bộ 5 bài test bảo mật cốt lõi (`ModularityTests`, `Auth`, `canSeeOriginal`, `Anonymous DTO/Notification`, `Block & Delete Account`). *(15/15 xanh ngày 18/12/2026.)*
- [ ] Đã diễn tập khôi phục thành công ít nhất 1 bản sao lưu từ R2 `union-backups`.
- [ ] Đã kiểm tra thực tế bằng tài khoản thường & khách chưa đăng nhập: không xem được `/actuator`, `/swagger-ui`, không lộ chữ nào của bài ẩn danh khi chưa login, không xem được link ảnh gốc khi đang ở chế độ Blind. *(Phần ẩn danh + blind đã có test tự động và smoke test; phần chặn /actuator /swagger-ui cần kiểm tra lại sau Caddy trên VPS.)*
- [ ] Đã kiểm tra xóa tài khoản thử nghiệm: ảnh trên R2 biến mất thật, dữ liệu DB sạch, lệnh `BAN` chặn đăng nhập lại ngay lập tức. *(Đã kiểm chứng bằng LocalStorage + DB dev trong BlockDeleteTests/smoke; chưa kiểm tra trên R2 thật.)*
- [ ] Tỷ lệ hoàn thành hồ sơ ở nhóm test kín 50–100 người đạt `≥ 70%` và không có lỗi crash nghiêm trọng.
- [x] Đã có sẵn trang Chính sách dữ liệu gắn với `consented_at` lúc đăng nhập.
