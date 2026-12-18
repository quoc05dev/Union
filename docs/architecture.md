# Union – Kiến trúc, luồng hoạt động & schema (MVP UNETI)

> Phạm vi: **Phase 1 – MVP** (Đăng nhập Google 1 chạm · Pulse · Secret Crush · Connect Date/BFF/Study · Blind Chat · Chat 1-1 · Report/Block).
> **Nguyên tắc onboarding:** chỉ dành cho người **từ 18 tuổi trở lên**, không bắt xác thực thẻ SV. Đăng nhập Google → điền hồ sơ + ảnh thường → dùng ngay. Xác thực email trường là **tùy chọn** để nhận huy hiệu.
> Tài liệu liên quan: [project-overview.md](./project-overview.md) · [schema.sql](./schema.sql) · [data-retention.md](./data-retention.md) · [runbook.md](./runbook.md) · [decisions.md](./decisions.md)

---

## 1. Kiến trúc tổng thể

```mermaid
flowchart LR
    subgraph Client
        WEB["Next.js Web / PWA<br/>(Desktop, Android, iOS 16.4+)"]
        APP["Android App (Capacitor ở MVP)"]
        ADMIN["Admin pages (trong Next.js, /admin)"]
    end

    subgraph VPS["VPS 2-4GB - Docker Compose"]
        CADDY["Caddy (HTTPS, chặn /actuator/*)"]
        API["Spring Boot 3 - Modular Monolith<br/>REST + WebSocket STOMP"]
        PG[("PostgreSQL 16")]
        REDIS[("Redis (noeviction)")]
    end

    R2[("Cloudflare R2<br/>union-media & union-backups")]
    FCM["Firebase Cloud Messaging"]
    MAIL["Email: Resend / Brevo"]

    WEB --> CADDY
    APP --> CADDY
    ADMIN --> CADDY
    CADDY --> API
    API --> PG
    API --> REDIS
    API --> R2
    API --> FCM
    API --> MAIL
    WEB -. "upload trực tiếp qua presigned URL" .-> R2
    APP -. "upload trực tiếp qua presigned URL" .-> R2
```

**Nguyên tắc**
- **1 backend, 1 database** – Modular Monolith. Mỗi module đặt public API (service interface, DTO dùng chung, event) ở gói gốc `vn.union.<module>`, còn toàn bộ controller, entity, repository và service implementation nằm trong gói con `vn.union.<module>.internal`. Kiểm tra ranh giới tự động trong unit test bằng `spring-modulith-core` (`ApplicationModules.of(UnionApplication.class).verify()`, scope `test`), không dùng Outbox phức tạp.
- Next.js chạy trên Vercel (giai đoạn beta phi thương mại) hoặc đóng container chạy chung VPS sau Caddy (bắt buộc chuyển về VPS trước khi bật thu phí).
- Giai đoạn MVP tại UNETI ưu tiên **Web PWA + Android**; người dùng iPhone cài qua PWA (*Add to Home Screen* trên iOS 16.4+ đã hỗ trợ Web Push) để chưa tốn phí Apple Developer.
- Ảnh **không đi qua backend khi upload** (client PUT thẳng lên R2 `tmp/`), backend kiểm tra kích thước header, xóa EXIF/GPS, resize và tạo bản mờ. R2 bật lifecycle tự xóa `tmp/` sau 24 giờ.
- Mọi event phát sinh thông báo/tác vụ phụ (`MatchCreatedEvent`, `MessageSentEvent`…) đều xử lý bằng `@TransactionalEventListener(phase = AFTER_COMMIT)` + `@Async` để lỗi mạng bên thứ ba (FCM, Email) không làm rollback giao dịch chính.

### Vai trò Redis (`maxmemory-policy noeviction`)

| Key | Mục đích | TTL |
| :-- | :-- | :-- |
| `otp:verify:{userId}` | OTP email trường (tối đa 5 lần nhập sai) | 10 phút |
| `rl:otp_send:{userId}` · `rl:otp_email:{email}` | Giới hạn **gửi** OTP: cách nhau ≥ 60s, tối đa 3 lần/giờ | 1 phút – 1 giờ |
| `rt:grace:{oldTokenHash}` | Đệm xoay vòng refresh token khi 2 tab gọi cùng lúc | 15 giây |
| `throttle:reported:{userId}` | Cờ giảm tốc gửi tin/swipe khi đang bị nhiều report chờ duyệt (xóa sớm nếu Admin bác bỏ) | 24h |
| `rl:ip:{action}:{ip}` | Rate limit trước đăng nhập (`/auth/*`, xem thử Pulse) theo IP khách thực | 1 – 15 phút |
| `rl:user:{action}:{userId}` | Rate limit sau đăng nhập (đăng bài, gửi tin, report) | 1 phút – 1 ngày |
| `swipe:quota:{userId}:{yyyyMMdd}` | Giới hạn lượt like/ngày (free) | 24h |
| `crush:daily:{userId}:{yyyyMMdd}` | Giới hạn số Secret Crush **tạo mới**/ngày (hủy không hoàn lại) | 24h |
| `presence:{userId}` | Online / last seen *(không trọng yếu – bắt ngoại lệ)* | 60s (heartbeat) |
| `feed:candidates:{userId}:{mode}` | Chỉ lưu mảng UUID ứng viên (~2KB/user) *(không trọng yếu – bắt ngoại lệ)* | 10 phút |

