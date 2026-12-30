package com.example.textbook.vo;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class TeacherHistoryVO {
    private Long id;
    private Long selectionId;
    private String courseCode;
    private String courseName;
    private String textbookTitle;
    private String className;
    private String classNo;
    private String semester;
    private Integer result;
    private String resultName;
    private String comment;
    private LocalDateTime reviewTime;
    private String reviewerName;
    private Integer currentSelectionStatus;
    private String currentStatusName;
}
