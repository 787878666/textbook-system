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
    private Long batchId;
    private String batchName;
    private String semester;
    private Integer batchStatus;
    private String batchStatusName;
    private Long orderItemId;
    private Integer itemQuantity;
    private Integer useOldQty;
    private Integer useStockQty;
    private Integer purchaseQty;
    private Integer itemStatus;
    private String itemStatusName;
    private Long classId;
    private String classNo;
    private String className;
    private String courseName;
    private Long itemTextbookId;
    private String itemTextbookTitle;
    private String itemIsbn;
    private String operatorName;
    private String remark;
    private LocalDateTime createTime;
}
