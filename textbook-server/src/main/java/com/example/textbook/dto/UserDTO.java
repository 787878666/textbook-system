package com.example.textbook.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class UserDTO {

    @Size(max = 50, message = "用户名长度不能超过 50")
    private String username;

    @NotBlank(message = "姓名不能为空")
    @Size(max = 50, message = "姓名长度不能超过 50")
    private String realName;

    @NotBlank(message = "角色不能为空")
    private String role;

    private Long classId;

    @Size(max = 100, message = "院系长度不能超过 100")
    private String college;

    @Size(max = 20, message = "手机号长度不能超过 20")
    private String phone;

    /** 1正常 0禁用，默认 1 */
    private Integer status;
}