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
    private String courseName;
    private String courseCode;
    private Long classId;
    private String className;
    private String classNo;

    /** 应付金额：新书全价 / 旧书半价 */
    private BigDecimal amountDue;
}
