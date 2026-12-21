package com.example.textbook.vo;

import lombok.Data;

@Data
public class SelectionStatsVO {
    private Long total;
    private Long pending;
    private Long approved;
    private Long rejected;
    private Long withdrawn;
}
