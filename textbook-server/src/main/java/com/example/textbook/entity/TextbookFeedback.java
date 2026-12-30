package com.example.textbook.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class TextbookFeedback {
    private Long id;
    private Long teacherId;
    private Long textbookId;
    private Integer feedbackType;
    private String content;
    private Integer status;
    private String reply;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
