package com.example.textbook.entity;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
public class DemandSettlement {
    private Long id;
    private Long batchId;
    private Long orderItemId;
    private Long selectionId;
    private Long textbookId;
    private String isbn;
    private String title;
    private String edition;
    private Long courseId;
    private Long classId;
    private String className;
    private Long teacherId;
    private LocalDate latestUseDate;
    private Integer forecastQty;
    private Integer rosterQty;
    private LocalDateTime deadlineAt;
    private Integer paidNewQty;
    private Integer paidOldQty;
    private BigDecimal paidAmount;
    private Integer unpaidQty;
    private Integer unresponsiveQty;
    private Integer selfQty;
    private Integer stockNewAlloc;
    private Integer stockOldAlloc;
    private Integer oldShortageQty;
    private Integer purchaseNewQty;
    private Integer cancelledPurchaseQty;
    private String status;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
