-- Preserve content, report evidence and audit references when a disabled board is removed.
ALTER TABLE forum_board ADD COLUMN deleted_at DATETIME(3) NULL;
ALTER TABLE forum_board ADD CONSTRAINT ck_deleted_board_disabled CHECK (deleted_at IS NULL OR enabled = FALSE);
