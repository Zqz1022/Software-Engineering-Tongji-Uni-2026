-- Keep governance evidence while allowing reporters to manage their own history.
ALTER TABLE moderation_report
    DROP CHECK moderation_report_chk_2,
    ADD CONSTRAINT ck_report_status CHECK (status IN ('OPEN', 'RESOLVED', 'REJECTED', 'WITHDRAWN')),
    ADD COLUMN withdrawn_at DATETIME(3) NULL,
    ADD COLUMN reporter_deleted_at DATETIME(3) NULL;
