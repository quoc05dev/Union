-- Waitlist cho chiến dịch mở cửa đồng loạt UNETI
CREATE TABLE waitlist (
    email      CITEXT PRIMARY KEY,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
