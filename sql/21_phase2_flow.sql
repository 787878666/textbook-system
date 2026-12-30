-- ============================================================
-- 第二阶段：开课名单、教师工作台、需求单、分步履约、采购与分次签收
-- 适用 MySQL 8.0 / InnoDB / utf8mb4。可重复执行，不删除、不重置既有业务数据。
-- 旧批次默认 flow_mode=0，继续使用第一阶段整笔到货路径；新建批次由服务写入 flow_mode=1。
-- 本脚本不直接写 order_item 的生成列 purchase_qty / amount。
-- ============================================================
USE textbook_db;
SET @schema_name = DATABASE();

-- 1. 新旧流程分流与兼容字段 ------------------------------------
SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.columns
      WHERE table_schema=@schema_name AND table_name='order_batch' AND column_name='flow_mode')=0,
    'ALTER TABLE order_batch ADD COLUMN flow_mode TINYINT NOT NULL DEFAULT 0 COMMENT ''履约流程：0旧整笔 1第二阶段分次'' AFTER remark',
    'SELECT ''order_batch.flow_mode already exists'' AS message'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.columns
      WHERE table_schema=@schema_name AND table_name='textbook_selection' AND column_name='active_version')=0,
    'ALTER TABLE textbook_selection ADD COLUMN active_version TINYINT NOT NULL DEFAULT 1 COMMENT ''是否作为后续批次的有效版本：1是 0历史版本'' AFTER latest_use_date',
    'SELECT ''textbook_selection.active_version already exists'' AS message'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.columns
      WHERE table_schema=@schema_name AND table_name='student_textbook' AND column_name='after_sale_status')=0,
    'ALTER TABLE student_textbook ADD COLUMN after_sale_status TINYINT NOT NULL DEFAULT 0 COMMENT ''售后：0无 1待模拟退款 2已模拟退款'' AFTER receive_time, ADD COLUMN refund_amount DECIMAL(10,2) NOT NULL DEFAULT 0 COMMENT ''模拟退款金额'' AFTER after_sale_status, ADD COLUMN refund_time DATETIME NULL COMMENT ''模拟退款时间'' AFTER refund_amount, ADD COLUMN refund_remark VARCHAR(255) NULL COMMENT ''退款/换书处理说明'' AFTER refund_time',
    'SELECT ''student_textbook after-sale columns already exist'' AS message'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.columns
      WHERE table_schema=@schema_name AND table_name='inventory_record' AND column_name='biz_key')=0,
    'ALTER TABLE inventory_record ADD COLUMN biz_key VARCHAR(100) NULL COMMENT ''业务幂等键，如 DELIVERY:记录ID、RECEIPT_LINE:明细ID'' AFTER remark, ADD UNIQUE KEY uk_inventory_biz_key (biz_key)',
    'SELECT ''inventory_record.biz_key already exists'' AS message'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.statistics
      WHERE table_schema=@schema_name AND table_name='inventory_record' AND index_name='uk_inventory_biz_key')=0,
    'ALTER TABLE inventory_record ADD UNIQUE KEY uk_inventory_biz_key (biz_key)',
    'SELECT ''uk_inventory_biz_key already exists'' AS message'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 同课程可保留多个版本/多本教材；同一教材仍不可重复申报。
-- 先建新唯一键，再移除旧的“三列唯一”，数据不丢失。
SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.statistics
      WHERE table_schema=@schema_name AND table_name='textbook_selection' AND index_name='uk_selection_course_sem_book')=0,
    'ALTER TABLE textbook_selection ADD UNIQUE KEY uk_selection_course_sem_book (course_id, class_id, semester, textbook_id)',
    'SELECT ''uk_selection_course_sem_book already exists'' AS message'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.statistics
      WHERE table_schema=@schema_name AND table_name='textbook_selection' AND index_name='uk_selection_course_class_sem')>0,
    'ALTER TABLE textbook_selection DROP INDEX uk_selection_course_class_sem',
    'SELECT ''uk_selection_course_class_sem already removed'' AS message'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 2. 教务开课、名单快照与调整留痕 ------------------------------
