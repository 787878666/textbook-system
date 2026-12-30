package com.example.textbook.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class PickupSlot {
    private Long id;
    private Long batchId;
    private String location;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private Integer capacity;
    private Long createdBy;
    private Integer active;
    private LocalDateTime createdAt;
}
