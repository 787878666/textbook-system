-- ============================================================
-- B 模块演示数据：教师教材选用申报 + 教务审核
-- 执行顺序：先执行 14_textbook_selection.sql，再执行本文件
-- 演示账号密码统一为：123456（数据库中存 BCrypt 密文）
-- ============================================================
USE textbook_db;

SET @teacher_password = '$2a$10$5NCIVGCgTr/sIEyhQGTJ/OabnK7lvwi4uH3jMwjpSci/3uI.MSIYW';

INSERT INTO sys_user (username, password, real_name, role, college, phone, status)
SELECT 'T2026001', @teacher_password, '张明', 'TEACHER', '计算机学院', '13800001001', 1
WHERE NOT EXISTS (SELECT 1 FROM sys_user WHERE username = 'T2026001');

INSERT INTO sys_user (username, password, real_name, role, college, phone, status)
SELECT 'T2026002', @teacher_password, '李华', 'TEACHER', '经济管理学院', '13800001002', 1
WHERE NOT EXISTS (SELECT 1 FROM sys_user WHERE username = 'T2026002');

INSERT INTO sys_class (class_no, class_name, college, major, grade, student_count)
SELECT 'SE2024-01', '2024软件工程1班', '计算机学院', '软件工程', 2024, 45
WHERE NOT EXISTS (SELECT 1 FROM sys_class WHERE class_no = 'SE2024-01');

INSERT INTO sys_class (class_no, class_name, college, major, grade, student_count)
SELECT 'SE2024-02', '2024软件工程2班', '计算机学院', '软件工程', 2024, 42
WHERE NOT EXISTS (SELECT 1 FROM sys_class WHERE class_no = 'SE2024-02');

INSERT INTO sys_class (class_no, class_name, college, major, grade, student_count)
SELECT 'AC2024-01', '2024会计学1班', '经济管理学院', '会计学', 2024, 40
WHERE NOT EXISTS (SELECT 1 FROM sys_class WHERE class_no = 'AC2024-01');

SET @teacher1 = (SELECT id FROM sys_user WHERE username = 'T2026001');
SET @teacher2 = (SELECT id FROM sys_user WHERE username = 'T2026002');
SET @class1 = (SELECT id FROM sys_class WHERE class_no = 'SE2024-01');
SET @class2 = (SELECT id FROM sys_class WHERE class_no = 'SE2024-02');
SET @class3 = (SELECT id FROM sys_class WHERE class_no = 'AC2024-01');

INSERT INTO course (course_code, course_name, college, credit, semester, teacher_id, class_id, status)
SELECT 'CS101', 'Java程序设计', '计算机学院', 4.0, '2026-2027-1', @teacher1, @class1, 1
WHERE NOT EXISTS (SELECT 1 FROM course WHERE course_code = 'CS101' AND semester = '2026-2027-1');

INSERT INTO course (course_code, course_name, college, credit, semester, teacher_id, class_id, status)
SELECT 'CS201', '数据库原理', '计算机学院', 3.5, '2026-2027-1', @teacher1, @class2, 1
WHERE NOT EXISTS (SELECT 1 FROM course WHERE course_code = 'CS201' AND semester = '2026-2027-1');

INSERT INTO course (course_code, course_name, college, credit, semester, teacher_id, class_id, status)
SELECT 'AC101', '基础会计学', '经济管理学院', 3.0, '2026-2027-1', @teacher2, @class3, 1
WHERE NOT EXISTS (SELECT 1 FROM course WHERE course_code = 'AC101' AND semester = '2026-2027-1');

INSERT INTO textbook (isbn, title, author, publisher, edition, price, new_stock, used_stock, status)
SELECT '9787111708113', 'Java核心技术 卷I（原书第12版）', '凯·S.霍斯特曼', '机械工业出版社', '第12版', 149.00, 50, 0, 1
WHERE NOT EXISTS (SELECT 1 FROM textbook WHERE isbn = '9787111708113');

INSERT INTO textbook (isbn, title, author, publisher, edition, price, new_stock, used_stock, status)
SELECT '9787040406641', '数据库系统概论（第5版）', '王珊、萨师煊', '高等教育出版社', '第5版', 42.00, 40, 0, 1
WHERE NOT EXISTS (SELECT 1 FROM textbook WHERE isbn = '9787040406641');

INSERT INTO textbook (isbn, title, author, publisher, edition, price, new_stock, used_stock, status)
SELECT '9787565440454', '基础会计（第7版）', '陈国辉、迟旭升', '东北财经大学出版社', '第7版', 49.00, 30, 0, 1
WHERE NOT EXISTS (SELECT 1 FROM textbook WHERE isbn = '9787565440454');
