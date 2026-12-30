package com.example.textbook.vo;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 可加入征订批次的候选选用申请（status=1 已通过，且尚未被任何批次收录）。
 */
@Data
public class SelectionCandidateVO {
    private Long id;
    private Long courseId;
    private String courseCode;
    private String courseName;
    private Long textbookId;
    private String isbn;
    private String textbookTitle;
    private String publisher;
    private String edition;
    private BigDecimal price;
    private Long teacherId;
    private String teacherName;
    private Long classId;
    private String classNo;
    private String className;
    private Integer classStudentCount;
    private String semester;
    private Integer studentCount;
    /** 选用申请状态：1已通过 */
    private Integer status;
    /** 是否为后续批次的有效版本。 */
    private Integer activeVersion;
    /** 教材状态：1在用 0停用 */
    private Integer textbookStatus;
}
