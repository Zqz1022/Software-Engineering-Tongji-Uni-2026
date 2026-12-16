CREATE TABLE forum_post (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    author_id BIGINT NOT NULL,
    board_id BIGINT NOT NULL,
    campus VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    title VARCHAR(120) NOT NULL,
    -- Up to 20,000 four-byte Unicode characters can exceed the TEXT byte limit.
    body MEDIUMTEXT NOT NULL,
    visibility VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT 'VISIBLE',
    comments_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at DATETIME(3) NOT NULL,
    updated_at DATETIME(3) NOT NULL,
    FOREIGN KEY (author_id) REFERENCES app_user(id),
    FOREIGN KEY (board_id) REFERENCES forum_board(id),
    CONSTRAINT ck_post_campus CHECK (campus IN ('SIPING', 'JIADING', 'HUXI', 'HUBEI')),
    CONSTRAINT ck_post_visibility CHECK (visibility IN ('VISIBLE', 'HIDDEN', 'DELETED')),
    CONSTRAINT ck_post_body CHECK (CHAR_LENGTH(body) BETWEEN 1 AND 20000),
    INDEX ix_post_board (board_id, visibility, created_at, id),
    INDEX ix_post_campus (campus, visibility, created_at, id),
    INDEX ix_post_visible (visibility, created_at, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE forum_comment (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    post_id BIGINT NOT NULL,
    author_id BIGINT NOT NULL,
    body TEXT NOT NULL,
    visibility VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT 'VISIBLE',
    created_at DATETIME(3) NOT NULL,
    updated_at DATETIME(3) NOT NULL,
    FOREIGN KEY (post_id) REFERENCES forum_post(id),
    FOREIGN KEY (author_id) REFERENCES app_user(id),
    CONSTRAINT ck_comment_visibility CHECK (visibility IN ('VISIBLE', 'HIDDEN', 'DELETED')),
    CONSTRAINT ck_comment_body CHECK (CHAR_LENGTH(body) BETWEEN 1 AND 2000),
    INDEX ix_comment_post (post_id, visibility, created_at, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
