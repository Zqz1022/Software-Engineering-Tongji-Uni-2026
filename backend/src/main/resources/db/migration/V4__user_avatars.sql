CREATE TABLE user_avatar (
    user_id BIGINT NOT NULL PRIMARY KEY,
    version CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    image MEDIUMBLOB NOT NULL,
    updated_at DATETIME(3) NOT NULL,
    CONSTRAINT fk_avatar_user FOREIGN KEY (user_id) REFERENCES app_user(id)
) ENGINE=InnoDB;
