package com.example.textbook.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class PurchaseOrder {
    private Long id;
    private String orderNo;
    private String supplier;
    private String status;
    private Long creatorId;
    private String remark;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
