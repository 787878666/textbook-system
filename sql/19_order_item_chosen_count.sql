-- C 模块名额计数列迁移
-- 先备份并暂停写入，选中目标库后执行。新版 14 建表已包含计数列。
-- 已有列也可重新核对并回填，兼容更新表结构后仍用旧版应用写入的记录。
-- 旧批次按固定配额校验，名单批次的 quantity 和 use_old_qty 只表示预测。
SET @schema_name = DATABASE();

SET @sql = IF(EXISTS(
    SELECT 1 FROM information_schema.columns WHERE table_schema=@schema_name
    AND table_name='order_item' AND column_name='chosen_count'),
    'SELECT 1', 'ALTER TABLE order_item ADD COLUMN chosen_count INT NOT NULL DEFAULT 0 COMMENT ''已选书人数'' AFTER purchase_qty');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @sql = IF(EXISTS(
    SELECT 1 FROM information_schema.columns WHERE table_schema=@schema_name
    AND table_name='order_item' AND column_name='old_chosen_count'),
    'SELECT 1', 'ALTER TABLE order_item ADD COLUMN old_chosen_count INT NOT NULL DEFAULT 0 COMMENT ''已选旧书人数'' AFTER chosen_count');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 仅修正与现有选书记录不符的明细，不动数量、实物库存、预占或付款记录。
UPDATE order_item oi
LEFT JOIN (
    SELECT order_item_id, COUNT(*) AS total, SUM(book_type=2) AS old_total
    FROM student_textbook GROUP BY order_item_id
) st ON st.order_item_id=oi.id
SET oi.chosen_count=COALESCE(st.total,0), oi.old_chosen_count=COALESCE(st.old_total,0)
WHERE oi.chosen_count<>COALESCE(st.total,0) OR oi.old_chosen_count<>COALESCE(st.old_total,0);

SET @sql = IF(EXISTS(
    SELECT 1 FROM information_schema.table_constraints WHERE table_schema=@schema_name
    AND table_name='order_item' AND constraint_name='chk_chosen_count'),
    'SELECT 1', 'ALTER TABLE order_item ADD CONSTRAINT chk_chosen_count CHECK (chosen_count >= 0 AND old_chosen_count >= 0 AND old_chosen_count <= chosen_count)');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 对账：下面这条查出来应该为空，有行说明计数和记录对不上
-- SELECT oi.id, oi.chosen_count, oi.old_chosen_count
-- FROM order_item oi
-- WHERE oi.chosen_count <> (SELECT COUNT(*) FROM student_textbook st WHERE st.order_item_id = oi.id)
--    OR oi.old_chosen_count <> (SELECT COUNT(*) FROM student_textbook st
--                               WHERE st.order_item_id = oi.id AND st.book_type = 2);
