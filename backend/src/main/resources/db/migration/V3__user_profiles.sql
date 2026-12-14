ALTER TABLE app_user
    ADD COLUMN avatar_url VARCHAR(2048) NULL,
    ADD COLUMN campus VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NULL,
    ADD COLUMN updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    ADD CONSTRAINT ck_user_campus CHECK (campus IS NULL OR campus IN (
        'SIPING', 'JIADING', 'HUXI', 'HUBEI'));

-- Read-side prerequisites for PublicUser; payment and decoration writes come later.
CREATE TABLE membership_decoration (
    code VARCHAR(40) NOT NULL PRIMARY KEY,
    name VARCHAR(60) NOT NULL,
    preview_path VARCHAR(200) NOT NULL,
    vip_only BOOLEAN NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE membership_entitlement (
    user_id BIGINT NOT NULL PRIMARY KEY,
    expires_at DATETIME(3) NULL,
    selected_decoration_code VARCHAR(40) NULL,
    updated_at DATETIME(3) NOT NULL,
    CONSTRAINT fk_entitlement_user FOREIGN KEY (user_id) REFERENCES app_user(id),
    CONSTRAINT fk_entitlement_decoration FOREIGN KEY (selected_decoration_code)
        REFERENCES membership_decoration(code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
