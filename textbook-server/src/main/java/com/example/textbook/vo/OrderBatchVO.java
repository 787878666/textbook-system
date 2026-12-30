package com.example.textbook.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 征订批次列表/详情。
 * 汇总字段由 order_item 与 student_textbook 聚合得出。
 */
@Data
public class OrderBatchVO {
    private Long id;
    private String batchNo;
    private String batchName;
    private String semester;
    private LocalDateTime deadline;
    private Integer status;
    private String statusName;
    private Long creatorId;
    private String creatorName;
    private String remark;
    /** 0 旧整笔流程；1 第二阶段分次履约流程。 */
    private Integer flowMode;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

    /** 明细条数 */
    private Integer itemCount;
    /** 需求总数量 */
    private Integer totalQuantity;
    /** 旧书满足数量 */
    private Integer totalUseOldQty;
    /** 新书库存满足数量 */
    private Integer totalUseStockQty;
    /** 需采购数量 */
    private Integer totalPurchaseQty;
    /** 截止时按已付需求冻结，尚未结算为 null。 */
    private Integer settledPurchaseQty;
    /** 新书口径总金额 = Σ 数量 * 单价 */
    private BigDecimal totalAmount;

    /** 已选书学生数 */
    private Integer chosenCount;
    /** 已缴费学生数 */
    private Integer paidCount;
    /** 已缴费金额 */
    private BigDecimal paidAmount;
    /** 已领书学生数 */
    private Integer receivedCount;
}
