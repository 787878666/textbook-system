package com.example.textbook.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
public class SelectionVO {
    private Long id;
    private Long courseId;
    private Long textbookId;
    private Long teacherId;
    private Long classId;
    private String semester;
    private Integer studentCount;
    private String reason;
    private Integer bookRole;
    private String bookRoleName;
    private Integer acceptOldEdition;
    private String acceptOldEditionName;
    private LocalDate latestUseDate;
    private Integer status;
    private String statusName;
    private LocalDateTime submitTime;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

    private String courseCode;
    private String courseName;
    private String courseCollege;

    private String isbn;
    private String textbookTitle;
    private String textbookAuthor;
    private String publisher;
    private String edition;
    private BigDecimal price;

    private String teacherName;
    private String teacherUsername;
    private String teacherCollege;

    private String classNo;
    private String className;
    private String classCollege;
    private String major;
    private Integer classStudentCount;

    private Long latestReviewId;
    private Integer latestReviewResult;
    private String latestReviewResultName;
    private String latestReviewComment;
    private LocalDateTime latestReviewTime;
    private String latestReviewerName;
}
