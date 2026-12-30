-- ============================================================
-- C 模块演示数据：征订批次 / 学生选书 / 缴费领书
-- 执行顺序：14_textbook_selection.sql → 15_selection_demo_data.sql → 本文件
-- 演示账号密码统一为：123456（数据库中存 BCrypt 密文）
--
-- 内容：
--   1. 三个班级的学生账号
--   2. 三条"已通过审核"的教材选用申请（可直接用于生成征订批次）
--   3. 教材旧书库存（让"旧书满足"有数据可测算），并补齐对应库存流水
-- ============================================================
USE textbook_db;

SET @student_password = '$2a$10$5NCIVGCgTr/sIEyhQGTJ/OabnK7lvwi4uH3jMwjpSci/3uI.MSIYW';

-- 教务管理员账号（与后端 DataInitializer 自动创建的 admin / 123456 一致，避免重复创建）
INSERT INTO sys_user (username, password, real_name, role, status)
SELECT 'admin', @student_password, '教务管理员', 'ADMIN', 1
WHERE NOT EXISTS (SELECT 1 FROM sys_user WHERE role = 'ADMIN');

SET @class1 = (SELECT id FROM sys_class WHERE class_no = 'SE2024-01');
SET @class2 = (SELECT id FROM sys_class WHERE class_no = 'SE2024-02');
SET @class3 = (SELECT id FROM sys_class WHERE class_no = 'AC2024-01');
SET @admin = (SELECT id FROM sys_user WHERE role = 'ADMIN' ORDER BY id LIMIT 1);

-- 1. 学生账号 -------------------------------------------------
-- 2024软件工程1班（6 人）
INSERT INTO sys_user (username, password, real_name, role, class_id, phone, status)
SELECT 'S2024001', @student_password, '王一鸣', 'STUDENT', @class1, '13900001001', 1
WHERE NOT EXISTS (SELECT 1 FROM sys_user WHERE username = 'S2024001');
INSERT INTO sys_user (username, password, real_name, role, class_id, phone, status)
SELECT 'S2024002', @student_password, '陈思远', 'STUDENT', @class1, '13900001002', 1
WHERE NOT EXISTS (SELECT 1 FROM sys_user WHERE username = 'S2024002');
INSERT INTO sys_user (username, password, real_name, role, class_id, phone, status)
SELECT 'S2024003', @student_password, '林晓雯', 'STUDENT', @class1, '13900001003', 1
WHERE NOT EXISTS (SELECT 1 FROM sys_user WHERE username = 'S2024003');
INSERT INTO sys_user (username, password, real_name, role, class_id, phone, status)
SELECT 'S2024004', @student_password, '赵子豪', 'STUDENT', @class1, '13900001004', 1
WHERE NOT EXISTS (SELECT 1 FROM sys_user WHERE username = 'S2024004');
INSERT INTO sys_user (username, password, real_name, role, class_id, phone, status)
SELECT 'S2024005', @student_password, '周雨桐', 'STUDENT', @class1, '13900001005', 1
WHERE NOT EXISTS (SELECT 1 FROM sys_user WHERE username = 'S2024005');
INSERT INTO sys_user (username, password, real_name, role, class_id, phone, status)
SELECT 'S2024006', @student_password, '吴俊杰', 'STUDENT', @class1, '13900001006', 1
WHERE NOT EXISTS (SELECT 1 FROM sys_user WHERE username = 'S2024006');

-- 2024软件工程2班（4 人）
INSERT INTO sys_user (username, password, real_name, role, class_id, phone, status)
SELECT 'S2024101', @student_password, '郑嘉怡', 'STUDENT', @class2, '13900001011', 1
WHERE NOT EXISTS (SELECT 1 FROM sys_user WHERE username = 'S2024101');
INSERT INTO sys_user (username, password, real_name, role, class_id, phone, status)
SELECT 'S2024102', @student_password, '孙浩然', 'STUDENT', @class2, '13900001012', 1
WHERE NOT EXISTS (SELECT 1 FROM sys_user WHERE username = 'S2024102');
INSERT INTO sys_user (username, password, real_name, role, class_id, phone, status)
SELECT 'S2024103', @student_password, '许静怡', 'STUDENT', @class2, '13900001013', 1
WHERE NOT EXISTS (SELECT 1 FROM sys_user WHERE username = 'S2024103');
INSERT INTO sys_user (username, password, real_name, role, class_id, phone, status)
SELECT 'S2024104', @student_password, '何宇航', 'STUDENT', @class2, '13900001014', 1
WHERE NOT EXISTS (SELECT 1 FROM sys_user WHERE username = 'S2024104');

-- 2024会计学1班（4 人）
INSERT INTO sys_user (username, password, real_name, role, class_id, phone, status)
SELECT 'S2024201', @student_password, '宋佳琪', 'STUDENT', @class3, '13900001021', 1
WHERE NOT EXISTS (SELECT 1 FROM sys_user WHERE username = 'S2024201');
INSERT INTO sys_user (username, password, real_name, role, class_id, phone, status)
SELECT 'S2024202', @student_password, '唐明轩', 'STUDENT', @class3, '13900001022', 1
WHERE NOT EXISTS (SELECT 1 FROM sys_user WHERE username = 'S2024202');
INSERT INTO sys_user (username, password, real_name, role, class_id, phone, status)
SELECT 'S2024203', @student_password, '罗诗涵', 'STUDENT', @class3, '13900001023', 1
WHERE NOT EXISTS (SELECT 1 FROM sys_user WHERE username = 'S2024203');
INSERT INTO sys_user (username, password, real_name, role, class_id, phone, status)
SELECT 'S2024204', @student_password, '冯志强', 'STUDENT', @class3, '13900001024', 1
WHERE NOT EXISTS (SELECT 1 FROM sys_user WHERE username = 'S2024204');

