-- US-15: reports and immutable, explicitly selected evidence.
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
    FOREIGN KEY (reporter_id) REFERENCES app_user(id),
    FOREIGN KEY (target_author_id) REFERENCES app_user(id),
    FOREIGN KEY (board_id) REFERENCES forum_board(id),
    FOREIGN KEY (assigned_admin_id) REFERENCES app_user(id),
    FOREIGN KEY (resolved_by) REFERENCES app_user(id),
    INDEX ix_report_reporter (reporter_id, created_at),
    INDEX ix_report_board (board_id, status),
    INDEX ix_report_assigned (assigned_admin_id, status),
    CHECK (target_type IN ('POST', 'COMMENT', 'MESSAGE')),
    CHECK (status IN ('OPEN', 'RESOLVED', 'REJECTED')),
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
