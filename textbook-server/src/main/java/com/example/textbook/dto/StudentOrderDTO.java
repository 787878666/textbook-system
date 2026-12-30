package com.example.textbook.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;
import java.math.BigDecimal;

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

    /** 对照学生确认时看到的报价。实际入账仍由服务器计算。 */
    public record PaymentQuote(@Min(1) @Max(2) Integer bookType, @Positive BigDecimal amountDue) {
        // 老客户端不带这两个字段。只要有一项，就必须同时验证两项。
        public boolean matches(Integer currentType, BigDecimal currentAmount) {
            if (bookType == null && amountDue == null) return true;
            return currentType.equals(bookType) && amountDue != null && currentAmount.compareTo(amountDue) == 0;
        }
    }
}
