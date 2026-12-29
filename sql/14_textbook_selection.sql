-- ============================================================
-- 选题 14：高校教材选用与征订管理系统（11 张表，含旧书回收）
-- MySQL 8.0 / InnoDB / utf8mb4
-- 角色：STUDENT 学生、TEACHER 教师、ADMIN 教务管理员（审核/征订/入库/发放/旧书验收均归教务）
-- 主流程：教师申报选用 -> 教务审核 -> 生成征订批次 -> 学生确认（选新书/旧书，旧书半价）-> 入库发放
-- 旧书流程：学生交书 -> 教务验收（对版/正版/成色）-> 合格按新书价 50% 回收进旧书库存 -> 只供选旧书的学生
-- 规则：新书只发选新书的同学、旧书只发选旧书的同学，互不顶替；两套库存分开记
-- ============================================================
CREATE DATABASE IF NOT EXISTS textbook_db
  DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
USE textbook_db;

-- 1. 用户表 ---------------------------------------------------
CREATE TABLE sys_user (
  id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  username    VARCHAR(50)  NOT NULL COMMENT '登录账号（学号/工号）',
  password    VARCHAR(100) NOT NULL COMMENT '密码（BCrypt 加密存储）',
  real_name   VARCHAR(50)  NOT NULL COMMENT '姓名',
  role        VARCHAR(10)  NOT NULL COMMENT 'STUDENT / TEACHER / ADMIN',
  class_id    BIGINT UNSIGNED DEFAULT NULL COMMENT '学生所在班级（关联 sys_class.id）',
  college     VARCHAR(100) DEFAULT NULL COMMENT '教师所属院系',
  phone       VARCHAR(20)  DEFAULT NULL COMMENT '手机号',
  status      TINYINT      NOT NULL DEFAULT 1 COMMENT '1正常 0禁用',
  create_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_username (username),
  KEY idx_role (role)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户表';

-- 2. 班级表 ---------------------------------------------------
CREATE TABLE sys_class (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  class_no      VARCHAR(30)  NOT NULL COMMENT '班级编号',
  class_name    VARCHAR(50)  NOT NULL COMMENT '班级名称',
  college       VARCHAR(100) NOT NULL COMMENT '所属学院',
  major         VARCHAR(100) NOT NULL COMMENT '专业',
  grade         SMALLINT     NOT NULL COMMENT '年级，如 2024',
  student_count INT          NOT NULL DEFAULT 0 COMMENT '班级人数',
  create_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_class_no (class_no),
  KEY idx_college (college)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='班级表';

-- 3. 课程表 ---------------------------------------------------
CREATE TABLE course (
  id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  course_code VARCHAR(30)  NOT NULL COMMENT '课程编号',
  course_name VARCHAR(100) NOT NULL COMMENT '课程名称',
  college     VARCHAR(100) DEFAULT NULL COMMENT '开课学院',
  credit      DECIMAL(3,1) DEFAULT NULL COMMENT '学分',
  semester    VARCHAR(20)  NOT NULL COMMENT '学期，如 2026-2027-1',
  teacher_id  BIGINT UNSIGNED NOT NULL COMMENT '授课教师（sys_user.id）',
  class_id    BIGINT UNSIGNED DEFAULT NULL COMMENT '授课班级（sys_class.id）',
  status      TINYINT      NOT NULL DEFAULT 1 COMMENT '1正常 0停用',
  create_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_teacher (teacher_id),
  KEY idx_semester (semester),
  KEY idx_code_sem (course_code, semester)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='课程表';

-- 4. 教材信息表 -----------------------------------------------
CREATE TABLE textbook (
  id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  isbn        VARCHAR(20)  NOT NULL COMMENT 'ISBN',
  title       VARCHAR(150) NOT NULL COMMENT '教材名称',
  author      VARCHAR(100) DEFAULT NULL COMMENT '作者',
  publisher   VARCHAR(100) NOT NULL COMMENT '出版社',
  edition     VARCHAR(20)  DEFAULT NULL COMMENT '版次，如 第5版',
  price       DECIMAL(10,2) NOT NULL COMMENT '新书单价（元）；旧书售价与回收价均为其 50%',
  new_stock   INT          NOT NULL DEFAULT 0 COMMENT '新书在库库存（实物，与库存流水同步）',
  new_locked_stock INT     NOT NULL DEFAULT 0 COMMENT '新书已被未完成批次预占的数量；新书可用 = new_stock - new_locked_stock',
  used_stock  INT          NOT NULL DEFAULT 0 COMMENT '旧书在库可用量（与库存流水同步；发放旧书时扣减）',
  used_locked_stock INT    NOT NULL DEFAULT 0 COMMENT '旧书已被选旧书订单预占的数量；旧书可用 = used_stock - used_locked_stock',
  status      TINYINT      NOT NULL DEFAULT 1 COMMENT '1在用 0停用',
  create_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_isbn (isbn),
  KEY idx_title (title)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='教材信息表';

-- 5. 教材选用申请表 -------------------------------------------
CREATE TABLE textbook_selection (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  course_id     BIGINT UNSIGNED NOT NULL COMMENT '课程（course.id）',
  textbook_id   BIGINT UNSIGNED NOT NULL COMMENT '选用教材（textbook.id）',
  teacher_id    BIGINT UNSIGNED NOT NULL COMMENT '申报教师（sys_user.id）',
  class_id      BIGINT UNSIGNED NOT NULL COMMENT '用书班级（sys_class.id）',
  semester      VARCHAR(20)  NOT NULL COMMENT '学期',
  student_count INT          NOT NULL DEFAULT 0 COMMENT '预计用书人数',
  reason        VARCHAR(500) DEFAULT NULL COMMENT '选用理由',
  book_role     TINYINT      NOT NULL DEFAULT 1 COMMENT '教材性质：1必备 2参考',
  accept_old_edition TINYINT NOT NULL DEFAULT 1 COMMENT '是否接受旧版：1接受 0不接受',
  latest_use_date DATE       DEFAULT NULL COMMENT '最晚用书日期',
  status        TINYINT      NOT NULL DEFAULT 0 COMMENT '0待审核 1已通过 2已驳回 3已撤回',
  submit_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '提交时间',
  create_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_teacher_status (teacher_id, status),
  KEY idx_course_sem (course_id, semester),
  KEY idx_status (status),
  UNIQUE KEY uk_selection_course_class_sem (course_id, class_id, semester)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='教材选用申请表';

-- 6. 审核记录表 -----------------------------------------------
CREATE TABLE selection_review (
  id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  selection_id BIGINT UNSIGNED NOT NULL COMMENT '选用申请（textbook_selection.id）',
  reviewer_id  BIGINT UNSIGNED NOT NULL COMMENT '审核人（sys_user.id，教务）',
  result       TINYINT      NOT NULL COMMENT '1通过 2驳回',
  comment      VARCHAR(500) DEFAULT NULL COMMENT '审核意见',
  review_time  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '审核时间',
  PRIMARY KEY (id),
  KEY idx_selection (selection_id),
  KEY idx_reviewer (reviewer_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='选用审核记录表';

-- 7. 征订批次表 -----------------------------------------------
CREATE TABLE order_batch (
  id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  batch_no    VARCHAR(30)  NOT NULL COMMENT '批次号，如 XD20261201',
  batch_name  VARCHAR(100) NOT NULL COMMENT '批次名称，如 2026-2027-1 秋季教材征订',
  semester    VARCHAR(20)  NOT NULL COMMENT '学期',
  deadline    DATETIME     NOT NULL COMMENT '学生确认缴费截止时间',
  status      TINYINT      NOT NULL DEFAULT 0 COMMENT '0草稿 1征订中 2已截止 3已完成',
  creator_id  BIGINT UNSIGNED NOT NULL COMMENT '创建人（教务，sys_user.id）',
  remark      VARCHAR(255) DEFAULT NULL,
  create_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_batch_no (batch_no),
  KEY idx_semester_status (semester, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='征订批次表';

-- 8. 征订明细表 -----------------------------------------------
CREATE TABLE order_item (
  id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  batch_id     BIGINT UNSIGNED NOT NULL COMMENT '征订批次（order_batch.id）',
  selection_id BIGINT UNSIGNED NOT NULL COMMENT '来源选用申请（textbook_selection.id，教材/班级由其关联得出）',
  quantity     INT          NOT NULL DEFAULT 0 COMMENT '需求数量（该班级预计/确认用书人数）',
  use_old_qty  INT          NOT NULL DEFAULT 0 COMMENT '旧书满足数量：选旧书人数，且不超过旧书可用量 used_stock - used_locked_stock',
  use_stock_qty INT         NOT NULL DEFAULT 0 COMMENT '新书库存满足数量：剩余需求中由新书库存抵扣的部分',
  purchase_qty INT GENERATED ALWAYS AS (quantity - use_old_qty - use_stock_qty) STORED COMMENT '需采购数量 = 需求数量 - 旧书满足 - 新书库存满足',
  chosen_count INT          NOT NULL DEFAULT 0 COMMENT '已选书人数，选书时原子占用、取消时释放，不能超过 quantity',
  old_chosen_count INT      NOT NULL DEFAULT 0 COMMENT '已选旧书人数，选旧书时原子占用、改选取消时释放，不能超过 use_old_qty',
  unit_price   DECIMAL(10,2) NOT NULL COMMENT '新书单价快照（旧书按 50% 计价）',
  amount       DECIMAL(12,2) GENERATED ALWAYS AS (quantity * unit_price) STORED COMMENT '新书口径金额 = 数量 * 单价',
  status       TINYINT      NOT NULL DEFAULT 0 COMMENT '0待确认 1已确认 2已入库 3已发放',
  create_time  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_batch_selection (batch_id, selection_id),
  KEY idx_batch (batch_id),
  KEY idx_selection (selection_id),
  CONSTRAINT chk_use_qty CHECK (use_old_qty >= 0 AND use_stock_qty >= 0
                                AND use_old_qty + use_stock_qty <= quantity),
  CONSTRAINT chk_chosen_count CHECK (chosen_count >= 0 AND old_chosen_count >= 0
                                AND old_chosen_count <= chosen_count)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='征订批次明细表';

-- 9. 学生教材领用表 -------------------------------------------
CREATE TABLE student_textbook (
  id             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  order_item_id  BIGINT UNSIGNED NOT NULL COMMENT '征订明细（order_item.id，批次/教材由其关联得出）',
  student_id     BIGINT UNSIGNED NOT NULL COMMENT '学生（sys_user.id）',
  book_type      TINYINT      NOT NULL DEFAULT 1 COMMENT '1新书 2旧书（旧书单价 = 新书价 50%；买旧只发旧、买新只发新，不顶替）',
  pay_status     TINYINT      NOT NULL DEFAULT 0 COMMENT '0未缴费 1已缴费',
  pay_amount     DECIMAL(10,2) NOT NULL DEFAULT 0 COMMENT '实缴金额（新书全价 / 旧书半价）',
  pay_time       DATETIME     DEFAULT NULL COMMENT '缴费时间',
  receive_status TINYINT      NOT NULL DEFAULT 0 COMMENT '0未领取 1已领取',
  receive_time   DATETIME     DEFAULT NULL COMMENT '领书时间',
  create_time    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_order_item_student (order_item_id, student_id),
  KEY idx_student (student_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='学生教材领用表';

-- 10. 库存流水表 ----------------------------------------------
CREATE TABLE inventory_record (
  id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  textbook_id  BIGINT UNSIGNED NOT NULL COMMENT '教材（textbook.id）',
  change_type  TINYINT      NOT NULL COMMENT '1采购入库 2新书发放出库 3盘亏 4盘盈 5退货 6新书预占 7新书预占释放 8旧书回收入库 9旧书报废出库 10旧书预占 11旧书预占释放 12旧书发放出库',
  quantity     INT          NOT NULL COMMENT '变动数量：入库/盘盈/预占/释放为正，出库/盘亏/报废为负；6/10 预占填预占数量（正），12 旧书发放填 -1',
  before_stock INT          NOT NULL COMMENT '变动前库存（实物类记 new_stock / used_stock；6/7/10/11 记对应预占前后的可用量 stock-locked）',
  after_stock  INT          NOT NULL COMMENT '变动后库存（口径同上）',
  ref_type     VARCHAR(20)  DEFAULT NULL COMMENT '关联单据类型：ORDER_ITEM / RECYCLE / RETURN',
  ref_id       BIGINT UNSIGNED DEFAULT NULL COMMENT '关联单据主键',
  operator_id  BIGINT UNSIGNED NOT NULL COMMENT '操作人（sys_user.id）',
  remark       VARCHAR(255) DEFAULT NULL,
  create_time  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_textbook_time (textbook_id, create_time),
  KEY idx_change_type (change_type)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='库存流水表';

-- 11. 旧书回收表 -----------------------------------------------
-- 流程：学生交书 -> 教务验收（对版 / 正版非盗版 / 成色达标）-> 合格则 used_stock += quantity 并写一条
--       inventory_record(change_type=8, ref_type='RECYCLE', ref_id=本表 id)，回收价 = textbook.price * 50%；
--       不合格只留记录、退回学生，不动库存。
CREATE TABLE used_book_recycle (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  student_id    BIGINT UNSIGNED NOT NULL COMMENT '交书学生（sys_user.id）',
  textbook_id   BIGINT UNSIGNED NOT NULL COMMENT '回收教材（textbook.id，须与所交书的 ISBN / 版次一致）',
  quantity      INT          NOT NULL DEFAULT 1 COMMENT '回收数量',
  recycle_price DECIMAL(10,2) NOT NULL COMMENT '回收单价快照 = textbook.price * 0.5（不看品相，只看是否合格）',
  check_result  TINYINT      NOT NULL DEFAULT 0 COMMENT '0待验收 1合格入库 2不对版 3疑似盗版 4成色不达标',
  remark        VARCHAR(255) DEFAULT NULL COMMENT '验收备注',
  handler_id    BIGINT UNSIGNED DEFAULT NULL COMMENT '验收教务（sys_user.id）',
  check_time    DATETIME     DEFAULT NULL COMMENT '验收时间',
  create_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '交书登记时间',
  PRIMARY KEY (id),
  KEY idx_student (student_id),
  KEY idx_textbook (textbook_id),
  KEY idx_result (check_result),
  CONSTRAINT chk_recycle_qty CHECK (quantity > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='旧书回收表（旧书来源，只供选旧书的学生）';
