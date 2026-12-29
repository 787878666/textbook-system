package com.example.textbook.mapper;

import com.example.textbook.vo.CourseOptionVO;
import com.example.textbook.vo.TeacherCourseOverviewVO;
import com.example.textbook.vo.TextbookOptionVO;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

public interface SelectionReferenceMapper {

    @Select("""
            SELECT c.id, c.course_code, c.course_name, c.college, c.semester, c.class_id,
                   cl.class_name, cl.class_no, cl.student_count AS class_student_count
            FROM course c
            LEFT JOIN sys_class cl ON cl.id = c.class_id
            WHERE c.teacher_id = #{teacherId} AND c.status = 1
            ORDER BY c.semester DESC, c.id DESC
            """)
    List<CourseOptionVO> selectTeacherCourses(@Param("teacherId") Long teacherId);

    @Select("""
            SELECT c.id AS course_id, c.course_code, c.course_name, c.college, c.credit, c.semester,
                   cl.id AS class_id, cl.class_no, cl.class_name, cl.major,
                   cl.student_count AS class_student_count,
                   s.id AS selection_id, s.status AS selection_status,
                   CASE s.status
                       WHEN 0 THEN '待审核'
                       WHEN 1 THEN '已通过'
                       WHEN 2 THEN '已驳回'
                       WHEN 3 THEN '已撤回'
                       ELSE '未申报'
                   END AS selection_status_name,
                   t.title AS textbook_title, s.submit_time
            FROM course c
            LEFT JOIN sys_class cl ON cl.id = c.class_id
            LEFT JOIN textbook_selection s
                ON s.id = (
                    SELECT MAX(s2.id)
                    FROM textbook_selection s2
                    WHERE s2.course_id = c.id
                      AND s2.teacher_id = c.teacher_id
                      AND s2.semester = c.semester
                )
            LEFT JOIN textbook t ON t.id = s.textbook_id
            WHERE c.teacher_id = #{teacherId} AND c.status = 1
            ORDER BY c.semester DESC, c.id DESC
            """)
    List<TeacherCourseOverviewVO> selectTeacherCourseOverview(@Param("teacherId") Long teacherId);

    @Select("""
            SELECT c.id, c.course_code, c.course_name, c.college, c.semester, c.class_id,
                   cl.class_name, cl.class_no, cl.student_count AS class_student_count
            FROM course c
            LEFT JOIN sys_class cl ON cl.id = c.class_id
            WHERE c.id = #{courseId} AND c.teacher_id = #{teacherId} AND c.status = 1
            """)
    CourseOptionVO selectTeacherCourse(@Param("courseId") Long courseId,
                                       @Param("teacherId") Long teacherId);

    @Select("""
            SELECT id, isbn, title, author, publisher, edition, price
            FROM textbook
            WHERE status = 1
            ORDER BY title ASC, id DESC
            """)
    List<TextbookOptionVO> selectActiveTextbooks();

    @Select("""
            SELECT id, isbn, title, author, publisher, edition, price
            FROM textbook
            WHERE id = #{id} AND status = 1
            """)
    TextbookOptionVO selectActiveTextbook(@Param("id") Long id);
}
