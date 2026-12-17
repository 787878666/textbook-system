package com.example.textbook.service;

import com.example.textbook.auth.UserContext;
import com.example.textbook.common.BizException;
import com.example.textbook.common.PageResult;
import com.example.textbook.dto.PasswordDTO;
import com.example.textbook.dto.UserDTO;
import com.example.textbook.entity.SysClass;
import com.example.textbook.entity.SysUser;
import com.example.textbook.mapper.SysClassMapper;
import com.example.textbook.mapper.SysUserMapper;
import com.example.textbook.vo.UserVO;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Set;

@Service
@RequiredArgsConstructor
public class SysUserService {

    private static final Set<String> ROLES = Set.of("STUDENT", "TEACHER", "ADMIN");
    private static final String DEFAULT_PASSWORD = "123456";

    private final SysUserMapper userMapper;
    private final SysClassMapper classMapper;
    private final PasswordEncoder passwordEncoder;

    public PageResult<UserVO> page(String role, String keyword, Integer page, Integer size) {
        int p = (page == null || page < 1) ? 1 : page;
        int s = (size == null || size < 1) ? 10 : Math.min(size, 100);
        String r = trimToNull(role);
        if (r != null) {
            r = r.toUpperCase();
            if (!ROLES.contains(r)) {
                throw new BizException(400, "角色参数不合法");
            }
        }
        String kw = trimToNull(keyword);
        long total = userMapper.countPage(r, kw);
        var list = userMapper.selectPage(r, kw, (p - 1) * s, s);
        return new PageResult<>(total, list);
    }

    @Transactional(rollbackFor = Exception.class)
    public Long create(UserDTO dto) {
        String username = trimToNull(dto.getUsername());
        if (username == null) {
            throw new BizException(400, "学号/工号不能为空");
        }
        if (username.length() > 50) {
            throw new BizException(400, "学号/工号长度不能超过 50");
        }
        String role = normalizeRole(dto.getRole());
        if (userMapper.countByUsername(username, null) > 0) {
            throw new BizException(400, "学号/工号已存在");
        }

        SysUser user = new SysUser();
        user.setUsername(username);
        user.setPassword(passwordEncoder.encode(DEFAULT_PASSWORD));
        user.setRealName(dto.getRealName().trim());
        user.setRole(role);
        user.setClassId(resolveClassId(role, dto.getClassId()));
        user.setCollege("TEACHER".equals(role) ? trimToNull(dto.getCollege()) : null);
        user.setPhone(trimToNull(dto.getPhone()));
        user.setStatus(normalizeStatus(dto.getStatus()));
        userMapper.insert(user);
        return user.getId();
    }

    @Transactional(rollbackFor = Exception.class)
    public void update(Long id, UserDTO dto) {
        SysUser existing = userMapper.selectById(id);
        if (existing == null) {
            throw new BizException(404, "用户不存在");
        }
        Integer status = normalizeStatus(dto.getStatus());
        if (status == 0 && id.equals(UserContext.getUserId())) {
            throw new BizException(400, "不能禁用当前登录账号");
        }

        SysUser update = new SysUser();
        update.setId(id);
        update.setRealName(dto.getRealName().trim());
        // 角色创建后不允许修改，避免已绑定的业务数据错乱
        update.setClassId(resolveClassId(existing.getRole(), dto.getClassId()));
        update.setCollege("TEACHER".equals(existing.getRole()) ? trimToNull(dto.getCollege()) : null);
        update.setPhone(trimToNull(dto.getPhone()));
        update.setStatus(status);
        userMapper.update(update);
    }

    @Transactional(rollbackFor = Exception.class)
    public void resetPassword(Long id, PasswordDTO dto) {
        SysUser existing = userMapper.selectById(id);
        if (existing == null) {
            throw new BizException(404, "用户不存在");
        }
        userMapper.updatePassword(id, passwordEncoder.encode(dto.password()));
    }

    private String normalizeRole(String role) {
        String r = trimToNull(role);
        if (r == null || !ROLES.contains(r.toUpperCase())) {
            throw new BizException(400, "角色只能是 STUDENT / TEACHER / ADMIN");
        }
        return r.toUpperCase();
    }

    private Integer normalizeStatus(Integer status) {
        if (status == null) {
            return 1;
        }
        if (status != 0 && status != 1) {
            throw new BizException(400, "状态只能是 1正常 或 0禁用");
        }
        return status;
    }

    private Long resolveClassId(String role, Long classId) {
        if (!"STUDENT".equals(role)) {
            return null;
        }
        if (classId == null) {
            throw new BizException(400, "学生账号必须选择所属班级");
        }
        SysClass sysClass = classMapper.selectById(classId);
        if (sysClass == null) {
            throw new BizException(400, "所选班级不存在");
        }
        return classId;
    }

    private String trimToNull(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }
}