> **Chống chết API khi Redis đầy (`noeviction`):**
> - Các key không trọng yếu (`feed:candidates:*`, `presence:*`) phải bọc `try/catch (RedisSystemException)`: nếu Redis đầy bộ nhớ thì ghi log cảnh báo và fallback đọc trực tiếp PostgreSQL / coi như offline, **không làm lỗi API chính**.
> - Chỉ lưu danh sách UUID trong cache feed (5.000 user chỉ tốn ~10MB) và bật cảnh báo giám sát khi bộ nhớ Redis vượt 70% (`180MB/256MB`).

---

## 2. Cấu trúc code

### Backend – Spring Boot (package-by-feature)

```
backend/src/main/java/vn/union/
├── common/            # BaseEntity, exception handler, ApiResponse, paging (cursor)
├── config/            # CORS, Redis, Async, ForwardedHeader — cấu hình hạ tầng thuần, không import module nghiệp vụ
├── auth/              # Google OAuth verify, JWT, refresh rotation + reuse detection, DELETE /me
├── verification/      # (tùy chọn) OTP email trường → huy hiệu "Đã xác thực"
├── profile/           # hồ sơ (check 18+), ảnh, sở thích, prompts, modes
├── media/             # presigned URL (ràng buộc mime/size), kiểm tra kích thước, EXIF strip, blur
├── connect/           # feed ứng viên, swipe, match, reveal
├── crush/             # secret crush, daily quota, delayed hint push
├── chat/              # conversation, message, STOMP controller + kiểm tra hạn JWT
├── pulse/             # post (preview cắt ngắn khi chưa login), comment, reaction, ẩn danh
├── safety/            # block, report (chỉ ẩn/giảm tốc tự động), banned_accounts
├── notification/      # FCM + in-app notification (@TransactionalEventListener AFTER_COMMIT)
└── admin/             # xử lý report, khóa/cấm tài khoản, ghi admin_audit_log
```

Mỗi module có 2 tầng gói rõ ràng để `Spring Modulith` kiểm soát được ranh giới:
- `vn.union.<module>`: chỉ chứa `XxxApi` (interface public cho module khác gọi), `dto/` dùng chung và `event/`.
- `vn.union.<module>.internal`: chứa `XxxController`, `XxxServiceImpl`, `XxxRepository`, `entity/`. Module khác truy cập trực tiếp vào `internal/` sẽ làm trượt bài test `ApplicationModules.verify()`.
- Tránh phụ thuộc vòng: `config/` không import module nghiệp vụ; `SecurityConfig` nằm trong `vn.union.auth.internal`, `WebSocketConfig` trong `vn.union.chat.internal`, `R2Config` trong `vn.union.media.internal`. `vn.union.common` giữ phẳng, không tạo gói con (gói con mặc định là nội bộ của module).

**Thư viện chính:** Spring Web, Security, Data JPA, Validation, WebSocket, Data Redis, Flyway, `spring-modulith-core` (scope `test`, dùng cho `ApplicationModules.verify()`), `google-api-client` (verify Google ID Token), `jjwt`, AWS SDK v2 (S3 – dùng cho R2), `firebase-admin`, Thumbnailator (ảnh), Lombok, MapStruct, springdoc-openapi.

### Frontend – Next.js (App Router)

```
web/src/
├── app/
│   ├── (marketing)/          # landing, waitlist, preview link share (SSR + OG meta + noindex)
│   ├── (auth)/login, onboarding
│   ├── (app)/pulse, connect, crush, chats, chats/[id], me
│   └── admin/reports, users, audit-logs
├── lib/api/                  # client gọi API (sinh từ OpenAPI bằng orval)
├── lib/ws/                   # STOMP client (@stomp/stompjs, tự refresh JWT & kết nối lại)
├── components/               # shadcn/ui
└── stores/                   # Zustand (auth, unread count)
```

Data fetching: **TanStack Query**. Type API sinh tự động từ `springdoc` → `orval`.

---

## 3. Xác thực, phân quyền & xóa tài khoản

- **Đăng nhập duy nhất ở MVP: Google Sign-In** (`POST /auth/google` nhận Google ID Token).
  - Xác minh bằng `GoogleIdTokenVerifier`: bắt buộc kiểm tra chữ ký Google, `iss`, **`aud` khớp đúng Client ID của dự án**, `exp` còn hạn, và **`email_verified == true`** trước khi lấy `google_sub`.
  - Bỏ hoàn toàn đăng ký bằng email + mật khẩu để chặn lỗi đăng ký chiếm trước email của người khác và chặn tạo tài khoản clone miễn phí qua `ten+1@gmail.com`.
  - Khi đăng nhập, kiểm tra `google_sub` trong bảng `banned_accounts` trước tiên; nếu có thì từ chối (`403 Account Banned`).
  - Admin cũng đăng nhập bằng Google, phân quyền qua `users.role = 'ADMIN'`.
- **Access token** JWT (15 phút) + **Refresh token** (30 ngày, lưu SHA-256 trong `refresh_tokens`, gắn `family_id`).
  - Mỗi lần refresh sẽ thu hồi token cũ (`revoked_at = now()`) và phát cặp token mới cùng `family_id`, đồng thời lưu tạm kết quả vào Redis `rt:grace:{oldTokenHash}` trong **15 giây**.
  - **Chống văng phiên khi mở nhiều tab:** Nếu một token vừa thu hồi được gửi lại **trong vòng 15 giây** kể từ `revoked_at`, hệ thống trả lại cặp token mới từ `rt:grace` (hoặc cho phép tab kia thử lại) chứ **không** coi là đánh cắp. Chỉ khi token cũ bị dùng lại **sau 15 giây** kể từ `revoked_at`, hệ thống mới thu hồi toàn bộ `refresh_tokens` có cùng `family_id`.
  - Web: refresh token trong cookie `HttpOnly; Secure; SameSite=Lax`; cấu hình **CORS** khóa cứng `allowedOrigins` vào đúng domain web chính thức và origin của Capacitor (`https://localhost`, `capacitor://localhost`) với `allowCredentials = true`. App: lưu trong Secure Storage.
