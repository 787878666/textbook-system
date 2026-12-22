package com.example.textbook.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

@Data
public class BatchReviewDTO {

    @NotEmpty(message = "请选择要审核的申报")
    @Size(max = 100, message = "一次最多审核 100 条申报")
    private List<@NotNull(message = "申报编号不能为空") Long> ids;

    @NotNull(message = "请选择审核结果")
    @Min(value = 1, message = "审核结果不正确")
    @Max(value = 2, message = "审核结果不正确")
    private Integer result;

    @Size(max = 500, message = "审核意见不能超过 500 字")
    private String comment;
}
