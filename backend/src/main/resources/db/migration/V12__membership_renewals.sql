-- Only the trusted payment handler may write successful, verified transactions.
CREATE TABLE payment_transaction (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    order_id CHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    channel VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    merchant_id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    app_id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    provider_trade_id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    amount_fen BIGINT NOT NULL,
    currency CHAR(3) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    paid_at DATETIME(3) NOT NULL,
    verified_at DATETIME(3) NOT NULL,
    UNIQUE (order_id),
    UNIQUE (channel, merchant_id, provider_trade_id),
    FOREIGN KEY (order_id) REFERENCES membership_order(id),
    CHECK (channel IN ('ALIPAY', 'WECHAT_PAY')),
    CHECK (amount_fen BETWEEN 1 AND 100000000),
    CHECK (currency = 'CNY')
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE membership_grant (
    order_id CHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
    user_id BIGINT NOT NULL,
    duration_days INT NOT NULL,
    granted_at DATETIME(3) NOT NULL,
    previous_expires_at DATETIME(3) NULL,
    new_expires_at DATETIME(3) NOT NULL,
    FOREIGN KEY (order_id) REFERENCES membership_order(id),
    FOREIGN KEY (user_id) REFERENCES app_user(id),
    CHECK (duration_days BETWEEN 1 AND 3650)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
