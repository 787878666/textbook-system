package com.example.textbook.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class SelectionReview {
    private Long id;
    private Long selectionId;
    private Long reviewerId;
    private Integer result;
    private String comment;
    private LocalDateTime reviewTime;
}
