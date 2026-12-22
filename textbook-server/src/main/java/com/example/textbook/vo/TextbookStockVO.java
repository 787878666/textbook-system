package com.example.textbook.vo;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 教材库存快照（C 模块测算与预占时读取，不含教材维护功能）。
 * 可用量 = 在库库存 - 已预占数量。
 */
@Data
public class TextbookStockVO {
    private Long id;
    private String isbn;
    private String title;
    private BigDecimal price;
    private Integer status;
    private Integer newStock;
    private Integer newLockedStock;
    private Integer usedStock;
    private Integer usedLockedStock;
    private Integer newAvailable;
    private Integer usedAvailable;
}
