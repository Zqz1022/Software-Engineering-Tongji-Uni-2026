-- Loaded only by dev/test. Production migrations never grant roles.
-- User 3 moderates course teaming; user 2 moderates study discussions.
INSERT INTO user_board_role (user_id, board_id, created_at)
SELECT 1003, id, UTC_TIMESTAMP(3) FROM forum_board WHERE code='team-up'
ON DUPLICATE KEY UPDATE user_id=user_board_role.user_id;
INSERT INTO user_board_role (user_id, board_id, created_at)
SELECT 1002, id, UTC_TIMESTAMP(3) FROM forum_board WHERE code='study'
ON DUPLICATE KEY UPDATE user_id=user_board_role.user_id;
