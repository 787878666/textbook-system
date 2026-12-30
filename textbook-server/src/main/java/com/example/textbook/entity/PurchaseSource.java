package com.example.textbook.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class PurchaseSource {
    private Long id;
    private Long purchaseOrderLineId;
    private String sourceCode;
    private Long settlementId;
    private Long supplementOrderId;
    private Long batchId;
    private Long orderItemId;
    private Integer quantity;
    private Integer receivedQty;
    private Integer cancelledQty;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
