package com.example.textbook.mapper;

import com.example.textbook.dto.Phase2CampusRequests.*;
import com.example.textbook.entity.Textbook;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

public interface Phase2CampusMapper {

    // 还没有发布书单的课程也能提交需求。生成名单后，以名单为准。
    @Select("""
            SELECT c.id AS courseId, c.course_code AS courseCode, c.course_name AS courseName, c.semester
            FROM course c JOIN sys_user u ON u.id=#{studentId}
            LEFT JOIN course_roster_snapshot sn ON sn.course_id=c.id
            WHERE c.status=1 AND u.role='STUDENT' AND u.status=1
              AND ((sn.course_id IS NULL AND c.class_id=u.class_id) OR
                  EXISTS(SELECT 1 FROM course_roster r WHERE r.course_id=c.id AND r.student_id=u.id AND r.status=1))
            ORDER BY c.semester DESC, c.course_code, c.id
            """)
    List<Map<String, Object>> studentCaseCourses(@Param("studentId") Long studentId);

    // ------------------------------------------------------------------
    // 通知、用户与首页
    // ------------------------------------------------------------------
    @Insert("""
            INSERT INTO notification (user_id, title, content, biz_type, biz_id, target_path, is_read, created_at)
            VALUES (#{userId}, #{title}, #{content}, #{bizType}, #{bizId}, #{targetPath}, 0, NOW())
            """)
    int insertNotification(@Param("userId") Long userId,
                           @Param("title") String title,
                           @Param("content") String content,
                           @Param("bizType") String bizType,
                           @Param("bizId") Long bizId,
                           @Param("targetPath") String targetPath);

    @Select("""
            <script>
            SELECT id, title, content, biz_type AS bizType, biz_id AS bizId, target_path AS targetPath,
                   is_read AS isRead, created_at AS createdAt, read_at AS readAt
            FROM notification
            WHERE user_id = #{userId}
            <if test="unreadOnly"> AND is_read = 0</if>
            ORDER BY created_at DESC, id DESC
            <if test="limit != null"> LIMIT #{limit}</if>
            </script>
            """)
    List<NotificationVO> selectNotifications(@Param("userId") Long userId,
                                             @Param("unreadOnly") boolean unreadOnly,
                                             @Param("limit") Integer limit);

    @Select("SELECT id, user_id AS userId, is_read AS isRead FROM notification WHERE id = #{id}")
    Map<String, Object> selectNotificationOwner(@Param("id") Long id);

    @Update("UPDATE notification SET is_read = 1, read_at = COALESCE(read_at, NOW()) WHERE id = #{id} AND user_id = #{userId}")
    int markNotificationRead(@Param("id") Long id, @Param("userId") Long userId);

    @Update("UPDATE notification SET is_read = 1, read_at = COALESCE(read_at, NOW()) WHERE user_id = #{userId} AND is_read = 0")
    int markAllNotificationsRead(@Param("userId") Long userId);

    @Select("SELECT COUNT(*) FROM notification WHERE user_id = #{userId} AND is_read = 0")
    long countUnreadNotifications(@Param("userId") Long userId);

    @Select("""
            SELECT id, username, real_name AS realName, role, class_id AS classId, college, status
            FROM sys_user WHERE id = #{id}
            """)
    UserBrief selectUserBasic(@Param("id") Long id);

    @Select("""
            SELECT id, username, real_name AS realName, role, class_id AS classId, college, status
            FROM sys_user WHERE id = #{id} FOR UPDATE
            """)
    UserBrief selectUserBasicForUpdate(@Param("id") Long id);

    @Select("""
            SELECT id, username, real_name AS realName, role, class_id AS classId, college, status
            FROM sys_user WHERE role = 'TEACHER' AND status = 1 ORDER BY id ASC
            """)
    List<UserBrief> selectEnabledTeachers();

    @Select("SELECT id FROM sys_user WHERE role = 'ADMIN' AND status = 1 ORDER BY id ASC")
    List<Long> selectEnabledAdminIds();

    @Select("""
            SELECT id, username, real_name AS realName, role, class_id AS classId, college, status
            FROM sys_user
            WHERE username = #{username} AND role = 'TEACHER' AND status = 1
            LIMIT 1
            """)
    UserBrief selectEnabledTeacherByUsername(@Param("username") String username);

    @Select("""
            SELECT id, class_no AS classNo, class_name AS className, college, major, grade,
                   student_count AS studentCount
            FROM sys_class ORDER BY class_no ASC, id ASC
            """)
    List<ClassOption> selectClassOptions();

    @Select("""
            SELECT id, class_no AS classNo, class_name AS className, college, major, grade,
                   student_count AS studentCount
            FROM sys_class WHERE id = #{id}
            """)
    ClassOption selectClassById(@Param("id") Long id);

    @Select("""
            SELECT id, class_no AS classNo, class_name AS className, college, major, grade,
                   student_count AS studentCount
            FROM sys_class WHERE class_no = #{classNo} LIMIT 1
            """)
    ClassOption selectClassByNo(@Param("classNo") String classNo);

    @Select("""
            SELECT id, class_no AS classNo, class_name AS className, college, major, grade,
                   student_count AS studentCount
            FROM sys_class WHERE class_name = #{className} ORDER BY id ASC
            """)
    List<ClassOption> selectClassesByName(@Param("className") String className);

    @Select("SELECT DISTINCT semester FROM course WHERE semester IS NOT NULL AND semester != '' ORDER BY semester DESC")
    List<String> selectExistingSemesters();

    @Select("""
            <script>
            SELECT COUNT(*) FROM course
            WHERE course_code = #{courseCode} AND semester = #{semester}
            <if test="excludeId != null"> AND id != #{excludeId}</if>
            </script>
            """)
    long countCourseByCodeSemester(@Param("courseCode") String courseCode,
                                   @Param("semester") String semester,
                                   @Param("excludeId") Long excludeId);

    @Select("""
            SELECT id, course_code AS courseCode, course_name AS courseName, college, credit, semester,
                   teacher_id AS teacherId, class_id AS classId, status
            FROM course WHERE id = #{id}
            """)
    CourseRow selectCourseById(@Param("id") Long id);

    @Select("""
            SELECT id, course_code AS courseCode, course_name AS courseName, college, credit, semester,
                   teacher_id AS teacherId, class_id AS classId, status
            FROM course WHERE id = #{id} FOR UPDATE
            """)
    CourseRow selectCourseForUpdate(@Param("id") Long id);

    @Insert("""
            INSERT INTO course (course_code, course_name, college, credit, semester, teacher_id, class_id, status, create_time, update_time)
            VALUES (#{courseCode}, #{courseName}, #{college}, #{credit}, #{semester}, #{teacherId}, #{classId}, #{status}, NOW(), NOW())
            """)
    int insertCourse(CourseRow row);

