package com.example.textbook.service;

import com.example.textbook.auth.JwtUtil;
import com.example.textbook.auth.UserContext;
import com.example.textbook.common.BizException;
import com.example.textbook.dto.ChangePasswordDTO;
import com.example.textbook.dto.LoginDTO;
import com.example.textbook.entity.SysUser;
import com.example.textbook.mapper.SysUserMapper;
import com.example.textbook.vo.LoginVO;
import com.example.textbook.vo.UserVO;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final SysUserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;

    public LoginVO login(LoginDTO dto) {
        String username = dto.username() == null ? "" : dto.username().trim();
        SysUser user = userMapper.selectByUsername(username);
        if (user == null || !passwordEncoder.matches(dto.password(), user.getPassword())) {
            throw new BizException(400, "用户名或密码错误");
        }
        if (user.getStatus() == null || user.getStatus() != 1) {
            throw new BizException(400, "账号已被禁用");
        }
        String token = jwtUtil.createToken(user.getId(), user.getRole());
        return new LoginVO(token, user.getId(), user.getUsername(), user.getRealName(), user.getRole());
    }

    public UserVO me() {
        Long userId = UserContext.getUserId();
        UserVO vo = userMapper.selectVoById(userId);
        if (vo == null) {
            throw new BizException(401, "用户不存在或已被删除");
        }
        if (vo.getStatus() == null || vo.getStatus() != 1) {
            throw new BizException(401, "账号已被禁用");
        }
        return vo;
    }

    public void changePassword(ChangePasswordDTO dto) {
        Long userId = UserContext.getUserId();
        SysUser user = userMapper.selectWithPasswordById(userId);
        if (user == null) {
            throw new BizException(401, "用户不存在或已被删除");
        }
        if (!passwordEncoder.matches(dto.oldPassword(), user.getPassword())) {
            throw new BizException(400, "原密码不正确");
        }
        if (passwordEncoder.matches(dto.newPassword(), user.getPassword())) {
            throw new BizException(400, "新密码不能与原密码相同");
        }
        userMapper.updatePassword(userId, passwordEncoder.encode(dto.newPassword()));
    }
}
