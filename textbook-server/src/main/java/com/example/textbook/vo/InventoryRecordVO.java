package com.example.textbook.vo;

import lombok.Data;
import java.time.LocalDateTime;

@Data
public class InventoryRecordVO {
    private Long id;
    private Long textbookId;
    private String title;
    private String isbn;
    private int changeType;
    private int quantity;
    private int beforeStock;
    private int afterStock;
    private String refType;
    private Long refId;
    private Long recycleOrderId;
    private String orderNo;
    private String batchNo;
    private String operatorName;
    private String remark;
    private LocalDateTime createTime;
}
