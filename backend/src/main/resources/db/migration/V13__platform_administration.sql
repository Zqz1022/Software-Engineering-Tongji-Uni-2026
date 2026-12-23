-- Serialize changes that must preserve an active administrator. No production roles are seeded.
CREATE TABLE administration_guard (
    id TINYINT NOT NULL PRIMARY KEY,
    CONSTRAINT ck_administration_guard CHECK (id = 1)
) ENGINE=InnoDB;
INSERT INTO administration_guard(id) VALUES (1);

-- Replace the generated V10 check by its discovered name (MySQL names vary by schema history).
SET @notification_check = (
    SELECT tc.CONSTRAINT_NAME FROM information_schema.TABLE_CONSTRAINTS tc
    JOIN information_schema.CHECK_CONSTRAINTS cc
      ON cc.CONSTRAINT_SCHEMA=tc.CONSTRAINT_SCHEMA AND cc.CONSTRAINT_NAME=tc.CONSTRAINT_NAME
    WHERE tc.TABLE_SCHEMA=DATABASE() AND tc.TABLE_NAME='system_notification'
      AND tc.CONSTRAINT_TYPE='CHECK' AND cc.CHECK_CLAUSE LIKE '%target_type%' LIMIT 1
);
SET @drop_notification_check = CONCAT('ALTER TABLE system_notification DROP CHECK `', @notification_check, '`');
PREPARE notification_check_statement FROM @drop_notification_check;
EXECUTE notification_check_statement;
DEALLOCATE PREPARE notification_check_statement;
ALTER TABLE system_notification ADD CONSTRAINT ck_notification_target_type CHECK (target_type IN ('POST','COMMENT','MESSAGE'));
ALTER TABLE moderation_report ADD INDEX ix_report_private_queue (target_type,status,created_at,id);
ALTER TABLE moderation_report ADD COLUMN assignment_reason VARCHAR(1000) NULL;
