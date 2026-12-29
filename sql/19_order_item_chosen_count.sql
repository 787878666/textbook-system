-- C 模块名额计数列迁移
-- 已有数据库执行一次即可；全新库用 14_textbook_selection.sql 建表时已包含这两列，不要重复执行。
-- 作用：选书总人数和选旧书人数改成计数列原子占用，并发抢名额不会超
-- （总人数不超过 quantity，旧书人数不超过 use_old_qty）。

ALTER TABLE order_item
  ADD COLUMN chosen_count INT NOT NULL DEFAULT 0 COMMENT '已选书人数，选书时原子占用、取消时释放，不能超过 quantity' AFTER purchase_qty,
  ADD COLUMN old_chosen_count INT NOT NULL DEFAULT 0 COMMENT '已选旧书人数，选旧书时原子占用、改选取消时释放，不能超过 use_old_qty' AFTER chosen_count,
  ADD CONSTRAINT chk_chosen_count CHECK (chosen_count >= 0 AND old_chosen_count >= 0
                                         AND old_chosen_count <= chosen_count);

-- 用现有选书记录回填计数
UPDATE order_item oi
SET oi.chosen_count = (SELECT COUNT(*) FROM student_textbook st WHERE st.order_item_id = oi.id),
    oi.old_chosen_count = (SELECT COUNT(*) FROM student_textbook st
                           WHERE st.order_item_id = oi.id AND st.book_type = 2);

-- 对账：下面这条查出来应该为空，有行说明计数和记录对不上
-- SELECT oi.id, oi.chosen_count, oi.old_chosen_count
-- FROM order_item oi
-- WHERE oi.chosen_count <> (SELECT COUNT(*) FROM student_textbook st WHERE st.order_item_id = oi.id)
--    OR oi.old_chosen_count <> (SELECT COUNT(*) FROM student_textbook st
--                               WHERE st.order_item_id = oi.id AND st.book_type = 2);
