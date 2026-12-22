-- Local offers only. Never overwrite a price or availability changed during testing.
INSERT INTO membership_plan (id, name, price_fen, duration_days, created_at, updated_at) VALUES
    (1, '月度会员', 1000, 30, UTC_TIMESTAMP(3), UTC_TIMESTAMP(3)),
    (2, '季度会员', 2700, 90, UTC_TIMESTAMP(3), UTC_TIMESTAMP(3)),
    (3, '年度会员', 9800, 365, UTC_TIMESTAMP(3), UTC_TIMESTAMP(3))
ON DUPLICATE KEY UPDATE id = membership_plan.id;