- **Phân quyền theo trạng thái:**

| Trạng thái | Được làm gì |
| :-- | :-- |
| Khách chưa đăng nhập | Chỉ xem được thẻ tiêu đề `{id, type, campusCode, commentCount, reactionCount, createdAt}` với bài ẩn danh (`CONFESSION`, `MISSED_CONNECTION` hoặc `is_anonymous = true` – **loại bỏ cả `content`, `location_tag`, `seen_at` và `media`**); chỉ bài không ẩn danh (`QUESTION`, `MARKET`, `ROOMMATE`) mới hiện đoạn cắt ngắn ~140 ký tự. Luôn gắn `noindex, nofollow` |
| Đã đăng nhập Google, chưa hoàn tất hồ sơ | Chỉ gọi được API onboarding & upload ảnh hồ sơ |
| Đã có hồ sơ (**đủ 18 tuổi**, tên, giới tính, cơ sở, **≥ 1 ảnh**) & `ACTIVE` | Toàn quyền: đọc đầy đủ Pulse, đăng bài, swipe, crush, chat |
| Có huy hiệu "Đã xác thực" (tùy chọn) | Như trên + hiện dấu tích, ưu tiên trong feed, xuất hiện với người bật `verified_only` |
| `SUSPENDED` | Chặn thao tác ghi, ngắt ngay kết nối WebSocket hiện có và chặn đăng nhập mới cho tới thời điểm `users.suspended_until` (quá mốc `suspended_until` tự mở lại `ACTIVE`) |
| `PENDING_DELETION` | Tài khoản đã bấm xóa nhưng đang có report `OPEN`: bị ẩn ngay khỏi toàn bộ hệ thống và thu hồi mọi phiên đăng nhập trong khi chờ Admin xử lý report (tối đa 7 ngày) |

### Chống tài khoản ảo & lạm dụng khi không bắt xác thực thẻ SV

- **Google Sign-In bắt buộc** + **hồ sơ phải có ảnh** + **đủ 18 tuổi**.
- **Giới hạn tài khoản mới (< 3 ngày):** ít lượt like/ngày hơn, giới hạn số tin nhắn khởi tạo, bài đăng đầu tiên trên Pulse vào trạng thái `PENDING` chờ duyệt.
- **Chống vũ khí hóa nút Report:** Bị report đủ ngưỡng (chỉ tính report từ tài khoản **≥ 3 ngày tuổi** hoặc có huy hiệu xác thực) chỉ **tự động ẩn bài viết/bình luận** hoặc bật cờ Redis **`throttle:reported:{userId}` (TTL 24h)** để giảm hạn mức gửi tin/swipe của người bị báo cáo (tự xóa cờ ngay nếu Admin bác bỏ report). **Việc khóa tài khoản (`SUSPENDED` / `BAN`) luôn do Admin quyết định.**
- **Chống "xóa tài khoản để phi tang rồi đăng ký lại":** Khi gọi `DELETE /me`, nếu không có report `OPEN` nhắm vào user đó thì xóa cứng ngay lập tức (xóa ảnh R2 trước → xóa `users` → ghi `deletions.log`). Nếu **đang có report `OPEN`**, tài khoản chuyển sang `PENDING_DELETION` (ẩn ngay mọi nơi, giữ tối đa 7 ngày để Admin xem xét: nếu vi phạm nặng thì lưu `google_sub` vào `banned_accounts` rồi xóa sạch dữ liệu). Chi tiết tại [data-retention.md](./data-retention.md).

---

## 4. Luồng hoạt động chính

### 4.1 Onboarding (mục tiêu: < 60 giây, chặn dưới 18 tuổi)

```mermaid
flowchart LR
    A["Mở app / link share"] --> B["Xem preview Pulse cắt ngắn<br/>(noindex, ẩn bình luận)"]
    B --> C["Đăng nhập Google 1 chạm<br/>+ đồng ý Chính sách dữ liệu"]
    C --> D["Tên, ngày sinh (≥ 18 tuổi),<br/>giới tính, cơ sở MK/LN/NĐ, khoa"]
    D --> E["Upload 1-6 ảnh thường<br/>(+ bật Blind nếu muốn)"]
    E --> F["Chọn chế độ<br/>Date / BFF / Study"]
    F --> G["Vào app, dùng đầy đủ"]
    G -. "tùy chọn, lúc nào cũng được" .-> H["Xác thực email trường<br/>→ huy hiệu ✔"]
```

- Ngày sinh kiểm tra ngay ở Backend: chưa đủ 18 tuổi (tính theo ngày hiện tại) → từ chối tạo hồ sơ (`400 Underage`).
- Thời điểm đồng ý và phiên bản chính sách được lưu vào `users.consented_at` và `users.privacy_version`.
- Sở thích, prompts, bio hỏi sau để không làm rớt người dùng lúc mới vào.

**Xác thực email trường (tùy chọn):**

```mermaid
sequenceDiagram
    autonumber
    actor U as Sinh viên
    participant W as Next.js
    participant A as Spring Boot
    participant R as Redis

    U->>W: Nhập email trường
    W->>A: POST /verifications/email
    A->>R: Kiểm tra rl:otp_send:{uid} & rl:otp_email:{email} (cách ≥ 60s, ≤ 3 lần/giờ)
    A->>A: Kiểm tra domain thuộc schools.email_domains
    A->>R: SET otp:verify:{uid} (10 phút, tối đa 5 lần nhập sai)
    A-->>U: Gửi OTP qua email
    U->>W: Nhập OTP
    W->>A: POST /verifications/email/confirm
    A->>A: INSERT school_email_verifications, profiles.is_verified = true
```

