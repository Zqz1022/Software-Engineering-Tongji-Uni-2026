-- Preserve order references and frozen snapshots when an administrator removes an offer.
ALTER TABLE membership_plan
    ADD COLUMN deleted_at DATETIME(3) NULL,
    ADD CONSTRAINT ck_membership_plan_deleted_disabled CHECK (deleted_at IS NULL OR enabled = FALSE);
