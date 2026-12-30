package com.example.textbook.entity;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 学生教材领用（student_textbook）。
 * book_type：1新书 2旧书（旧书按新书价 50% 计价，买新只发新、买旧只发旧）
 * pay_status：0未缴费 1已缴费；receive_status：0未领取 1已领取
 */
@Data
public class StudentTextbook {
    private Long id;
    private Long orderItemId;
    private Long studentId;
    private Integer bookType;
    private Integer payStatus;
    private BigDecimal payAmount;
    private LocalDateTime payTime;
    private Integer receiveStatus;
    private LocalDateTime receiveTime;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
    /** 第二阶段售后：0无 1待模拟退款 2已模拟退款。 */
    private Integer afterSaleStatus;
    private BigDecimal refundAmount;
    private LocalDateTime refundTime;
    private String refundRemark;
}