    @Update("""
            UPDATE course
            SET course_code = #{courseCode}, course_name = #{courseName}, college = #{college},
                credit = #{credit}, semester = #{semester}, teacher_id = #{teacherId},
                class_id = #{classId}, status = #{status}, update_time = NOW()
            WHERE id = #{id}
            """)
    int updateCourse(CourseRow row);

    @Update("UPDATE course SET status = #{status}, update_time = NOW() WHERE id = #{id}")
    int updateCourseStatus(@Param("id") Long id, @Param("status") Integer status);

    @Select("SELECT LAST_INSERT_ID()")
    Long lastInsertId();

    @Select("""
            <script>
            SELECT c.id, c.course_code AS courseCode, c.course_name AS courseName, c.college, c.credit,
                   c.semester, c.teacher_id AS teacherId, u.real_name AS teacherName,
                   COALESCE(c.class_id, (SELECT s.class_id FROM textbook_selection s WHERE s.course_id = c.id ORDER BY s.id DESC LIMIT 1)) AS classId,
                   cl.class_no AS classNo, cl.class_name AS className, cl.student_count AS studentCount,
                   c.status,
                   CASE WHEN EXISTS (SELECT 1 FROM course_roster_snapshot sn WHERE sn.course_id = c.id) THEN TRUE ELSE FALSE END AS rosterSnapshotted,
                   (SELECT COUNT(*) FROM course_roster r WHERE r.course_id = c.id AND r.status = 1) AS rosterActiveCount
            FROM course c
            LEFT JOIN sys_user u ON u.id = c.teacher_id
            LEFT JOIN sys_class cl ON cl.id = COALESCE(c.class_id,
                (SELECT s2.class_id FROM textbook_selection s2 WHERE s2.course_id = c.id ORDER BY s2.id DESC LIMIT 1))
            WHERE 1 = 1
            <if test="semester != null and semester != ''"> AND c.semester = #{semester}</if>
            <if test="keyword != null and keyword != ''">
                AND (c.course_code LIKE CONCAT('%', #{keyword}, '%')
                     OR c.course_name LIKE CONCAT('%', #{keyword}, '%')
                     OR c.college LIKE CONCAT('%', #{keyword}, '%')
                     OR u.real_name LIKE CONCAT('%', #{keyword}, '%')
                     OR u.username LIKE CONCAT('%', #{keyword}, '%')
                     OR cl.class_no LIKE CONCAT('%', #{keyword}, '%')
                     OR cl.class_name LIKE CONCAT('%', #{keyword}, '%'))
            </if>
            ORDER BY c.id DESC
            </script>
            """)
    List<CourseOfferingVO> selectCourseOfferings(@Param("semester") String semester,
                                                  @Param("keyword") String keyword);

    // ------------------------------------------------------------------
    // 名单快照
    // ------------------------------------------------------------------
    @Select("""
            SELECT id, course_id AS courseId, initialized_by AS initializedBy,
                   initialized_at AS initializedAt, source_count AS sourceCount
            FROM course_roster_snapshot WHERE course_id = #{courseId}
            """)
    RosterSnapshotRow selectRosterSnapshot(@Param("courseId") Long courseId);

    @Insert("""
            INSERT INTO course_roster_snapshot (course_id, initialized_by, initialized_at, source_count)
            VALUES (#{courseId}, #{initializedBy}, NOW(), #{sourceCount})
            """)
    int insertRosterSnapshot(@Param("courseId") Long courseId,
                             @Param("initializedBy") Long initializedBy,
                             @Param("sourceCount") int sourceCount);

    @Select("""
            SELECT class_id FROM textbook_selection
            WHERE course_id = #{courseId} AND class_id IS NOT NULL
            ORDER BY (status = 1) DESC, id DESC LIMIT 1
            """)
    Long selectFallbackClassId(@Param("courseId") Long courseId);

    @Select("""
            SELECT u.id AS studentId, u.username AS studentNo, u.real_name AS studentName,
                   cl.id AS classId, cl.class_no AS classNo, cl.class_name AS className
            FROM sys_user u
            LEFT JOIN sys_class cl ON cl.id = u.class_id
            WHERE u.class_id = #{classId} AND u.role = 'STUDENT' AND u.status = 1
            ORDER BY u.id ASC
            """)
    List<RosterSeedRow> selectEnabledStudentsByClassId(@Param("classId") Long classId);

    @Insert("""
            INSERT INTO course_roster
                (course_id, student_id, student_no, student_name, class_id, class_no, class_name,
                 source, status, reason, created_by, created_at, updated_at)
            VALUES
                (#{courseId}, #{studentId}, #{studentNo}, #{studentName}, #{classId}, #{classNo}, #{className},
                 #{source}, #{status}, #{reason}, #{createdBy}, NOW(), NOW())
            """)
    int insertRosterRow(RosterWriteRow row);

    @Update("""
            UPDATE course_roster SET status = 1, source = #{source}, reason = #{reason}, updated_at = NOW()
            WHERE course_id = #{courseId} AND student_id = #{studentId}
            """)
    int updateRosterActivate(@Param("courseId") Long courseId,
                             @Param("studentId") Long studentId,
                             @Param("source") String source,
                             @Param("reason") String reason);

    @Update("""
            UPDATE course_roster SET status = 0, reason = #{reason}, updated_at = NOW()
            WHERE course_id = #{courseId} AND student_id = #{studentId}
            """)
    int updateRosterInactive(@Param("courseId") Long courseId,
                             @Param("studentId") Long studentId,
                             @Param("reason") String reason);

    @Select("SELECT * FROM course_roster WHERE course_id = #{courseId} AND student_id = #{studentId} FOR UPDATE")
    RosterRow selectRosterForUpdate(@Param("courseId") Long courseId, @Param("studentId") Long studentId);

    @Select("SELECT * FROM course_roster WHERE course_id = #{courseId} AND student_id = #{studentId}")
    RosterRow selectRosterRow(@Param("courseId") Long courseId, @Param("studentId") Long studentId);

    @Insert("""
            INSERT INTO course_roster_change (course_id, student_id, action, reason, from_course_id, actor_id, created_at)
            VALUES (#{courseId}, #{studentId}, #{action}, #{reason}, #{fromCourseId}, #{actorId}, NOW())
            """)
    int insertRosterChange(@Param("courseId") Long courseId,
                           @Param("studentId") Long studentId,
                           @Param("action") String action,
                           @Param("reason") String reason,
                           @Param("fromCourseId") Long fromCourseId,
                           @Param("actorId") Long actorId);

