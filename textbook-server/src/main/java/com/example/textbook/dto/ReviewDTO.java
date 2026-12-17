package com.example.textbook.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class ReviewDTO {

    @NotNull(message = "请选择审核结果")
    @Min(value = 1, message = "审核结果不正确")
    @Max(value = 2, message = "审核结果不正确")
    private Integer result;

    @Size(max = 500, message = "审核意见不能超过 500 字")
    private String comment;
}
