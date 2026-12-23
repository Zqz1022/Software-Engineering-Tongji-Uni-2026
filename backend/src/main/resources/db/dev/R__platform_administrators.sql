-- Independent dev/test fixtures; never loaded in production or used as real channel identities.
INSERT INTO app_user(id,display_name,status,administrator) VALUES
    (1005,'开发管理员一','ACTIVE',TRUE),
    (1006,'开发管理员二','ACTIVE',TRUE)
ON DUPLICATE KEY UPDATE id=app_user.id;