    @Select("""
            SELECT r.id AS rosterId, r.student_id AS studentId, r.student_no AS studentNo,
                   r.student_name AS studentName, r.class_id AS classId, r.class_no AS classNo,
                   r.class_name AS className, r.source, r.status, r.reason, r.updated_at AS updatedAt
            FROM course_roster r
            WHERE r.course_id = #{courseId}
            ORDER BY r.student_no ASC, r.student_id ASC
            """)
    List<RosterStudentVO> selectRosterStudents(@Param("courseId") Long courseId);

    @Select("""
            SELECT ch.id, ch.student_id AS studentId,
                   COALESCE(r.student_name, u.real_name) AS studentName,
                   ch.action, ch.reason, ch.from_course_id AS fromCourseId,
                   a.real_name AS actorName, ch.created_at AS createdAt
            FROM course_roster_change ch
            LEFT JOIN course_roster r ON r.course_id = ch.course_id AND r.student_id = ch.student_id
            LEFT JOIN sys_user u ON u.id = ch.student_id
            LEFT JOIN sys_user a ON a.id = ch.actor_id
            WHERE ch.course_id = #{courseId}
            ORDER BY ch.created_at DESC, ch.id DESC
            """)
    List<RosterChangeVO> selectRosterChanges(@Param("courseId") Long courseId);

    @Select("SELECT COUNT(*) FROM course_roster WHERE course_id = #{courseId} AND status = 1")
    long countActiveRoster(@Param("courseId") Long courseId);

    @Select("""
            SELECT CASE
                WHEN EXISTS (SELECT 1 FROM course_roster_snapshot sn WHERE sn.course_id = #{courseId})
                    THEN (SELECT COUNT(*) FROM course_roster r WHERE r.course_id = #{courseId} AND r.status = 1)
                ELSE (SELECT COUNT(*) FROM sys_user u
                      WHERE u.role = 'STUDENT' AND u.status = 1 AND u.class_id = #{classId})
            END
            """)
    long countEffectiveRoster(@Param("courseId") Long courseId, @Param("classId") Long classId);

    @Select("""
            SELECT CASE
                WHEN EXISTS (SELECT 1 FROM course_roster_snapshot sn WHERE sn.course_id = #{courseId})
                    THEN (SELECT COUNT(*) FROM course_roster r
                          WHERE r.course_id = #{courseId} AND r.status = 1
                            AND NOT EXISTS (SELECT 1 FROM student_textbook st WHERE st.order_item_id = #{orderItemId} AND st.student_id = r.student_id)
                            AND NOT EXISTS (SELECT 1 FROM student_self_supply ss WHERE ss.order_item_id = #{orderItemId} AND ss.student_id = r.student_id)
                            AND NOT EXISTS (SELECT 1 FROM old_waitlist w WHERE w.order_item_id = #{orderItemId} AND w.student_id = r.student_id))
                ELSE (SELECT COUNT(*) FROM sys_user u
                      WHERE u.role = 'STUDENT' AND u.status = 1 AND u.class_id = #{classId}
                        AND NOT EXISTS (SELECT 1 FROM student_textbook st WHERE st.order_item_id = #{orderItemId} AND st.student_id = u.id)
                        AND NOT EXISTS (SELECT 1 FROM student_self_supply ss WHERE ss.order_item_id = #{orderItemId} AND ss.student_id = u.id)
                        AND NOT EXISTS (SELECT 1 FROM old_waitlist w WHERE w.order_item_id = #{orderItemId} AND w.student_id = u.id))
            END
            """)
    long countUnresponsive(@Param("courseId") Long courseId,
                           @Param("classId") Long classId,
                           @Param("orderItemId") Long orderItemId);

    @Select("""
            SELECT r.student_id FROM course_roster r
            JOIN course_roster_snapshot sn ON sn.course_id = r.course_id
            WHERE r.course_id = #{courseId} AND r.status = 1
            UNION
            SELECT u.id FROM sys_user u
            WHERE u.role = 'STUDENT' AND u.status = 1 AND u.class_id = #{classId}
              AND NOT EXISTS (SELECT 1 FROM course_roster_snapshot sn2 WHERE sn2.course_id = #{courseId})
            """)
    List<Long> selectRosterRecipientIds(@Param("courseId") Long courseId, @Param("classId") Long classId);

    // ------------------------------------------------------------------
    // 教师工作台、复用、教学申请
    // ------------------------------------------------------------------
    @Select("""
            SELECT c.id AS courseId, c.course_code AS courseCode, c.course_name AS courseName, c.semester,
                   COALESCE(c.class_id, (SELECT s.class_id FROM textbook_selection s WHERE s.course_id = c.id ORDER BY s.id DESC LIMIT 1)) AS classId,
                   cl.class_no AS classNo, cl.class_name AS className
            FROM course c
            LEFT JOIN sys_class cl ON cl.id = COALESCE(c.class_id,
                (SELECT s2.class_id FROM textbook_selection s2 WHERE s2.course_id = c.id ORDER BY s2.id DESC LIMIT 1))
            WHERE c.teacher_id = #{teacherId} AND c.status = 1
            ORDER BY c.id DESC
            """)
    List<TeacherCourseVO> selectTeacherActiveCourses(@Param("teacherId") Long teacherId);

