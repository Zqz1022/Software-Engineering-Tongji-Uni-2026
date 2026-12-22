-- Real authorization is independent of membership and session-cached roles.
ALTER TABLE app_user ADD COLUMN administrator BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE user_board_role (
    user_id BIGINT NOT NULL,
    board_id BIGINT NOT NULL,
    created_at DATETIME(3) NOT NULL,
    PRIMARY KEY (user_id, board_id),
    FOREIGN KEY (user_id) REFERENCES app_user(id),
    FOREIGN KEY (board_id) REFERENCES forum_board(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE audit_event (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    actor_id BIGINT NOT NULL,
    action VARCHAR(80) NOT NULL,
    target_type VARCHAR(40) NOT NULL,
    target_id VARCHAR(80) NOT NULL,
    reason VARCHAR(1000) NOT NULL,
    result VARCHAR(16) NOT NULL DEFAULT 'SUCCEEDED',
    created_at DATETIME(3) NOT NULL,
    FOREIGN KEY (actor_id) REFERENCES app_user(id),
    CHECK (result = 'SUCCEEDED'),
    INDEX ix_audit_actor (actor_id, created_at),
    INDEX ix_audit_target (target_type, target_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
