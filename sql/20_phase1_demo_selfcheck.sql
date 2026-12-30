-- ============================================================
-- 第一阶段演示数据只读自检（MySQL 8）
-- 不插入、不更新、不删除任何数据。请在已按 14→15→16唯一索引→16演示→17→19
-- 初始化的演示库执行；旧库先执行 sql/19_selection_teaching_fields.sql。
-- 结果中 status 为 OK 表示该行符合演示样例，CHECK 表示缺失或不一致。
-- 计划人数来自班级表 student_count，是教学计划值，不是登录账号数；
-- 在册启用人数只统计 sys_user 中 role=STUDENT 且 status=1 的账号；
-- 已申报预计用书人数来自 textbook_selection.student_count，是教师申报的估计值。
-- “是否接受旧版”只针对旧版次；不接受旧版（0）不等于禁止同版次二手书。
-- ============================================================

-- 1. 演示账号：学号/工号、角色、启用状态和班级。
WITH expected_accounts AS (
    SELECT 'admin' AS username, 'ADMIN' AS role, CAST(NULL AS CHAR(30)) AS class_no, 1 AS enabled
    UNION ALL SELECT 'T2026001', 'TEACHER', NULL, 1
    UNION ALL SELECT 'T2026002', 'TEACHER', NULL, 1
    UNION ALL SELECT 'S2024001', 'STUDENT', 'SE2024-01', 1
    UNION ALL SELECT 'S2024002', 'STUDENT', 'SE2024-01', 1
    UNION ALL SELECT 'S2024003', 'STUDENT', 'SE2024-01', 1
    UNION ALL SELECT 'S2024004', 'STUDENT', 'SE2024-01', 1
    UNION ALL SELECT 'S2024005', 'STUDENT', 'SE2024-01', 1
    UNION ALL SELECT 'S2024006', 'STUDENT', 'SE2024-01', 1
    UNION ALL SELECT 'S2024101', 'STUDENT', 'SE2024-02', 1
    UNION ALL SELECT 'S2024102', 'STUDENT', 'SE2024-02', 1
    UNION ALL SELECT 'S2024103', 'STUDENT', 'SE2024-02', 1
    UNION ALL SELECT 'S2024104', 'STUDENT', 'SE2024-02', 1
    UNION ALL SELECT 'S2024201', 'STUDENT', 'AC2024-01', 1
    UNION ALL SELECT 'S2024202', 'STUDENT', 'AC2024-01', 1
    UNION ALL SELECT 'S2024203', 'STUDENT', 'AC2024-01', 1
    UNION ALL SELECT 'S2024204', 'STUDENT', 'AC2024-01', 1
)
SELECT e.username, e.role AS expected_role, u.role AS actual_role,
       e.enabled AS expected_enabled, u.status AS actual_status,
       e.class_no AS expected_class_no, cl.class_no AS actual_class_no,
       CASE WHEN u.id IS NOT NULL
                  AND u.role = e.role
                  AND u.status = e.enabled
                  AND ((e.class_no IS NULL AND cl.class_no IS NULL) OR cl.class_no = e.class_no)
            THEN 'OK' ELSE 'CHECK' END AS status
FROM expected_accounts e
LEFT JOIN sys_user u ON u.username = e.username
LEFT JOIN sys_class cl ON cl.id = u.class_id
ORDER BY e.role, e.username;

-- 2. 教师课程：授课教师、课程编号、班级和启用状态。
WITH expected_courses AS (
    SELECT 'T2026001' AS teacher_username, 'CS101' AS course_code, 'SE2024-01' AS class_no, '2026-2027-1' AS semester
    UNION ALL SELECT 'T2026001', 'CS201', 'SE2024-02', '2026-2027-1'
    UNION ALL SELECT 'T2026002', 'AC101', 'AC2024-01', '2026-2027-1'
)
SELECT e.teacher_username, e.course_code, e.class_no, e.semester,
       CASE WHEN u.id IS NOT NULL AND u.role = 'TEACHER' AND u.status = 1
                  AND c.id IS NOT NULL AND c.status = 1 AND c.class_id = cl.id
            THEN 'OK' ELSE 'CHECK' END AS status
FROM expected_courses e
LEFT JOIN sys_user u ON u.username = e.teacher_username
LEFT JOIN course c ON c.course_code = e.course_code AND c.semester = e.semester AND c.teacher_id = u.id
LEFT JOIN sys_class cl ON cl.id = c.class_id AND cl.class_no = e.class_no
ORDER BY e.teacher_username, e.course_code;

