package com.example.textbook.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 新建/编辑征订批次。
 * 新建时 selectionIds 必填（至少一条已通过的选用申请），编辑草稿时忽略该字段。
 */
@Data
public class OrderBatchDTO {

    @NotBlank(message = "批次名称不能为空")
    @Size(max = 100, message = "批次名称不能超过 100 字")
    private String batchName;

    @NotBlank(message = "学期不能为空")
    @Pattern(regexp = "\\d{4}-\\d{4}-[12]", message = "学期格式应为 2026-2027-1")
    private String semester;

    @NotNull(message = "请设置学生确认缴费截止时间")
    private LocalDateTime deadline;

    @Size(max = 255, message = "备注不能超过 255 字")
    private String remark;

    /** 新建时勾选的选用申请 ID */
    private List<Long> selectionIds;
}
