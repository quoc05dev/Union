-- =====================================================================
--  Union - MVP schema (PostgreSQL 16)
--  Dùng làm Flyway migration: backend/src/main/resources/db/migration/V1__init.sql
--  Quy ước:
--    - Enum lưu dạng VARCHAR + CHECK (map với @Enumerated(EnumType.STRING))
--    - Bảng Phase 2 (hangouts, PostGIS) tách sang V2__hangouts.sql khi làm Phase 2
-- =====================================================================

CREATE EXTENSION IF NOT EXISTS pgcrypto;   -- gen_random_uuid()
CREATE EXTENSION IF NOT EXISTS citext;     -- email không phân biệt hoa thường

-- ---------------------------------------------------------------------
-- 1. DANH MỤC TRƯỜNG / CƠ SỞ / KHOA
-- ---------------------------------------------------------------------
CREATE TABLE schools (
    id              SMALLSERIAL PRIMARY KEY,
    code            VARCHAR(20)  NOT NULL UNIQUE,          -- 'UNETI'
    name            VARCHAR(200) NOT NULL,
    email_domains   TEXT[]       NOT NULL DEFAULT '{}',    -- {'uneti.edu.vn','sv.uneti.edu.vn'}
    is_active       BOOLEAN      NOT NULL DEFAULT TRUE
);

CREATE TABLE campuses (
    id          SMALLSERIAL PRIMARY KEY,
    school_id   SMALLINT     NOT NULL REFERENCES schools(id),
    code        VARCHAR(20)  NOT NULL,                     -- 'MK', 'LN', 'ND'
    name        VARCHAR(200) NOT NULL,                     -- 'Cơ sở Minh Khai'
    UNIQUE (school_id, code)
);

CREATE TABLE faculties (
    id          SMALLSERIAL PRIMARY KEY,
    school_id   SMALLINT     NOT NULL REFERENCES schools(id),
    name        VARCHAR(200) NOT NULL,
    UNIQUE (school_id, name)
);

