package com.example.textbook.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class ClassDTO {

    @Size(max = 30, message = "班级编号长度不能超过 30")
    private String classNo;

    @NotBlank(message = "班级名称不能为空")
    @Size(max = 50, message = "班级名称长度不能超过 50")
    private String className;

    @NotBlank(message = "所属学院不能为空")
    @Size(max = 100, message = "学院名称长度不能超过 100")
    private String college;

    @NotBlank(message = "专业不能为空")
    @Size(max = 100, message = "专业名称长度不能超过 100")
    private String major;

    private Integer grade;

    private Integer studentCount;
}