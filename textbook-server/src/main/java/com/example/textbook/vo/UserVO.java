package com.example.textbook.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 对外返回的用户信息（绝不包含 password）。
 */
@Data
public class UserVO {
    private Long id;
    private String username;
    private String realName;
    private String role;
    private Long classId;
    private String className;
    private String college;
    private String phone;
    private Integer status;
    private LocalDateTime createTime;
}