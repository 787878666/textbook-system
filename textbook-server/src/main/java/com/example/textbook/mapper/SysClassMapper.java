package com.example.textbook.mapper;

import com.example.textbook.entity.SysClass;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

public interface SysClassMapper {

    @Select("SELECT * FROM sys_class WHERE id = #{id}")
    SysClass selectById(@Param("id") Long id);

    @Select("SELECT * FROM sys_class ORDER BY class_no ASC")
    List<SysClass> selectOptions();

    @Select("""
            <script>
            SELECT COUNT(*) FROM sys_class
            WHERE class_no = #{classNo}
            <if test="excludeId != null"> AND id != #{excludeId}</if>
            </script>
            """)
    long countByClassNo(@Param("classNo") String classNo, @Param("excludeId") Long excludeId);

    @Select("""
            <script>
            SELECT COUNT(*) FROM sys_class
            WHERE 1 = 1
            <if test="keyword != null and keyword != ''">
                AND (class_no LIKE CONCAT('%', #{keyword}, '%')
                     OR class_name LIKE CONCAT('%', #{keyword}, '%')
                     OR major LIKE CONCAT('%', #{keyword}, '%'))
            </if>
            </script>
            """)
    long countPage(@Param("keyword") String keyword);

    @Select("""
            <script>
            SELECT * FROM sys_class
            WHERE 1 = 1
            <if test="keyword != null and keyword != ''">
                AND (class_no LIKE CONCAT('%', #{keyword}, '%')
                     OR class_name LIKE CONCAT('%', #{keyword}, '%')
                     OR major LIKE CONCAT('%', #{keyword}, '%'))
            </if>
            ORDER BY id DESC
            LIMIT #{offset}, #{size}
            </script>
            """)
    List<SysClass> selectPage(@Param("keyword") String keyword,
                              @Param("offset") int offset,
                              @Param("size") int size);

    @Insert("""
            INSERT INTO sys_class (class_no, class_name, college, major, grade, student_count)
            VALUES (#{classNo}, #{className}, #{college}, #{major}, #{grade}, #{studentCount})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(SysClass sysClass);

    @Update("""
            UPDATE sys_class
            SET class_no = #{classNo}, class_name = #{className}, college = #{college},
                major = #{major}, grade = #{grade}, student_count = #{studentCount}
            WHERE id = #{id}
            """)
    int update(SysClass sysClass);

    @Delete("DELETE FROM sys_class WHERE id = #{id}")
    int deleteById(@Param("id") Long id);

    @Select("SELECT COUNT(*) FROM course WHERE class_id = #{classId}")
    long countCourseByClassId(@Param("classId") Long classId);
}