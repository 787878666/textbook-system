package com.example.textbook.mapper;

import com.example.textbook.dto.SelectionDTO;
import com.example.textbook.entity.TextbookSelection;
import com.example.textbook.vo.SelectionStatsVO;
import com.example.textbook.vo.SelectionVO;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

public interface TextbookSelectionMapper {

    String VO_COLUMNS = """
            SELECT s.id, s.course_id, s.textbook_id, s.teacher_id, s.class_id,
                   s.semester, s.student_count, s.reason,
                   s.book_role,
                   CASE s.book_role WHEN 1 THEN '必备' WHEN 2 THEN '参考' ELSE '未设置' END AS book_role_name,
                   s.accept_old_edition,
                   CASE s.accept_old_edition WHEN 1 THEN '接受旧版' WHEN 0 THEN '仅指定版次' ELSE '未设置' END AS accept_old_edition_name,
                   s.latest_use_date,
                   s.status, s.submit_time,
                   s.create_time, s.update_time,
                   c.course_code, c.course_name, c.college AS course_college,
                   t.isbn, t.title AS textbook_title, t.author AS textbook_author,
                   t.publisher, t.edition, t.price,
                   u.real_name AS teacher_name, u.username AS teacher_username,
                   u.college AS teacher_college,
                   cl.class_no, cl.class_name, cl.college AS class_college,
                   cl.major, cl.student_count AS class_student_count,
                   CASE s.status
                       WHEN 0 THEN '待审核'
                       WHEN 1 THEN '已通过'
                       WHEN 2 THEN '已驳回'
                       WHEN 3 THEN '已撤回'
                       ELSE '未知状态'
                   END AS status_name,
                   sr.id AS latest_review_id,
                   sr.result AS latest_review_result,
                   CASE sr.result
                       WHEN 1 THEN '通过'
                       WHEN 2 THEN '驳回'
                       ELSE NULL
                   END AS latest_review_result_name,
                   sr.comment AS latest_review_comment,
                   sr.review_time AS latest_review_time,
                   rv.real_name AS latest_reviewer_name
            """;

    String PAGE_FROM = """
            FROM textbook_selection s
            JOIN course c ON c.id = s.course_id
            JOIN textbook t ON t.id = s.textbook_id
            JOIN sys_user u ON u.id = s.teacher_id
            JOIN sys_class cl ON cl.id = s.class_id
            """;

    String REVIEW_JOIN = """
            LEFT JOIN selection_review sr
                ON sr.id = (SELECT MAX(sr2.id) FROM selection_review sr2 WHERE sr2.selection_id = s.id)
            LEFT JOIN sys_user rv ON rv.id = sr.reviewer_id
            """;

    String PAGE_WHERE = """
            WHERE 1 = 1
            <if test="teacherId != null"> AND s.teacher_id = #{teacherId}</if>
            <if test="status != null"> AND s.status = #{status}</if>
            <if test="semester != null and semester != ''"> AND s.semester = #{semester}</if>
            <if test="keyword != null and keyword != ''">
                AND (c.course_code LIKE CONCAT('%', #{keyword}, '%')
                     OR c.course_name LIKE CONCAT('%', #{keyword}, '%')
                     OR t.title LIKE CONCAT('%', #{keyword}, '%')
                     OR t.isbn LIKE CONCAT('%', #{keyword}, '%')
                     OR u.real_name LIKE CONCAT('%', #{keyword}, '%')
                     OR u.username LIKE CONCAT('%', #{keyword}, '%')
                     OR cl.class_name LIKE CONCAT('%', #{keyword}, '%')
                     OR cl.class_no LIKE CONCAT('%', #{keyword}, '%'))
            </if>
            """;

    @Select("SELECT * FROM textbook_selection WHERE id = #{id}")
    TextbookSelection selectById(@Param("id") Long id);

