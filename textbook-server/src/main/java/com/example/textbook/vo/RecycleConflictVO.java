package com.example.textbook.vo;

public record RecycleConflictVO(Long orderId, String orderNo, Long textbookId,
        String title, String isbn, String edition, int quantity) {
}
