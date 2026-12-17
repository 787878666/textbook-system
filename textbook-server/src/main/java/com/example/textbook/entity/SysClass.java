package com.example.textbook.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class SysClass {
    private Long id;
    private String classNo;
    private String className;
    private String college;
    private String major;
    private Integer grade;
    private Integer studentCount;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}