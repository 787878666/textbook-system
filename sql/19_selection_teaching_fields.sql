-- B 模块升级脚本：补充教材性质、是否接受旧版、最晚用书日期
-- 适用于已经执行过 14 号建表脚本的旧库，可重复执行
USE textbook_db;

SET @schema_name = DATABASE();

SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.columns
     WHERE table_schema = @schema_name AND table_name = 'textbook_selection' AND column_name = 'book_role') = 0,
    'ALTER TABLE textbook_selection ADD COLUMN book_role TINYINT NOT NULL DEFAULT 1 COMMENT ''教材性质：1必备 2参考'' AFTER reason',
    'SELECT ''book_role already exists'' AS message'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.columns
     WHERE table_schema = @schema_name AND table_name = 'textbook_selection' AND column_name = 'accept_old_edition') = 0,
    'ALTER TABLE textbook_selection ADD COLUMN accept_old_edition TINYINT NOT NULL DEFAULT 1 COMMENT ''是否接受旧版：1接受 0不接受'' AFTER book_role',
    'SELECT ''accept_old_edition already exists'' AS message'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.columns
     WHERE table_schema = @schema_name AND table_name = 'textbook_selection' AND column_name = 'latest_use_date') = 0,
    'ALTER TABLE textbook_selection ADD COLUMN latest_use_date DATE DEFAULT NULL COMMENT ''最晚用书日期'' AFTER accept_old_edition',
    'SELECT ''latest_use_date already exists'' AS message'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
