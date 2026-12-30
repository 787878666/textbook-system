package com.example.textbook.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 征订批次（order_batch）。
 * status：0草稿 1征订中 2已截止 3已完成
 */
@Data
public class OrderBatch {
    private Long id;
    private String batchNo;
    private String batchName;
    private String semester;
    private LocalDateTime deadline;
    private Integer status;
    private Long creatorId;
    private String remark;
    /** 0 旧整笔到货流程；1 第二阶段分次履约流程。 */
    private Integer flowMode;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