-- ---------------------------------------------------------------------
-- 2. TÀI KHOẢN, ĐỒNG Ý DỮ LIỆU & DANH SÁCH CẤM
-- ---------------------------------------------------------------------
-- MVP chỉ dùng Google Sign-In (chặn tạo clone bằng email rác/+alias và lỗi chiếm trước email).
CREATE TABLE users (
    id                    UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    email                 CITEXT       NOT NULL UNIQUE,
    google_sub            VARCHAR(100) NOT NULL UNIQUE,    -- định danh cố định từ Google OAuth
    role                  VARCHAR(20)  NOT NULL DEFAULT 'USER'
                          CHECK (role IN ('USER','MODERATOR','ADMIN')),
    -- PENDING_DELETION: user bấm xóa khi đang có report OPEN (ẩn ngay, giữ tối đa 7 ngày chờ admin xử lý)
    -- Tài khoản bị khóa vĩnh viễn sẽ xóa khỏi users và ghi google_sub vào banned_accounts
    status                VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE'
                          CHECK (status IN ('ACTIVE','SUSPENDED','PENDING_DELETION')),
    suspended_until       TIMESTAMPTZ,                     -- mốc tự hết hạn khóa tạm (NULL nếu không bị khóa tạm)
    consented_at          TIMESTAMPTZ  NOT NULL,           -- không đặt DEFAULT để bắt buộc backend truyền mốc đồng ý thật
    privacy_version       VARCHAR(20)  NOT NULL,           -- vd: '2026-12'
    deletion_requested_at TIMESTAMPTZ,
    inactivity_notice_at  TIMESTAMPTZ,                     -- mốc đã gửi email báo trước 30 ngày (sau 12 tháng không hoạt động)
    created_at            TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at            TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_users_pending_deletion ON users(deletion_requested_at) WHERE status = 'PENDING_DELETION';

-- Giữ định danh tối giản để chặn tài khoản bị khóa vĩnh viễn đăng ký lại ngay
CREATE TABLE banned_accounts (
    google_sub  VARCHAR(100) PRIMARY KEY,
    reason      VARCHAR(300) NOT NULL,
    banned_by   UUID         REFERENCES users(id) ON DELETE SET NULL,
    banned_at   TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE refresh_tokens (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id     UUID         NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    family_id   UUID         NOT NULL,                     -- phát hiện dùng lại token đã xoay vòng => thu hồi cả family
    token_hash  VARCHAR(100) NOT NULL UNIQUE,              -- SHA-256 của refresh token, không lưu token thô
    device_info VARCHAR(200),
    expires_at  TIMESTAMPTZ  NOT NULL,
    revoked_at  TIMESTAMPTZ,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_refresh_tokens_user ON refresh_tokens(user_id);
CREATE INDEX idx_refresh_tokens_family ON refresh_tokens(family_id);

-- Xác thực KHÔNG bắt buộc: user tự nguyện xác nhận email trường để nhận huy hiệu "Đã xác thực"
CREATE TABLE school_email_verifications (
    user_id         UUID PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    school_id       SMALLINT    NOT NULL REFERENCES schools(id),
    school_email    CITEXT      NOT NULL UNIQUE,           -- 1 email trường chỉ gắn 1 tài khoản
    verified_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- ---------------------------------------------------------------------
-- 3. HỒ SƠ
-- ---------------------------------------------------------------------
-- Lưu ý: điều kiện đủ 18 tuổi kiểm tra ở tầng Backend khi onboarding
-- (PostgreSQL không cho dùng CURRENT_DATE/age() trong CHECK vì không IMMUTABLE).
CREATE TABLE profiles (
    user_id            UUID PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    display_name       VARCHAR(50)  NOT NULL,
    birth_date         DATE         NOT NULL CHECK (birth_date >= DATE '1970-01-01'),
    gender             VARCHAR(10)  NOT NULL CHECK (gender IN ('MALE','FEMALE','OTHER')),
    school_id          SMALLINT     NOT NULL REFERENCES schools(id),
    campus_id          SMALLINT     REFERENCES campuses(id),
    faculty_id         SMALLINT     REFERENCES faculties(id),
    cohort             VARCHAR(10),                        -- 'K17'
    bio                VARCHAR(500),
    blind_mode         BOOLEAN      NOT NULL DEFAULT FALSE,-- bật => người lạ chỉ thấy ảnh mờ
    is_verified        BOOLEAN      NOT NULL DEFAULT FALSE,-- huy hiệu, = có bản ghi school_email_verifications
    crush_discoverable BOOLEAN      NOT NULL DEFAULT TRUE, -- cho phép xuất hiện trong ô tìm kiếm Secret Crush
    trust_score        SMALLINT     NOT NULL DEFAULT 100,
    last_active_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_profiles_feed ON profiles(school_id, campus_id, gender, last_active_at DESC);

-- Cài đặt theo từng chế độ Connect: DATE / BFF / STUDY
CREATE TABLE profile_modes (
    user_id         UUID          NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    mode            VARCHAR(10)   NOT NULL CHECK (mode IN ('DATE','BFF','STUDY')),
    is_active       BOOLEAN       NOT NULL DEFAULT TRUE,
    interested_in   VARCHAR(10)[] NOT NULL DEFAULT '{MALE,FEMALE,OTHER}',
    age_min         SMALLINT      NOT NULL DEFAULT 18,
    age_max         SMALLINT      NOT NULL DEFAULT 30,
    campus_filter   SMALLINT[],                            -- NULL = mọi cơ sở
    verified_only   BOOLEAN       NOT NULL DEFAULT FALSE,  -- chỉ hiện người có huy hiệu xác thực
    PRIMARY KEY (user_id, mode),
    CHECK (age_min >= 18 AND age_max >= age_min AND age_max <= 60)
);

CREATE TABLE profile_photos (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id         UUID         NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    original_key    VARCHAR(300) NOT NULL,                 -- photos/{uid}/{id}.jpg (bucket private, signed URL)
    blurred_key     VARCHAR(300) NOT NULL,                 -- photos/{uid}/{id}_blur.jpg (tạo ở backend)
    position        SMALLINT     NOT NULL DEFAULT 0,
    status          VARCHAR(10)  NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','REMOVED')),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_photos_user ON profile_photos(user_id, position);

CREATE TABLE interests (
    id       SMALLSERIAL PRIMARY KEY,
    name     VARCHAR(50) NOT NULL UNIQUE,
    category VARCHAR(30)
);

CREATE TABLE user_interests (
    user_id     UUID     NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    interest_id SMALLINT NOT NULL REFERENCES interests(id) ON DELETE CASCADE,
    PRIMARY KEY (user_id, interest_id)
);

-- Câu hỏi gợi mở (prompts) kiểu Hinge: "Quán ruột quanh trường của mình là..."
CREATE TABLE profile_prompts (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id     UUID         NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    question    VARCHAR(150) NOT NULL,
    answer      VARCHAR(300) NOT NULL,
    position    SMALLINT     NOT NULL DEFAULT 0
);

-- ---------------------------------------------------------------------
-- 4. CONNECT: SWIPE & MATCH
-- ---------------------------------------------------------------------
CREATE TABLE swipes (
    swiper_id   UUID        NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    target_id   UUID        NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    mode        VARCHAR(10) NOT NULL CHECK (mode IN ('DATE','BFF','STUDY')),
    direction   VARCHAR(10) NOT NULL CHECK (direction IN ('LIKE','PASS','SUPER')),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (swiper_id, target_id, mode),
    CHECK (swiper_id <> target_id)
);
CREATE INDEX idx_swipes_target ON swipes(target_id, mode, direction);

CREATE TABLE matches (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_a              UUID        NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    user_b              UUID        NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    mode                VARCHAR(10) NOT NULL CHECK (mode IN ('DATE','BFF','STUDY')),
    source              VARCHAR(20) NOT NULL CHECK (source IN ('SWIPE','SECRET_CRUSH','MATCH_DROP','MISSED_CONNECTION')),
    is_blind            BOOLEAN     NOT NULL DEFAULT FALSE,
    a_reveal_ok         BOOLEAN     NOT NULL DEFAULT FALSE,
    b_reveal_ok         BOOLEAN     NOT NULL DEFAULT FALSE,
    revealed_at         TIMESTAMPTZ,
    status              VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','UNMATCHED')),
    unmatched_by        UUID        REFERENCES users(id) ON DELETE SET NULL,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (user_a < user_b),                               -- chuẩn hóa thứ tự để chống trùng
    UNIQUE (user_a, user_b, mode)
);
CREATE INDEX idx_matches_b ON matches(user_b, status);
CREATE INDEX idx_matches_a ON matches(user_a, status);

-- ---------------------------------------------------------------------
-- 5. SECRET CRUSH
-- ---------------------------------------------------------------------
-- Chỉ crush người đã có trên app. Người chưa có app -> gửi link mời chung (không lưu gì).
-- Chống dò: giới hạn số lượt TẠO MỚI mỗi ngày (hủy không hoàn lượt) + thông báo tổng hợp 20:00 mỗi tối.
CREATE TABLE secret_crushes (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    from_user_id    UUID        NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    target_user_id  UUID        NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    status          VARCHAR(20) NOT NULL DEFAULT 'PENDING'
                    CHECK (status IN ('PENDING','MATCHED','CANCELLED','EXPIRED')),
    match_id        UUID        REFERENCES matches(id) ON DELETE SET NULL,
    expires_at      TIMESTAMPTZ NOT NULL,                  -- vd: 30 ngày
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    matched_at      TIMESTAMPTZ,
    CHECK (from_user_id <> target_user_id)
);
CREATE UNIQUE INDEX uq_crush_pending ON secret_crushes(from_user_id, target_user_id) WHERE status = 'PENDING';
CREATE INDEX idx_crush_target ON secret_crushes(target_user_id) WHERE status = 'PENDING';
CREATE INDEX idx_crush_daily_quota ON secret_crushes(from_user_id, created_at DESC);

-- ---------------------------------------------------------------------
-- 6. CHAT
-- ---------------------------------------------------------------------
CREATE TABLE conversations (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    type            VARCHAR(10) NOT NULL CHECK (type IN ('DIRECT','GROUP')),
    match_id        UUID UNIQUE REFERENCES matches(id) ON DELETE CASCADE,
    last_message_at TIMESTAMPTZ,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE conversation_members (
    conversation_id      UUID    NOT NULL REFERENCES conversations(id) ON DELETE CASCADE,
    user_id              UUID    NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    last_read_message_id BIGINT,
    is_muted             BOOLEAN NOT NULL DEFAULT FALSE,
    joined_at            TIMESTAMPTZ NOT NULL DEFAULT now(),
    left_at              TIMESTAMPTZ,
    PRIMARY KEY (conversation_id, user_id)
);
CREATE INDEX idx_conv_members_user ON conversation_members(user_id);

CREATE TABLE messages (
    id              BIGSERIAL PRIMARY KEY,                 -- tăng dần => phân trang cursor
    conversation_id UUID        NOT NULL REFERENCES conversations(id) ON DELETE CASCADE,
    sender_id       UUID        REFERENCES users(id) ON DELETE CASCADE,
    client_msg_id   UUID,                                  -- idempotency khi mạng chập chờn
    type            VARCHAR(10) NOT NULL DEFAULT 'TEXT' CHECK (type IN ('TEXT','IMAGE','SYSTEM','ICEBREAKER')),
    content         TEXT        NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted_at      TIMESTAMPTZ,
    UNIQUE (sender_id, client_msg_id),
    -- Tin hệ thống / câu hỏi gợi mở tự động không có sender_id; tin người dùng bắt buộc có sender_id
    CHECK ((type IN ('SYSTEM','ICEBREAKER') AND sender_id IS NULL)
        OR (type IN ('TEXT','IMAGE') AND sender_id IS NOT NULL))
);
CREATE INDEX idx_messages_conv ON messages(conversation_id, id DESC);

-- ---------------------------------------------------------------------
-- 7. PULSE (BẢNG TIN)
-- ---------------------------------------------------------------------
CREATE TABLE posts (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    author_id       UUID        NOT NULL REFERENCES users(id) ON DELETE CASCADE, -- luôn lưu để kiểm duyệt, KHÔNG trả ra API khi ẩn danh
    school_id       SMALLINT    NOT NULL REFERENCES schools(id),
    campus_id       SMALLINT    REFERENCES campuses(id),
    type            VARCHAR(20) NOT NULL
                    CHECK (type IN ('CONFESSION','MISSED_CONNECTION','QUESTION','MARKET','ROOMMATE')),
    is_anonymous    BOOLEAN     NOT NULL DEFAULT FALSE,
    content         TEXT        NOT NULL,
    location_tag    VARCHAR(100),                          -- Missed Connection: 'Thư viện tầng 3 - MK'
    seen_at         TIMESTAMPTZ,                           -- Missed Connection: thời điểm gặp
    status          VARCHAR(20) NOT NULL DEFAULT 'PUBLISHED'
                    CHECK (status IN ('PENDING','PUBLISHED','HIDDEN','DELETED')),
    reaction_count  INT         NOT NULL DEFAULT 0,
    comment_count   INT         NOT NULL DEFAULT 0,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_posts_feed ON posts(school_id, status, created_at DESC);
CREATE INDEX idx_posts_campus_type ON posts(campus_id, type, created_at DESC) WHERE status = 'PUBLISHED';

-- Đi qua cùng quy trình xử lý hậu kỳ với ảnh hồ sơ (kiểm tra kích thước, xóa EXIF/GPS, resize).
-- Quy ước key: posts/{author_id}/{post_id}/{id}.jpg để xóa theo tiền tố posts/{uid}/ khi xóa tài khoản.
CREATE TABLE post_media (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    post_id     UUID         NOT NULL REFERENCES posts(id) ON DELETE CASCADE,
    object_key  VARCHAR(300) NOT NULL,
    position    SMALLINT     NOT NULL DEFAULT 0
);

CREATE TABLE post_reactions (
    post_id     UUID        NOT NULL REFERENCES posts(id) ON DELETE CASCADE,
    user_id     UUID        NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    type        VARCHAR(10) NOT NULL DEFAULT 'LIKE',
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (post_id, user_id)
);

-- Tên hiển thị ẩn danh tra từ bảng post_anon_aliases (chủ post = 'Tác giả', người khác = 'Ẩn danh #n')
CREATE TABLE comments (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    post_id         UUID        NOT NULL REFERENCES posts(id) ON DELETE CASCADE,
    parent_id       UUID        REFERENCES comments(id) ON DELETE CASCADE,
    author_id       UUID        NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    is_anonymous    BOOLEAN     NOT NULL DEFAULT FALSE,
    content         VARCHAR(1000) NOT NULL,
    status          VARCHAR(20) NOT NULL DEFAULT 'PUBLISHED' CHECK (status IN ('PUBLISHED','HIDDEN','DELETED')),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_comments_post ON comments(post_id, created_at);

CREATE TABLE post_anon_aliases (
    post_id     UUID     NOT NULL REFERENCES posts(id) ON DELETE CASCADE,
    user_id     UUID     NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    alias_no    SMALLINT NOT NULL,
    PRIMARY KEY (post_id, user_id),
    UNIQUE (post_id, alias_no)
);

-- ---------------------------------------------------------------------
-- 8. AN TOÀN, KIỂM DUYỆT & NHẬT KÝ ADMIN
-- ---------------------------------------------------------------------
CREATE TABLE blocks (
    blocker_id  UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    blocked_id  UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (blocker_id, blocked_id),
    CHECK (blocker_id <> blocked_id)
);
CREATE INDEX idx_blocks_blocked ON blocks(blocked_id);

CREATE TABLE reports (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    -- ON DELETE SET NULL để report đang mở không biến mất khi nạn nhân xóa tài khoản rời app
    reporter_id       UUID        REFERENCES users(id) ON DELETE SET NULL,
    target_type       VARCHAR(20) NOT NULL CHECK (target_type IN ('USER','PHOTO','POST','COMMENT','MESSAGE')),
    target_id         VARCHAR(50) NOT NULL,
    target_user_id    UUID        REFERENCES users(id) ON DELETE CASCADE,
    reason            VARCHAR(30) NOT NULL
                      CHECK (reason IN ('FAKE','HARASSMENT','SEXUAL','SPAM','SCAM','UNDERAGE','OTHER')),
    detail            VARCHAR(1000),
    -- Chụp nhanh nội dung bị báo cáo (vd: nội dung tin nhắn/bài viết tại thời điểm report)
    -- để còn bằng chứng xử lý kể cả khi người gửi report xóa tài khoản làm hội thoại bị xóa theo
    evidence_snapshot JSONB,
    status            VARCHAR(20) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN','RESOLVED','DISMISSED')),
    action_taken      VARCHAR(30),                         -- 'HIDE_CONTENT','WARN','SUSPEND_7D','BAN','ACCOUNT_DELETED'
    handled_by        UUID        REFERENCES users(id) ON DELETE SET NULL,
    handled_at        TIMESTAMPTZ,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_reports_open ON reports(status, created_at);
CREATE INDEX idx_reports_target_user ON reports(target_user_id, status);

CREATE TABLE admin_audit_log (
    id          BIGSERIAL PRIMARY KEY,
    admin_id    UUID         REFERENCES users(id) ON DELETE SET NULL,
    action      VARCHAR(40)  NOT NULL,                     -- 'VIEW_REPORT','HIDE_POST','REMOVE_PHOTO','SUSPEND_USER','BAN_USER'...
    target_type VARCHAR(20)  NOT NULL,
    target_id   VARCHAR(100) NOT NULL,
    reason      VARCHAR(500),
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_audit_created ON admin_audit_log(created_at DESC);
CREATE INDEX idx_audit_admin ON admin_audit_log(admin_id, created_at DESC);

-- ---------------------------------------------------------------------
-- 9. THÔNG BÁO
-- ---------------------------------------------------------------------
CREATE TABLE device_tokens (
    token       VARCHAR(300) PRIMARY KEY,                  -- FCM token
    user_id     UUID        NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    platform    VARCHAR(10) NOT NULL CHECK (platform IN ('WEB','ANDROID','IOS')),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_device_tokens_user ON device_tokens(user_id);

-- actor_user_id: chỉ điền cho thông báo KHÔNG ẩn danh (NEW_MATCH, NEW_MESSAGE) để tự xóa theo CASCADE khi người kia xóa tài khoản.
-- BẮT BUỘC để NULL với thông báo ẩn danh (CRUSH_RECEIVED, bình luận ẩn danh); payload cũng không được chứa id/avatar tác giả ẩn danh.
CREATE TABLE notifications (
    id            BIGSERIAL PRIMARY KEY,
    user_id       UUID        NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    actor_user_id UUID        REFERENCES users(id) ON DELETE CASCADE,
    type          VARCHAR(30) NOT NULL,                    -- NEW_MATCH, NEW_MESSAGE, CRUSH_RECEIVED, CRUSH_MATCHED, POST_COMMENT...
    payload       JSONB       NOT NULL DEFAULT '{}',
    read_at       TIMESTAMPTZ,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_notifications_user ON notifications(user_id, id DESC);
CREATE INDEX idx_notifications_actor ON notifications(actor_user_id) WHERE actor_user_id IS NOT NULL;

-- =====================================================================
-- SEED
-- =====================================================================
INSERT INTO schools (code, name, email_domains)
VALUES ('UNETI', 'Trường Đại học Kinh tế - Kỹ thuật Công nghiệp', '{}');   -- TODO: điền domain email SV thực tế nếu trường có cấp

INSERT INTO campuses (school_id, code, name) VALUES
    (1, 'MK', 'Cơ sở Minh Khai (Hà Nội)'),
    (1, 'LN', 'Cơ sở Lĩnh Nam (Hà Nội)'),
    (1, 'ND', 'Cơ sở Nam Định');
