package com.example.textbook.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 草稿阶段调整征订明细的需求数量。
 */
@Data
public class OrderItemQuantityDTO {

    @NotNull(message = "请填写需求数量")
    @Min(value = 1, message = "需求数量至少为 1")
    @Max(value = 1000, message = "需求数量不能超过 1000")
    private Integer quantity;
}