-- 2. 旧书库存（演示"旧书满足"测算）---------------------------
-- 旧书库存正常由 D 模块的旧书回收验收产生，这里直接给出演示数据并补一条回收入库流水。
UPDATE textbook SET used_stock = 3
WHERE isbn = '9787111708113' AND used_stock = 0;
UPDATE textbook SET used_stock = 2
WHERE isbn = '9787565440454' AND used_stock = 0;

INSERT INTO inventory_record (textbook_id, change_type, quantity, before_stock, after_stock, ref_type, operator_id, remark)
SELECT t.id, 8, 3, 0, 3, 'RECYCLE', @admin, '演示数据：旧书回收入库'
FROM textbook t
WHERE t.isbn = '9787111708113'
  AND NOT EXISTS (SELECT 1 FROM inventory_record r WHERE r.textbook_id = t.id AND r.change_type = 8);

INSERT INTO inventory_record (textbook_id, change_type, quantity, before_stock, after_stock, ref_type, operator_id, remark)
SELECT t.id, 8, 2, 0, 2, 'RECYCLE', @admin, '演示数据：旧书回收入库'
FROM textbook t
WHERE t.isbn = '9787565440454'
  AND NOT EXISTS (SELECT 1 FROM inventory_record r WHERE r.textbook_id = t.id AND r.change_type = 8);

-- 3. 已通过审核的选用申请 ------------------------------------
-- 预计人数按演示名单填写，与计划人数分别统计。仅新建申报写入教学样例，旧库先执行 19 号升级。
-- 是否接受旧版只涉及版次，同版次的二手书仍可选。
SET @course1 = (SELECT id FROM course WHERE course_code = 'CS101' AND semester = '2026-2027-1');
SET @course2 = (SELECT id FROM course WHERE course_code = 'CS201' AND semester = '2026-2027-1');
SET @course3 = (SELECT id FROM course WHERE course_code = 'AC101' AND semester = '2026-2027-1');
SET @book1 = (SELECT id FROM textbook WHERE isbn = '9787111708113');
SET @book2 = (SELECT id FROM textbook WHERE isbn = '9787040406641');
SET @book3 = (SELECT id FROM textbook WHERE isbn = '9787565440454');
SET @teacher1 = (SELECT id FROM sys_user WHERE username = 'T2026001');
SET @teacher2 = (SELECT id FROM sys_user WHERE username = 'T2026002');

INSERT INTO textbook_selection (course_id, textbook_id, teacher_id, class_id, semester, student_count, reason, status, book_role, accept_old_edition, latest_use_date)
SELECT @course1, @book1, @teacher1, @class1, '2026-2027-1', 6, 'Java 程序设计课程指定教材', 1, 1, 0, '2027-01-15'
WHERE NOT EXISTS (SELECT 1 FROM textbook_selection WHERE course_id = @course1 AND class_id = @class1 AND semester = '2026-2027-1');

INSERT INTO textbook_selection (course_id, textbook_id, teacher_id, class_id, semester, student_count, reason, status, book_role, accept_old_edition, latest_use_date)
SELECT @course2, @book2, @teacher1, @class2, '2026-2027-1', 4, '数据库原理课程指定教材', 1, 2, 1, '2027-01-10'
WHERE NOT EXISTS (SELECT 1 FROM textbook_selection WHERE course_id = @course2 AND class_id = @class2 AND semester = '2026-2027-1');

INSERT INTO textbook_selection (course_id, textbook_id, teacher_id, class_id, semester, student_count, reason, status, book_role, accept_old_edition, latest_use_date)
SELECT @course3, @book3, @teacher2, @class3, '2026-2027-1', 4, '基础会计学课程指定教材', 1, 1, 1, '2027-01-12'
WHERE NOT EXISTS (SELECT 1 FROM textbook_selection WHERE course_id = @course3 AND class_id = @class3 AND semester = '2026-2027-1');

-- 配套的审核记录（教务通过）
INSERT INTO selection_review (selection_id, reviewer_id, result, comment)
SELECT s.id, @admin, 1, '同意选用'
FROM textbook_selection s
WHERE s.status = 1
  AND s.semester = '2026-2027-1'
  AND NOT EXISTS (SELECT 1 FROM selection_review r WHERE r.selection_id = s.id);

-- ============================================================
-- 说明：C 模块写库存流水时，除建表脚本已有的
--   2 新书发放出库 / 6 新书预占 / 7 新书预占释放 外，
-- 还约定了旧书相关的扩展类型：
--   10 旧书预占 / 11 旧书预占释放 / 12 旧书发放出库
-- D 模块做流水统计时需要一并识别 10/11/12。
-- ============================================================
