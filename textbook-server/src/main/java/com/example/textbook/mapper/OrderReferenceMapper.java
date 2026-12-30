package com.example.textbook.mapper;

import com.example.textbook.vo.SelectionCandidateVO;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * C 模块读取选用申请（只读，用于生成征订明细）。
 */
public interface OrderReferenceMapper {

    String CANDIDATE_COLUMNS = """
            SELECT s.id, s.course_id, c.course_code, c.course_name,
                   s.textbook_id, t.isbn, t.title AS textbook_title, t.publisher, t.edition, t.price,
                   s.teacher_id, u.real_name AS teacher_name,
                   s.class_id, cl.class_no, cl.class_name, cl.student_count AS class_student_count,
                   s.semester, s.student_count, s.status, s.active_version, t.status AS textbook_status
            FROM textbook_selection s
            JOIN course c ON c.id = s.course_id
            JOIN textbook t ON t.id = s.textbook_id
            JOIN sys_class cl ON cl.id = s.class_id
            JOIN sys_user u ON u.id = s.teacher_id
            """;

    @Select(CANDIDATE_COLUMNS + " WHERE s.id = #{id}")
    SelectionCandidateVO selectById(@Param("id") Long id);

    @Select("SELECT id FROM textbook_selection WHERE id=#{id} AND status=1 AND active_version=1 FOR SHARE")
    Long lockPublishableSelection(@Param("id") Long id);

    @Select("""
            <script>
            """ + CANDIDATE_COLUMNS + """
            WHERE s.status = 1
              AND s.active_version = 1
              AND t.status = 1
              AND s.semester = #{semester}
              AND NOT EXISTS (SELECT 1 FROM order_item oi WHERE oi.selection_id = s.id)
            ORDER BY s.id ASC
            </script>
            """)
    List<SelectionCandidateVO> selectCandidates(@Param("semester") String semester);

    @Select("""
            <script>
            """ + CANDIDATE_COLUMNS + """
            WHERE s.id IN
            <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
            ORDER BY s.id ASC
            </script>
            """)
    List<SelectionCandidateVO> selectByIds(@Param("ids") List<Long> ids);

    @Select("SELECT COUNT(*) FROM sys_user WHERE class_id = #{classId} AND role = 'STUDENT' AND status = 1")
    long countStudentsByClassId(@Param("classId") Long classId);
}
