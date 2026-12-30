package com.example.textbook.vo;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class TeacherFulfillmentVO {
    private Long selectionId;
    private String courseCode;
    private String courseName;
    private String className;
    private String classNo;
    private String semester;
    private String isbn;
    private String textbookTitle;
    private String publisher;
    private String edition;

    private Long batchId;
    private String batchNo;
    private String batchName;
    private Integer batchStatus;
    private String batchStatusName;
    private LocalDateTime deadline;

    private Long orderItemId;
    private Integer quantity;
    private Integer useOldQty;
    private Integer useStockQty;
    private Integer purchaseQty;
    /** 仍待到货的新书数。名单批次未截止结算时为空。 */
    private Integer shortageQty;
    private Integer itemStatus;
    private String itemStatusName;

    private Integer choiceCount;
    private Integer paidTotal;
    private Integer paidNewCount;
    private Integer paidOldCount;
    private Integer receivedTotal;
}