CREATE TABLE IF NOT EXISTS course_roster_snapshot (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    course_id BIGINT UNSIGNED NOT NULL,
    initialized_by BIGINT UNSIGNED NOT NULL,
    initialized_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    source_count INT NOT NULL DEFAULT 0 COMMENT '首次快照时启用学生数',
    UNIQUE KEY uk_roster_snapshot_course (course_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='课程首次应确认名单快照标记';

CREATE TABLE IF NOT EXISTS course_roster (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    course_id BIGINT UNSIGNED NOT NULL,
    student_id BIGINT UNSIGNED NOT NULL,
    student_no VARCHAR(50) NOT NULL COMMENT '学号快照',
    student_name VARCHAR(50) NOT NULL COMMENT '姓名快照',
    class_id BIGINT UNSIGNED DEFAULT NULL,
    class_no VARCHAR(30) DEFAULT NULL,
    class_name VARCHAR(50) DEFAULT NULL,
    source VARCHAR(20) NOT NULL DEFAULT 'ENROLLED' COMMENT 'ENROLLED/TRANSFER/EXCEPTION',
    status TINYINT NOT NULL DEFAULT 1 COMMENT '1在本次应确认名单 0已移除',
    reason VARCHAR(500) DEFAULT NULL,
    created_by BIGINT UNSIGNED NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_roster_course_student (course_id, student_id),
    KEY idx_roster_student (student_id, status),
    KEY idx_roster_course_status (course_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='课程应确认学生名单（快照，不随日常账号变更覆盖）';

CREATE TABLE IF NOT EXISTS course_roster_change (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    course_id BIGINT UNSIGNED NOT NULL,
    student_id BIGINT UNSIGNED NOT NULL,
    action VARCHAR(30) NOT NULL COMMENT 'INITIALIZE/ADD/REMOVE/TRANSFER_IN/TRANSFER_OUT/EXCEPTION',
    reason VARCHAR(500) NOT NULL,
    from_course_id BIGINT UNSIGNED DEFAULT NULL,
    actor_id BIGINT UNSIGNED NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_roster_change_course (course_id, created_at),
    KEY idx_roster_change_student (student_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='名单调整原因与历史留痕';

-- 3. 教师新增教材、换版申请 ------------------------------------
CREATE TABLE IF NOT EXISTS teaching_textbook_request (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    course_id BIGINT UNSIGNED NOT NULL,
    teacher_id BIGINT UNSIGNED NOT NULL,
    title VARCHAR(150) NOT NULL,
    author VARCHAR(100) DEFAULT NULL,
    isbn VARCHAR(20) NOT NULL,
    publisher VARCHAR(100) NOT NULL,
    edition VARCHAR(20) DEFAULT NULL,
    price DECIMAL(10,2) NOT NULL,
    reason VARCHAR(500) NOT NULL,
    status TINYINT NOT NULL DEFAULT 0 COMMENT '0待审核 1通过 2驳回',
    review_comment VARCHAR(500) DEFAULT NULL,
    reviewer_id BIGINT UNSIGNED DEFAULT NULL,
    reviewed_at DATETIME DEFAULT NULL,
    textbook_id BIGINT UNSIGNED DEFAULT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    KEY idx_book_request_teacher (teacher_id, status),
    KEY idx_book_request_status (status, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='教师申请新增教材书目';

CREATE TABLE IF NOT EXISTS teaching_edition_request (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    selection_id BIGINT UNSIGNED NOT NULL,
    course_id BIGINT UNSIGNED NOT NULL,
    teacher_id BIGINT UNSIGNED NOT NULL,
    old_textbook_id BIGINT UNSIGNED NOT NULL,
    new_textbook_id BIGINT UNSIGNED NOT NULL,
    reason VARCHAR(500) NOT NULL,
    status TINYINT NOT NULL DEFAULT 0 COMMENT '0待审核 1通过 2驳回',
    review_comment VARCHAR(500) DEFAULT NULL,
    reviewer_id BIGINT UNSIGNED DEFAULT NULL,
    reviewed_at DATETIME DEFAULT NULL,
    new_selection_id BIGINT UNSIGNED DEFAULT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    KEY idx_edition_request_teacher (teacher_id, status),
    KEY idx_edition_request_status (status, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='教师换版申请；通过时保留旧版本和已付订单';

-- 4. 学生自备、短期预占、候补 ----------------------------------
CREATE TABLE IF NOT EXISTS student_self_supply (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    order_item_id BIGINT UNSIGNED NOT NULL,
    student_id BIGINT UNSIGNED NOT NULL,
    note VARCHAR(255) DEFAULT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_self_item_student (order_item_id, student_id),
    KEY idx_self_student (student_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='学生已自备确认，不计入采购';

CREATE TABLE IF NOT EXISTS stock_reservation (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    batch_id BIGINT UNSIGNED DEFAULT NULL,
    order_item_id BIGINT UNSIGNED DEFAULT NULL,
    supplement_order_id BIGINT UNSIGNED DEFAULT NULL,
    student_textbook_id BIGINT UNSIGNED DEFAULT NULL,
    textbook_id BIGINT UNSIGNED NOT NULL,
    book_type TINYINT NOT NULL COMMENT '1新书 2旧书',
    quantity INT NOT NULL DEFAULT 1,
    source_type VARCHAR(20) NOT NULL DEFAULT 'STOCK' COMMENT 'STOCK现货/PURCHASE采购到货',
    status VARCHAR(20) NOT NULL DEFAULT 'HELD' COMMENT 'HELD短时占用/OFFICIAL正式预占/CONSUMED已出库/RELEASED已释放/CANCELLED已取消',
    expires_at DATETIME DEFAULT NULL,
    purchase_line_id BIGINT UNSIGNED DEFAULT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    KEY idx_res_order_item (order_item_id, status, book_type),
    KEY idx_res_batch_status (batch_id, status, expires_at),
    KEY idx_res_supplement (supplement_order_id, status),
    KEY idx_res_record (student_textbook_id, status),
    CONSTRAINT chk_reservation_qty CHECK (quantity >= 0),
    CONSTRAINT chk_reservation_book CHECK (book_type IN (1, 2))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='按明细/来源归属的库存预占；教材表锁定仅为汇总';

CREATE TABLE IF NOT EXISTS old_waitlist (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    order_item_id BIGINT UNSIGNED NOT NULL,
    student_id BIGINT UNSIGNED NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'WAITING' COMMENT 'WAITING/OFFERED/CANCELLED/EXPIRED/FULFILLED',
    offered_record_id BIGINT UNSIGNED DEFAULT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_waitlist_item_student (order_item_id, student_id),
    KEY idx_waitlist_queue (order_item_id, status, created_at, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='旧书候补队列，不占库存、不预设收费';

-- 5. 截止结算快照与采购、来源、收货 ----------------------------
CREATE TABLE IF NOT EXISTS demand_settlement (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    batch_id BIGINT UNSIGNED NOT NULL,
    order_item_id BIGINT UNSIGNED NOT NULL,
    selection_id BIGINT UNSIGNED NOT NULL,
    textbook_id BIGINT UNSIGNED NOT NULL,
    isbn VARCHAR(20) NOT NULL,
    title VARCHAR(150) NOT NULL,
    edition VARCHAR(20) DEFAULT NULL,
    course_id BIGINT UNSIGNED NOT NULL,
    class_id BIGINT UNSIGNED NOT NULL,
    class_name VARCHAR(50) NOT NULL,
    teacher_id BIGINT UNSIGNED NOT NULL,
    latest_use_date DATE DEFAULT NULL,
    forecast_qty INT NOT NULL DEFAULT 0,
    roster_qty INT NOT NULL DEFAULT 0,
    deadline_at DATETIME NOT NULL,
    paid_new_qty INT NOT NULL DEFAULT 0,
    paid_old_qty INT NOT NULL DEFAULT 0,
    paid_amount DECIMAL(12,2) NOT NULL DEFAULT 0,
    unpaid_qty INT NOT NULL DEFAULT 0,
    unresponsive_qty INT NOT NULL DEFAULT 0,
    self_qty INT NOT NULL DEFAULT 0,
    stock_new_alloc INT NOT NULL DEFAULT 0,
    stock_old_alloc INT NOT NULL DEFAULT 0,
    old_shortage_qty INT NOT NULL DEFAULT 0,
    purchase_new_qty INT NOT NULL DEFAULT 0,
    cancelled_purchase_qty INT NOT NULL DEFAULT 0,
    status VARCHAR(20) NOT NULL DEFAULT 'FROZEN',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_settlement_item (order_item_id),
    KEY idx_settlement_batch (batch_id),
    KEY idx_settlement_textbook (textbook_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='截止按已付份额冻结的独立需求与采购来源快照';

CREATE TABLE IF NOT EXISTS purchase_order (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    order_no VARCHAR(40) NOT NULL,
    supplier VARCHAR(100) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PLACED' COMMENT 'PLACED/PARTIAL/RECEIVED/CLOSED',
    creator_id BIGINT UNSIGNED NOT NULL,
    remark VARCHAR(255) DEFAULT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_purchase_order_no (order_no),
    KEY idx_purchase_order_status (status, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='教务采购单，与D签收共用';

CREATE TABLE IF NOT EXISTS purchase_order_line (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    purchase_order_id BIGINT UNSIGNED NOT NULL,
    textbook_id BIGINT UNSIGNED NOT NULL,
    isbn VARCHAR(20) NOT NULL,
    title VARCHAR(150) NOT NULL,
    edition VARCHAR(20) DEFAULT NULL,
    delivery_date DATE NOT NULL,
    unit_price DECIMAL(10,2) NOT NULL,
    quantity INT NOT NULL,
    qualified_qty INT NOT NULL DEFAULT 0,
    damaged_qty INT NOT NULL DEFAULT 0,
    wrong_edition_qty INT NOT NULL DEFAULT 0,
    other_rejected_qty INT NOT NULL DEFAULT 0,
    cancelled_qty INT NOT NULL DEFAULT 0,
    status VARCHAR(20) NOT NULL DEFAULT 'PLACED',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_po_line_group (purchase_order_id, textbook_id, delivery_date),
    KEY idx_po_line_order (purchase_order_id),
    KEY idx_po_line_book (textbook_id, status),
    CONSTRAINT chk_po_line_qty CHECK (quantity > 0 AND unit_price >= 0 AND qualified_qty >= 0
        AND damaged_qty >= 0 AND wrong_edition_qty >= 0 AND other_rejected_qty >= 0 AND cancelled_qty >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='采购行：同ISBN版次+交期合单，记录采购单价与验收数';

CREATE TABLE IF NOT EXISTS purchase_source (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    purchase_order_line_id BIGINT UNSIGNED NOT NULL,
    source_code VARCHAR(40) NOT NULL COMMENT 'S+结算ID 或 P+增补ID',
    settlement_id BIGINT UNSIGNED DEFAULT NULL,
    supplement_order_id BIGINT UNSIGNED DEFAULT NULL,
    batch_id BIGINT UNSIGNED DEFAULT NULL,
    order_item_id BIGINT UNSIGNED DEFAULT NULL,
    quantity INT NOT NULL,
    received_qty INT NOT NULL DEFAULT 0,
    cancelled_qty INT NOT NULL DEFAULT 0,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_source_line_code (purchase_order_line_id, source_code),
    KEY idx_source_settlement (settlement_id, created_at),
    KEY idx_source_supplement (supplement_order_id, created_at),
    CONSTRAINT chk_source_qty CHECK (quantity > 0 AND received_qty >= 0 AND cancelled_qty >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='采购行到班级/明细/增补单的来源分配';

CREATE TABLE IF NOT EXISTS receipt_order (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    receipt_no VARCHAR(40) NOT NULL,
    purchase_order_id BIGINT UNSIGNED NOT NULL,
    request_no VARCHAR(80) NOT NULL COMMENT '客户端幂等提交号',
    submitted_by BIGINT UNSIGNED NOT NULL,
    remark VARCHAR(255) DEFAULT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_receipt_no (receipt_no),
    UNIQUE KEY uk_receipt_request (request_no),
    KEY idx_receipt_order (purchase_order_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='分次收货单；同一请求号重试返回原单';

CREATE TABLE IF NOT EXISTS receipt_line (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    receipt_order_id BIGINT UNSIGNED NOT NULL,
    purchase_order_line_id BIGINT UNSIGNED NOT NULL,
    actual_qty INT NOT NULL,
    qualified_qty INT NOT NULL,
    damaged_qty INT NOT NULL DEFAULT 0,
    wrong_edition_qty INT NOT NULL DEFAULT 0,
    other_rejected_qty INT NOT NULL DEFAULT 0,
    remark VARCHAR(255) DEFAULT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_receipt_line (receipt_order_id, purchase_order_line_id),
    KEY idx_receipt_line_po (purchase_order_line_id),
    CONSTRAINT chk_receipt_partition CHECK (actual_qty > 0 AND qualified_qty >= 0 AND damaged_qty >= 0
        AND wrong_edition_qty >= 0 AND other_rejected_qty >= 0
        AND actual_qty = qualified_qty + damaged_qty + wrong_edition_qty + other_rejected_qty)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='收货行：实到=合格+破损+错版+其他拒收；仅合格入库';

-- 6. 独立增补单、需求工单与通知 --------------------------------
CREATE TABLE IF NOT EXISTS supplement_order (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    supplement_no VARCHAR(40) NOT NULL,
    case_id BIGINT UNSIGNED DEFAULT NULL,
    student_id BIGINT UNSIGNED NOT NULL,
    selection_id BIGINT UNSIGNED NOT NULL,
    batch_id BIGINT UNSIGNED DEFAULT NULL,
    order_item_id BIGINT UNSIGNED DEFAULT NULL,
    textbook_id BIGINT UNSIGNED NOT NULL,
    isbn VARCHAR(20) NOT NULL,
    title VARCHAR(150) NOT NULL,
    edition VARCHAR(20) DEFAULT NULL,
    course_id BIGINT UNSIGNED NOT NULL,
    book_type TINYINT NOT NULL COMMENT '1新书 2旧书',
    unit_price DECIMAL(10,2) NOT NULL,
    pay_amount DECIMAL(10,2) NOT NULL,
    pay_status TINYINT NOT NULL DEFAULT 0,
    pay_time DATETIME DEFAULT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING_PAYMENT' COMMENT 'PENDING_PAYMENT/PAID/TO_PURCHASE/READY/COMPLETED/CANCELLED/EXPIRED',
    stock_source VARCHAR(20) DEFAULT NULL COMMENT 'STOCK/PURCHASE',
    expires_at DATETIME NOT NULL,
    remark VARCHAR(255) DEFAULT NULL,
    created_by BIGINT UNSIGNED NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    deliver_by BIGINT UNSIGNED DEFAULT NULL,
    deliver_time DATETIME DEFAULT NULL,
    UNIQUE KEY uk_supplement_no (supplement_no),
    KEY idx_supplement_student (student_id, status),
    KEY idx_supplement_case (case_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='独立增补单：不改原批次明细、已发采购单及付款';

CREATE TABLE IF NOT EXISTS service_case (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    case_no VARCHAR(40) NOT NULL,
    student_id BIGINT UNSIGNED NOT NULL,
    course_id BIGINT UNSIGNED DEFAULT NULL,
    batch_id BIGINT UNSIGNED DEFAULT NULL,
    order_item_id BIGINT UNSIGNED DEFAULT NULL,
    category VARCHAR(30) NOT NULL COMMENT 'MISSED_SELECTION/MISSING_BOOK/WRONG_EDITION/DAMAGED/OTHER',
    title VARCHAR(150) NOT NULL,
    description TEXT NOT NULL,
    context_type VARCHAR(30) NOT NULL,
    context_id BIGINT UNSIGNED DEFAULT NULL,
    context_ref VARCHAR(80) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'SUBMITTED' COMMENT 'SUBMITTED/ACCEPTED/NEED_INFO/RESOLVED/REJECTED/CLOSED',
    outcome VARCHAR(20) DEFAULT NULL,
    resolution TEXT,
    assignee_id BIGINT UNSIGNED DEFAULT NULL,
    teacher_reply TEXT,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    closed_at DATETIME DEFAULT NULL,
    UNIQUE KEY uk_case_dedup (student_id, category, context_ref),
    UNIQUE KEY uk_case_no (case_no),
    KEY idx_case_status (status, created_at),
    KEY idx_case_course (course_id, status),
    KEY idx_case_batch (batch_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='统一学生需求工单；同一学生同上下文同类型只保留一张并支持再反馈';

CREATE TABLE IF NOT EXISTS service_case_event (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    case_id BIGINT UNSIGNED NOT NULL,
    actor_id BIGINT UNSIGNED NOT NULL,
    actor_role VARCHAR(20) NOT NULL,
    action VARCHAR(30) NOT NULL,
    from_status VARCHAR(20) DEFAULT NULL,
    to_status VARCHAR(20) DEFAULT NULL,
    note TEXT,
    visible_to_student TINYINT NOT NULL DEFAULT 1,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_case_event (case_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='需求工单流转与处理记录';

CREATE TABLE IF NOT EXISTS notification (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT UNSIGNED NOT NULL,
    title VARCHAR(150) NOT NULL,
    content VARCHAR(500) NOT NULL,
    biz_type VARCHAR(30) DEFAULT NULL,
    biz_id BIGINT UNSIGNED DEFAULT NULL,
    target_path VARCHAR(150) DEFAULT NULL,
    is_read TINYINT NOT NULL DEFAULT 0,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    read_at DATETIME DEFAULT NULL,
    KEY idx_notification_user (user_id, is_read, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='站内待办通知与已读状态';

CREATE TABLE IF NOT EXISTS reminder (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    type VARCHAR(30) NOT NULL COMMENT 'UNRESPONSIVE/UNPAID/GAP/PICKUP',
    course_id BIGINT UNSIGNED NOT NULL,
    batch_id BIGINT UNSIGNED DEFAULT NULL,
    order_item_id BIGINT UNSIGNED DEFAULT NULL,
    sender_id BIGINT UNSIGNED NOT NULL,
    message VARCHAR(500) NOT NULL,
    target_count INT NOT NULL DEFAULT 0,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_reminder_course (course_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='教师提醒催办记录';

-- 7. 领书预约 --------------------------------------------------
CREATE TABLE IF NOT EXISTS pickup_slot (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    batch_id BIGINT UNSIGNED NOT NULL,
    location VARCHAR(200) NOT NULL,
    start_time DATETIME NOT NULL,
    end_time DATETIME NOT NULL,
    capacity INT NOT NULL,
    created_by BIGINT UNSIGNED NOT NULL,
    active TINYINT NOT NULL DEFAULT 1,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_pickup_slot_batch (batch_id, start_time),
    CONSTRAINT chk_pickup_slot_time CHECK (end_time > start_time AND capacity > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='按批次发布的领书预约地点与时段';

CREATE TABLE IF NOT EXISTS pickup_appointment (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    slot_id BIGINT UNSIGNED NOT NULL,
    batch_id BIGINT UNSIGNED NOT NULL,
    student_id BIGINT UNSIGNED NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'BOOKED' COMMENT 'BOOKED/CANCELLED/COMPLETED',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    cancelled_at DATETIME DEFAULT NULL,
    UNIQUE KEY uk_appointment_batch_student (batch_id, student_id),
    KEY idx_appointment_slot (slot_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='学生领书预约；同一批次保留一条可取消后改约';