    @Select("""
            <script>
            SELECT COUNT(*) AS total,
                   COALESCE(SUM(CASE WHEN status = 0 THEN 1 ELSE 0 END), 0) AS pending,
                   COALESCE(SUM(CASE WHEN status = 1 THEN 1 ELSE 0 END), 0) AS approved,
                   COALESCE(SUM(CASE WHEN status = 2 THEN 1 ELSE 0 END), 0) AS rejected,
                   COALESCE(SUM(CASE WHEN status = 3 THEN 1 ELSE 0 END), 0) AS withdrawn
            FROM textbook_selection
            <where>
                <if test="teacherId != null">teacher_id = #{teacherId}</if>
            </where>
            </script>
            """)
    SelectionStatsVO selectStats(@Param("teacherId") Long teacherId);

    @Select("<script>" + VO_COLUMNS + PAGE_FROM + REVIEW_JOIN + " WHERE s.id = #{id}</script>")
    SelectionVO selectVoById(@Param("id") Long id);

    @Select("<script>" + "SELECT COUNT(*) " + PAGE_FROM + PAGE_WHERE + "</script>")
    long countPage(@Param("teacherId") Long teacherId,
                   @Param("status") Integer status,
                   @Param("semester") String semester,
                   @Param("keyword") String keyword);

    @Select("<script>" + VO_COLUMNS + PAGE_FROM + REVIEW_JOIN + PAGE_WHERE
            + " ORDER BY s.id DESC LIMIT #{offset}, #{size}</script>")
    List<SelectionVO> selectPage(@Param("teacherId") Long teacherId,
                                 @Param("status") Integer status,
                                 @Param("semester") String semester,
                                 @Param("keyword") String keyword,
                                 @Param("offset") int offset,
                                 @Param("size") int size);

    @Select("""
            <script>
            SELECT COUNT(*) FROM textbook_selection
            WHERE course_id = #{courseId}
              AND class_id = #{classId}
              AND semester = #{semester}
            <if test="excludeId != null"> AND id != #{excludeId}</if>
            </script>
            """)
    long countDuplicate(@Param("courseId") Long courseId,
                        @Param("classId") Long classId,
                        @Param("semester") String semester,
                        @Param("excludeId") Long excludeId);

    @Insert("""
            INSERT INTO textbook_selection
                (course_id, textbook_id, teacher_id, class_id, semester,
                 student_count, reason, book_role, accept_old_edition, latest_use_date,
                 status, submit_time)
            VALUES
                (#{courseId}, #{textbookId}, #{teacherId}, #{classId}, #{semester},
                 #{studentCount}, #{reason}, #{bookRole}, #{acceptOldEdition}, #{latestUseDate},
                 0, CURRENT_TIMESTAMP)
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(TextbookSelection selection);

    @Update("""
            <script>
            UPDATE textbook_selection
            SET course_id = #{dto.courseId},
                textbook_id = #{dto.textbookId},
                class_id = #{dto.classId},
                semester = #{dto.semester},
                student_count = #{dto.studentCount},
                reason = #{dto.reason},
                book_role = #{dto.bookRole},
                accept_old_edition = #{dto.acceptOldEdition},
                latest_use_date = #{dto.latestUseDate},
                status = 0,
                submit_time = CURRENT_TIMESTAMP
            WHERE id = #{id}
              AND teacher_id = #{teacherId}
              AND status IN (0, 2, 3)
            </script>
            """)
    int resubmit(@Param("id") Long id,
                 @Param("teacherId") Long teacherId,
                 @Param("dto") SelectionDTO dto);

    @Update("""
            UPDATE textbook_selection
            SET status = 3
            WHERE id = #{id} AND teacher_id = #{teacherId} AND status = 0
            """)
    int withdraw(@Param("id") Long id, @Param("teacherId") Long teacherId);

    @Update("""
            UPDATE textbook_selection
            SET status = #{status}
            WHERE id = #{id} AND status = 0
            """)
    int updateStatusIfPending(@Param("id") Long id, @Param("status") Integer status);
}
