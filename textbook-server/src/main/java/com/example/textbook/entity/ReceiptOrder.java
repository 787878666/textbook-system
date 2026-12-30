package com.example.textbook.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class ReceiptOrder {
    private Long id;
    private String receiptNo;
    private Long purchaseOrderId;
    private String requestNo;
    private Long submittedBy;
    private String remark;
    private LocalDateTime createdAt;
}