> Nếu UNETI không cấp email cho sinh viên thì tắt module này qua cấu hình. App vẫn chạy bình thường vì xác thực không bắt buộc.

### 4.2 Quy trình xử lý ảnh thống nhất (Ảnh hồ sơ & Ảnh bài viết)

Dùng chung một pipeline cho cả `PROFILE_PHOTO` và `POST_MEDIA` để không sót việc xóa định vị GPS và không bị tấn công tràn bộ nhớ (`OutOfMemoryError` trên JVM `-Xmx768m`):

```mermaid
sequenceDiagram
    autonumber
    participant W as Client
    participant A as Spring Boot
    participant S as R2 (union-media)
    W->>A: POST /media/presign {purpose, contentType, contentLength}
    A->>A: Chỉ cho phép image/jpeg|png|webp và contentLength ≤ 8MB
    A-->>W: Presigned PUT URL ký cứng Content-Type + Content-Length tới tmp/{uid}/{uuid} (TTL 5 phút)
    W->>S: PUT file ảnh
    W->>A: POST /me/photos hoặc POST /posts (kèm tmpKey)
    A->>A: Kiểm tra tmpKey bắt đầu bằng "tmp/{currentUid}/" (chống dùng chéo key của người khác)
    A->>S: HEAD tmp/{uid}/{uuid} → nếu size > 8MB hoặc sai mime thì DELETE ngay & trả 413 (KHÔNG tải về RAM)
    A->>S: GET tmp/{uid}/{uuid}
    A->>A: Đọc header bằng ImageReader: từ chối nếu cạnh > 8000px hoặc > 25MP
    A->>A: Xin giấy phép Semaphore(2) (tối đa 2 ảnh giải mã đồng thời) + hạ mẫu ImageReadParam, xoá EXIF/GPS, resize ≤ 1080px
    alt purpose = PROFILE_PHOTO
        A->>A: Tạo thêm bản mờ (downscale 32px + Gaussian blur)
        A->>S: PUT photos/{uid}/{id}.jpg và photos/{uid}/{id}_blur.jpg
    else purpose = POST_MEDIA
        A->>S: PUT posts/{uid}/{postId}/{id}.jpg
    end
    A->>S: DELETE tmp/{uid}/{uuid} (R2 lifecycle cũng tự dọn tmp/ sau 24h)
```

- **Kiểm soát đỉnh RAM khi nhiều người tải ảnh cùng lúc:** Một ảnh 25MP khi giải mã ra `BufferedImage` tốn ~100MB heap; do đó tầng xử lý ảnh bọc bằng **`Semaphore(2)`** (tối đa 2 ảnh giải mã song song, chờ tối đa 10 giây; quá tải trả `503` để client tự thử lại) kết hợp `ImageReadParam.setSourceSubsampling` để giảm bộ nhớ cấp phát ngay từ bước đọc.
- **Chặn hồ sơ không ảnh:** `DELETE /me/photos/{id}` kiểm tra số ảnh `ACTIVE` còn lại của người dùng; nếu chỉ còn **1** ảnh duy nhất thì từ chối (`400 Must keep at least one photo`), buộc tải ảnh mới lên trước khi xóa ảnh cũ.

Khi trả ảnh hồ sơ của người khác, backend quyết định URL nào được ký:

```
canSeeOriginal(viewer, owner) =
    viewer == owner
 || !owner.blind_mode
 || (match ACTIVE tồn tại giữa 2 người && match.revealed_at != null)
```

→ chỉ ký **signed URL (TTL 1h)** cho `original_key` khi `canSeeOriginal = true`, ngược lại chỉ ký `blurred_key`. Client không bao giờ nhận được key ảnh gốc.

### 4.3 Connect: feed ứng viên → swipe → match

```mermaid
sequenceDiagram
    autonumber
    actor U as User A
    participant A as Spring Boot
    participant R as Redis
    participant DB as PostgreSQL
    participant N as Notification (Async AFTER_COMMIT)
    U->>A: GET /connect/feed?mode=DATE
    A->>R: feed:candidates:{A}:DATE có cache?
    alt chưa có
        A->>DB: Query ứng viên (lọc + xếp hạng), lấy 50
        A->>R: Cache 10 phút
    end
    A->>DB: Lọc lại những người vừa block/bị khóa khỏi tập 10 hồ sơ sắp trả
    A-->>U: 10 hồ sơ (ảnh mờ nếu blind_mode)
    U->>A: POST /connect/swipes {targetId: B, mode, direction: LIKE}
    A->>R: INCR swipe:quota (vượt hạn mức → 429)
    A->>DB: INSERT swipes (ON CONFLICT DO NOTHING)
    A->>DB: B đã LIKE A ở cùng mode chưa?
    alt Có → MATCH
        A->>DB: (1 transaction) INSERT matches (user_a < user_b)<br/>+ conversations + 2 conversation_members<br/>+ message SYSTEM "Hai bạn đã match"
        A->>A: Commit transaction → kích hoạt MatchCreatedEvent
        A-->>U: {matched: true, matchId, conversationId}
        A-)N: @TransactionalEventListener(AFTER_COMMIT) + @Async
        N-->>U: WS /user/queue/events + FCM cho cả A và B
    else Chưa
        A-->>U: {matched: false}
    end
```

**Query ứng viên (rút gọn):**

