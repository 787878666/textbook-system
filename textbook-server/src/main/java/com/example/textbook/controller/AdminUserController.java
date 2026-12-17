package com.example.textbook.controller;

import com.example.textbook.common.PageResult;
import com.example.textbook.common.Result;
import com.example.textbook.dto.PasswordDTO;
import com.example.textbook.dto.UserDTO;
import com.example.textbook.service.SysUserService;
import com.example.textbook.vo.UserVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/admin/users")
@RequiredArgsConstructor
public class AdminUserController {

    private final SysUserService userService;

    @GetMapping
    public Result<PageResult<UserVO>> page(
            @RequestParam(required = false) String role,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return Result.ok(userService.page(role, keyword, page, size));
    }

    @PostMapping
    public Result<Map<String, Object>> create(@Valid @RequestBody UserDTO dto) {
        Long id = userService.create(dto);
        // 默认密码提示给前端展示
        return Result.ok(Map.of("id", id, "defaultPassword", "123456"));
    }

    @PutMapping("/{id}")
    public Result<Void> update(@PathVariable Long id, @Valid @RequestBody UserDTO dto) {
        userService.update(id, dto);
        return Result.ok();
    }

    @PutMapping("/{id}/password")
    public Result<Void> resetPassword(@PathVariable Long id, @Valid @RequestBody PasswordDTO dto) {
        userService.resetPassword(id, dto);
        return Result.ok();
    }
}