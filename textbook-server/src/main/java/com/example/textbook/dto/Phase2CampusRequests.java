package com.example.textbook.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public class Phase2CampusRequests {

    @Data
    public static class CourseOfferingForm {
        private String courseCode;
        private String courseName;
        private String college;
        private BigDecimal credit;
        private String semester;
        private Long teacherId;
        private Long classId;
        private Integer status;
    }

    @Data
    public static class CourseRow {
        private Long id;
        private String courseCode;
        private String courseName;
        private String college;
        private BigDecimal credit;
        private String semester;
        private Long teacherId;
        private Long classId;
        private Integer status;
    }

    @Data
    public static class StatusForm {
        private Integer status;
    }

    @Data
    public static class RosterActionForm {
        private String action;
        private Long studentId;
        private String reason;
        private Long targetCourseId;
    }

    @Data
    public static class ImportForm {
        private List<ImportRow> rows;
    }

    @Data
    public static class ImportRow {
        private String courseCode;
        private String courseName;
        private String teacherUsername;
        private String className;
        private String credit;
        private String semester;
    }

    @Data
    public static class ImportPreviewRow {
        private int rowIndex;
        private boolean valid;
        private List<String> errors;
        private Long teacherId;
        private Long classId;
        private String courseCode;
        private String courseName;
        private String teacherUsername;
        private String className;
        private String semester;
        private BigDecimal credit;
    }

    @Data
    public static class NotificationVO {
        private Long id;
        private String title;
        private String content;
        private String bizType;
        private Long bizId;
        private String targetPath;
        private Boolean isRead;
        private LocalDateTime createdAt;
        private LocalDateTime readAt;
    }

    @Data
    public static class HomeTodoVO {
        private String key;
        private String title;
        private String description;
        private long count;
        private String tone;
        private String path;
        private String actionLabel;
    }

    @Data
    public static class UserBrief {
        private Long id;
        private String username;
        private String realName;
        private String role;
        private Long classId;
        private String college;
        private Integer status;
    }

    @Data
    public static class ClassOption {
        private Long id;
        private String classNo;
        private String className;
        private String college;
        private String major;
        private Integer grade;
        private Integer studentCount;
    }

    @Data
    public static class CourseOfferingVO {
        private Long id;
        private String courseCode;
        private String courseName;
        private String college;
        private BigDecimal credit;
        private String semester;
        private Long teacherId;
        private String teacherName;
        private Long classId;
        private String classNo;
        private String className;
        private Integer studentCount;
        private Integer status;
        private Boolean rosterSnapshotted;
        private Long rosterActiveCount;
    }

    @Data
    public static class RosterSnapshotRow {
        private Long id;
        private Long courseId;
        private Long initializedBy;
        private LocalDateTime initializedAt;
        private Integer sourceCount;
    }

    @Data
    public static class RosterSeedRow {
        private Long studentId;
        private String studentNo;
        private String studentName;
        private Long classId;
        private String classNo;
        private String className;
    }

    @Data
    public static class RosterWriteRow {
        private Long courseId;
        private Long studentId;
        private String studentNo;
        private String studentName;
        private Long classId;
        private String classNo;
        private String className;
        private String source;
        private Integer status;
        private String reason;
        private Long createdBy;
    }

    @Data
    public static class RosterRow {
        private Long id;
        private Long courseId;
        private Long studentId;
        private String studentNo;
        private String studentName;
        private Long classId;
        private String classNo;
        private String className;
        private String source;
        private Integer status;
        private String reason;
        private Long createdBy;
        private LocalDateTime createdAt;
        private LocalDateTime updatedAt;
    }

    @Data
    public static class RosterStudentVO {
        private Long rosterId;
        private Long studentId;
        private String studentNo;
        private String studentName;
        private Long classId;
        private String classNo;
        private String className;
        private String source;
        private Integer status;
        private String reason;
        private LocalDateTime updatedAt;
    }

    @Data
    public static class RosterChangeVO {
        private Long id;
        private Long studentId;
        private String studentName;
        private String action;
        private String actionName;
        private String reason;
        private Long fromCourseId;
        private String actorName;
        private LocalDateTime createdAt;
    }

    @Data
    public static class RosterView {
        private Long courseId;
        private String courseName;
        private Boolean snapshotted;
        private LocalDateTime initializedAt;
        private List<RosterStudentVO> students;
    }

    @Data
    public static class TeacherCourseVO {
        private Long courseId;
        private String courseCode;
        private String courseName;
        private String semester;
        private Long classId;
        private String classNo;
        private String className;
        private Long rosterCount;
        private List<TeacherCourseItemVO> items;
    }

    @Data
    public static class TeacherCourseItemVO {
        private Long courseId;
        private Long batchId;
        private String batchNo;
        private Integer batchStatus;
        private Integer flowMode;
        private Long orderItemId;
        private Long selectionId;
        private Long textbookId;
        private String title;
        private String edition;
        private String isbn;
        private LocalDate latestUseDate;
        private Integer bookRole;
        private Long rosterCount;
        private Long respondedCount;
        private Long paidCount;
        private Long paidNewCount;
        private Long paidOldCount;
        private Long selfCount;
        private Long unpaidCount;
        private Long unresponsiveCount;
        private Long arrivedQty;
        private Long procurementQty;
        private Long shortageQty;
        private Long lockedForItemQty;
        private Long deliveredCount;
        private Integer newAvailable;
        private Integer usedAvailable;
        private Long questionCount;
        @JsonIgnore
        private Long effectiveClassId;
    }

    @Data
    public static class ReusableVO {
        private Long selectionId;
        private Long courseId;
        private String courseCode;
        private String courseName;
        private String semester;
        private Long textbookId;
        private String title;
        private String edition;
        private String isbn;
        private String publisher;
        private Integer bookRole;
        private Integer acceptOldEdition;
        private LocalDate latestUseDate;
        private String reason;
    }

    @Data
    public static class SelectionRow {
        private Long id;
        private Long courseId;
        private Long textbookId;
        private Long teacherId;
        private Long classId;
        private String semester;
        private Integer studentCount;
        private String reason;
        private Integer bookRole;
        private Integer acceptOldEdition;
        private LocalDate latestUseDate;
        private Integer status;
        private Integer activeVersion;
        private LocalDateTime submitTime;
        private LocalDateTime createTime;
        private LocalDateTime updateTime;
    }

    @Data
    public static class ReuseForm {
        private Long sourceSelectionId;
        private Long targetCourseId;
        private String reason;
    }

    @Data
    public static class TextbookRequestForm {
        private Long courseId;
        private String title;
        private String author;
        private String isbn;
        private String publisher;
        private String edition;
        private BigDecimal price;
        private String reason;
    }

    @Data
    public static class EditionRequestForm {
        private Long selectionId;
        private Long newTextbookId;
        private String reason;
    }

    @Data
    public static class TextbookRequestVO {
        private Long id;
        private Long courseId;
        private Long teacherId;
        private String title;
        private String author;
        private String isbn;
        private String publisher;
        private String edition;
        private BigDecimal price;
        private String reason;
        private Integer status;
        private String reviewComment;
        private Long reviewerId;
        private LocalDateTime reviewedAt;
        private Long textbookId;
        private LocalDateTime createdAt;
        private LocalDateTime updatedAt;
        private String courseName;
        private String teacherName;
        private String reviewerName;
    }

    @Data
    public static class EditionRequestVO {
        private Long id;
        private Long selectionId;
        private Long courseId;
        private Long teacherId;
        private Long oldTextbookId;
        private Long newTextbookId;
        private String reason;
        private Integer status;
        private String reviewComment;
        private Long reviewerId;
        private LocalDateTime reviewedAt;
        private Long newSelectionId;
        private LocalDateTime createdAt;
        private LocalDateTime updatedAt;
        private String courseName;
        private String teacherName;
        private String reviewerName;
        private String oldTitle;
        private String oldEdition;
        private String oldIsbn;
        private String oldPublisher;
        private BigDecimal oldPrice;
        private String newTitle;
        private String newEdition;
        private String newIsbn;
        private String newPublisher;
        private BigDecimal newPrice;
    }

    @Data
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class CaseEventVO {
        private Long id;
        private String action;
        private String actionName;
        private String note;
        private String actorRole;
        private LocalDateTime createdAt;
        private Boolean visibleToStudent;
    }

    @Data
    public static class CaseVO {
        private Long id;
        private String caseNo;
        private String category;
        private String categoryName;
        private String title;
        private String description;
        private String status;
        private String statusName;
        private String outcome;
        private String resolution;
        private String teacherReply;
        private String contextType;
        private Long contextId;
        private String contextRef;
        private Long courseId;
        private String courseName;
        private Long batchId;
        private String batchNo;
        private Long orderItemId;
        private Long studentId;
        private String studentName;
        private String studentUsername;
        private Long teacherId;
        private String teacherName;
        private Long assigneeId;
        private String assigneeName;
        private LocalDateTime createdAt;
        private LocalDateTime updatedAt;
        private LocalDateTime closedAt;
        private List<CaseEventVO> events;
    }

    @Data
    public static class StudentTextbookContext {
        private Long id;
        private Long orderItemId;
        private Long studentId;
    }

    @Data
    public static class SupplementContext {
        private Long id;
        private Long studentId;
        private Long courseId;
        private Long batchId;
        private Long orderItemId;
    }

    @Data
    public static class CaseRow {
        private Long id;
        private String caseNo;
        private Long studentId;
        private Long courseId;
        private Long batchId;
        private Long orderItemId;
        private String category;
        private String title;
        private String description;
        private String contextType;
        private Long contextId;
        private String contextRef;
        private String status;
        private String outcome;
        private String resolution;
        private Long assigneeId;
        private String teacherReply;
        private LocalDateTime createdAt;
        private LocalDateTime updatedAt;
        private LocalDateTime closedAt;
    }

    @Data
    public static class CaseEventForm {
        private String note;
    }

    @Data
    public static class StudentCaseForm {
        private String category;
        private String title;
        private String description;
        private String contextType;
        private Long contextId;
    }

    @Data
    public static class CaseCreateForm {
        private String category;
        private String title;
        private String description;
        private String contextType;
        private Long contextId;
    }

    @Data
    public static class AdminCaseForm {
        private String note;
    }

    @Data
    public static class ReminderForm {
        private Long orderItemId;
        private String type;
        private String message;
    }

    @Data
    public static class ReminderVO {
        private Long id;
        private String type;
        private Long courseId;
        private String courseName;
        private Long batchId;
        private String batchNo;
        private Long orderItemId;
        private String textbookTitle;
        private Long senderId;
        private String message;
        private Integer targetCount;
        private LocalDateTime createdAt;
    }

    @Data
    public static class ReminderItemContext {
        private Integer batchStatus;
        private java.time.LocalDateTime deadline;
        private Long orderItemId;
        private Long batchId;
        private String batchNo;
        private Long courseId;
        private String courseName;
        private String textbookTitle;
        private Long teacherId;
        private Integer flowMode;
        private Integer itemStatus;
        private Integer purchaseQty;
        private Integer shortageQty;
    }

    @Data
    public static class ReviewForm {
        private Integer result;
        private String comment;
    }

    @Data
    public static class StudentHomeCounts {
        private long pendingSelection;
        private long unpaidCount;
        private long paidUnreceived;
        private long activeCases;
    }

    @Data
    public static class TeacherHomeCounts {
        private long pendingSelections;
        private long pendingQuestions;
    }

    @Data
    public static class AdminHomeCounts {
        private long pendingSelections;
        private long pendingCases;
        private long openBatches;
        private long procurementGaps;
    }
}