```sql
SELECT p.*
FROM profiles p
JOIN profile_modes pm ON pm.user_id = p.user_id AND pm.mode = :mode AND pm.is_active
JOIN users u ON u.id = p.user_id AND u.status = 'ACTIVE'
WHERE p.school_id = :schoolId
  AND p.user_id <> :me
  AND (:verifiedOnly = FALSE OR p.is_verified = TRUE)
  AND (pm.verified_only = FALSE OR :meVerified = TRUE)
  AND p.gender = ANY(:myInterestedIn)
  AND :myGender = ANY(pm.interested_in)
  AND (:campusFilter IS NULL OR p.campus_id = ANY(:campusFilter))
  AND date_part('year', age(p.birth_date)) BETWEEN :ageMin AND :ageMax
  AND NOT EXISTS (SELECT 1 FROM swipes s WHERE s.swiper_id = :me AND s.target_id = p.user_id AND s.mode = :mode)
  AND NOT EXISTS (SELECT 1 FROM blocks b WHERE (b.blocker_id = :me AND b.blocked_id = p.user_id)
                                            OR (b.blocker_id = p.user_id AND b.blocked_id = :me))
ORDER BY
  p.is_verified DESC,
  (SELECT count(*) FROM user_interests ui1 JOIN user_interests ui2 USING (interest_id)
    WHERE ui1.user_id = :me AND ui2.user_id = p.user_id) DESC,
  p.last_active_at DESC
LIMIT 50;
```

### 4.4 Blind Chat – mở ảnh

```mermaid
stateDiagram-v2
    [*] --> BLIND: Match (1 trong 2 bật blind_mode)
    BLIND --> ELIGIBLE: Mỗi người gửi tối thiểu 10 tin
    ELIGIBLE --> HALF: 1 người bấm "Mở ảnh"
    HALF --> REVEALED: Người còn lại đồng ý
    BLIND --> REVEALED: Cả hai bấm mở sớm
    REVEALED --> [*]
```

- API: `POST /matches/{id}/reveal` → cập nhật `a_reveal_ok` hoặc `b_reveal_ok`; khi cả hai `true` → `revealed_at = now()`, thêm message `SYSTEM` (`sender_id = NULL`) và phát sự kiện WS sau khi commit để hai bên tải lại ảnh rõ.

### 4.5 Secret Crush (chống dò danh tính)

```mermaid
sequenceDiagram
    autonumber
    actor A as User A
    actor B as User B
    participant API as Spring Boot
    participant DB as PostgreSQL
    A->>API: GET /crushes/search?q=tên&faculty=&cohort=
    API-->>A: Danh sách người trên app (ACTIVE, không block, bật crush_discoverable)
    A->>API: POST /crushes {targetUserId: B}
    API->>API: Kiểm tra: ≤ 2 lượt TẠO MỚI/ngày & ≤ 3 crush đang chờ (expires_at > now())
    API->>DB: B đã có crush PENDING còn hạn tới A chưa?
    alt Đã có crush ngược chiều
        API->>DB: Cả 2 crush → MATCHED, tạo match source=SECRET_CRUSH + conversation
        API-->>A: "Crush của bạn cũng thích bạn!"
        API-)B: Push FCM + WS sau khi commit
    else Chưa
        API->>DB: INSERT secret_crushes PENDING (hết hạn 30 ngày)
        Note over API,B: Không bắn push ngay; job tổng hợp lúc 20:00 mỗi tối<br/>gửi 1 thông báo chung nếu B có crush mới trong ngày
    end
```

**Quy tắc chống dò & riêng tư:**
- Giới hạn theo **số lượt tạo mới mỗi ngày** (tối đa 2 lượt/ngày, đếm trong Redis và đối chiếu `secret_crushes.created_at`); **hủy crush không hoàn lại lượt trong ngày**, chặn hành vi chọn-hủy liên tục để dò từng người trong khoa.
- Không bắn push tức thời (và cũng không cần hàng đợi timer phức tạp): dùng **1 cron job cố định lúc 20:00 hằng ngày** gửi thông báo tổng hợp ở mức trường (*"Hôm nay có người tại UNETI đang crush bạn 👀"*) cho những ai có crush mới. Vừa triệt tiêu hoàn toàn khả năng quan sát người ngồi cạnh, vừa cực nhẹ khi code.
- Khi đọc hoặc đếm hạn mức luôn kèm điều kiện `expires_at > now()`; job hằng ngày chuyển các bản ghi quá hạn sang `EXPIRED`.
- **Crush người chưa có trên app:** dùng link mời chung `union.vn/c/{mã mời}` gửi qua Messenger/Zalo, hệ thống không lưu thông tin người chưa đăng ký.

### 4.6 Chat realtime & kiểm soát phiên WebSocket

```mermaid
sequenceDiagram
    autonumber
    participant A as Client A
    participant WS as Spring STOMP
    participant DB as PostgreSQL
    participant R as Redis
    participant B as Client B
    participant F as FCM
    A->>WS: CONNECT (Authorization: Bearer JWT)
    WS->>WS: Xác thực JWT, đặt TaskScheduler tự đóng session đúng mốc jwt.exp
    A->>WS: SEND /app/chat.send {conversationId, clientMsgId, content}
    WS->>WS: Kiểm tra now() < session.exp
    WS->>DB: Kiểm tra A là member, user ACTIVE, match ACTIVE, không bị block
    WS->>DB: INSERT messages (idempotent theo clientMsgId)
    WS-->>A: /user/queue/ack {clientMsgId, id, createdAt}
    WS->>R: B có online? (presence)
    alt Online
        WS-->>B: convertAndSendToUser(B, "/queue/messages", msg)
    else Offline
        WS-)F: Push "Bạn có tin nhắn mới" (KHÔNG kèm nội dung tin nhắn)
    end
```

