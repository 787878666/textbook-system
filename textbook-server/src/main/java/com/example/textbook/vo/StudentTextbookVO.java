package com.example.textbook.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 学生教材领用记录（含批次、教材、班级信息），教务端与学生端共用。
 */
@Data
public class StudentTextbookVO {
    private Long id;
    private Long orderItemId;
    private Long studentId;
    private String studentUsername;
    private String studentName;
    private Integer bookType;
    private String bookTypeName;
    private Integer payStatus;
    private String payStatusName;
    private BigDecimal payAmount;
    private LocalDateTime payTime;
    private Integer receiveStatus;
    private String receiveStatusName;
    private LocalDateTime receiveTime;
    private LocalDateTime createTime;

    /** 批次 */
    private Long batchId;
    private String batchNo;
    private String batchName;
    private String semester;
    private LocalDateTime deadline;
    private Integer batchStatus;
    private String batchStatusName;

    /** 明细 / 教材 */
    private Long textbookId;
    private String isbn;
    private String textbookTitle;
    private String publisher;
    private String edition;
    private BigDecimal unitPrice;
    private Long courseId;
    private String courseName;
    private String courseCode;
    private Long classId;
    private String className;
    private String classNo;

    /** 应付金额：新书全价 / 旧书半价 */
    private BigDecimal amountDue;

    /** 服务端按 HALF_UP 保留两位的新书价、旧书价 */
    private BigDecimal newPrice;
    private BigDecimal oldPrice;

    /** 当前是否仍可改选、取消或缴费：未缴费、未领取、批次征订中且截止时间晚于服务器当前时间 */
    private Boolean actionable;

    /** 第二阶段履约进度（新流程填充，旧记录保持兼容）。 */
    private Integer flowMode;
    private Integer afterSaleStatus;
    private String refundRemark;
    private String fulfillmentStage;
    private String fulfillmentText;
}
