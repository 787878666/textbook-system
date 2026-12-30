package com.example.textbook.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 征订明细（含教材、课程、班级与选书缴费统计）。
 */
@Data
public class OrderItemVO {
    private Long id;
    private Long batchId;
    private Long selectionId;
    private Integer quantity;
    private Integer useOldQty;
    private Integer useStockQty;
    private Integer purchaseQty;
    private Integer settledPurchaseQty;
    private BigDecimal unitPrice;
    private BigDecimal amount;
    private Integer status;
    private String statusName;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

    /** 批次信息 */
    private String batchNo;
    private String batchName;
    private String semester;
    private LocalDateTime deadline;
    private Integer batchStatus;
    private String batchStatusName;
    /** 0旧整笔流程；1第二阶段新流程。 */
    private Integer flowMode;

    /** 来源选用申请 */
    private Long courseId;
    private String courseCode;
    private String courseName;
    private Long teacherId;
    private String teacherName;
    private Long classId;
    private String classNo;
    private String className;
    private Integer classStudentCount;
    private Integer selectionStudentCount;

    /** 教材信息 */
    private Long textbookId;
    private String isbn;
    private String textbookTitle;
    private String textbookAuthor;
    private String publisher;
    private String edition;
    private BigDecimal price;

    /** 库存快照（新书可用 = new_stock - new_locked_stock，旧书同理） */
    private Integer newStock;
    private Integer newLockedStock;
    private Integer usedStock;
    private Integer usedLockedStock;
    private Integer newAvailable;
    private Integer usedAvailable;

    /** 选书缴费统计 */
    private Integer chosenCount;
    private Integer newChosenCount;
    private Integer oldChosenCount;
    private Integer paidCount;
    private BigDecimal paidAmount;
    private Integer receivedCount;
    /** 还能再选旧书的人数 = use_old_qty - 已选旧书人数 */
    private Integer oldRemain;

    /** 服务端按 HALF_UP 保留两位的新书价、旧书价（旧书为新书价的 50%） */
    private BigDecimal newPrice;
    private BigDecimal oldPrice;

    /** 还能再选新书的人数 = use_stock_qty + purchase_qty - 已选新书人数 */
    private Integer newRemain;
}
