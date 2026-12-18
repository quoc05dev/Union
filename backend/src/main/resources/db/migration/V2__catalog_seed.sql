-- Seed danh mục khoa UNETI + sở thích cơ bản; bảng claim "Là mình đó!" (MISSED_CONNECTION)

INSERT INTO faculties (school_id, name) VALUES
    (1, 'Công nghệ thông tin'),
    (1, 'Kế toán'),
    (1, 'Quản trị kinh doanh'),
    (1, 'Tài chính - Ngân hàng'),
    (1, 'Marketing'),
    (1, 'Kinh tế quốc tế'),
    (1, 'Cơ khí'),
    (1, 'Điện - Điện tử'),
    (1, 'Công nghệ ô tô'),
    (1, 'Công nghệ may'),
    (1, 'Thiết kế đồ họa'),
    (1, 'Ngôn ngữ Anh');

INSERT INTO interests (name, category) VALUES
    ('Cà phê', 'Ăn uống'),
    ('Trà sữa', 'Ăn uống'),
    ('Ăn vặt', 'Ăn uống'),
    ('Nấu ăn', 'Ăn uống'),
    ('Bóng đá', 'Thể thao'),
    ('Cầu lông', 'Thể thao'),
    ('Bóng rổ', 'Thể thao'),
    ('Gym', 'Thể thao'),
    ('Chạy bộ', 'Thể thao'),
    ('Bơi lội', 'Thể thao'),
    ('Âm nhạc', 'Giải trí'),
    ('Phim ảnh', 'Giải trí'),
    ('Game', 'Giải trí'),
    ('Đọc sách', 'Giải trí'),
    ('Chụp ảnh', 'Giải trí'),
    ('Du lịch', 'Giải trí'),
    ('Code', 'Học tập'),
    ('Ngoại ngữ', 'Học tập'),
    ('Ôn thi', 'Học tập'),
    ('Nghiên cứu', 'Học tập'),
    ('Mèo', 'Thú cưng'),
    ('Chó', 'Thú cưng'),
    ('Tình nguyện', 'Cộng đồng'),
    ('CLB sự kiện', 'Cộng đồng');

CREATE TABLE post_its_me_claims (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    post_id     UUID        NOT NULL REFERENCES posts(id) ON DELETE CASCADE,
    user_id     UUID        NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    message     VARCHAR(300),
    status      VARCHAR(20) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','APPROVED','REJECTED')),
    match_id    UUID        REFERENCES matches(id) ON DELETE SET NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (post_id, user_id)
);
