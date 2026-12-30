package com.example.textbook.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class TextbookFeedbackDTO {

    @NotNull(message = "请选择教材")
    @Positive(message = "教材参数不正确")
    private Long textbookId;

    @NotNull(message = "请选择反馈类型")
    @Min(value = 1, message = "反馈类型不正确")
    @Max(value = 4, message = "反馈类型不正确")
    private Integer feedbackType;

    @NotBlank(message = "反馈内容不能为空")
    @Size(max = 1000, message = "反馈内容不能超过 1000 字")
    private String content;
}
