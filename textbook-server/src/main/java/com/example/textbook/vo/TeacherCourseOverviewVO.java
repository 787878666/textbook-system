package com.example.textbook.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
public class TeacherCourseOverviewVO {
    private Long courseId;
    private String courseCode;
    private String courseName;
    private String college;
    private BigDecimal credit;
    private String semester;
    private Long classId;
    private String classNo;
    private String className;
    private String major;
    private Integer classStudentCount;

    private Long selectionId;
    private Integer selectionStatus;
    private String selectionStatusName;
    private String textbookTitle;
    private Integer bookRole;
    private String bookRoleName;
    private Integer acceptOldEdition;
    private String acceptOldEditionName;
    private LocalDate latestUseDate;
    private String latestReviewComment;
    private LocalDateTime submitTime;
}
