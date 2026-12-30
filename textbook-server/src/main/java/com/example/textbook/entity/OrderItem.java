package com.example.textbook.entity;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 征订批次明细（order_item）。
 * purchase_qty、amount 为数据库生成列，只读。
 * status：0待确认 1已确认 2已入库 3已发放
 */
@Data
public class OrderItem {
    private Long id;
    private Long batchId;
    private Long selectionId;
    private Integer quantity;
    private Integer useOldQty;
    private Integer useStockQty;
    private Integer purchaseQty;
    private Integer chosenCount;
    private Integer oldChosenCount;
    private BigDecimal unitPrice;
    private BigDecimal amount;
    private Integer status;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
