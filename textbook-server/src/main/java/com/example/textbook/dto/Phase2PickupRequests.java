package com.example.textbook.dto;

import lombok.Data;

import java.time.LocalDateTime;

public class Phase2PickupRequests {

    @Data
    public static class CreateSlot {
        private Long batchId;
        private String location;
        private LocalDateTime startTime;
        private LocalDateTime endTime;
        private Integer capacity;
    }

    @Data
    public static class Book {
        private Long slotId;
    }
}
