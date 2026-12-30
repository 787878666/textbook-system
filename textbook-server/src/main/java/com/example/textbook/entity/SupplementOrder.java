package com.example.textbook.entity;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
public class SupplementOrder {
    private Long id;
    private String supplementNo;
    private Long caseId;
    private Long studentId;
    private Long selectionId;
    private Long batchId;
    private Long orderItemId;
    private Long textbookId;
    private String isbn;
    private String title;
    private String edition;
    private Long courseId;
    private Integer bookType;
    private BigDecimal unitPrice;
    private BigDecimal payAmount;
    private Integer payStatus;
    private LocalDateTime payTime;
    private String status;
    private String stockSource;
    private LocalDateTime expiresAt;
    private String remark;
    private Long createdBy;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Long deliverBy;
    private LocalDateTime deliverTime;
    private String courseName;
    private String studentName;
    private String studentUsername;
}
