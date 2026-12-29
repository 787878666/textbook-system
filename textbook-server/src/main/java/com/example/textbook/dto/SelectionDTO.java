package com.example.textbook.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;

@Data
public class SelectionDTO {

    @NotNull(message = "请选择课程")
    @Positive(message = "课程参数不正确")
    private Long courseId;

    @NotNull(message = "请选择教材")
    @Positive(message = "教材参数不正确")
    private Long textbookId;

    @NotNull(message = "请选择授课班级")
    @Positive(message = "班级参数不正确")
    private Long classId;

    @NotBlank(message = "学期不能为空")
    @Pattern(regexp = "\\d{4}-\\d{4}-[12]", message = "学期格式应为 2026-2027-1")
    private String semester;

    @NotNull(message = "请填写预计用书人数")
    @Min(value = 1, message = "预计用书人数至少为 1")
    @Max(value = 1000, message = "预计用书人数不能超过 1000")
    private Integer studentCount;

    @Size(max = 500, message = "选用理由不能超过 500 字")
    private String reason;

    @NotNull(message = "请选择教材性质")
    @Min(value = 1, message = "教材性质不正确")
    @Max(value = 2, message = "教材性质不正确")
    private Integer bookRole;

    @NotNull(message = "请选择是否接受旧版")
    @Min(value = 0, message = "是否接受旧版参数不正确")
    @Max(value = 1, message = "是否接受旧版参数不正确")
    private Integer acceptOldEdition;

    @NotNull(message = "请选择最晚用书日期")
    private LocalDate latestUseDate;
}
