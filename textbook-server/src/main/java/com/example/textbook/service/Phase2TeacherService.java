package com.example.textbook.service;

import com.example.textbook.auth.UserContext;
import com.example.textbook.common.BizException;
import com.example.textbook.dto.Phase2CampusRequests.*;
import com.example.textbook.entity.Textbook;
import com.example.textbook.mapper.Phase2CampusMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class Phase2TeacherService {

    private static final BigDecimal MAX_PRICE = new BigDecimal("99999999.99");
    private static final Set<String> REMINDER_TYPES = Set.of("UNRESPONSIVE", "UNPAID", "GAP", "PICKUP");

    private final Phase2CampusMapper mapper;
    private final Phase2NotificationService notificationService;

    public List<TeacherCourseVO> courses() {
        Long teacherId = UserContext.getUserId();
        List<TeacherCourseVO> courses = mapper.selectTeacherActiveCourses(teacherId);
        List<TeacherCourseItemVO> items = mapper.selectTeacherCourseItems(teacherId);
        Map<Long, List<TeacherCourseItemVO>> itemMap = new LinkedHashMap<>();
        for (TeacherCourseItemVO item : items) {
            // 截止后以结算快照为准，不能把释放的未付订单重新算作未响应。
            if (item.getRosterCount() == null) {
                item.setRosterCount(mapper.countEffectiveRoster(item.getCourseId(), item.getEffectiveClassId()));
                item.setUnresponsiveCount(mapper.countUnresponsive(item.getCourseId(), item.getEffectiveClassId(), item.getOrderItemId()));
            }
            itemMap.computeIfAbsent(item.getCourseId(), k -> new ArrayList<>()).add(item);
        }
        for (TeacherCourseVO course : courses) {
            course.setRosterCount(mapper.countEffectiveRoster(course.getCourseId(), course.getClassId()));
            course.setItems(itemMap.getOrDefault(course.getCourseId(), new ArrayList<>()));
        }
        return courses;
    }

    public List<ReusableVO> reusable() {
        return mapper.selectReusableSelections(UserContext.getUserId());
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> reuse(ReuseForm form) {
        Long teacherId = UserContext.getUserId();
        if (form == null || form.getSourceSelectionId() == null) {
            throw new BizException(400, "请选择要复用的选用申报");
        }
        if (form.getTargetCourseId() == null) {
            throw new BizException(400, "请选择目标课程");
        }
        SelectionRow source = mapper.selectSelectionRowById(form.getSourceSelectionId());
        if (source == null) {
            throw new BizException(404, "源选用申报不存在");
        }
        if (!teacherId.equals(source.getTeacherId())) {
            throw new BizException(403, "只能复用本人的选用申报");
        }
        if (source.getStatus() == null || source.getStatus() != 1
                || source.getActiveVersion() == null || source.getActiveVersion() != 1) {
            throw new BizException(400, "仅已通过且当前有效的选用申报可以复用");
        }
        CourseRow sourceCourse = mapper.selectCourseById(source.getCourseId());
        if (sourceCourse == null) {
            throw new BizException(404, "源课程不存在");
        }
        CourseRow target = mapper.selectCourseById(form.getTargetCourseId());
        if (target == null) {
            throw new BizException(404, "目标课程不存在");
        }
        if (!teacherId.equals(target.getTeacherId())) {
            throw new BizException(403, "只能向本人负责的课程复用书单");
        }
        if (target.getStatus() == null || target.getStatus() != 1) {
            throw new BizException(400, "目标课程未启用");
        }
        if (target.getClassId() == null) {
            throw new BizException(400, "目标课程未设置授课班级");
        }
        if (mapper.countSelectionDuplicateForReuse(target.getId(), source.getTextbookId()) > 0) {
            throw new BizException(400, "目标课程已存在该教材的有效或待审核申报");
        }
        String extra = trimToNull(form.getReason());
        String reason = "复用书单：" + sourceCourse.getCourseName() + (extra == null ? "" : "；" + extra);
        SelectionRow row = new SelectionRow();
        row.setCourseId(target.getId());
        row.setTextbookId(source.getTextbookId());
        row.setTeacherId(teacherId);
        row.setClassId(target.getClassId());
        row.setSemester(target.getSemester());
        row.setStudentCount(source.getStudentCount() == null ? 0 : source.getStudentCount());
        row.setReason(clip(reason, 500));
        row.setBookRole(source.getBookRole() == null ? 1 : source.getBookRole());
        row.setAcceptOldEdition(source.getAcceptOldEdition() == null ? 1 : source.getAcceptOldEdition());
        row.setLatestUseDate(source.getLatestUseDate());
        row.setStatus(0);
        row.setActiveVersion(1);
        try {
            mapper.insertSelectionCopy(row);
        } catch (DuplicateKeyException e) {
            throw new BizException(400, "目标课程已存在该教材的有效、待审核或历史申报，无法重复提交");
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", row.getId());
        return result;
    }

    public List<TextbookRequestVO> textbookRequests() {
        return mapper.selectTextbookRequests(UserContext.getUserId(), null);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> createTextbookRequest(TextbookRequestForm form) {
        Long teacherId = UserContext.getUserId();
        if (form == null || form.getCourseId() == null) {
            throw new BizException(400, "请选择所属课程");
        }
        CourseRow course = mapper.selectCourseById(form.getCourseId());
        if (course == null || !teacherId.equals(course.getTeacherId())) {
            throw new BizException(404, "课程不存在或不属于当前教师");
        }
        if (course.getStatus() == null || course.getStatus() != 1) {
            throw new BizException(400, "课程未启用，不能申请新增教材");
        }
        String title = required(form.getTitle(), "请填写教材名称", 150, "教材名称不能超过150个字符");
        String isbn = required(form.getIsbn(), "请填写ISBN", 20, "ISBN不能超过20个字符");
        String publisher = required(form.getPublisher(), "请填写出版社", 100, "出版社不能超过100个字符");
        String reason = required(form.getReason(), "请填写申请理由", 500, "申请理由不能超过500个字符");
        String author = optional(form.getAuthor(), 100, "作者不能超过100个字符");
        String edition = optional(form.getEdition(), 20, "版次不能超过20个字符");
        if (form.getPrice() == null || form.getPrice().compareTo(BigDecimal.ZERO) <= 0) {
            throw new BizException(400, "教材价格必须大于0");
        }
        if (form.getPrice().compareTo(MAX_PRICE) > 0) {
            throw new BizException(400, "教材价格超出允许范围");
        }
        BigDecimal price = form.getPrice().setScale(2, RoundingMode.HALF_UP);
        if (price.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BizException(400, "教材价格必须大于0");
        }
        mapper.insertTextbookRequest(course.getId(), teacherId, title, author, isbn, publisher, edition, price, reason);
        Long id = mapper.lastInsertId();
        if (id == null) {
            throw new BizException(500, "教材新增申请提交失败");
        }
        UserBrief teacher = mapper.selectUserBasic(teacherId);
        String teacherName = teacher == null ? "教师" : teacher.getRealName();
        notificationService.notifyUsers(mapper.selectEnabledAdminIds(), "新的教材新增申请待审核",
                teacherName + "为课程《" + course.getCourseName() + "》申请新增教材《" + title + "》（ISBN：" + isbn + "），请及时审核。",
                "TEACHING_TEXTBOOK", id, "/admin/cases?tab=teaching");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", id);
        return result;
    }

    public List<EditionRequestVO> editionRequests() {
        return mapper.selectEditionRequests(UserContext.getUserId(), null);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> createEditionRequest(EditionRequestForm form) {
        Long teacherId = UserContext.getUserId();
        if (form == null || form.getSelectionId() == null) {
            throw new BizException(400, "请选择要换版的选用申报");
        }
        if (form.getNewTextbookId() == null) {
            throw new BizException(400, "请选择新教材");
        }
        String reason = required(form.getReason(), "请填写换版原因", 500, "换版原因不能超过500个字符");
        SelectionRow selection = mapper.selectSelectionRowForUpdate(form.getSelectionId());
        if (selection == null) {
            throw new BizException(404, "选用申报不存在");
        }
        if (!teacherId.equals(selection.getTeacherId())) {
            throw new BizException(403, "只能为本人的选用申报申请换版");
        }
        if (selection.getStatus() == null || selection.getStatus() != 1
                || selection.getActiveVersion() == null || selection.getActiveVersion() != 1) {
            throw new BizException(400, "仅已通过且当前有效的选用申报可以申请换版");
        }
        if (selection.getTextbookId().equals(form.getNewTextbookId())) {
            throw new BizException(400, "新教材不能与原教材相同");
        }
        Textbook newBook = mapper.selectTextbookById(form.getNewTextbookId());
        if (newBook == null || newBook.getStatus() != 1) {
            throw new BizException(400, "新教材不存在或未启用");
        }
        if (mapper.countPendingEditionRequest(selection.getId()) > 0) {
            throw new BizException(400, "该选用申报已有待审核的换版申请");
        }
        mapper.insertEditionRequest(selection.getId(), selection.getCourseId(), teacherId,
                selection.getTextbookId(), form.getNewTextbookId(), reason);
        Long id = mapper.lastInsertId();
        if (id == null) {
            throw new BizException(500, "换版申请提交失败");
        }
        CourseRow course = mapper.selectCourseById(selection.getCourseId());
        UserBrief teacher = mapper.selectUserBasic(teacherId);
        Textbook oldBook = mapper.selectTextbookById(selection.getTextbookId());
        notificationService.notifyUsers(mapper.selectEnabledAdminIds(), "新的教材换版申请待审核",
                (teacher == null ? "教师" : teacher.getRealName()) + "为课程《"
                        + (course == null ? "" : course.getCourseName()) + "》申请将《"
                        + (oldBook == null ? "" : oldBook.getTitle()) + "》换版为《" + newBook.getTitle() + "》，请及时审核。",
                "TEACHING_EDITION", id, "/admin/cases?tab=teaching");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", id);
        return result;
    }

    public List<TextbookRequestVO> adminTextbookRequests(Integer status) {
        return mapper.selectTextbookRequests(null, status);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> reviewTextbookRequest(Long id, ReviewForm form) {
        Long reviewerId = UserContext.getUserId();
        Integer result = validateReview(form);
        String comment = trimToNull(form.getComment());
        if (result == 2 && comment == null) {
            throw new BizException(400, "驳回时必须填写审核意见");
        }
        if (comment != null && comment.length() > 500) {
            throw new BizException(400, "审核意见不能超过500个字符");
        }
        TextbookRequestVO request = id == null ? null : mapper.selectTextbookRequestForUpdate(id);
        if (request == null) {
            throw new BizException(404, "教材新增申请不存在");
        }
        if (request.getStatus() == null || request.getStatus() != 0) {
            throw new BizException(400, "该申请已审核，请勿重复操作");
        }
        Map<String, Object> out = new LinkedHashMap<>();
        if (result == 2) {
            if (mapper.rejectTextbookRequest(request.getId(), reviewerId, comment) == 0) {
                throw new BizException(400, "该申请已审核，请勿重复操作");
            }
            notificationService.notify(request.getTeacherId(), "教材新增申请已驳回",
                    "你申请的教材《" + request.getTitle() + "》未通过审核，原因：" + comment + "。请前往 /teacher/workbench 查看并修改后重新申请。",
                    "TEACHING_TEXTBOOK", request.getId(), "/teacher/workbench");
            return out;
        }
        Long textbookId;
        Textbook existing = mapper.selectTextbookByIsbn(request.getIsbn());
        if (existing != null) {
            textbookId = existing.getId();
        } else {
            try {
                mapper.insertNewTextbook(request.getIsbn(), request.getTitle(), request.getAuthor(),
                        request.getPublisher(), request.getEdition(), request.getPrice());
                textbookId = mapper.lastInsertId();
                if (textbookId == null) {
                    throw new BizException(500, "教材入库失败");
                }
            } catch (DuplicateKeyException e) {
                Textbook concurrent = mapper.selectTextbookByIsbn(request.getIsbn());
                if (concurrent == null) {
                    throw new BizException(400, "同一ISBN的教材正在被处理，请稍后重试");
                }
                textbookId = concurrent.getId();
            }
        }
        if (mapper.approveTextbookRequest(request.getId(), textbookId, reviewerId, comment) == 0) {
            throw new BizException(400, "该申请已审核，请勿重复操作");
        }
        notificationService.notify(request.getTeacherId(), "教材新增申请已通过",
                "你申请的教材《" + request.getTitle() + "》已通过审核并进入教材库，可继续用于选用申报。请前往 /teacher/workbench 查看。",
                "TEACHING_TEXTBOOK", request.getId(), "/teacher/workbench");
        out.put("textbookId", textbookId);
        return out;
    }

    public List<EditionRequestVO> adminEditionRequests(Integer status) {
        return mapper.selectEditionRequests(null, status);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> reviewEditionRequest(Long id, ReviewForm form) {
        Long reviewerId = UserContext.getUserId();
        Integer result = validateReview(form);
        String comment = trimToNull(form.getComment());
        if (result == 2 && comment == null) {
            throw new BizException(400, "驳回时必须填写审核意见");
        }
        if (comment != null && comment.length() > 500) {
            throw new BizException(400, "审核意见不能超过500个字符");
        }
        EditionRequestVO request = id == null ? null : mapper.selectEditionRequestForUpdate(id);
        if (request == null) {
            throw new BizException(404, "换版申请不存在");
        }
        if (request.getStatus() == null || request.getStatus() != 0) {
            throw new BizException(400, "该申请已审核，请勿重复操作");
        }
        Map<String, Object> out = new LinkedHashMap<>();
        if (result == 2) {
            if (mapper.rejectEditionRequest(request.getId(), reviewerId, comment) == 0) {
                throw new BizException(400, "该申请已审核，请勿重复操作");
            }
            Textbook rejectedNew = mapper.selectTextbookById(request.getNewTextbookId());
            notificationService.notify(request.getTeacherId(), "教材换版申请已驳回",
                    "你提交的换用《" + (rejectedNew == null ? "新教材" : rejectedNew.getTitle()) + "》申请未通过审核，原因：" + comment + "。请前往 /teacher/workbench 查看。",
                    "TEACHING_EDITION", request.getId(), "/teacher/workbench");
            return out;
        }

        SelectionRow oldSelection = mapper.selectSelectionRowForUpdate(request.getSelectionId());
        if (oldSelection == null) {
            throw new BizException(400, "原选用申报不存在，无法换版");
        }
        if (oldSelection.getStatus() == null || oldSelection.getStatus() != 1
                || oldSelection.getActiveVersion() == null || oldSelection.getActiveVersion() != 1) {
            throw new BizException(400, "原选用申报已不是当前有效版本，无法换版");
        }
        Textbook newBook = mapper.selectTextbookById(request.getNewTextbookId());
        if (newBook == null || newBook.getStatus() != 1) {
            throw new BizException(400, "新教材不存在或未启用");
        }
        if (request.getNewTextbookId().equals(oldSelection.getTextbookId())
                || (request.getOldTextbookId() != null && request.getNewTextbookId().equals(request.getOldTextbookId()))) {
            throw new BizException(400, "新教材必须与原教材不同");
        }
        if (mapper.countAnySelectionDuplicate(oldSelection.getCourseId(), oldSelection.getClassId(),
                oldSelection.getSemester(), request.getNewTextbookId()) > 0) {
            throw new BizException(400, "目标课程、班级和学期已存在该教材的选用申报");
        }
        String finalComment = comment == null ? "换版申请通过" : comment;
        int inserted;
        try {
            inserted = mapper.insertEditionNewSelection(oldSelection.getId(), request.getNewTextbookId());
        } catch (DuplicateKeyException e) {
            throw new BizException(400, "目标课程、班级和学期已存在该教材的选用申报");
        }
        Long newSelectionId = mapper.lastInsertId();
        if (inserted == 0 || newSelectionId == null) {
            throw new BizException(400, "生成新版选用申报失败，请刷新后重试");
        }
        if (mapper.deactivateSelection(oldSelection.getId()) == 0) {
            throw new BizException(400, "原选用申报状态已变化，请刷新后重试");
        }
        mapper.insertSelectionReview(newSelectionId, reviewerId, 1, finalComment);
        if (mapper.approveEditionRequest(request.getId(), newSelectionId, reviewerId, finalComment) == 0) {
            throw new BizException(400, "该申请已审核，请勿重复操作");
        }

        CourseRow course = mapper.selectCourseById(oldSelection.getCourseId());
        Textbook oldBook = mapper.selectTextbookById(oldSelection.getTextbookId());
        String courseName = course == null ? "课程" : course.getCourseName();
        String oldTitle = oldBook == null ? "原教材" : oldBook.getTitle();
        String newTitle = newBook.getTitle();
        notificationService.notify(oldSelection.getTeacherId(), "教材换版申请已通过",
                "你提交的课程《" + courseName + "》教材由《" + oldTitle + "》换用《" + newTitle + "》的申请已通过。旧版本及已付订单继续保留、不受影响，后续新批次使用新版教材。请前往 /teacher/workbench 查看。",
                "TEACHING_EDITION", request.getId(), "/teacher/workbench");
        Long effectiveClassId = course != null && course.getClassId() != null ? course.getClassId() : oldSelection.getClassId();
        List<Long> studentIds = mapper.selectRosterRecipientIds(oldSelection.getCourseId(), effectiveClassId);
        notificationService.notifyUsers(studentIds, "课程教材换版通知",
                "课程《" + courseName + "》教材由《" + oldTitle + "》换版为《" + newTitle + "》。旧版本及已付订单继续保留、不受影响，后续批次使用新版教材。请前往 /student/textbooks 查看。",
                "TEACHING_EDITION", request.getId(), "/student/textbooks");
        out.put("newSelectionId", newSelectionId);
        return out;
    }

    public List<CaseVO> questions() {
        Long teacherId = UserContext.getUserId();
        List<CaseVO> cases = mapper.selectTeacherQuestionCases(teacherId);
        for (CaseVO item : cases) {
            decorateCase(item);
            List<CaseEventVO> events = mapper.selectCaseEvents(item.getId(), true);
            for (CaseEventVO event : events) {
                event.setVisibleToStudent(null);
            }
            item.setEvents(events);
        }
        return cases;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> replyQuestion(Long caseId, CaseEventForm form) {
        Long teacherId = UserContext.getUserId();
        String note = form == null ? null : trimToNull(form.getNote());
        if (note == null) {
            throw new BizException(400, "请填写教师回复内容");
        }
        CaseRow row = caseId == null ? null : mapper.selectCaseRowForUpdate(caseId);
        if (row == null) {
            throw new BizException(404, "需求工单不存在");
        }
        if (row.getCourseId() == null) {
            throw new BizException(403, "无权处理该工单");
        }
        CourseRow course = mapper.selectCourseById(row.getCourseId());
        if (course == null || !teacherId.equals(course.getTeacherId())) {
            throw new BizException(403, "无权处理该工单");
        }
        mapper.insertCaseEvent(row.getId(), teacherId, "TEACHER", "TEACHER_REPLY",
                row.getStatus(), row.getStatus(), note, 1);
        mapper.updateTeacherReply(row.getId(), note);
        UserBrief teacher = mapper.selectUserBasic(teacherId);
        String teacherName = teacher == null ? "任课教师" : teacher.getRealName();
        notificationService.notify(row.getStudentId(), "教师已回复你的教材需求单",
                "课程《" + course.getCourseName() + "》的工单《" + row.getTitle() + "》已有教师回复：" + note + "。请前往 /student/cases 查看。",
                "CASE", row.getId(), "/student/cases");
        notificationService.notifyUsers(mapper.selectEnabledAdminIds(), "教师已回复需求工单",
                teacherName + "已回复课程《" + course.getCourseName() + "》的工单《" + row.getTitle() + "》（" + row.getCaseNo() + "）：" + note + "。请前往 /admin/cases 查看。",
                "CASE", row.getId(), "/admin/cases");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("ok", true);
        return result;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> remind(ReminderForm form) {
        Long senderId = UserContext.getUserId();
        if (form == null || form.getOrderItemId() == null) {
            throw new BizException(400, "请选择要催办的教材明细");
        }
        String type = trimToNull(form.getType());
        type = type == null ? null : type.toUpperCase(Locale.ROOT);
        if (type == null || !REMINDER_TYPES.contains(type)) {
            throw new BizException(400, "不支持的催办类型");
        }
        String message = required(form.getMessage(), "请填写催办内容", 500, "催办内容不能超过500个字符");
        ReminderItemContext context = mapper.selectReminderItemContext(form.getOrderItemId());
        if (context == null) {
            throw new BizException(404, "订单明细不存在");
        }
        if (!senderId.equals(context.getTeacherId())) {
            throw new BizException(403, "只能催办本人负责课程的教材明细");
        }
        if (("UNRESPONSIVE".equals(type) || "UNPAID".equals(type))
                && (!Integer.valueOf(1).equals(context.getBatchStatus()) || context.getDeadline() == null
                || !context.getDeadline().isAfter(java.time.LocalDateTime.now()))) {
            throw new BizException(400, "征订未开放或已截止，不能再催选、催缴");
        }
        List<Long> rawRecipients;
        String targetPath;
        String title;
        String prefix;
        String suffix = " 请前往 " + (type.equals("GAP") ? "/admin/procurement" : "/student/textbooks") + " 查看处理。";
        String courseAndBook = "【" + context.getCourseName() + "】《" + context.getTextbookTitle() + "》";
        switch (type) {
            case "UNRESPONSIVE" -> {
                rawRecipients = mapper.selectUnresponsiveStudentIds(context.getCourseId(), context.getOrderItemId());
                title = "请尽快确认教材";
                prefix = courseAndBook + "尚未确认教材需求，请尽快完成选择或登记自备。提醒：";
            }
            case "UNPAID" -> {
                rawRecipients = mapper.selectUnpaidStudentIds(context.getOrderItemId());
                title = "请尽快完成教材缴费";
                prefix = courseAndBook + "尚有未缴费用，请及时完成缴费。提醒：";
            }
            case "PICKUP" -> {
                rawRecipients = mapper.selectPickupStudentIds(context.getOrderItemId());
                title = "请及时领取教材";
                prefix = courseAndBook + "已缴费待领取，请及时领取。提醒：";
            }
            case "GAP" -> {
                if (context.getShortageQty() == null || context.getShortageQty() <= 0) {
                    throw new BizException(400, "当前教材明细没有采购缺口，无需催办");
                }
                rawRecipients = mapper.selectEnabledAdminIds();
                title = "教材采购缺口催办";
                prefix = courseAndBook + "存在 " + context.getShortageQty() + " 册采购缺口，请及时处理采购。提醒：";
            }
            default -> throw new BizException(400, "不支持的催办类型");
        }
        targetPath = type.equals("GAP") ? "/admin/procurement" : "/student/textbooks";
        Set<Long> distinct = new LinkedHashSet<>();
        if (rawRecipients != null) {
            for (Long id : rawRecipients) {
                if (id != null) {
                    distinct.add(id);
                }
            }
        }
        if (distinct.isEmpty()) {
            throw new BizException(400, "当前没有需要提醒的对象");
        }
        mapper.insertReminder(type, context.getCourseId(), context.getBatchId(), context.getOrderItemId(),
                senderId, message, distinct.size());
        Long reminderId = mapper.lastInsertId();
        if (reminderId == null) {
            throw new BizException(500, "催办记录保存失败");
        }
        String content = composeReminder(prefix, message, suffix);
        notificationService.notifyUsers(distinct, title, content, "REMINDER", reminderId, targetPath);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("reminderId", reminderId);
        result.put("recipientCount", distinct.size());
        return result;
    }

    public List<ReminderVO> reminders(Integer limit) {
        int size = limit == null || limit < 1 ? 20 : Math.min(limit, 100);
        return mapper.selectRemindersBySender(UserContext.getUserId(), size);
    }

    private String composeReminder(String prefix, String message, String suffix) {
        int available = 500 - prefix.length() - suffix.length();
        if (available < 0) {
            return clip(prefix + message + suffix, 500);
        }
        String body = message.length() <= available ? message : message.substring(0, available);
        return prefix + body + suffix;
    }

    private Integer validateReview(ReviewForm form) {
        if (form == null || form.getResult() == null || (form.getResult() != 1 && form.getResult() != 2)) {
            throw new BizException(400, "审核结果只能为通过或驳回");
        }
        return form.getResult();
    }

    private String required(String value, String emptyMessage, int maxLength, String tooLongMessage) {
        String trimmed = trimToNull(value);
        if (trimmed == null) {
            throw new BizException(400, emptyMessage);
        }
        if (trimmed.length() > maxLength) {
            throw new BizException(400, tooLongMessage);
        }
        return trimmed;
    }

    private String optional(String value, int maxLength, String tooLongMessage) {
        String trimmed = trimToNull(value);
        if (trimmed != null && trimmed.length() > maxLength) {
            throw new BizException(400, tooLongMessage);
        }
        return trimmed;
    }

    private void decorateCase(CaseVO item) {
        item.setCategoryName(categoryName(item.getCategory()));
        item.setStatusName(statusName(item.getStatus()));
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

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private String clip(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
