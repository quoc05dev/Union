-- Phân quyền chi tiết cho quản trị viên (MODERATOR) theo Q34 / admin-plan.md
CREATE TABLE moderator_permissions (
    user_id     UUID        NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    permission  VARCHAR(30) NOT NULL
        CHECK (permission IN ('POST_REVIEW','CONTENT_HIDE','REPORT_HANDLE','PHOTO_REMOVE','USER_SUSPEND','GROUP_MANAGE')),
    granted_by  UUID        REFERENCES users(id) ON DELETE SET NULL,
    granted_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, permission)
);
