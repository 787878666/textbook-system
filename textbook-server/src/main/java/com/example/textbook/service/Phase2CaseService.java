package com.example.textbook.service;

import com.example.textbook.auth.UserContext;
import com.example.textbook.common.BizException;
import com.example.textbook.common.PageResult;
import com.example.textbook.dto.Phase2CampusRequests.*;
import com.example.textbook.entity.OrderBatch;
import com.example.textbook.mapper.Phase2CampusMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class Phase2CaseService {

    private static final Set<String> CATEGORIES = Set.of("MISSED_SELECTION", "MISSING_BOOK", "WRONG_EDITION", "DAMAGED", "OTHER");
    private static final Set<String> CONTEXT_TYPES = Set.of("COURSE", "SELECTION", "ORDER_ITEM", "STUDENT_TEXTBOOK", "SUPPLEMENT", "BATCH");
    private static final Set<String> OPEN_STATUSES = Set.of("SUBMITTED", "ACCEPTED", "NEED_INFO");
    private static final Set<String> FINAL_STATUSES = Set.of("RESOLVED", "REJECTED", "CLOSED");
    private static final Set<String> TEACHER_CATEGORIES = Set.of("WRONG_EDITION", "MISSING_BOOK");

    private final Phase2CampusMapper mapper;
    private final Phase2NotificationService notificationService;

    public List<Map<String, Object>> courses() {
        return mapper.studentCaseCourses(UserContext.getUserId());
    }

    public List<CaseVO> studentCases() {
        Long studentId = UserContext.getUserId();
        List<CaseVO> cases = mapper.selectStudentCases(studentId);
        for (CaseVO item : cases) {
            decorate(item);
            attachEvents(item, true);
        }
        return cases;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> create(StudentCaseForm form) {
        Long studentId = UserContext.getUserId();
        if (form == null) {
            throw new BizException(400, "请填写需求单内容");
        }
        String rawCategory = trimToNull(form.getCategory());
        String category = rawCategory == null ? null : rawCategory.toUpperCase(Locale.ROOT);
        if (category == null || !CATEGORIES.contains(category)) {
            throw new BizException(400, "需求类别不正确");
        }
        String title = trimToNull(form.getTitle());
        if (title == null) {
            throw new BizException(400, "请填写需求标题");
        }
        if (title.length() > 150) {
            throw new BizException(400, "需求标题不能超过150个字符");
        }
        String description = trimToNull(form.getDescription());
        if (description == null) {
            throw new BizException(400, "请填写需求描述");
        }
        String rawType = trimToNull(form.getContextType());
        String contextType = rawType == null ? null : rawType.toUpperCase(Locale.ROOT);
        if (contextType == null || !CONTEXT_TYPES.contains(contextType)) {
            throw new BizException(400, "关联上下文类型不正确");
        }
        if (form.getContextId() == null) {
            throw new BizException(400, "请选择关联的业务数据");
        }
        UserBrief student = mapper.selectUserBasic(studentId);
        if (student == null || !"STUDENT".equals(student.getRole()) || student.getStatus() == null || student.getStatus() != 1) {
            throw new BizException(403, "当前学生账号不可用");
        }
        ContextInfo context = deriveContext(contextType, form.getContextId(), studentId, student);
        String contextRef = contextType + ":" + form.getContextId();

        CaseRow existing = mapper.selectCaseByDedupForUpdate(studentId, category, contextRef);
        if (existing != null) {
            if (existing.getStatus() != null && OPEN_STATUSES.contains(existing.getStatus())) {
                throw new BizException(400, "同一事项已有未办结需求单");
            }
            if (existing.getStatus() == null || !FINAL_STATUSES.contains(existing.getStatus())) {
                throw new BizException(400, "当前工单状态不允许重新提交");
            }
            mapper.updateCaseReuse(existing.getId(), title, description);
            mapper.insertCaseEvent(existing.getId(), studentId, "STUDENT", "REFEEDBACK",
                    existing.getStatus(), "SUBMITTED", description, 1);
            notifyNewCase(existing.getId(), category, title, studentId, context.courseId, true);
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("id", existing.getId());
            result.put("reused", true);
            return result;
        }

        CaseRow row = new CaseRow();
        row.setCaseNo(generateCaseNo());
        row.setStudentId(studentId);
        row.setCourseId(context.courseId);
        row.setBatchId(context.batchId);
        row.setOrderItemId(context.orderItemId);
        row.setCategory(category);
        row.setTitle(title);
        row.setDescription(description);
        row.setContextType(contextType);
        row.setContextId(form.getContextId());
        row.setContextRef(contextRef);
        row.setStatus("SUBMITTED");
        try {
            mapper.insertCase(row);
        } catch (DuplicateKeyException e) {
            throw new BizException(400, "同一事项已有未办结需求单，请勿重复提交");
        }
        if (row.getId() == null) {
            throw new BizException(500, "需求单创建失败");
        }
        mapper.insertCaseEvent(row.getId(), studentId, "STUDENT", "CREATE", null, "SUBMITTED", description, 1);
        notifyNewCase(row.getId(), category, title, studentId, context.courseId, false);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", row.getId());
        result.put("reused", false);
        return result;
    }

    @Transactional(rollbackFor = Exception.class)
    public void supplementInfo(Long id, CaseEventForm form) {
        Long studentId = UserContext.getUserId();
        String note = requiredNote(form == null ? null : form.getNote(), "请填写补充说明");
        CaseRow row = requireOwnedCase(id, studentId);
        if (!"NEED_INFO".equals(row.getStatus())) {
            throw new BizException(400, "当前工单状态不允许补充材料");
        }
        mapper.studentSupplementCase(row.getId());
        mapper.insertCaseEvent(row.getId(), studentId, "STUDENT", "STUDENT_SUPPLEMENT",
                "NEED_INFO", "ACCEPTED", note, 1);
        notificationService.notifyUsers(mapper.selectEnabledAdminIds(), "学生已补充需求单材料",
                "需求单 " + row.getCaseNo() + "《" + row.getTitle() + "》已补充材料：" + note + "。请前往 /admin/cases 查看。",
                "CASE", row.getId(), "/admin/cases");
    }

    @Transactional(rollbackFor = Exception.class)
    public void confirm(Long id) {
        Long studentId = UserContext.getUserId();
        CaseRow row = requireOwnedCase(id, studentId);
        if (!"RESOLVED".equals(row.getStatus())) {
            throw new BizException(400, "当前工单状态不允许确认关闭");
        }
        mapper.studentConfirmCase(row.getId());
        mapper.insertCaseEvent(row.getId(), studentId, "STUDENT", "CONFIRM",
                "RESOLVED", "CLOSED", "学生确认处理完成", 1);
        notificationService.notifyUsers(mapper.selectEnabledAdminIds(), "学生已确认需求单办结",
                "需求单 " + row.getCaseNo() + "《" + row.getTitle() + "》已由学生确认关闭，请前往 /admin/cases 查看。",
                "CASE", row.getId(), "/admin/cases");
    }

    @Transactional(rollbackFor = Exception.class)
    public void feedback(Long id, CaseEventForm form) {
        Long studentId = UserContext.getUserId();
        String note = requiredNote(form == null ? null : form.getNote(), "请填写反馈内容");
        CaseRow row = requireOwnedCase(id, studentId);
        String oldStatus = row.getStatus();
        if (oldStatus == null || !FINAL_STATUSES.contains(oldStatus)) {
            throw new BizException(400, "当前工单状态不允许再次反馈");
        }
        mapper.studentFeedbackCase(row.getId());
        mapper.insertCaseEvent(row.getId(), studentId, "STUDENT", "REFEEDBACK", oldStatus, "ACCEPTED", note, 1);
        UserBrief student = mapper.selectUserBasic(studentId);
        String studentName = student == null ? "学生" : student.getRealName();
        notificationService.notifyUsers(mapper.selectEnabledAdminIds(), "学生对需求单再次反馈",
                studentName + "对需求单 " + row.getCaseNo() + "《" + row.getTitle() + "》再次反馈：" + note + "。请前往 /admin/cases 查看。",
                "CASE", row.getId(), "/admin/cases");
        CourseRow course = row.getCourseId() == null ? null : mapper.selectCourseById(row.getCourseId());
        if (course != null && course.getTeacherId() != null) {
            notificationService.notify(course.getTeacherId(), "学生对教材问题工单再次反馈",
                    "学生" + studentName + "对课程《" + course.getCourseName() + "》的工单《" + row.getTitle() + "》再次反馈：" + note + "。请前往 /teacher/workbench 查看。",
                    "CASE", row.getId(), "/teacher/workbench");
        }
    }

    public PageResult<CaseVO> adminPage(String status, String category, String semester, Integer page, Integer size) {
        String statusFilter = trimToNull(status);
        statusFilter = statusFilter == null ? null : statusFilter.toUpperCase(Locale.ROOT);
        String categoryFilter = trimToNull(category);
        categoryFilter = categoryFilter == null ? null : categoryFilter.toUpperCase(Locale.ROOT);
        String semesterFilter = trimToNull(semester);
        int p = page == null || page < 1 ? 1 : page;
        int s = size == null || size < 1 ? 20 : Math.min(size, 100);
        long total = mapper.countAdminCases(statusFilter, categoryFilter, semesterFilter);
        List<CaseVO> list = mapper.selectAdminCases(statusFilter, categoryFilter, semesterFilter, (p - 1) * s, s);
        for (CaseVO item : list) {
            decorate(item);
            attachEvents(item, false);
        }
        return new PageResult<>(total, list);
    }

    public CaseVO adminDetail(Long id) {
        CaseVO item = id == null ? null : mapper.selectCaseVoById(id);
        if (item == null) {
            throw new BizException(404, "需求工单不存在");
        }
        decorate(item);
        attachEvents(item, false);
        return item;
    }

    @Transactional(rollbackFor = Exception.class)
    public void accept(Long id, AdminCaseForm form) {
        Long adminId = UserContext.getUserId();
        CaseRow row = requireCaseForUpdate(id);
        if (!"SUBMITTED".equals(row.getStatus())) {
            throw new BizException(400, "仅已提交的需求工单可以受理");
        }
        String note = form == null ? null : trimToNull(form.getNote());
        mapper.acceptCase(row.getId(), adminId);
        mapper.insertCaseEvent(row.getId(), adminId, "ADMIN", "ACCEPT", "SUBMITTED", "ACCEPTED", note, 1);
        notificationService.notify(row.getStudentId(), "你的教材需求单已受理",
                "需求单《" + row.getTitle() + "》已受理" + (note == null ? "" : "，处理说明：" + note) + "。请前往 /student/cases 查看进度。",
                "CASE", row.getId(), "/student/cases");
    }

    @Transactional(rollbackFor = Exception.class)
    public void needInfo(Long id, AdminCaseForm form) {
        Long adminId = UserContext.getUserId();
        String note = requiredNote(form == null ? null : form.getNote(), "请填写需要补充的信息");
        CaseRow row = requireCaseForUpdate(id);
        if (!"SUBMITTED".equals(row.getStatus()) && !"ACCEPTED".equals(row.getStatus())) {
            throw new BizException(400, "当前工单状态不允许要求补充材料");
        }
        String oldStatus = row.getStatus();
        mapper.updateCaseState(row.getId(), "NEED_INFO", row.getOutcome(), row.getResolution(), 0);
        mapper.insertCaseEvent(row.getId(), adminId, "ADMIN", "NEED_INFO", oldStatus, "NEED_INFO", note, 1);
        notificationService.notify(row.getStudentId(), "需求工单需要补充信息",
                "需求单《" + row.getTitle() + "》需要你补充信息：" + note + "。请前往 /student/cases 处理。",
                "CASE", row.getId(), "/student/cases");
    }

    @Transactional(rollbackFor = Exception.class)
    public void reject(Long id, AdminCaseForm form) {
        Long adminId = UserContext.getUserId();
        String note = requiredNote(form == null ? null : form.getNote(), "驳回时必须填写处理说明");
        CaseRow row = requireCaseForUpdate(id);
        String oldStatus = row.getStatus();
        if (oldStatus == null || !Set.of("SUBMITTED", "ACCEPTED", "NEED_INFO", "RESOLVED").contains(oldStatus)) {
            throw new BizException(400, "当前工单状态不允许驳回");
        }
        mapper.updateCaseState(row.getId(), "REJECTED", "REJECTED", note, 1);
        mapper.insertCaseEvent(row.getId(), adminId, "ADMIN", "REJECT", oldStatus, "REJECTED", note, 1);
        notificationService.notify(row.getStudentId(), "你的教材需求单已被驳回",
                "需求单《" + row.getTitle() + "》已被驳回，处理说明：" + note + "。请前往 /student/cases 查看。",
                "CASE", row.getId(), "/student/cases");
    }

    @Transactional(rollbackFor = Exception.class)
    public void resolve(Long id, AdminCaseForm form) {
        Long adminId = UserContext.getUserId();
        String note = requiredNote(form == null ? null : form.getNote(), "办结时必须填写处理结果");
        CaseRow row = requireCaseForUpdate(id);
        String oldStatus = row.getStatus();
        if (oldStatus == null || !Set.of("SUBMITTED", "ACCEPTED", "NEED_INFO").contains(oldStatus)) {
            throw new BizException(400, "当前工单状态不允许处理完成");
        }
        mapper.updateCaseState(row.getId(), "RESOLVED", "RESOLVED", note, 1);
        mapper.insertCaseEvent(row.getId(), adminId, "ADMIN", "RESOLVE", oldStatus, "RESOLVED", note, 1);
        notificationService.notify(row.getStudentId(), "你的教材需求单已处理完成",
                "需求单《" + row.getTitle() + "》已处理完成，处理结果：" + note + "。请前往 /student/cases 确认。",
                "CASE", row.getId(), "/student/cases");
    }

    /**
     * 供增补单等后续流程追加处理记录，不改变工单状态。
     */
    @Transactional(rollbackFor = Exception.class)
    public void recordEvent(Long caseId, String action, String note, Long actorId, String actorRole, boolean visibleToStudent) {
        if (caseId == null || actorId == null || trimToNull(action) == null || trimToNull(actorRole) == null) {
            throw new BizException(400, "工单事件参数不完整");
        }
        CaseRow row = mapper.selectCaseById(caseId);
        if (row == null) {
            throw new BizException(404, "需求工单不存在");
        }
        mapper.insertCaseEvent(caseId, actorId, actorRole.trim(), action.trim(), null, null, note, visibleToStudent ? 1 : 0);
        mapper.updateCaseState(caseId, row.getStatus(), row.getOutcome(), row.getResolution(), 0);
    }

    private ContextInfo deriveContext(String type, Long contextId, Long studentId, UserBrief student) {
        ContextInfo info = new ContextInfo();
        switch (type) {
            case "COURSE" -> {
                CourseRow course = mapper.selectCourseById(contextId);
                if (course == null) {
                    throw new BizException(404, "课程不存在");
                }
                if (!isInCourseRoster(course, null, student)) {
                    throw new BizException(403, "无权为该课程提交需求单");
                }
                info.courseId = course.getId();
            }
            case "SELECTION" -> {
                SelectionRow selection = mapper.selectSelectionRowById(contextId);
                if (selection == null) {
                    throw new BizException(404, "选用申报不存在");
                }
                CourseRow course = mapper.selectCourseById(selection.getCourseId());
                boolean inRoster = course != null && isInCourseRoster(course, selection.getClassId(), student);
                if (!inRoster && mapper.countStudentSelectionRecords(studentId, selection.getId()) == 0) {
                    throw new BizException(403, "无权为该选用申报提交需求单");
                }
                info.courseId = selection.getCourseId();
            }
            case "ORDER_ITEM" -> {
                ReminderItemContext context = mapper.selectReminderItemContext(contextId);
                if (context == null) {
                    throw new BizException(404, "订单明细不存在");
                }
                if (mapper.countStudentOrderItemRecords(studentId, contextId) == 0) {
                    // 漏选人没有订单，只能从本人有资格查看的已发布书单发起。
                    OrderBatch batch = mapper.selectBatchById(context.getBatchId());
                    CourseRow course = mapper.selectCourseById(context.getCourseId());
                    if (batch == null || batch.getStatus() == null || batch.getStatus() < 1
                            || course == null || !isInCourseRoster(course, null, student)) {
                        throw new BizException(403, "无权为该订单明细提交需求单");
                    }
                }
                info.courseId = context.getCourseId();
                info.batchId = context.getBatchId();
                info.orderItemId = context.getOrderItemId();
            }
            case "STUDENT_TEXTBOOK" -> {
                StudentTextbookContext record = mapper.selectStudentTextbookContext(contextId);
                if (record == null) {
                    throw new BizException(404, "领用记录不存在");
                }
                if (!studentId.equals(record.getStudentId())) {
                    throw new BizException(403, "只能为本人领用记录提交需求单");
                }
                ReminderItemContext context = mapper.selectReminderItemContext(record.getOrderItemId());
                if (context == null) {
                    throw new BizException(404, "订单明细不存在");
                }
                info.courseId = context.getCourseId();
                info.batchId = context.getBatchId();
                info.orderItemId = record.getOrderItemId();
            }
            case "SUPPLEMENT" -> {
                SupplementContext record = mapper.selectSupplementContext(contextId);
                if (record == null) {
                    throw new BizException(404, "增补单不存在");
                }
                if (!studentId.equals(record.getStudentId())) {
                    throw new BizException(403, "只能为本人增补单提交需求单");
                }
                info.courseId = record.getCourseId();
                info.batchId = record.getBatchId();
                info.orderItemId = record.getOrderItemId();
                if (record.getOrderItemId() != null) {
                    ReminderItemContext context = mapper.selectReminderItemContext(record.getOrderItemId());
                    if (context != null) {
                        if (info.batchId == null) {
                            info.batchId = context.getBatchId();
                        }
                        if (info.courseId == null) {
                            info.courseId = context.getCourseId();
                        }
                    }
                }
            }
            case "BATCH" -> {
                OrderBatch batch = mapper.selectBatchById(contextId);
                if (batch == null) {
                    throw new BizException(404, "批次不存在");
                }
                if (mapper.countStudentBatchAccess(studentId, contextId) == 0) {
                    throw new BizException(403, "无权为该批次提交需求单");
                }
                info.courseId = mapper.selectSingleCourseIdByBatch(contextId);
                info.batchId = batch.getId();
            }
            default -> throw new BizException(400, "关联上下文类型不正确");
        }
        return info;
    }

    private boolean isInCourseRoster(CourseRow course, Long selectionClassId, UserBrief student) {
        RosterSnapshotRow snapshot = mapper.selectRosterSnapshot(course.getId());
        if (snapshot != null) {
            RosterRow row = mapper.selectRosterRow(course.getId(), student.getId());
            return row != null && row.getStatus() != null && row.getStatus() == 1;
        }
        Long effectiveClassId = course.getClassId() != null ? course.getClassId() : selectionClassId;
        if (effectiveClassId == null) {
            effectiveClassId = mapper.selectFallbackClassId(course.getId());
        }
        return effectiveClassId != null && effectiveClassId.equals(student.getClassId());
    }

    private void notifyNewCase(Long caseId, String category, String title, Long studentId, Long courseId, boolean reused) {
        UserBrief student = mapper.selectUserBasic(studentId);
        String studentName = student == null ? "学生" : student.getRealName();
        CourseRow course = courseId == null ? null : mapper.selectCourseById(courseId);
        String coursePart = course == null ? "" : "（课程《" + course.getCourseName() + "》）";
        String prefix = reused ? "学生重新提交" : "学生提交";
        String adminTitle = reused ? "教材需求工单重新提交" : "新的教材需求工单待处理";
        notificationService.notifyUsers(mapper.selectEnabledAdminIds(), adminTitle,
                studentName + prefix + "需求单《" + title + "》" + coursePart + "，类别：" + categoryName(category) + "。请前往 /admin/cases 处理。",
                "CASE", caseId, "/admin/cases");
        if (TEACHER_CATEGORIES.contains(category) && course != null && course.getTeacherId() != null) {
            String teacherTitle = reused ? "教材问题工单重新提交" : "新的教材问题工单待回复";
            notificationService.notify(course.getTeacherId(), teacherTitle,
                    "学生" + studentName + "就课程《" + course.getCourseName() + "》提交了《" + title + "》（" + categoryName(category) + "）" + (reused ? "并重新反馈" : "") + "，请前往 /teacher/workbench 查看答复。",
                    "CASE", caseId, "/teacher/workbench");
        }
    }

    private CaseRow requireOwnedCase(Long id, Long studentId) {
        CaseRow row = id == null ? null : mapper.selectCaseRowForUpdate(id);
        if (row == null || !studentId.equals(row.getStudentId())) {
            throw new BizException(404, "需求工单不存在");
        }
        return row;
    }

    private CaseRow requireCaseForUpdate(Long id) {
        CaseRow row = id == null ? null : mapper.selectCaseRowForUpdate(id);
        if (row == null) {
            throw new BizException(404, "需求工单不存在");
        }
        return row;
    }

    private String requiredNote(String value, String message) {
        String note = trimToNull(value);
        if (note == null) {
            throw new BizException(400, message);
        }
        return note;
    }

    private void attachEvents(CaseVO item, boolean visibleOnly) {
        List<CaseEventVO> events = mapper.selectCaseEvents(item.getId(), visibleOnly);
        for (CaseEventVO event : events) {
            event.setActionName(actionName(event.getAction()));
            if (visibleOnly) {
                event.setVisibleToStudent(null);
            }
        }
        item.setEvents(events);
    }

    private void decorate(CaseVO item) {
        item.setCategoryName(categoryName(item.getCategory()));
        item.setStatusName(statusName(item.getStatus()));
    }

    private String generateCaseNo() {
        String date = LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE);
        String random = UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase(Locale.ROOT);
        return "REQ" + date + random;
    }

    private String categoryName(String category) {
        if (category == null) {
            return "";
        }
        return switch (category) {
            case "MISSED_SELECTION" -> "漏选补订";
            case "MISSING_BOOK" -> "缺书/没有教材";
            case "WRONG_EDITION" -> "疑似错版";
            case "DAMAGED" -> "破损";
            case "OTHER" -> "其他";
            default -> category;
        };
    }

    private String statusName(String status) {
        if (status == null) {
            return "";
        }
        return switch (status) {
            case "SUBMITTED" -> "待受理";
            case "ACCEPTED" -> "已受理";
            case "NEED_INFO" -> "待补充";
            case "RESOLVED" -> "已处理待确认";
            case "REJECTED" -> "已驳回";
            case "CLOSED" -> "已关闭";
            default -> status;
        };
    }

    private String actionName(String action) {
        if (action == null) {
            return "";
        }
        return switch (action) {
            case "CREATE" -> "创建工单";
            case "ACCEPT" -> "受理工单";
            case "NEED_INFO" -> "要求补充材料";
            case "STUDENT_SUPPLEMENT" -> "学生补充材料";
            case "RESOLVE" -> "处理完成";
            case "REJECT" -> "驳回工单";
            case "CONFIRM" -> "确认关闭";
            case "REFEEDBACK" -> "再次反馈";
            case "TEACHER_REPLY" -> "教师回复";
            case "SUPPLEMENT_CREATED" -> "生成增补单";
            case "SUPPLEMENT_PAID" -> "增补单付款";
            case "SUPPLEMENT_COMPLETED" -> "增补单完成";
            default -> action;
        };
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static class ContextInfo {
        private Long courseId;
        private Long batchId;
        private Long orderItemId;
    }
}