- **Đóng kết nối chủ động khi hết hạn hoặc bị khóa:** Ngay khi `CONNECT`, server lên lịch đóng WebSocket session tại thời điểm `jwt.exp` (kể cả kết nối chỉ ngồi nghe mà không gửi tin). Ngoài ra, khi user đăng xuất hoặc chuyển sang `SUSPENDED` / `PENDING_DELETION` / `BAN`, server đóng cưỡng bức mọi WebSocket session đang mở của `userId` đó ngay lập tức. STOMP client khi thấy đóng kết nối sẽ tự gọi `/auth/refresh` rồi mở phiên mới.
- **Bảo mật thông báo đẩy:** Push qua FCM không bao giờ chứa nội dung tin nhắn hay tên thật ở chế độ ẩn danh, chỉ thông báo chung (*"Bạn có tin nhắn mới"*).

### 4.7 Pulse – xem thử, ẩn danh & kiểm duyệt

```mermaid
flowchart TD
    P["POST /posts"] --> RL{"Rate limit &<br/>tuổi tài khoản"}
    RL -- vượt --> E429["429"]
    RL -- "acc < 3 ngày hoặc<br/>dính từ khóa/SĐT/link lạ" --> PEND["status = PENDING<br/>(vào hàng chờ admin)"]
    RL -- "acc ≥ 3 ngày & sạch" --> PUB["status = PUBLISHED"]
    PUB --> REP{"≥ 3 report từ<br/>acc ≥ 3 ngày / đã xác thực?"}
    REP -- có --> HID["Tự ẩn bài: HIDDEN<br/>+ vào hàng chờ admin"]
    REP -- không --> SHOW["Hiển thị trên feed"]
```

- **Chế độ xem thử khi chưa đăng nhập & xử lý IP qua SSR:**
  - Mọi trang Pulse và link share đều gắn `X-Robots-Tag: noindex, nofollow` + meta `robots="noindex"`.
  - **Với bài ẩn danh** (`is_anonymous = true`, hoặc loại `CONFESSION` / `MISSED_CONNECTION`): API cho khách chưa đăng nhập **không trả `content`, `location_tag`, `seen_at` và `media`** (chỉ trả `{id, type, campusCode, commentCount, reactionCount, createdAt}` để không lộ bất kỳ chi tiết nhận diện thời gian/địa điểm/con người nào). Trang share chỉ hiển thị thẻ gây tò mò: *"👀 Confession ẩn danh tại UNETI (Cơ sở Minh Khai) · 18 bình luận — Đăng nhập Google 1 chạm để đọc"*.
  - **Chỉ với bài công khai không ẩn danh** (`is_anonymous = false` thuộc loại `QUESTION`, `MARKET`, `ROOMMATE`): mới hiển thị đoạn cắt ngắn ~140 ký tự đầu và ẩn bình luận.
  - **Không gom nhầm IP khi Next.js chạy trên Vercel:** Các lời gọi từ trình duyệt đi thẳng tới `api.union.vn` (Caddy ghi đè `X-Forwarded-For` bằng IP kết nối TCP thật). Riêng lời gọi SSR từ máy chủ Vercel (chỉ để dựng thẻ OG cho link share) đính kèm header nội bộ `X-SSR-Token` + `X-Client-IP` (lấy từ `x-vercel-forwarded-for`); Spring Boot **chỉ** đọc `X-Client-IP` khi `X-SSR-Token` khớp bí mật chung, tránh việc toàn bộ người xem qua Vercel bị tính chung vào một bucket IP mà cũng không thể giả mạo IP từ bên ngoài.
- **Missed Connection & nút *"Là mình đó!"* (`POST /posts/{id}/its-me`):**
  - Bài `MISSED_CONNECTION` (khi đã đăng nhập) hiển thị thêm `location_tag`, `seen_at` và nút *"Là mình đó!"* kèm lời nhắn ngắn gửi tới tác giả; nếu tác giả đồng ý thì hệ thống tạo `matches` với `source = MISSED_CONNECTION` và mở phòng chat. *(Tính năng nút này nằm ở vị trí số 2 trong Cut List nếu trễ tiến độ).*
- **Bảo toàn bằng chứng khi người gửi report xóa tài khoản:**
  - `reports.reporter_id` để `ON DELETE SET NULL` để report đang mở không biến mất khi nạn nhân rời app.
  - Ngay lúc tạo report trên tin nhắn/bài viết/ảnh, backend sao chụp nội dung vi phạm kèm vài tin nhắn ngữ cảnh vào `reports.evidence_snapshot` để Admin vẫn đủ bằng chứng xử lý kể cả khi cuộc trò chuyện gốc bị xóa theo tài khoản của người báo cáo.
- **Bảo vệ danh tính tác giả ẩn danh:**
  - `author_id` luôn lưu trong DB để xử lý vi phạm (chỉ hiển thị cho Admin trong màn hình xử lý report có ghi `admin_audit_log`).
  - Khi `is_anonymous = true`, DTO trả về không có `authorId`, `avatar`, `faculty`; thông báo (`notifications`) để `actor_user_id = NULL` và `payload` chỉ chứa `{postId, aliasDisplay}` (`"Tác giả"` hoặc `"Ẩn danh #n"`).

### 4.8 Block & Report