    @Select("""
            SELECT c.id AS courseId, b.id AS batchId, b.batch_no AS batchNo, b.status AS batchStatus,
                   b.flow_mode AS flowMode, oi.id AS orderItemId, s.id AS selectionId, t.id AS textbookId,
                   t.title AS title, t.edition AS edition, t.isbn AS isbn,
                   s.latest_use_date AS latestUseDate, s.book_role AS bookRole,
                   ds.roster_qty AS rosterCount, ds.unresponsive_qty AS unresponsiveCount,
                   CASE WHEN ds.id IS NOT NULL THEN ds.roster_qty - ds.unresponsive_qty
                   ELSE ((SELECT COUNT(DISTINCT st.student_id) FROM student_textbook st WHERE st.order_item_id = oi.id)
                    + (SELECT COUNT(*) FROM student_self_supply ss WHERE ss.order_item_id = oi.id
                       AND NOT EXISTS (SELECT 1 FROM student_textbook st2 WHERE st2.order_item_id = oi.id AND st2.student_id = ss.student_id))) END AS respondedCount,
                   (SELECT COUNT(*) FROM student_textbook st WHERE st.order_item_id = oi.id AND st.pay_status = 1) AS paidCount,
                   (SELECT COUNT(*) FROM student_textbook st WHERE st.order_item_id = oi.id AND st.pay_status = 1 AND st.book_type = 1) AS paidNewCount,
                   (SELECT COUNT(*) FROM student_textbook st WHERE st.order_item_id = oi.id AND st.pay_status = 1 AND st.book_type = 2) AS paidOldCount,
                   (SELECT COUNT(*) FROM student_self_supply ss WHERE ss.order_item_id = oi.id) AS selfCount,
                   COALESCE(ds.unpaid_qty, (SELECT COUNT(*) FROM student_textbook st WHERE st.order_item_id = oi.id AND st.pay_status = 0)) AS unpaidCount,
                   CASE WHEN b.flow_mode = 1 THEN
                       CASE WHEN ds.id IS NULL THEN 0 ELSE
                           COALESCE((SELECT SUM(ps.received_qty) FROM purchase_source ps
                                     WHERE ps.settlement_id = ds.id), 0) END
                   ELSE CASE WHEN oi.status >= 2 THEN COALESCE(oi.purchase_qty, 0) ELSE 0 END END AS arrivedQty,
                   CASE WHEN b.flow_mode = 1 THEN COALESCE(ds.purchase_new_qty, 0) ELSE COALESCE(oi.purchase_qty, 0) END AS procurementQty,
                   CASE WHEN b.flow_mode = 1 THEN
                       GREATEST(COALESCE(ds.purchase_new_qty, 0) - COALESCE(ds.cancelled_purchase_qty, 0)
                         - COALESCE((SELECT SUM(ps.received_qty) FROM purchase_source ps
                                     WHERE ps.settlement_id = ds.id), 0), 0)
                   ELSE CASE WHEN oi.status < 2 AND COALESCE(oi.purchase_qty, 0) > 0 THEN oi.purchase_qty ELSE 0 END END AS shortageQty,
                   (SELECT COALESCE(SUM(r.quantity), 0) FROM stock_reservation r
                    WHERE r.order_item_id = oi.id AND r.supplement_order_id IS NULL AND r.status IN ('HELD', 'OFFICIAL')) AS lockedForItemQty,
                   (SELECT COUNT(*) FROM student_textbook st WHERE st.order_item_id = oi.id AND st.receive_status = 1) AS deliveredCount,
                   t.new_stock - t.new_locked_stock AS newAvailable,
                   t.used_stock - t.used_locked_stock AS usedAvailable,
                   (SELECT COUNT(*) FROM service_case sc
                    WHERE sc.course_id = c.id AND sc.category IN ('WRONG_EDITION', 'MISSING_BOOK')
                      AND sc.status IN ('SUBMITTED', 'ACCEPTED', 'NEED_INFO')) AS questionCount,
                   COALESCE(c.class_id, s.class_id) AS effectiveClassId
            FROM order_item oi
            JOIN order_batch b ON b.id = oi.batch_id
            JOIN textbook_selection s ON s.id = oi.selection_id
            JOIN course c ON c.id = s.course_id
            JOIN textbook t ON t.id = s.textbook_id
            LEFT JOIN demand_settlement ds ON ds.order_item_id = oi.id
            WHERE c.teacher_id = #{teacherId} AND c.status = 1
            ORDER BY c.id DESC, b.id DESC, oi.id DESC
            """)
    List<TeacherCourseItemVO> selectTeacherCourseItems(@Param("teacherId") Long teacherId);

    @Select("""
            SELECT s.id AS selectionId, s.course_id AS courseId, c.course_code AS courseCode,
                   c.course_name AS courseName, s.semester, s.textbook_id AS textbookId,
                   t.title AS title, t.edition AS edition, t.isbn AS isbn, t.publisher AS publisher,
                   s.book_role AS bookRole, s.accept_old_edition AS acceptOldEdition,
                   s.latest_use_date AS latestUseDate, s.reason
            FROM textbook_selection s
            JOIN course c ON c.id = s.course_id
            JOIN textbook t ON t.id = s.textbook_id
            WHERE s.teacher_id = #{teacherId} AND s.status = 1 AND s.active_version = 1
            ORDER BY s.id DESC
            """)
    List<ReusableVO> selectReusableSelections(@Param("teacherId") Long teacherId);

    @Select("SELECT * FROM textbook_selection WHERE id = #{id}")
    SelectionRow selectSelectionRowById(@Param("id") Long id);

    @Select("SELECT * FROM textbook_selection WHERE id = #{id} FOR UPDATE")
    SelectionRow selectSelectionRowForUpdate(@Param("id") Long id);

    @Select("""
            SELECT COUNT(*) FROM textbook_selection
            WHERE course_id = #{courseId} AND textbook_id = #{textbookId}
              AND (status = 0 OR (status = 1 AND active_version = 1))
            """)
    long countSelectionDuplicateForReuse(@Param("courseId") Long courseId, @Param("textbookId") Long textbookId);

