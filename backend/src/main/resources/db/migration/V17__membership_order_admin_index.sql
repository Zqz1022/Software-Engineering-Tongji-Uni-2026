-- Global administrator order history, in addition to the buyer-specific V11 index.
CREATE INDEX ix_order_admin_history ON membership_order (created_at, id);