- Block → ẩn nhau ngay lập tức ở **feed, cache ứng viên, Pulse, tìm kiếm crush, chat**; match hiện có chuyển sang `UNMATCHED`.
- **Ẩn nội dung của tài khoản bị khóa/chờ xóa:** Mọi truy vấn đọc bài viết và bình luận trên Pulse của người dùng thường đều `JOIN users u ON u.id = author_id AND u.status = 'ACTIVE'`; do đó toàn bộ bài viết, bình luận và hồ sơ của tài khoản đang `SUSPENDED` hoặc `PENDING_DELETION` đều tự động bị ẩn (tài khoản hết hạn `suspended_until` về lại `ACTIVE` thì hiển thị lại).
- Mọi API đọc danh sách/hồ sơ người khác đều đi qua hàm lọc dùng chung `safetyService.excludeBlockedAndInactive(me)`.
- Mọi thao tác của Admin trên report và người dùng (kể cả mở khóa sớm, gỡ cấm) bắt buộc ghi vào bảng `admin_audit_log`.

---

## 5. Danh sách API (MVP)

| Module | Method & Path | Mô tả |
| :-- | :-- | :-- |
| auth | `POST /auth/google` · `POST /auth/refresh` · `POST /auth/logout` · `DELETE /me` | Đăng nhập Google, làm mới phiên, xóa tài khoản |
| verification | `POST /verifications/email` · `POST /verifications/email/confirm` | Huy hiệu xác thực email trường (tùy chọn) |
| media | `POST /media/presign` | Cấp URL upload có ràng buộc định dạng & dung lượng |
| profile | `GET/PUT /me/profile` · `POST /me/photos` · `DELETE /me/photos/{id}` · `PUT /me/modes/{mode}` · `PUT /me/interests` · `GET /users/{id}` | Hồ sơ (≥ 18 tuổi, chặn xóa ảnh cuối) |
| connect | `GET /connect/feed?mode=` · `POST /connect/swipes` · `GET /matches` · `POST /matches/{id}/reveal` · `DELETE /matches/{id}` | Swipe & match |
| crush | `GET /crushes/search` · `POST /crushes` · `GET /crushes/mine` · `DELETE /crushes/{id}` · `GET /crushes/received/hints` · `GET /crushes/invite-link` | Secret Crush |
| chat | `GET /conversations` · `GET /conversations/{id}/messages` · `POST /conversations/{id}/read` · WS `/app/chat.send` | Chat realtime |
| pulse | `GET /posts?campus=&type=&cursor=` · `GET /posts/{id}` · `POST /posts` · `POST /posts/{id}/reactions` · `GET/POST /posts/{id}/comments` · `POST /posts/{id}/its-me` | Bảng tin (ẩn nội dung bài ẩn danh khi chưa đăng nhập) |
| safety | `POST /blocks` · `DELETE /blocks/{userId}` · `POST /reports` | Chặn & báo cáo |
| notification | `GET /notifications` · `POST /devices` · `DELETE /devices/{token}` | Thông báo |
| admin | `GET /admin/reports` · `POST /admin/reports/{id}/resolve` · `POST /admin/users/{id}/suspend` · `POST /admin/users/{id}/unsuspend` · `POST /admin/users/{id}/ban` · `DELETE /admin/bans/{googleSub}` · `DELETE /admin/photos/{id}` · `GET /admin/audit-logs` | Quản trị, hoàn tác khóa/cấm & nhật ký |

---

## 6. Database schema (V1)

```mermaid
erDiagram
    schools ||--o{ campuses : has
    schools ||--o{ faculties : has
    users ||--|| profiles : has
    users ||--o| school_email_verifications : "optional badge"
    users ||--o{ refresh_tokens : owns
    users ||--o{ profile_photos : uploads
    users ||--o{ profile_modes : configures
    users ||--o{ user_interests : picks
    users ||--o{ swipes : makes
    users ||--o{ matches : "user_a / user_b"
    matches ||--o| conversations : opens
    users ||--o{ secret_crushes : sends
    secret_crushes }o--o| matches : "becomes"
    conversations ||--o{ conversation_members : has
    conversations ||--o{ messages : contains
    users ||--o{ posts : writes
    posts ||--o{ post_media : attaches
    posts ||--o{ comments : has
    posts ||--o{ post_anon_aliases : assigns
    posts ||--o{ post_reactions : has
    users ||--o{ blocks : blocks
    users ||--o{ reports : "reporter / target"
    users ||--o{ admin_audit_log : logs
    users ||--o{ notifications : receives
    users ||--o{ device_tokens : registers

    users {
        uuid id PK
        citext email UK
        varchar google_sub UK
        varchar role
        varchar status
        timestamptz suspended_until
        timestamptz consented_at
        varchar privacy_version
    }
    banned_accounts {
        varchar google_sub PK
        varchar reason
        timestamptz banned_at
    }
    profiles {
        uuid user_id PK
        varchar display_name
        date birth_date
        varchar gender
        smallint campus_id FK
        smallint faculty_id FK
        bool blind_mode
        bool is_verified
        bool crush_discoverable
    }
    swipes {
        uuid swiper_id PK
        uuid target_id PK
        varchar mode PK
        varchar direction
    }
    matches {
        uuid id PK
        uuid user_a
        uuid user_b
        varchar mode
        varchar source
        bool is_blind
        timestamptz revealed_at
    }
    secret_crushes {
        uuid id PK
        uuid from_user_id
        uuid target_user_id
        varchar status
        timestamptz expires_at
    }
    messages {
        bigint id PK
        uuid conversation_id FK
        uuid sender_id
        uuid client_msg_id
        varchar type
        text content
    }
    posts {
        uuid id PK
        uuid author_id
        varchar type
        bool is_anonymous
        varchar status
    }
```

Toàn bộ danh sách quyết định thiết kế được quản lý tập trung tại [decisions.md](./decisions.md).

---

## 7. Triển khai & vận hành

