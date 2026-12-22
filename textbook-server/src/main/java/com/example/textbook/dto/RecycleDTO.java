package com.example.textbook.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.List;

public final class RecycleDTO {
    private RecycleDTO() {}

    public record Apply(Long studentId,
            @NotEmpty(message = "请至少选择一种教材") @Size(max = 100)
            List<@NotNull @Valid Line> items) {}

    public record Line(@NotNull @Positive Long textbookId,
            @NotNull @Min(value=1, message="数量至少为 1") @Max(1000)
            @Digits(integer=4, fraction=0, message="数量必须是整数") BigDecimal quantity) {}

    public record Inspection(@NotEmpty @Size(max = 100) List<@NotNull @Valid Counts> items) {}

    public record Counts(@NotNull @Positive Long itemId,
            @NotNull @Min(0) @Max(1000) @Digits(integer=4, fraction=0) BigDecimal accepted,
            @NotNull @Min(0) @Max(1000) @Digits(integer=4, fraction=0) BigDecimal wrongEdition,
            @NotNull @Min(0) @Max(1000) @Digits(integer=4, fraction=0) BigDecimal pirated,
            @NotNull @Min(0) @Max(1000) @Digits(integer=4, fraction=0) BigDecimal damaged) {
        // 先校验原始数值再转整数，避免 JSON 小数反序列化时被悄悄截断。
        public int total() { return accepted.add(wrongEdition).add(pirated).add(damaged).intValueExact(); }
    }

    public record Payment(@NotNull @Pattern(regexp="CASH|WECHAT|ALIPAY|CAMPUS", message="请选择付款方式") String method) {}
}
