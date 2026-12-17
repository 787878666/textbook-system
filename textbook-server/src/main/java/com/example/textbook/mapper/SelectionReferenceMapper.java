package com.example.textbook.mapper;

import com.example.textbook.vo.CourseOptionVO;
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
