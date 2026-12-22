package com.example.textbook.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;

/**
 * 学生选书：选择新书（1）或旧书（2）。
 */
@Data
public class StudentOrderDTO {

    @NotNull(message = "请选择征订明细")
    @Positive(message = "征订明细参数不正确")
    private Long orderItemId;

    @NotNull(message = "请选择新书或旧书")
    @Min(value = 1, message = "书籍类型只能是 1新书 或 2旧书")
    @Max(value = 2, message = "书籍类型只能是 1新书 或 2旧书")
    private Integer bookType;
}