```yaml
# docker-compose.yml (rút gọn)
services:
  api:
    image: ghcr.io/your-org/union-api:${GIT_SHA}
    restart: unless-stopped
    environment:
      SPRING_PROFILES_ACTIVE: prod
      JAVA_TOOL_OPTIONS: "-Xmx768m -XX:+UseZGC"
    depends_on:
      db:
        condition: service_healthy
      redis:
        condition: service_healthy
  db:
    image: postgres:16-alpine
    restart: unless-stopped
    volumes: [pgdata:/var/lib/postgresql/data]
    healthcheck:
      test: ["CMD-SHELL", "pg_isready -U union_app -d union_db"]
      interval: 5s
      retries: 5
  redis:
    image: redis:7-alpine
    restart: unless-stopped
    command: ["redis-server", "--maxmemory", "256mb", "--maxmemory-policy", "noeviction"]
    healthcheck:
      test: ["CMD", "redis-cli", "ping"]
      interval: 5s
      retries: 5
  caddy:
    image: caddy:2-alpine
    restart: unless-stopped
    ports: ["80:80", "443:443"]
    volumes:
      - ./Caddyfile:/etc/caddy/Caddyfile:ro
      - caddy_data:/data
      - caddy_config:/config
volumes:
  pgdata:
  caddy_data:
  caddy_config:
```

- **Caddy & bảo mật hạ tầng:** Lưu chứng chỉ TLS bền vững vào volume `caddy_data` (tránh đụng giới hạn 5 lần/tuần của Let's Encrypt khi tạo lại container); chặn đường dẫn `/actuator/*` từ bên ngoài; ghi đè `X-Forwarded-For` bằng IP kết nối thực thay vì nối chuỗi header do client tự gửi.
- **CI/CD & Migration an toàn:** Image gắn tag theo `GIT_SHA` (không dùng `latest`) để rollback tức thì. Mỗi bản phát hành chỉ thực hiện migration dạng mở rộng (thêm bảng/cột), việc xóa cột cũ để sang bản sau.
- **Sao lưu & Khôi phục:** Cron `pg_dump -Fc` **mỗi giờ** đẩy lên bucket R2 `union-backups` kèm file `deletions.log`. Quy trình khôi phục chi tiết tại [runbook.md](./runbook.md).
- **Giám sát:** Uptime Kuma + Sentry (cấu hình `send-default-pii: false` để không đẩy dữ liệu cá nhân lên Sentry).

---

## 8. Thứ tự code đề xuất (10 tuần cho 1 người + Danh sách cắt giảm ưu tiên)

Do đã bổ sung các cơ chế an toàn & vận hành (lưu bằng chứng report, giữ tài khoản 7 ngày khi có report mở, danh sách cấm, nhật ký admin, phát hiện dùng lại refresh token, bộ test 4 vùng rủi ro và diễn tập khôi phục), lịch thực tế cho 1 người được dãn thành **10 tuần** (8 tuần phát triển + 2 tuần kiểm thử, gia cố & chạy thử kín):

| Tuần | Việc |
| :-- | :-- |
| 1 | Khởi tạo repo (cấu trúc `internal/`), Docker Compose, Flyway V1, Google Sign-In (`aud`, `email_verified`) + JWT/Refresh (`family_id`) + **test Auth & `ApplicationModules.verify()`** |
| 2 | Onboarding (≥ 18 tuổi, consent), hồ sơ, pipeline ảnh (`tmp/{uid}/`, `HEAD ≤ 8MB`, header dimension check, EXIF strip, blur) + **test `canSeeOriginal`** |
| 3 | Connect: feed ứng viên (fallback khi Redis đầy), swipe, match (`AFTER_COMMIT`), Blind reveal |
| 4 | Block/Report (`evidence_snapshot`, `ON DELETE SET NULL`), `DELETE /me` (`PENDING_DELETION` & `banned_accounts`), khóa tạm `suspended_until`, trang Admin + `admin_audit_log` + **test bộ lọc Block** |
| 5 | Chat realtime (STOMP + tự đóng phiên tại `jwt.exp`/khi bị khóa) + FCM (ẩn nội dung tin nhắn) + notification |
| 6 | Pulse (ẩn hoàn toàn nội dung bài ẩn danh khi chưa login + `noindex`, bình luận ẩn danh, Missed Connection) |
| 7 | **Tuần đệm kiểm thử giữa kỳ:** viết kỹ **test chống lộ DTO/notification ẩn danh**, rà lỗi bảo mật & hiệu năng các module tuần 1–6 |
| 8 | Secret Crush (quota tạo mới/ngày + cron thông báo tổng hợp 20:00 mỗi tối) + link mời chung |
| 9 | Hoàn thiện UI mobile-first, đóng gói Web PWA + Android (Capacitor); làm huy hiệu email trường *(nếu còn dư thời gian và UNETI có cấp email)* |
| 10 | Diễn tập backup/restore DB thực tế theo [runbook.md](./runbook.md), sửa lỗi cuối và mở test kín với 50–100 sinh viên UNETI |

### Danh sách cắt giảm định trước (Cut List nếu trễ tiến độ)
Nếu bất kỳ tuần nào bị trượt lịch, cắt lần lượt từ trên xuống thay vì cắt thời gian viết test:
1. **Cắt đầu tiên:** Module `verification` (huy hiệu email trường + gửi OTP qua Resend/Brevo) — app vẫn vận hành trọn vẹn không cần email trường.
2. **Cắt thứ hai:** Nút *"Là mình đó!"* tạo match tự động trên bài `MISSED_CONNECTION` — người dùng chỉ cần bình luận ẩn danh dưới bài là đã tương tác được.
3. **Cắt thứ ba:** Câu hỏi gợi mở hồ sơ (`profile_prompts`) và tin nhắn `ICEBREAKER` tự động — chỉ giữ `bio` và thẻ sở thích ở bản đầu.
