package com.example.textbook.entity;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
public class PurchaseOrderLine {
    private Long id;
    private Long purchaseOrderId;
    private Long textbookId;
    private String isbn;
    private String title;
    private String edition;
    private LocalDate deliveryDate;
    private BigDecimal unitPrice;
    private Integer quantity;
    private Integer qualifiedQty;
    private Integer damagedQty;
    private Integer wrongEditionQty;
    private Integer otherRejectedQty;
    private Integer cancelledQty;
    private String status;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
