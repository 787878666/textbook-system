package com.example.textbook.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public class Phase2ProcurementRequests {

    @Data
    public static class OrderCreate {
        private String supplier;
        private String remark;
        private List<OrderItem> items;
    }

    @Data
    public static class OrderItem {
        private String sourceType;
        private Long sourceId;
        private Integer quantity;
        private LocalDate deliveryDate;
        private BigDecimal unitPrice;
    }

    @Data
    public static class ReceiptCreate {
        private String requestNo;
        private String remark;
        private List<ReceiptItem> lines;
    }

    @Data
    public static class ReceiptItem {
        private Long lineId;
        private Integer qualifiedQty;
        private Integer damagedQty;
        private Integer wrongEditionQty;
        private Integer otherRejectedQty;
        private String remark;
    }

    @Data
    public static class CancelRemaining {
        private String reason;
        private String disposition;
    }
}