-- 3. 班级口径：计划人数、在册启用学生、已申报预计用书人数分开显示。
WITH expected_rosters AS (
    SELECT 'SE2024-01' AS class_no, 6 AS expected_demo_students, 6 AS expected_declared_students
    UNION ALL SELECT 'SE2024-02', 4, 4
    UNION ALL SELECT 'AC2024-01', 4, 4
), counts AS (
    SELECT e.class_no, e.expected_demo_students, e.expected_declared_students,
           cl.student_count AS planned_student_count,
           COUNT(u.id) AS enrolled_enabled_students,
           (SELECT COALESCE(SUM(s.student_count), 0)
              FROM textbook_selection s JOIN course c ON c.id = s.course_id
             WHERE c.class_id = cl.id AND s.semester = '2026-2027-1' AND s.status = 1) AS declared_estimated_students
    FROM expected_rosters e
    LEFT JOIN sys_class cl ON cl.class_no = e.class_no
    LEFT JOIN sys_user u ON u.class_id = cl.id AND u.role = 'STUDENT' AND u.status = 1
    GROUP BY e.class_no, e.expected_demo_students, e.expected_declared_students, cl.id, cl.student_count
)
SELECT class_no, planned_student_count, enrolled_enabled_students, expected_demo_students,
       declared_estimated_students, expected_declared_students,
       CASE WHEN enrolled_enabled_students = expected_demo_students
                  AND declared_estimated_students = expected_declared_students
                  AND planned_student_count IS NOT NULL
            THEN 'OK' ELSE 'CHECK' END AS status
FROM counts
ORDER BY class_no;

-- 4. 申报版本样例：批准状态、教材版次、教材性质、旧版要求、最晚用书日。
WITH expected_selections AS (
    SELECT 'T2026001' AS teacher_username, 'CS101' AS course_code, 'SE2024-01' AS class_no,
           '9787111708113' AS isbn, '第12版' AS edition, 1 AS book_role, 0 AS accept_old_edition,
           CAST('2027-01-15' AS DATE) AS latest_use_date
    UNION ALL SELECT 'T2026001', 'CS201', 'SE2024-02', '9787040406641', '第5版', 2, 1, CAST('2027-01-10' AS DATE)
    UNION ALL SELECT 'T2026002', 'AC101', 'AC2024-01', '9787565440454', '第7版', 1, 1, CAST('2027-01-12' AS DATE)
)
SELECT e.course_code, e.class_no, e.teacher_username, e.edition AS expected_edition, t.edition AS actual_edition,
       e.book_role AS expected_book_role, s.book_role AS actual_book_role,
       e.accept_old_edition AS expected_accept_old_edition, s.accept_old_edition AS actual_accept_old_edition,
       e.latest_use_date AS expected_latest_use_date, s.latest_use_date AS actual_latest_use_date,
       CASE WHEN s.id IS NOT NULL AND s.status = 1 AND t.isbn = e.isbn
                  AND t.edition = e.edition
                  AND s.book_role = e.book_role
                  AND s.accept_old_edition = e.accept_old_edition
                  AND s.latest_use_date = e.latest_use_date
            THEN 'OK' ELSE 'CHECK' END AS status
FROM expected_selections e
LEFT JOIN sys_user u ON u.username = e.teacher_username
LEFT JOIN course c ON c.course_code = e.course_code AND c.semester = '2026-2027-1' AND c.teacher_id = u.id
LEFT JOIN sys_class cl ON cl.id = c.class_id AND cl.class_no = e.class_no
LEFT JOIN textbook_selection s ON s.course_id = c.id AND s.class_id = cl.id
                               AND s.semester = '2026-2027-1' AND s.teacher_id = u.id AND s.status = 1
LEFT JOIN textbook t ON t.id = s.textbook_id
ORDER BY e.course_code;

-- 5. 旧版要求与同版二手书：CS101 的 accept_old_edition=0 只表示不接受旧版次；
--    同版次第12版的二手旧书仍可作为 C 模块旧书供给（示例库存 used_stock 来自 16 号脚本）。
SELECT t.isbn, t.edition, s.accept_old_edition, t.used_stock,
       '同版二手不受 accept_old_edition 禁用' AS rule_note,
       CASE WHEN t.edition = '第12版' AND s.accept_old_edition = 0 AND t.used_stock > 0
            THEN 'OK' ELSE 'CHECK' END AS status
FROM textbook_selection s
JOIN course c ON c.id = s.course_id
JOIN sys_user u ON u.id = s.teacher_id
JOIN textbook t ON t.id = s.textbook_id
WHERE c.course_code = 'CS101' AND s.semester = '2026-2027-1' AND s.status = 1
  AND u.username = 'T2026001';
