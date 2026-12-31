-- Existing fixture/user identities are preserved; no passwords or roles are seeded.
CREATE TABLE email_credential (
    user_id BIGINT NOT NULL PRIMARY KEY,
    email VARCHAR(254) CHARACTER SET ascii COLLATE ascii_bin NOT NULL UNIQUE,
    password_hash VARCHAR(256) NOT NULL,
    version BIGINT NOT NULL DEFAULT 1,
    FOREIGN KEY (user_id) REFERENCES app_user(id)
) ENGINE=InnoDB;

CREATE TABLE email_verification (
    email VARCHAR(254) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    purpose VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    code_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    expires_at DATETIME(3) NOT NULL,
    attempts INT NOT NULL DEFAULT 0,
    PRIMARY KEY (email, purpose),
    INDEX ix_email_verification_expiry (expires_at),
    CHECK (purpose IN ('REGISTER', 'RESET_PASSWORD')),
    CHECK (attempts BETWEEN 0 AND 5)
) ENGINE=InnoDB;

CREATE TABLE auth_rate_limit (
    bucket CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
    window_start DATETIME(3) NOT NULL,
    hits INT NOT NULL,
    INDEX ix_auth_rate_expiry (window_start)
) ENGINE=InnoDB;
