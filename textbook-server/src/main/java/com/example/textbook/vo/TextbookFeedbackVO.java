package com.example.textbook.vo;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class TextbookFeedbackVO {
    private Long id;
    private Long textbookId;
    private String isbn;
    private String textbookTitle;
    private String publisher;
    private Integer feedbackType;
    private String feedbackTypeName;
    private String content;
    private Integer status;
    private String statusName;
    private String reply;
    private LocalDateTime createTime;
}
