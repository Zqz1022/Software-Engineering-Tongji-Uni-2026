-- Manual membership adjustments preserve before/after deadlines separately from the reason.
-- Historical payment orders and grants are never rewritten.
ALTER TABLE audit_event
    ADD COLUMN previous_expires_at DATETIME(3) NULL,
    ADD COLUMN new_expires_at DATETIME(3) NULL;
