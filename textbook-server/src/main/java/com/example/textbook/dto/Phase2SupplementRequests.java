package com.example.textbook.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public class Phase2SupplementRequests {

    @Data
    public static class Create {
        private Long selectionId;
        private BigDecimal expectedPrice;
        private Integer bookType;
        private LocalDateTime deadline;
        private String remark;
    }
}
