-- 已有数据库升级脚本：为 B 模块补充防重复申报唯一约束
-- 执行前请确认 textbook_selection 中不存在重复的 (course_id, class_id, semester)
USE textbook_db;

SET @idx_exists = (
    SELECT COUNT(*)
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'textbook_selection'
      AND index_name = 'uk_selection_course_class_sem'
);

SET @ddl = IF(
    @idx_exists = 0,
    'ALTER TABLE textbook_selection ADD UNIQUE KEY uk_selection_course_class_sem (course_id, class_id, semester)',
    'SELECT ''uk_selection_course_class_sem already exists'' AS message'
);

PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
