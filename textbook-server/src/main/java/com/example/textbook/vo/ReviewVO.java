package com.example.textbook.vo;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class ReviewVO {
    private Long id;
    private Long selectionId;
    private Long reviewerId;
    private String reviewerName;
    private Integer result;
    private String resultName;
    private String comment;
    private LocalDateTime reviewTime;
}
