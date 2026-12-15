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

CREATE TABLE chat_read_position (
    conversation_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    read_up_to_sequence BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (conversation_id, user_id),
    FOREIGN KEY (conversation_id) REFERENCES chat_conversation(id),
    FOREIGN KEY (user_id) REFERENCES app_user(id),
    CHECK (read_up_to_sequence >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE chat_block (
    owner_id BIGINT NOT NULL,
    target_id BIGINT NOT NULL,
    created_at DATETIME(3) NOT NULL,
    PRIMARY KEY (owner_id, target_id),
    FOREIGN KEY (owner_id) REFERENCES app_user(id),
    FOREIGN KEY (target_id) REFERENCES app_user(id),
    CHECK (owner_id <> target_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE chat_socket_ticket (
    ticket_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
    user_id BIGINT NOT NULL,
    session_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    expires_at DATETIME(3) NOT NULL,
    consumed_at DATETIME(3) NULL,
    FOREIGN KEY (user_id) REFERENCES app_user(id),
    INDEX ix_ticket_expiry (expires_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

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
