-- 先执行 21。只增加个人书架、商品、预约和异常记录，学校业务表不回填。
USE textbook_db;
SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS market_copy (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    owner_id BIGINT UNSIGNED NOT NULL,
    source VARCHAR(16) NOT NULL COMMENT 'ORDER / SUPPLEMENT / MANUAL',
    source_id BIGINT UNSIGNED DEFAULT NULL,
    textbook_id BIGINT UNSIGNED DEFAULT NULL,
    isbn VARCHAR(20) NOT NULL,
    title VARCHAR(150) NOT NULL,
    edition VARCHAR(20),
    publisher VARCHAR(100),
    course VARCHAR(150),
    semester VARCHAR(64),
    recycle_order_id BIGINT UNSIGNED DEFAULT NULL,
    UNIQUE KEY uk_receipt (source, source_id),
    UNIQUE KEY uk_recycle (recycle_order_id),
    KEY idx_owner_book (owner_id, textbook_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS market_listing (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    copy_id BIGINT NOT NULL,
    price DECIMAL(8,2) NOT NULL CHECK (price > 0),
    quality VARCHAR(16) NOT NULL,
    notes VARCHAR(160) NOT NULL,
    campus VARCHAR(30) NOT NULL,
    area VARCHAR(30) NOT NULL,
    slot VARCHAR(30) NOT NULL,
    meeting VARCHAR(120) NOT NULL,
    photo MEDIUMTEXT,
    alias_name VARCHAR(32) NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'OPEN' COMMENT 'OPEN / RESERVED / DELIVERED / SOLD / REMOVED',
    active_copy BIGINT GENERATED ALWAYS AS (IF(status='REMOVED',NULL,copy_id)) STORED,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_copy_listing (active_copy),
    KEY idx_public (status,id),
    FOREIGN KEY (copy_id) REFERENCES market_copy(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS market_trade (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    listing_id BIGINT NOT NULL,
    buyer_id BIGINT UNSIGNED NOT NULL,
    price DECIMAL(8,2) NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'RESERVED',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expires_at DATETIME NOT NULL,
    delivered_at DATETIME,
    completed_at DATETIME,
    active_listing BIGINT GENERATED ALWAYS AS
        (IF(status IN ('RESERVED','DELIVERED','SOLD'),listing_id,NULL)) STORED,
    UNIQUE KEY uk_trade (active_listing),
    KEY idx_expiry (status,expires_at),
    KEY idx_buyer (buyer_id),
    FOREIGN KEY (listing_id) REFERENCES market_listing(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS market_report (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    listing_id BIGINT NOT NULL,
    trade_id BIGINT DEFAULT NULL,
    reporter_id BIGINT UNSIGNED NOT NULL,
    reason VARCHAR(200) NOT NULL,
    decision VARCHAR(16),
    result VARCHAR(200),
    handler_id BIGINT UNSIGNED,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    resolved_at DATETIME,
    pending_listing BIGINT GENERATED ALWAYS AS (IF(decision IS NULL,listing_id,NULL)) STORED,
    UNIQUE KEY uk_review (pending_listing),
    FOREIGN KEY (listing_id) REFERENCES market_listing(id),
    FOREIGN KEY (trade_id) REFERENCES market_trade(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
