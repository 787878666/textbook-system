package com.example.textbook.vo;

import lombok.Data;

import java.util.List;

/**
 * 学生待选教材摘要：可选明细及当前页面状态。
 */
@Data
public class StudentPendingVO {

    public static final String AVAILABLE = "AVAILABLE";
    public static final String ALL_CHOSEN = "ALL_CHOSEN";
    public static final String NO_BOOKS = "NO_BOOKS";
    public static final String READ_ONLY_EXPIRED = "READ_ONLY_EXPIRED";

    private List<OrderItemVO> items;
    private String state;
    private String message;
}
