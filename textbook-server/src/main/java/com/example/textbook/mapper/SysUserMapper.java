package com.example.textbook.mapper;

import com.example.textbook.entity.SysUser;
import com.example.textbook.vo.UserVO;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

public interface SysUserMapper {

    @Select("SELECT * FROM sys_user WHERE username = #{username}")
    SysUser selectByUsername(@Param("username") String username);

    @Select("SELECT * FROM sys_user WHERE id = #{id}")
    SysUser selectWithPasswordById(@Param("id") Long id);

    @Select("SELECT id, username, real_name, role, class_id, college, phone, status, create_time FROM sys_user WHERE id = #{id}")
    SysUser selectById(@Param("id") Long id);

    @Select("""
            SELECT u.id, u.username, u.real_name, u.role, u.class_id, c.class_name,
                   u.college, u.phone, u.status, u.create_time
            FROM sys_user u
            LEFT JOIN sys_class c ON c.id = u.class_id
            WHERE u.id = #{id}
            """)
    UserVO selectVoById(@Param("id") Long id);

    @Select("""
            <script>
            SELECT COUNT(*) FROM sys_user
            WHERE username = #{username}
            <if test="excludeId != null"> AND id != #{excludeId}</if>
            </script>
            """)
    long countByUsername(@Param("username") String username, @Param("excludeId") Long excludeId);

    @Select("""
            <script>
            SELECT COUNT(*) FROM sys_user u
            WHERE 1 = 1
            <if test="role != null and role != ''"> AND u.role = #{role}</if>
            <if test="keyword != null and keyword != ''">
                AND (u.username LIKE CONCAT('%', #{keyword}, '%')
                     OR u.real_name LIKE CONCAT('%', #{keyword}, '%'))
            </if>
            </script>
            """)
    long countPage(@Param("role") String role, @Param("keyword") String keyword);

    @Select("""
            <script>
            SELECT u.id, u.username, u.real_name, u.role, u.class_id, c.class_name,
                   u.college, u.phone, u.status, u.create_time
            FROM sys_user u
            LEFT JOIN sys_class c ON c.id = u.class_id
            WHERE 1 = 1
            <if test="role != null and role != ''"> AND u.role = #{role}</if>
            <if test="keyword != null and keyword != ''">
                AND (u.username LIKE CONCAT('%', #{keyword}, '%')
                     OR u.real_name LIKE CONCAT('%', #{keyword}, '%'))
            </if>
            ORDER BY u.id DESC
            LIMIT #{offset}, #{size}
            </script>
            """)
    List<UserVO> selectPage(@Param("role") String role,
                            @Param("keyword") String keyword,
                            @Param("offset") int offset,
                            @Param("size") int size);

    @Insert("""
            INSERT INTO sys_user (username, password, real_name, role, class_id, college, phone, status)
            VALUES (#{username}, #{password}, #{realName}, #{role}, #{classId}, #{college}, #{phone}, #{status})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(SysUser user);

    @Update("""
            UPDATE sys_user
            SET real_name = #{realName}, class_id = #{classId}, college = #{college},
                phone = #{phone}, status = #{status}
            WHERE id = #{id}
            """)
    int update(SysUser user);

    @Update("UPDATE sys_user SET password = #{password} WHERE id = #{id}")
    int updatePassword(@Param("id") Long id, @Param("password") String password);

    @Select("SELECT COUNT(*) FROM sys_user WHERE class_id = #{classId}")
    long countByClassId(@Param("classId") Long classId);

    @Select("SELECT COUNT(*) FROM sys_user WHERE role = #{role}")
    long countByRole(@Param("role") String role);
}
