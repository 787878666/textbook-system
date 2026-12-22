package com.example.textbook.entity;

import lombok.Data;
import java.math.BigDecimal;

@Data
public class RecycleResult {
    private Long id;
    private Long recycleItemId;
    private Long studentId;
    private Long textbookId;
    private int quantity;
    private BigDecimal recyclePrice;
    private int checkResult;
    private Long handlerId;
}
