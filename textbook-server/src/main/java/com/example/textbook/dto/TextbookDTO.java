package com.example.textbook.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;

// 编辑书目不接收库存、预占量和状态，避免覆盖征订期间发生的变动。
public record TextbookDTO(
        @NotBlank(message = "请输入 ISBN") @Size(max = 20) String isbn,
        @NotBlank(message = "请输入教材名称") @Size(max = 150) String title,
        @Size(max = 100) String author,
        @NotBlank(message = "请输入出版社") @Size(max = 100) String publisher,
        @Size(max = 20) String edition,
        @NotNull @Positive(message = "价格必须大于零")
        @Digits(integer = 8, fraction = 2, message = "价格最多八位整数、两位小数") BigDecimal price) {
    public record Status(@NotNull @Min(0) @Max(1) Integer status) {}
}
