-- Lesson 6 pre-class database design snapshot (MySQL 8.4).
-- HLD-1.1 snapshot: 27 tables. This is NOT a Flyway migration.
-- Authentication is synchronized with V19; other domains retain the HLD design baseline.
-- For the complete deployed schema execute V1-V19, not this snapshot.
-- Existing tables retain V1-V6 types and constraints; app_user.administrator
-- and tables under Proposed retain the original HLD design choices.
-- Contains no database selection, DROP, credentials, or demonstration data.
-- Use only in a disposable empty schema for design validation.
-- Runtime migrations remain backend/src/main/resources/db/migration/.
-- Proposed VARCHAR widths and CHECK constraints are physical design choices;
-- they do not change API limits or grant permissions. Validate again when migrated.

-- Existing: V1__spring_session.sql
CREATE TABLE SPRING_SESSION (
    PRIMARY_ID CHAR(36) NOT NULL,
    SESSION_ID CHAR(36) NOT NULL,
    CREATION_TIME BIGINT NOT NULL,
    LAST_ACCESS_TIME BIGINT NOT NULL,
    MAX_INACTIVE_INTERVAL INT NOT NULL,
    EXPIRY_TIME BIGINT NOT NULL,
    PRINCIPAL_NAME VARCHAR(100),
    CONSTRAINT SPRING_SESSION_PK PRIMARY KEY (PRIMARY_ID),
    UNIQUE KEY SPRING_SESSION_IX1 (SESSION_ID),
    KEY SPRING_SESSION_IX2 (EXPIRY_TIME),
    KEY SPRING_SESSION_IX3 (PRINCIPAL_NAME)
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC;

-- Existing: V1__spring_session.sql
CREATE TABLE SPRING_SESSION_ATTRIBUTES (
    SESSION_PRIMARY_ID CHAR(36) NOT NULL,
    ATTRIBUTE_NAME VARCHAR(200) NOT NULL,
    ATTRIBUTE_BYTES BLOB NOT NULL,
    CONSTRAINT SPRING_SESSION_ATTRIBUTES_PK PRIMARY KEY (SESSION_PRIMARY_ID, ATTRIBUTE_NAME),
    CONSTRAINT SPRING_SESSION_ATTRIBUTES_FK FOREIGN KEY (SESSION_PRIMARY_ID)
        REFERENCES SPRING_SESSION (PRIMARY_ID) ON DELETE CASCADE
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC;

-- Existing: V2__users_and_boards.sql + V3 profile columns; administrator is proposed
CREATE TABLE app_user (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    display_name VARCHAR(80) NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    avatar_url VARCHAR(2048) NULL,
    campus VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NULL,
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    administrator BOOLEAN NOT NULL DEFAULT FALSE,
    CONSTRAINT ck_user_campus CHECK (campus IS NULL OR campus IN ('SIPING', 'JIADING', 'HUXI', 'HUBEI')),
    CONSTRAINT ck_app_user_status CHECK (status IN ('ACTIVE', 'RESTRICTED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Existing: V2__users_and_boards.sql
CREATE TABLE forum_board (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    code VARCHAR(40) NOT NULL UNIQUE,
    name VARCHAR(80) NOT NULL,
    description VARCHAR(255) NOT NULL,
    sort_order INT NOT NULL DEFAULT 0,
    enabled BOOLEAN NOT NULL DEFAULT TRUE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Existing: V3__user_profiles.sql
CREATE TABLE membership_decoration (
    code VARCHAR(40) NOT NULL PRIMARY KEY,
    name VARCHAR(60) NOT NULL,
    preview_path VARCHAR(200) NOT NULL,
    vip_only BOOLEAN NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Existing: V3__user_profiles.sql
CREATE TABLE membership_entitlement (
    user_id BIGINT NOT NULL PRIMARY KEY,
    expires_at DATETIME(3) NULL,
    selected_decoration_code VARCHAR(40) NULL,
    updated_at DATETIME(3) NOT NULL,
    CONSTRAINT fk_entitlement_user FOREIGN KEY (user_id) REFERENCES app_user(id),
    CONSTRAINT fk_entitlement_decoration FOREIGN KEY (selected_decoration_code)
        REFERENCES membership_decoration(code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Existing: V4__user_avatars.sql
CREATE TABLE user_avatar (
    user_id BIGINT NOT NULL PRIMARY KEY,
    version CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    image MEDIUMBLOB NOT NULL,
    updated_at DATETIME(3) NOT NULL,
    CONSTRAINT fk_avatar_user FOREIGN KEY (user_id) REFERENCES app_user(id)
) ENGINE=InnoDB;

-- Existing: V5__reliable_chat.sql
CREATE TABLE chat_conversation (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_low_id BIGINT NOT NULL,
    user_high_id BIGINT NOT NULL,
    last_sequence BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME(3) NOT NULL,
    CONSTRAINT ck_chat_pair CHECK (user_low_id < user_high_id),
    CONSTRAINT ck_chat_sequence CHECK (last_sequence BETWEEN 0 AND 9007199254740991),
    CONSTRAINT uq_chat_pair UNIQUE (user_low_id, user_high_id),
    FOREIGN KEY (user_low_id) REFERENCES app_user(id),
    FOREIGN KEY (user_high_id) REFERENCES app_user(id),
    INDEX ix_chat_high (user_high_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Existing: V5__reliable_chat.sql
CREATE TABLE chat_message (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    conversation_id BIGINT NOT NULL,
    sequence BIGINT NOT NULL,
    sender_id BIGINT NOT NULL,
    client_request_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    body TEXT NOT NULL,
    created_at DATETIME(3) NOT NULL,
    UNIQUE (conversation_id, sequence),
    UNIQUE (sender_id, client_request_id),
    FOREIGN KEY (conversation_id) REFERENCES chat_conversation(id),
    FOREIGN KEY (sender_id) REFERENCES app_user(id),
    CONSTRAINT ck_message_sequence CHECK (sequence BETWEEN 1 AND 9007199254740991)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Existing: V5__reliable_chat.sql
CREATE TABLE chat_read_position (
    conversation_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    read_up_to_sequence BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (conversation_id, user_id),
    FOREIGN KEY (conversation_id) REFERENCES chat_conversation(id),
    FOREIGN KEY (user_id) REFERENCES app_user(id),
    CHECK (read_up_to_sequence >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Existing: V5__reliable_chat.sql
CREATE TABLE chat_block (
    owner_id BIGINT NOT NULL,
    target_id BIGINT NOT NULL,
    created_at DATETIME(3) NOT NULL,
    PRIMARY KEY (owner_id, target_id),
    FOREIGN KEY (owner_id) REFERENCES app_user(id),
    FOREIGN KEY (target_id) REFERENCES app_user(id),
    CHECK (owner_id <> target_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Existing: V5__reliable_chat.sql
CREATE TABLE chat_socket_ticket (
    ticket_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
    user_id BIGINT NOT NULL,
    session_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    expires_at DATETIME(3) NOT NULL,
    consumed_at DATETIME(3) NULL,
    FOREIGN KEY (user_id) REFERENCES app_user(id),
    INDEX ix_ticket_expiry (expires_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Existing: V5__reliable_chat.sql
CREATE TABLE chat_outbox (
    id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
    recipient_id BIGINT NOT NULL,
    conversation_id BIGINT NOT NULL,
    event_type VARCHAR(40) NOT NULL,
    message_id BIGINT NULL,
    payload JSON NOT NULL,
    created_at DATETIME(3) NOT NULL,
    delivered_at DATETIME(3) NULL,
    FOREIGN KEY (recipient_id) REFERENCES app_user(id),
    FOREIGN KEY (conversation_id) REFERENCES chat_conversation(id),
    FOREIGN KEY (message_id) REFERENCES chat_message(id),
    INDEX ix_outbox_pending (delivered_at, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Proposed: auth / user / forum


CREATE TABLE administration_guard (
    id TINYINT NOT NULL PRIMARY KEY,
    CHECK (id = 1)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE user_board_role (
    user_id BIGINT NOT NULL,
    board_id BIGINT NOT NULL,
    created_at DATETIME(3) NOT NULL,
    PRIMARY KEY (user_id, board_id),
    FOREIGN KEY (user_id) REFERENCES app_user(id),
    FOREIGN KEY (board_id) REFERENCES forum_board(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Existing: V6__forum_posts.sql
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

-- Proposed: membership / payment
CREATE TABLE membership_plan (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(60) NOT NULL,
    price_fen BIGINT NOT NULL,
    currency CHAR(3) CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT 'CNY',
    duration_days INT NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at DATETIME(3) NOT NULL,
    updated_at DATETIME(3) NOT NULL,
    CHECK (price_fen BETWEEN 1 AND 100000000),
    CHECK (duration_days BETWEEN 1 AND 3650),
    CHECK (currency = 'CNY')
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE membership_order (
    id CHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
    buyer_id BIGINT NOT NULL,
    client_request_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    plan_id BIGINT NOT NULL,
    plan_name VARCHAR(60) NOT NULL,
    price_fen BIGINT NOT NULL,
    currency CHAR(3) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    duration_days INT NOT NULL,
    channel VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    payment_status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    grant_status VARCHAR(16) NOT NULL DEFAULT 'NOT_GRANTED',
    provider_request_started BOOLEAN NOT NULL DEFAULT FALSE,
    created_at DATETIME(3) NOT NULL,
    expires_at DATETIME(3) NOT NULL,
    paid_at DATETIME(3) NULL,
    granted_at DATETIME(3) NULL,
    granted_until DATETIME(3) NULL,
    UNIQUE (buyer_id, client_request_id),
    FOREIGN KEY (buyer_id) REFERENCES app_user(id),
    FOREIGN KEY (plan_id) REFERENCES membership_plan(id),
    INDEX ix_order_buyer (buyer_id, created_at, id),
    INDEX ix_order_pending (payment_status, expires_at),
    CHECK (channel IN ('ALIPAY', 'WECHAT_PAY')),
    CHECK (price_fen BETWEEN 1 AND 100000000),
    CHECK (duration_days BETWEEN 1 AND 3650),
    CHECK (currency = 'CNY'),
    CHECK ((payment_status IN ('PENDING', 'CLOSED') AND grant_status = 'NOT_GRANTED')
        OR (payment_status = 'SUCCEEDED' AND grant_status = 'GRANTED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE payment_transaction (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    order_id CHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    channel VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    merchant_id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    app_id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    provider_trade_id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    amount_fen BIGINT NOT NULL,
    currency CHAR(3) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    paid_at DATETIME(3) NOT NULL,
    verified_at DATETIME(3) NOT NULL,
    UNIQUE (order_id),
    UNIQUE (channel, merchant_id, provider_trade_id),
    FOREIGN KEY (order_id) REFERENCES membership_order(id),
    CHECK (channel IN ('ALIPAY', 'WECHAT_PAY')),
    CHECK (amount_fen BETWEEN 1 AND 100000000),
    CHECK (currency = 'CNY')
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE membership_grant (
    order_id CHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
    user_id BIGINT NOT NULL,
    duration_days INT NOT NULL,
    granted_at DATETIME(3) NOT NULL,
    previous_expires_at DATETIME(3) NULL,
    new_expires_at DATETIME(3) NOT NULL,
    FOREIGN KEY (order_id) REFERENCES membership_order(id),
    FOREIGN KEY (user_id) REFERENCES app_user(id),
    CHECK (duration_days BETWEEN 1 AND 3650)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Proposed: moderation / audit
CREATE TABLE moderation_report (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    reporter_id BIGINT NOT NULL,
    target_type VARCHAR(16) NOT NULL,
    target_id BIGINT NOT NULL,
    target_author_id BIGINT NOT NULL,
    board_id BIGINT NULL,
    reason VARCHAR(1000) NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'OPEN',
    assigned_admin_id BIGINT NULL,
    outcome VARCHAR(32) NULL,
    resolution_reason VARCHAR(1000) NULL,
    resolved_by BIGINT NULL,
    created_at DATETIME(3) NOT NULL,
    resolved_at DATETIME(3) NULL,
    withdrawn_at DATETIME(3) NULL,
    reporter_deleted_at DATETIME(3) NULL,
    FOREIGN KEY (reporter_id) REFERENCES app_user(id),
    FOREIGN KEY (target_author_id) REFERENCES app_user(id),
    FOREIGN KEY (board_id) REFERENCES forum_board(id),
    FOREIGN KEY (assigned_admin_id) REFERENCES app_user(id),
    FOREIGN KEY (resolved_by) REFERENCES app_user(id),
    INDEX ix_report_reporter (reporter_id, created_at),
    INDEX ix_report_board (board_id, status),
    INDEX ix_report_assigned (assigned_admin_id, status),
    CHECK (target_type IN ('POST', 'COMMENT', 'MESSAGE')),
    CHECK (status IN ('OPEN', 'RESOLVED', 'REJECTED', 'WITHDRAWN')),
    CHECK (outcome IS NULL OR outcome IN ('HIDE_CONTENT', 'RESTRICT_ACCOUNT', 'NO_ACTION', 'DISMISS'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE moderation_evidence (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    report_id BIGINT NOT NULL,
    source_message_id BIGINT NULL,
    snapshot JSON NOT NULL,
    created_at DATETIME(3) NOT NULL,
    UNIQUE (report_id, source_message_id),
    FOREIGN KEY (report_id) REFERENCES moderation_report(id),
    FOREIGN KEY (source_message_id) REFERENCES chat_message(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE audit_event (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    actor_id BIGINT NOT NULL,
    action VARCHAR(64) NOT NULL,
    target_type VARCHAR(32) NOT NULL,
    target_id BIGINT NOT NULL,
    reason VARCHAR(1000) NOT NULL,
    result VARCHAR(16) NOT NULL DEFAULT 'SUCCEEDED',
    created_at DATETIME(3) NOT NULL,
    FOREIGN KEY (actor_id) REFERENCES app_user(id),
    INDEX ix_audit_actor (actor_id, created_at),
    INDEX ix_audit_target (target_type, target_id, created_at),
    CHECK (result = 'SUCCEEDED')
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Authentication revision CR-2026-12-31; exact V19 definitions.
-- Existing fixture/user identities are preserved; no passwords or roles are seeded.
CREATE TABLE email_credential (
    user_id BIGINT NOT NULL PRIMARY KEY,
    email VARCHAR(254) CHARACTER SET ascii COLLATE ascii_bin NOT NULL UNIQUE,
    password_hash VARCHAR(256) NOT NULL,
    version BIGINT NOT NULL DEFAULT 1,
    FOREIGN KEY (user_id) REFERENCES app_user(id)
) ENGINE=InnoDB;

CREATE TABLE email_verification (
    email VARCHAR(254) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    purpose VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    code_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    expires_at DATETIME(3) NOT NULL,
    attempts INT NOT NULL DEFAULT 0,
    PRIMARY KEY (email, purpose),
    INDEX ix_email_verification_expiry (expires_at),
    CHECK (purpose IN ('REGISTER', 'RESET_PASSWORD')),
    CHECK (attempts BETWEEN 0 AND 5)
) ENGINE=InnoDB;

CREATE TABLE auth_rate_limit (
    bucket CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
    window_start DATETIME(3) NOT NULL,
    hits INT NOT NULL,
    INDEX ix_auth_rate_expiry (window_start)
) ENGINE=InnoDB;