    @Insert("""
            INSERT INTO textbook_selection
                (course_id, textbook_id, teacher_id, class_id, semester, student_count, reason,
                 book_role, accept_old_edition, latest_use_date, status, active_version, submit_time, create_time, update_time)
            VALUES
                (#{courseId}, #{textbookId}, #{teacherId}, #{classId}, #{semester}, #{studentCount}, #{reason},
                 #{bookRole}, #{acceptOldEdition}, #{latestUseDate}, #{status}, #{activeVersion}, NOW(), NOW(), NOW())
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertSelectionCopy(SelectionRow row);

    @Select("SELECT COUNT(*) FROM teaching_edition_request WHERE selection_id = #{selectionId} AND status = 0")
    long countPendingEditionRequest(@Param("selectionId") Long selectionId);

    @Insert("""
            INSERT INTO teaching_textbook_request
                (course_id, teacher_id, title, author, isbn, publisher, edition, price, reason, status, created_at, updated_at)
            VALUES
                (#{courseId}, #{teacherId}, #{title}, #{author}, #{isbn}, #{publisher}, #{edition}, #{price}, #{reason}, 0, NOW(), NOW())
            """)
    int insertTextbookRequest(@Param("courseId") Long courseId,
                              @Param("teacherId") Long teacherId,
                              @Param("title") String title,
                              @Param("author") String author,
                              @Param("isbn") String isbn,
                              @Param("publisher") String publisher,
                              @Param("edition") String edition,
                              @Param("price") BigDecimal price,
                              @Param("reason") String reason);

    @Select("""
            <script>
            SELECT r.id, r.course_id AS courseId, r.teacher_id AS teacherId, r.title, r.author, r.isbn,
                   r.publisher, r.edition, r.price, r.reason, r.status, r.review_comment AS reviewComment,
                   r.reviewer_id AS reviewerId, r.reviewed_at AS reviewedAt, r.textbook_id AS textbookId,
                   r.created_at AS createdAt, r.updated_at AS updatedAt,
                   c.course_name AS courseName, tu.real_name AS teacherName, rv.real_name AS reviewerName
            FROM teaching_textbook_request r
            LEFT JOIN course c ON c.id = r.course_id
            LEFT JOIN sys_user tu ON tu.id = r.teacher_id
            LEFT JOIN sys_user rv ON rv.id = r.reviewer_id
            WHERE 1 = 1
            <if test="teacherId != null"> AND r.teacher_id = #{teacherId}</if>
            <if test="status != null"> AND r.status = #{status}</if>
            ORDER BY r.id DESC
            </script>
            """)
    List<TextbookRequestVO> selectTextbookRequests(@Param("teacherId") Long teacherId, @Param("status") Integer status);

    @Select("SELECT * FROM teaching_textbook_request WHERE id = #{id} FOR UPDATE")
    TextbookRequestVO selectTextbookRequestForUpdate(@Param("id") Long id);

    @Select("SELECT * FROM textbook WHERE isbn = #{isbn} LIMIT 1 FOR UPDATE")
    Textbook selectTextbookByIsbn(@Param("isbn") String isbn);

    @Select("SELECT * FROM textbook WHERE id = #{id}")
    Textbook selectTextbookById(@Param("id") Long id);

    @Insert("""
            INSERT INTO textbook
                (isbn, title, author, publisher, edition, price, new_stock, new_locked_stock, used_stock, used_locked_stock, status, create_time, update_time)
            VALUES
                (#{isbn}, #{title}, #{author}, #{publisher}, #{edition}, #{price}, 0, 0, 0, 0, 1, NOW(), NOW())
            """)
    int insertNewTextbook(@Param("isbn") String isbn,
                          @Param("title") String title,
                          @Param("author") String author,
                          @Param("publisher") String publisher,
                          @Param("edition") String edition,
                          @Param("price") BigDecimal price);

    @Update("""
            UPDATE teaching_textbook_request
            SET status = 1, textbook_id = #{textbookId}, review_comment = #{comment},
                reviewer_id = #{reviewerId}, reviewed_at = NOW(), updated_at = NOW()
            WHERE id = #{id} AND status = 0
            """)
    int approveTextbookRequest(@Param("id") Long id,
                               @Param("textbookId") Long textbookId,
                               @Param("reviewerId") Long reviewerId,
                               @Param("comment") String comment);

    @Update("""
            UPDATE teaching_textbook_request
            SET status = 2, review_comment = #{comment}, reviewer_id = #{reviewerId},
                reviewed_at = NOW(), updated_at = NOW()
            WHERE id = #{id} AND status = 0
            """)
    int rejectTextbookRequest(@Param("id") Long id,
                              @Param("reviewerId") Long reviewerId,
                              @Param("comment") String comment);

    @Insert("""
            INSERT INTO teaching_edition_request
                (selection_id, course_id, teacher_id, old_textbook_id, new_textbook_id, reason, status, created_at, updated_at)
            VALUES
                (#{selectionId}, #{courseId}, #{teacherId}, #{oldTextbookId}, #{newTextbookId}, #{reason}, 0, NOW(), NOW())
            """)
    int insertEditionRequest(@Param("selectionId") Long selectionId,
                             @Param("courseId") Long courseId,
                             @Param("teacherId") Long teacherId,
                             @Param("oldTextbookId") Long oldTextbookId,
                             @Param("newTextbookId") Long newTextbookId,
                             @Param("reason") String reason);

    @Select("""
            <script>
            SELECT er.id, er.selection_id AS selectionId, er.course_id AS courseId, er.teacher_id AS teacherId,
                   er.old_textbook_id AS oldTextbookId, er.new_textbook_id AS newTextbookId, er.reason, er.status,
                   er.review_comment AS reviewComment, er.reviewer_id AS reviewerId, er.reviewed_at AS reviewedAt,
                   er.new_selection_id AS newSelectionId, er.created_at AS createdAt, er.updated_at AS updatedAt,
                   c.course_name AS courseName, tu.real_name AS teacherName, rv.real_name AS reviewerName,
                   ot.title AS oldTitle, ot.edition AS oldEdition, ot.isbn AS oldIsbn,
                   ot.publisher AS oldPublisher, ot.price AS oldPrice,
                   nt.title AS newTitle, nt.edition AS newEdition, nt.isbn AS newIsbn,
                   nt.publisher AS newPublisher, nt.price AS newPrice
            FROM teaching_edition_request er
            LEFT JOIN course c ON c.id = er.course_id
            LEFT JOIN sys_user tu ON tu.id = er.teacher_id
            LEFT JOIN sys_user rv ON rv.id = er.reviewer_id
            LEFT JOIN textbook ot ON ot.id = er.old_textbook_id
            LEFT JOIN textbook nt ON nt.id = er.new_textbook_id
            WHERE 1 = 1
            <if test="teacherId != null"> AND er.teacher_id = #{teacherId}</if>
            <if test="status != null"> AND er.status = #{status}</if>
            ORDER BY er.id DESC
            </script>
            """)
    List<EditionRequestVO> selectEditionRequests(@Param("teacherId") Long teacherId, @Param("status") Integer status);

    @Select("SELECT * FROM teaching_edition_request WHERE id = #{id} FOR UPDATE")
    EditionRequestVO selectEditionRequestForUpdate(@Param("id") Long id);

    @Update("""
            UPDATE teaching_edition_request
            SET status = 1, new_selection_id = #{newSelectionId}, review_comment = #{comment},
                reviewer_id = #{reviewerId}, reviewed_at = NOW(), updated_at = NOW()
            WHERE id = #{id} AND status = 0
            """)
    int approveEditionRequest(@Param("id") Long id,
                              @Param("newSelectionId") Long newSelectionId,
                              @Param("reviewerId") Long reviewerId,
                              @Param("comment") String comment);

    @Update("""
            UPDATE teaching_edition_request
            SET status = 2, review_comment = #{comment}, reviewer_id = #{reviewerId},
                reviewed_at = NOW(), updated_at = NOW()
            WHERE id = #{id} AND status = 0
            """)
    int rejectEditionRequest(@Param("id") Long id,
                             @Param("reviewerId") Long reviewerId,
                             @Param("comment") String comment);

    @Update("UPDATE textbook_selection SET active_version = 0, update_time = NOW() WHERE id = #{id} AND status = 1 AND active_version = 1")
    int deactivateSelection(@Param("id") Long id);

    @Select("""
            SELECT COUNT(*) FROM textbook_selection
            WHERE course_id = #{courseId} AND class_id = #{classId} AND semester = #{semester} AND textbook_id = #{textbookId}
            """)
    long countAnySelectionDuplicate(@Param("courseId") Long courseId,
                                    @Param("classId") Long classId,
                                    @Param("semester") String semester,
                                    @Param("textbookId") Long textbookId);

    @Insert("""
            INSERT INTO textbook_selection
                (course_id, textbook_id, teacher_id, class_id, semester, student_count, reason,
                 book_role, accept_old_edition, latest_use_date, status, active_version, submit_time, create_time, update_time)
            SELECT s.course_id, #{newTextbookId}, s.teacher_id, s.class_id, s.semester, s.student_count, s.reason,
                   s.book_role, s.accept_old_edition, s.latest_use_date, 1, 1, NOW(), NOW(), NOW()
            FROM textbook_selection s WHERE s.id = #{oldSelectionId}
            """)
    int insertEditionNewSelection(@Param("oldSelectionId") Long oldSelectionId, @Param("newTextbookId") Long newTextbookId);

    @Insert("""
            INSERT INTO selection_review (selection_id, reviewer_id, result, comment, review_time)
            VALUES (#{selectionId}, #{reviewerId}, #{result}, #{comment}, NOW())
            """)
    int insertSelectionReview(@Param("selectionId") Long selectionId,
                              @Param("reviewerId") Long reviewerId,
                              @Param("result") Integer result,
                              @Param("comment") String comment);

    // ------------------------------------------------------------------
    // 需求工单
    // ------------------------------------------------------------------
    String CASE_COLUMNS = """
            SELECT c.id, c.case_no AS caseNo, c.category, c.title, c.description, c.status, c.outcome,
                   c.resolution, c.teacher_reply AS teacherReply, c.context_type AS contextType,
                   c.context_id AS contextId, c.context_ref AS contextRef, c.course_id AS courseId,
                   co.course_name AS courseName, c.batch_id AS batchId, b.batch_no AS batchNo,
                   c.order_item_id AS orderItemId, c.student_id AS studentId, su.real_name AS studentName,
                   su.username AS studentUsername, co.teacher_id AS teacherId, tu.real_name AS teacherName,
                   c.assignee_id AS assigneeId, asg.real_name AS assigneeName,
                   c.created_at AS createdAt, c.updated_at AS updatedAt, c.closed_at AS closedAt
            FROM service_case c
            JOIN sys_user su ON su.id = c.student_id
            LEFT JOIN course co ON co.id = c.course_id
            LEFT JOIN order_batch b ON b.id = c.batch_id
            LEFT JOIN sys_user tu ON tu.id = co.teacher_id
            LEFT JOIN sys_user asg ON asg.id = c.assignee_id
            """;

    String ADMIN_CASE_WHERE = """
            WHERE 1 = 1
            <if test="status != null and status != ''"> AND c.status = #{status}</if>
            <if test="category != null and category != ''"> AND c.category = #{category}</if>
            <if test="semester != null and semester != ''"> AND (co.semester = #{semester} OR b.semester = #{semester})</if>
            """;

    @Select(CASE_COLUMNS + " WHERE c.student_id = #{studentId} ORDER BY c.id DESC")
    List<CaseVO> selectStudentCases(@Param("studentId") Long studentId);

    @Select(CASE_COLUMNS + " WHERE co.teacher_id = #{teacherId} AND c.category IN ('WRONG_EDITION', 'MISSING_BOOK') ORDER BY c.id DESC")
    List<CaseVO> selectTeacherQuestionCases(@Param("teacherId") Long teacherId);

    @Select("<script>SELECT COUNT(*) FROM service_case c LEFT JOIN course co ON co.id = c.course_id LEFT JOIN order_batch b ON b.id = c.batch_id "
            + ADMIN_CASE_WHERE + "</script>")
    long countAdminCases(@Param("status") String status,
                         @Param("category") String category,
                         @Param("semester") String semester);

    @Select("<script>" + CASE_COLUMNS + ADMIN_CASE_WHERE + " ORDER BY c.id DESC LIMIT #{offset}, #{size}</script>")
    List<CaseVO> selectAdminCases(@Param("status") String status,
                                  @Param("category") String category,
                                  @Param("semester") String semester,
                                  @Param("offset") int offset,
                                  @Param("size") int size);

    @Select(CASE_COLUMNS + " WHERE c.id = #{id}")
    CaseVO selectCaseVoById(@Param("id") Long id);

    @Select("SELECT * FROM service_case WHERE id = #{id}")
    CaseRow selectCaseById(@Param("id") Long id);

    @Select("SELECT * FROM service_case WHERE id = #{id} FOR UPDATE")
    CaseRow selectCaseRowForUpdate(@Param("id") Long id);

    @Select("SELECT * FROM service_case WHERE student_id = #{studentId} AND category = #{category} AND context_ref = #{contextRef} FOR UPDATE")
    CaseRow selectCaseByDedupForUpdate(@Param("studentId") Long studentId,
                                       @Param("category") String category,
                                       @Param("contextRef") String contextRef);

    @Insert("""
            INSERT INTO service_case
                (case_no, student_id, course_id, batch_id, order_item_id, category, title, description,
                 context_type, context_id, context_ref, status, created_at, updated_at)
            VALUES
                (#{caseNo}, #{studentId}, #{courseId}, #{batchId}, #{orderItemId}, #{category}, #{title}, #{description},
                 #{contextType}, #{contextId}, #{contextRef}, #{status}, NOW(), NOW())
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertCase(CaseRow row);

    @Update("""
            UPDATE service_case
            SET title = #{title}, description = #{description}, status = 'SUBMITTED', outcome = NULL,
                resolution = NULL, closed_at = NULL, updated_at = NOW()
            WHERE id = #{id}
            """)
    int updateCaseReuse(@Param("id") Long id, @Param("title") String title, @Param("description") String description);

    @Update("""
            UPDATE service_case
            SET status = #{toStatus}, outcome = #{outcome}, resolution = #{resolution},
                closed_at = CASE WHEN #{closed} = 1 THEN NOW() ELSE closed_at END, updated_at = NOW()
            WHERE id = #{id}
            """)
    int updateCaseState(@Param("id") Long id,
                        @Param("toStatus") String toStatus,
                        @Param("outcome") String outcome,
                        @Param("resolution") String resolution,
                        @Param("closed") int closed);

    @Update("UPDATE service_case SET status = 'ACCEPTED', assignee_id = #{assigneeId}, updated_at = NOW() WHERE id = #{id}")
    int acceptCase(@Param("id") Long id, @Param("assigneeId") Long assigneeId);

    @Update("UPDATE service_case SET status = 'ACCEPTED', updated_at = NOW() WHERE id = #{id}")
    int studentSupplementCase(@Param("id") Long id);

    @Update("UPDATE service_case SET status = 'CLOSED', closed_at = NOW(), updated_at = NOW() WHERE id = #{id}")
    int studentConfirmCase(@Param("id") Long id);

    @Update("UPDATE service_case SET status = 'ACCEPTED', outcome = NULL, closed_at = NULL, updated_at = NOW() WHERE id = #{id}")
    int studentFeedbackCase(@Param("id") Long id);

    @Update("UPDATE service_case SET teacher_reply = #{note}, updated_at = NOW() WHERE id = #{id}")
    int updateTeacherReply(@Param("id") Long id, @Param("note") String note);

    @Insert("""
            INSERT INTO service_case_event
                (case_id, actor_id, actor_role, action, from_status, to_status, note, visible_to_student, created_at)
            VALUES
                (#{caseId}, #{actorId}, #{actorRole}, #{action}, #{fromStatus}, #{toStatus}, #{note}, #{visibleToStudent}, NOW())
            """)
    int insertCaseEvent(@Param("caseId") Long caseId,
                        @Param("actorId") Long actorId,
                        @Param("actorRole") String actorRole,
                        @Param("action") String action,
                        @Param("fromStatus") String fromStatus,
                        @Param("toStatus") String toStatus,
                        @Param("note") String note,
                        @Param("visibleToStudent") int visibleToStudent);

    @Select("""
            <script>
            SELECT e.id, e.action, e.note, e.actor_role AS actorRole, e.created_at AS createdAt,
                   e.visible_to_student AS visibleToStudent
            FROM service_case_event e
            WHERE e.case_id = #{caseId}
            <if test="visibleOnly"> AND e.visible_to_student = 1</if>
            ORDER BY e.created_at ASC, e.id ASC
            </script>
            """)
    List<CaseEventVO> selectCaseEvents(@Param("caseId") Long caseId, @Param("visibleOnly") boolean visibleOnly);

    @Select("SELECT id, order_item_id AS orderItemId, student_id AS studentId FROM student_textbook WHERE id = #{id}")
    StudentTextbookContext selectStudentTextbookContext(@Param("id") Long id);

    @Select("SELECT id, student_id AS studentId, course_id AS courseId, batch_id AS batchId, order_item_id AS orderItemId FROM supplement_order WHERE id = #{id}")
    SupplementContext selectSupplementContext(@Param("id") Long id);

    @Select("SELECT * FROM order_batch WHERE id = #{id}")
    com.example.textbook.entity.OrderBatch selectBatchById(@Param("id") Long id);

    @Select("""
            SELECT CASE WHEN COUNT(DISTINCT s.course_id) = 1 THEN MAX(s.course_id) ELSE NULL END
            FROM order_item oi JOIN textbook_selection s ON s.id = oi.selection_id
            WHERE oi.batch_id = #{batchId}
            """)
    Long selectSingleCourseIdByBatch(@Param("batchId") Long batchId);

    @Select("""
            SELECT COUNT(*) FROM order_item oi
            WHERE oi.selection_id = #{selectionId}
              AND (EXISTS (SELECT 1 FROM student_textbook st WHERE st.order_item_id = oi.id AND st.student_id = #{studentId})
                OR EXISTS (SELECT 1 FROM student_self_supply ss WHERE ss.order_item_id = oi.id AND ss.student_id = #{studentId})
                OR EXISTS (SELECT 1 FROM old_waitlist w WHERE w.order_item_id = oi.id AND w.student_id = #{studentId}))
            """)
    long countStudentSelectionRecords(@Param("studentId") Long studentId, @Param("selectionId") Long selectionId);

    @Select("""
            SELECT COUNT(*) FROM order_item oi
            WHERE oi.id = #{orderItemId}
              AND (EXISTS (SELECT 1 FROM student_textbook st WHERE st.order_item_id = oi.id AND st.student_id = #{studentId})
                OR EXISTS (SELECT 1 FROM student_self_supply ss WHERE ss.order_item_id = oi.id AND ss.student_id = #{studentId})
                OR EXISTS (SELECT 1 FROM old_waitlist w WHERE w.order_item_id = oi.id AND w.student_id = #{studentId}))
            """)
    long countStudentOrderItemRecords(@Param("studentId") Long studentId, @Param("orderItemId") Long orderItemId);

    @Select("""
            SELECT (SELECT COUNT(*) FROM order_item oi
                    JOIN textbook_selection s ON s.id = oi.selection_id
                    JOIN course c ON c.id = s.course_id
                    JOIN sys_user u ON u.id = #{studentId}
                    WHERE oi.batch_id = #{batchId} AND u.role = 'STUDENT' AND u.status = 1
                      AND (EXISTS (SELECT 1 FROM student_textbook st WHERE st.order_item_id = oi.id AND st.student_id = #{studentId})
                        OR EXISTS (SELECT 1 FROM student_self_supply ss WHERE ss.order_item_id = oi.id AND ss.student_id = #{studentId})
                        OR EXISTS (SELECT 1 FROM old_waitlist w WHERE w.order_item_id = oi.id AND w.student_id = #{studentId})
                        OR ((EXISTS (SELECT 1 FROM course_roster_snapshot sn WHERE sn.course_id = s.course_id)
                             AND EXISTS (SELECT 1 FROM course_roster r WHERE r.course_id = s.course_id AND r.student_id = #{studentId} AND r.status = 1))
                            OR (NOT EXISTS (SELECT 1 FROM course_roster_snapshot sn2 WHERE sn2.course_id = s.course_id)
                                AND u.class_id = COALESCE(c.class_id, s.class_id)))))
                 + (SELECT COUNT(*) FROM supplement_order so WHERE so.student_id = #{studentId} AND so.batch_id = #{batchId})
            """)
    long countStudentBatchAccess(@Param("studentId") Long studentId, @Param("batchId") Long batchId);

    @Select("""
            SELECT
                (SELECT COUNT(DISTINCT oi.id)
                 FROM order_item oi
                 JOIN order_batch b ON b.id = oi.batch_id
                 JOIN textbook_selection s ON s.id = oi.selection_id
                 JOIN course c ON c.id = s.course_id
                 JOIN sys_user stu ON stu.id = #{studentId}
                 WHERE b.status = 1 AND b.deadline>NOW() AND stu.role = 'STUDENT' AND stu.status = 1
                   AND ((EXISTS (SELECT 1 FROM course_roster_snapshot sn WHERE sn.course_id = s.course_id)
                         AND EXISTS (SELECT 1 FROM course_roster r WHERE r.course_id = s.course_id AND r.student_id = stu.id AND r.status = 1))
                     OR (NOT EXISTS (SELECT 1 FROM course_roster_snapshot sn2 WHERE sn2.course_id = s.course_id)
                         AND stu.class_id = COALESCE(c.class_id, s.class_id)))
                   AND NOT EXISTS (SELECT 1 FROM student_textbook st WHERE st.order_item_id = oi.id AND st.student_id = stu.id)
                   AND NOT EXISTS (SELECT 1 FROM student_self_supply ss WHERE ss.order_item_id = oi.id AND ss.student_id = stu.id)) AS pendingSelection,
                (SELECT COUNT(*) FROM student_textbook st JOIN order_item oi ON oi.id=st.order_item_id
                 JOIN order_batch ob ON ob.id=oi.batch_id
                 WHERE st.student_id=#{studentId} AND st.pay_status=0 AND ob.status=1 AND ob.deadline>NOW()) AS unpaidCount,
                (SELECT COUNT(*) FROM student_textbook st WHERE st.student_id = #{studentId} AND st.pay_status = 1 AND st.receive_status = 0 AND st.after_sale_status = 0) AS paidUnreceived,
                (SELECT COUNT(*) FROM service_case sc WHERE sc.student_id = #{studentId} AND sc.status IN ('SUBMITTED', 'ACCEPTED', 'NEED_INFO')) AS activeCases
            """)
    StudentHomeCounts selectStudentHomeCounts(@Param("studentId") Long studentId);

    @Select("""
            SELECT
                (SELECT COUNT(*) FROM textbook_selection WHERE teacher_id = #{teacherId} AND status = 0) AS pendingSelections,
                (SELECT COUNT(*) FROM service_case sc JOIN course c ON c.id = sc.course_id
                 WHERE c.teacher_id = #{teacherId} AND sc.category IN ('WRONG_EDITION', 'MISSING_BOOK')
                   AND sc.status IN ('SUBMITTED', 'ACCEPTED', 'NEED_INFO')
                   AND (sc.teacher_reply IS NULL OR TRIM(sc.teacher_reply) = '')) AS pendingQuestions
            """)
    TeacherHomeCounts selectTeacherHomeCounts(@Param("teacherId") Long teacherId);

    @Select("""
            SELECT
                (SELECT COUNT(*) FROM textbook_selection WHERE status = 0) AS pendingSelections,
                (SELECT COUNT(*) FROM service_case WHERE status = 'SUBMITTED') AS pendingCases,
                (SELECT COUNT(*) FROM order_batch WHERE status = 2) AS openBatches,
                (SELECT COUNT(*) FROM demand_settlement ds
                 WHERE ds.purchase_new_qty - ds.cancelled_purchase_qty
                   - COALESCE((SELECT SUM(ps.received_qty) FROM purchase_source ps
                               WHERE ps.settlement_id = ds.id), 0) > 0) AS procurementGaps
            """)
    AdminHomeCounts selectAdminHomeCounts();

    // ------------------------------------------------------------------
    // 催办
    // ------------------------------------------------------------------
    @Select("""
            SELECT oi.id AS orderItemId, b.id AS batchId, b.batch_no AS batchNo,
                   c.id AS courseId, c.course_name AS courseName, c.teacher_id AS teacherId,
                   t.title AS textbookTitle, b.flow_mode AS flowMode, oi.status AS itemStatus,
                   b.status AS batchStatus, b.deadline AS deadline,
                   COALESCE(oi.purchase_qty, 0) AS purchaseQty,
                   CASE WHEN b.flow_mode = 1 THEN
                       GREATEST(COALESCE(ds.purchase_new_qty, 0) - COALESCE(ds.cancelled_purchase_qty, 0)
                         - COALESCE((SELECT SUM(ps.received_qty) FROM purchase_source ps
                                     WHERE ps.settlement_id = ds.id), 0), 0)
                   ELSE CASE WHEN oi.status < 2 AND COALESCE(oi.purchase_qty, 0) > 0 THEN oi.purchase_qty ELSE 0 END END AS shortageQty
            FROM order_item oi
            JOIN order_batch b ON b.id = oi.batch_id
            JOIN textbook_selection s ON s.id = oi.selection_id
            JOIN course c ON c.id = s.course_id
            JOIN textbook t ON t.id = s.textbook_id
            LEFT JOIN demand_settlement ds ON ds.order_item_id = oi.id
            WHERE oi.id = #{orderItemId}
            """)
    ReminderItemContext selectReminderItemContext(@Param("orderItemId") Long orderItemId);

    @Select("""
            SELECT DISTINCT r.student_id
            FROM course_roster r
            WHERE r.course_id = #{courseId} AND r.status = 1
              AND NOT EXISTS (SELECT 1 FROM student_textbook st WHERE st.order_item_id = #{orderItemId} AND st.student_id = r.student_id)
              AND NOT EXISTS (SELECT 1 FROM student_self_supply ss WHERE ss.order_item_id = #{orderItemId} AND ss.student_id = r.student_id)
              AND NOT EXISTS (SELECT 1 FROM old_waitlist w WHERE w.order_item_id = #{orderItemId} AND w.student_id = r.student_id)
            ORDER BY r.student_id ASC
            """)
    List<Long> selectUnresponsiveStudentIds(@Param("courseId") Long courseId, @Param("orderItemId") Long orderItemId);

    @Select("""
            SELECT DISTINCT st.student_id FROM student_textbook st
            WHERE st.order_item_id = #{orderItemId} AND st.pay_status = 0
            ORDER BY st.student_id ASC
            """)
    List<Long> selectUnpaidStudentIds(@Param("orderItemId") Long orderItemId);

    @Select("""
            SELECT DISTINCT st.student_id FROM student_textbook st
            WHERE st.order_item_id = #{orderItemId} AND st.pay_status = 1
              AND st.receive_status = 0 AND st.after_sale_status = 0
            ORDER BY st.student_id ASC
            """)
    List<Long> selectPickupStudentIds(@Param("orderItemId") Long orderItemId);

    @Insert("""
            INSERT INTO reminder (type, course_id, batch_id, order_item_id, sender_id, message, target_count, created_at)
            VALUES (#{type}, #{courseId}, #{batchId}, #{orderItemId}, #{senderId}, #{message}, #{targetCount}, NOW())
            """)
    int insertReminder(@Param("type") String type,
                       @Param("courseId") Long courseId,
                       @Param("batchId") Long batchId,
                       @Param("orderItemId") Long orderItemId,
                       @Param("senderId") Long senderId,
                       @Param("message") String message,
                       @Param("targetCount") int targetCount);

    @Select("""
            SELECT r.id, r.type, r.course_id AS courseId, c.course_name AS courseName, r.batch_id AS batchId,
                   b.batch_no AS batchNo, r.order_item_id AS orderItemId, t.title AS textbookTitle,
                   r.sender_id AS senderId, r.message, r.target_count AS targetCount, r.created_at AS createdAt
            FROM reminder r
            LEFT JOIN course c ON c.id = r.course_id
            LEFT JOIN order_batch b ON b.id = r.batch_id
            LEFT JOIN order_item oi ON oi.id = r.order_item_id
            LEFT JOIN textbook_selection s ON s.id = oi.selection_id
            LEFT JOIN textbook t ON t.id = s.textbook_id
            WHERE r.sender_id = #{senderId}
            ORDER BY r.created_at DESC, r.id DESC
            LIMIT #{limit}
            """)
    List<ReminderVO> selectRemindersBySender(@Param("senderId") Long senderId, @Param("limit") int limit);
}
