package com.example.textbook.entity;

import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Data
public class RecycleOrder {
    public static final int PENDING = 0, AWAITING_PAYMENT = 1, PAID = 2, REJECTED = 3, WITHDRAWN = 4;

    private Long id;
    private String orderNo;
    private Long studentId;
    private String studentName;
    private String username;
    private Long creatorId;
    private Long copyId;
    private int status;
    private BigDecimal estimatedAmount;
    private BigDecimal actualAmount;
    private LocalDateTime createTime;
    private LocalDateTime checkTime;
    private String handlerName;
    private String payMethod;
    private String payerName;
    private LocalDateTime payTime;
    private String titles;
    private Integer quantity;
    private List<RecycleItem> items;
}
