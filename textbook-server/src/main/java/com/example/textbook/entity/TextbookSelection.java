package com.example.textbook.entity;

import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
public class TextbookSelection {
    private Long id;
    private Long courseId;
    private Long textbookId;
    private Long teacherId;
    private Long classId;
    private String semester;
    private Integer studentCount;
    private String reason;
    private Integer bookRole;
    private Integer acceptOldEdition;
    private LocalDate latestUseDate;
    private Integer status;
    private LocalDateTime submitTime;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
