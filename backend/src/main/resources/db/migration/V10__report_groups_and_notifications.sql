-- Keep historical audit events immutable; normalize the superseded public NO_ACTION decision.
UPDATE moderation_report SET status='REJECTED',outcome='DISMISS'
WHERE target_type IN ('POST','COMMENT') AND outcome='NO_ACTION';

ALTER TABLE moderation_report
    ADD COLUMN resolution_audit_id BIGINT NULL,
    ADD CONSTRAINT fk_report_resolution_audit FOREIGN KEY (resolution_audit_id) REFERENCES audit_event(id),
    ADD INDEX ix_report_target_state (target_type,target_id,status,id);

CREATE TABLE system_notification (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    recipient_id BIGINT NOT NULL,
    source_audit_id BIGINT NOT NULL,
    target_type VARCHAR(16) NOT NULL,
    target_id BIGINT NOT NULL,
    target_label VARCHAR(120) NOT NULL,
    title VARCHAR(120) NOT NULL,
    content VARCHAR(2000) NOT NULL,
    created_at DATETIME(3) NOT NULL,
    read_at DATETIME(3) NULL,
    FOREIGN KEY (recipient_id) REFERENCES app_user(id),
    FOREIGN KEY (source_audit_id) REFERENCES audit_event(id),
    UNIQUE KEY uk_notification_resolution (recipient_id,source_audit_id),
    INDEX ix_notification_recipient (recipient_id,created_at,id),
    INDEX ix_notification_unread (recipient_id,read_at),
    CHECK (target_type IN ('POST','COMMENT'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
