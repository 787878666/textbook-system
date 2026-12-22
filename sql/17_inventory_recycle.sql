-- D 模块。已有库直接执行本脚本，新库先执行 14。可重复执行，不重置业务数据。
USE textbook_db;

CREATE TABLE IF NOT EXISTS recycle_order (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    order_no VARCHAR(32) NOT NULL UNIQUE COMMENT '回收单号',
    student_id BIGINT UNSIGNED NOT NULL,
    creator_id BIGINT UNSIGNED NOT NULL COMMENT '学生本人或代办教务',
    status TINYINT NOT NULL DEFAULT 0 COMMENT '0待验收 1待付款 2已完成 3全部不合格 4已撤销',
    estimated_amount DECIMAL(16,2) NOT NULL,
    actual_amount DECIMAL(16,2) NOT NULL DEFAULT 0 COMMENT '仅合格部分',
    handler_id BIGINT UNSIGNED,
    check_time DATETIME,
    pay_method VARCHAR(12) COMMENT '模拟付款 CASH/WECHAT/ALIPAY/CAMPUS',
    payer_id BIGINT UNSIGNED,
    pay_time DATETIME,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    KEY idx_student_status (student_id,status),
    KEY idx_status (status),
    CONSTRAINT chk_recycle_status CHECK (status BETWEEN 0 AND 4)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='旧书回收申请及模拟付款';

CREATE TABLE IF NOT EXISTS recycle_order_item (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    order_id BIGINT UNSIGNED NOT NULL,
    textbook_id BIGINT UNSIGNED NOT NULL,
    isbn VARCHAR(20) NOT NULL,
    title VARCHAR(150) NOT NULL,
    edition VARCHAR(20),
    quantity INT NOT NULL,
    recycle_price DECIMAL(10,2) NOT NULL COMMENT '申请时的回收单价',
    pending_student_id BIGINT UNSIGNED COMMENT '待验收时填写学生ID，验收或撤销后置空',
    UNIQUE KEY uk_recycle_book (order_id,textbook_id),
    -- MySQL 唯一索引允许多个 NULL，历史申请不会占用新申请的名额。
    UNIQUE KEY uk_recycle_pending (pending_student_id,textbook_id),
    CONSTRAINT chk_item_quantity CHECK (quantity > 0),
    CONSTRAINT fk_recycle_order FOREIGN KEY (order_id) REFERENCES recycle_order(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='每种教材一条申请明细';

-- 原表中既有数据保留。每条新明细按验收结果拆成最多四行。
SET @ddl = IF(EXISTS (
    SELECT 1 FROM information_schema.columns
    WHERE table_schema=DATABASE() AND table_name='used_book_recycle' AND column_name='recycle_item_id'
), 'SELECT 1', 'ALTER TABLE used_book_recycle ADD COLUMN recycle_item_id BIGINT UNSIGNED NULL COMMENT ''关联回收申请明细'', ADD UNIQUE KEY uk_recycle_result(recycle_item_id,check_result)');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
