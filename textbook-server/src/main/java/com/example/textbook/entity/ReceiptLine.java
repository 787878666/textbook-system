package com.example.textbook.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class ReceiptLine {
    private Long id;
    private Long receiptOrderId;
    private Long purchaseOrderLineId;
    private Integer actualQty;
    private Integer qualifiedQty;
    private Integer damagedQty;
    private Integer wrongEditionQty;
    private Integer otherRejectedQty;
    private String remark;
    private LocalDateTime createdAt;
}
