-- B 模块扩展：教师教材反馈表
USE textbook_db;

CREATE TABLE IF NOT EXISTS textbook_feedback (
    id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    teacher_id    BIGINT UNSIGNED NOT NULL COMMENT '反馈教师（sys_user.id）',
    textbook_id   BIGINT UNSIGNED NOT NULL COMMENT '教材（textbook.id）',
    feedback_type TINYINT NOT NULL DEFAULT 4 COMMENT '1教材内容 2版次印刷 3使用建议 4其他',
    content       VARCHAR(1000) NOT NULL COMMENT '反馈内容',
    status        TINYINT NOT NULL DEFAULT 0 COMMENT '0待处理 1已处理',
    reply         VARCHAR(500) DEFAULT NULL COMMENT '教务回复',
    create_time   DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time   DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_feedback_teacher (teacher_id, create_time),
    KEY idx_feedback_textbook (textbook_id),
    KEY idx_feedback_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='教师教材反馈表';
