package com.example.textbook.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;

/**
 * 草稿阶段向批次追加一条征订明细。
 */
@Data
public class OrderItemCreateDTO {

    @NotNull(message = "请选择选用申请")
    @Positive(message = "选用申请参数不正确")
    private Long selectionId;

    /** 需求数量，不填则取选用申请的预计用书人数 */
    @Min(value = 1, message = "需求数量至少为 1")
    @Max(value = 1000, message = "需求数量不能超过 1000")
    private Integer quantity;
}
