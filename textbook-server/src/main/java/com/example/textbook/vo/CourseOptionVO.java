package com.example.textbook.vo;

import lombok.Data;

@Data
public class CourseOptionVO {
    private Long id;
    private String courseCode;
    private String courseName;
    private String college;
    private String semester;
    private Long classId;
    private String className;
    private String classNo;
    private Integer classStudentCount;
}
