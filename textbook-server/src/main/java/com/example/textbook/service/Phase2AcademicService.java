package com.example.textbook.service;

import com.example.textbook.auth.UserContext;
import com.example.textbook.common.BizException;
import com.example.textbook.dto.Phase2CampusRequests.*;
import com.example.textbook.mapper.Phase2CampusMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;

@Service
@RequiredArgsConstructor
public class Phase2AcademicService {

    private static final BigDecimal MAX_CREDIT = new BigDecimal("20");

    private final Phase2CampusMapper mapper;
    private final Phase2NotificationService notificationService;
    private final Phase2ReservationService reservations;

    public List<CourseOfferingVO> listOfferings(String semester, String keyword) {
        return mapper.selectCourseOfferings(trimToNull(semester), trimToNull(keyword));
    }

    public Map<String, Object> options() {
        List<Map<String, Object>> teachers = new ArrayList<>();
        for (UserBrief teacher : mapper.selectEnabledTeachers()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", teacher.getId());
            item.put("username", teacher.getUsername());
            item.put("realName", teacher.getRealName());
            item.put("college", teacher.getCollege());
            teachers.add(item);
        }
        TreeSet<String> semesters = new TreeSet<>((a, b) -> b.compareTo(a));
        List<String> existing = mapper.selectExistingSemesters();
        if (existing != null) {
            for (String semester : existing) {
                if (semester != null && !semester.isBlank()) {
                    semesters.add(semester);
                }
            }
        }
        semesters.add(currentAcademicSemester());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("teachers", teachers);
        result.put("classes", mapper.selectClassOptions());
        result.put("semesters", new ArrayList<>(semesters));
        return result;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> create(CourseOfferingForm form) {
        Long actorId = UserContext.getUserId();
        CourseRow row = validatedCourse(form, null, true);
        row.setStatus(form.getStatus() == null ? 1 : validStatus(form.getStatus()));
        mapper.insertCourse(row);
        Long id = mapper.lastInsertId();
        if (id == null) {
            throw new BizException(500, "课程创建失败");
        }
        row.setId(id);
        ensureSnapshotLocked(row, actorId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", id);
        return result;
    }

    @Transactional(rollbackFor = Exception.class)
    public void update(Long id, CourseOfferingForm form) {
        CourseRow existing = id == null ? null : mapper.selectCourseById(id);
        if (existing == null) {
            throw new BizException(404, "课程不存在");
        }
        CourseRow row = validatedCourse(form, id, true);
        row.setId(id);
        row.setStatus(form == null || form.getStatus() == null ? existing.getStatus() : validStatus(form.getStatus()));
        mapper.updateCourse(row);
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateStatus(Long id, Integer status) {
        if (status == null || (status != 0 && status != 1)) {
            throw new BizException(400, "课程状态只能为0或1");
        }
        if (id == null || mapper.selectCourseById(id) == null) {
            throw new BizException(404, "课程不存在");
        }
        mapper.updateCourseStatus(id, status);
    }

    @Transactional(rollbackFor = Exception.class)
    public RosterView initializeRoster(Long courseId) {
        Long actorId = UserContext.getUserId();
        CourseRow course = courseId == null ? null : mapper.selectCourseForUpdate(courseId);
        if (course == null) {
            throw new BizException(404, "课程不存在");
        }
        ensureSnapshotLocked(course, actorId);
        return buildRosterView(course);
    }

    public RosterView getRoster(Long courseId) {
        CourseRow course = courseId == null ? null : mapper.selectCourseById(courseId);
        if (course == null) {
            throw new BizException(404, "课程不存在");
        }
        return buildRosterView(course);
    }

    public List<RosterChangeVO> getRosterChanges(Long courseId) {
        if (courseId == null || mapper.selectCourseById(courseId) == null) {
            throw new BizException(404, "课程不存在");
        }
        List<RosterChangeVO> changes = mapper.selectRosterChanges(courseId);
        for (RosterChangeVO change : changes) {
            change.setActionName(rosterActionName(change.getAction()));
        }
        return changes;
    }

    private String rosterActionName(String action) {
        if (action == null) {
            return "";
        }
        return switch (action) {
            case "INITIALIZE" -> "初始化快照";
            case "ADD" -> "补录";
            case "EXCEPTION" -> "选修例外";
            case "RESTORE" -> "恢复名单";
            case "REMOVE" -> "移除";
            case "TRANSFER_OUT" -> "转出至目标课程";
            case "TRANSFER_IN" -> "由其他课程转入";
            default -> action;
        };
    }

    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public Map<String, Object> rosterAction(Long courseId, RosterActionForm form) {
        Long actorId = UserContext.getUserId();
        if (form == null) {
            throw new BizException(400, "请填写名单调整内容");
        }
        String action = trimToNull(form.getAction());
        action = action == null ? null : action.toUpperCase(Locale.ROOT);
        if (action == null || !List.of("ADD", "EXCEPTION", "RESTORE", "REMOVE", "TRANSFER").contains(action)) {
            throw new BizException(400, "名单调整动作不正确");
        }
        String rawReason = trimToNull(form.getReason());
        if (rawReason == null) {
            throw new BizException(400, "请填写调整原因");
        }
        if (rawReason.length() > 500) {
            throw new BizException(400, "调整原因不能超过500个字符");
        }
        Long studentId = form.getStudentId();
        if (studentId == null) {
            throw new BizException(400, "请选择学生");
        }
        if (courseId == null) {
            throw new BizException(404, "课程不存在");
        }
        Long targetId = form.getTargetCourseId();
        if ("TRANSFER".equals(action)) {
            if (targetId == null) {
                throw new BizException(400, "请选择转入课程");
            }
            if (targetId.equals(courseId)) {
                throw new BizException(400, "转入课程不能与当前课程相同");
            }
        }

        UserBrief student = mapper.selectUserBasicForUpdate(studentId);
        if (student == null || !"STUDENT".equals(student.getRole())
                || student.getStatus() == null || student.getStatus() != 1) {
            throw new BizException(400, "学生不存在或未启用");
        }

        CourseRow source;
        CourseRow target = null;
        if ("TRANSFER".equals(action)) {
            if (courseId < targetId) {
                source = mapper.selectCourseForUpdate(courseId);
                target = mapper.selectCourseForUpdate(targetId);
            } else {
                target = mapper.selectCourseForUpdate(targetId);
                source = mapper.selectCourseForUpdate(courseId);
            }
        } else {
            source = mapper.selectCourseForUpdate(courseId);
        }
        if (source == null) {
            throw new BizException(404, "课程不存在");
        }
        if ("TRANSFER".equals(action)) {
            if (target == null) {
                throw new BizException(404, "转入课程不存在");
            }
            if (target.getStatus() == null || target.getStatus() != 1) {
                throw new BizException(400, "转入课程未启用");
            }
        }

        ensureSnapshotLocked(source, actorId);
        RosterRow current = mapper.selectRosterForUpdate(source.getId(), studentId);

        if ("REMOVE".equals(action)) {
            if (current == null || current.getStatus() == null || current.getStatus() != 1) {
                return rosterResult(source.getId());
            }
            String reason = clip(rawReason, 500);
            mapper.updateRosterInactive(source.getId(), studentId, reason);
            reservations.releaseOnRosterExit(source.getId(), studentId);
            mapper.insertRosterChange(source.getId(), studentId, "REMOVE", reason, null, actorId);
            notificationService.notify(studentId, "课程名单调整通知",
                    "你已被移出《" + source.getCourseName() + "》的应确认名单，原因：" + reason,
                    "ROSTER", source.getId(), "/student/textbooks");
            return rosterResult(source.getId());
        }

        if ("TRANSFER".equals(action)) {
            if (current == null || current.getStatus() == null || current.getStatus() != 1) {
                return rosterResult(source.getId());
            }
            ensureSnapshotLocked(target, actorId);
            String sourceReason = clip("转出至" + target.getCourseName() + "：" + rawReason, 500);
            String targetReason = clip("由" + source.getCourseName() + "转入：" + rawReason, 500);
            mapper.updateRosterInactive(source.getId(), studentId, sourceReason);
            reservations.releaseOnRosterExit(source.getId(), studentId);
            mapper.insertRosterChange(source.getId(), studentId, "TRANSFER_OUT", sourceReason, null, actorId);

            RosterRow targetExisting = mapper.selectRosterForUpdate(target.getId(), studentId);
            if (targetExisting == null) {
                mapper.insertRosterRow(newRosterRow(target, student, "TRANSFER", 1, targetReason, actorId));
            } else {
                mapper.updateRosterActivate(target.getId(), studentId, "TRANSFER", targetReason);
            }
            mapper.insertRosterChange(target.getId(), studentId, "TRANSFER_IN", targetReason, source.getId(), actorId);
            notificationService.notify(studentId, "课程名单调整通知",
                    "你已从《" + source.getCourseName() + "》转入《" + target.getCourseName() + "》，原因：" + rawReason,
                    "ROSTER", target.getId(), "/student/textbooks");
            return rosterResult(source.getId());
        }

        if (("ADD".equals(action) || "RESTORE".equals(action))
                && current != null && current.getStatus() != null && current.getStatus() == 1) {
            return rosterResult(source.getId());
        }

        String reason = clip(rawReason, 500);
        if (current == null) {
            mapper.insertRosterRow(newRosterRow(source, student, "EXCEPTION", 1, reason, actorId));
        } else {
            String sourceType;
            if ("EXCEPTION".equals(action)) {
                sourceType = "EXCEPTION";
            } else {
                sourceType = trimToNull(current.getSource());
                if (sourceType == null) {
                    sourceType = "EXCEPTION";
                }
            }
            mapper.updateRosterActivate(source.getId(), studentId, sourceType, reason);
        }
        mapper.insertRosterChange(source.getId(), studentId, action, reason, null, actorId);
        String actionName = switch (action) {
            case "ADD" -> "新增到";
            case "RESTORE" -> "恢复到";
            default -> "标记为";
        };
        notificationService.notify(studentId, "课程名单调整通知",
                "你的《" + source.getCourseName() + "》应确认名单状态已调整（" + actionName + "名单），原因：" + reason,
                "ROSTER", source.getId(), "/student/textbooks");
        return rosterResult(source.getId());
    }

    public Map<String, Object> previewImport(ImportForm form) {
        List<ImportRow> rows = form == null || form.getRows() == null ? List.of() : form.getRows();
        List<ImportPreviewRow> checked = validateImportRows(rows);
        long validCount = checked.stream().filter(ImportPreviewRow::isValid).count();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total", checked.size());
        result.put("validCount", validCount);
        result.put("invalidCount", checked.size() - validCount);
        result.put("rows", checked);
        return result;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> confirmImport(ImportForm form) {
        if (form == null || form.getRows() == null || form.getRows().isEmpty()) {
            throw new BizException(400, "导入数据不能为空");
        }
        List<ImportPreviewRow> checked = validateImportRows(form.getRows());
        if (checked.stream().anyMatch(row -> !row.isValid())) {
            throw new BizException(400, "存在校验失败的行，请先修正后再导入");
        }
        Long actorId = UserContext.getUserId();
        List<Long> ids = new ArrayList<>();
        for (ImportPreviewRow row : checked) {
            UserBrief teacher = mapper.selectUserBasic(row.getTeacherId());
            ClassOption clazz = mapper.selectClassById(row.getClassId());
            CourseRow course = new CourseRow();
            course.setCourseCode(row.getCourseCode());
            course.setCourseName(row.getCourseName());
            course.setCollege(teacher == null ? null : (trimToNull(teacher.getCollege()) != null
                    ? teacher.getCollege() : (clazz == null ? null : clazz.getCollege())));
            course.setCredit(row.getCredit());
            course.setSemester(row.getSemester());
            course.setTeacherId(row.getTeacherId());
            course.setClassId(row.getClassId());
            course.setStatus(1);
            mapper.insertCourse(course);
            Long id = mapper.lastInsertId();
            if (id == null) {
                throw new BizException(500, "课程导入失败");
            }
            course.setId(id);
            ensureSnapshotLocked(course, actorId);
            ids.add(id);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("created", ids.size());
        result.put("ids", ids);
        return result;
    }

    /**
     * 首次名单快照初始化；存在快照时直接返回已有状态，不重做、不增删学生。
     */
    private boolean ensureSnapshotLocked(CourseRow course, Long actorId) {
        if (mapper.selectRosterSnapshot(course.getId()) != null) {
            return false;
        }
        Long classId = course.getClassId();
        if (classId == null) {
            classId = mapper.selectFallbackClassId(course.getId());
        }
        List<RosterSeedRow> seeds = classId == null ? List.of() : mapper.selectEnabledStudentsByClassId(classId);
        mapper.insertRosterSnapshot(course.getId(), actorId, seeds.size());
        for (RosterSeedRow seed : seeds) {
            RosterWriteRow row = new RosterWriteRow();
            row.setCourseId(course.getId());
            row.setStudentId(seed.getStudentId());
            row.setStudentNo(seed.getStudentNo());
            row.setStudentName(seed.getStudentName());
            row.setClassId(seed.getClassId());
            row.setClassNo(seed.getClassNo());
            row.setClassName(seed.getClassName());
            row.setSource("ENROLLED");
            row.setStatus(1);
            row.setReason("首次生成应确认名单快照");
            row.setCreatedBy(actorId);
            mapper.insertRosterRow(row);
            mapper.insertRosterChange(course.getId(), seed.getStudentId(), "INITIALIZE",
                    "首次生成应确认名单快照", null, actorId);
        }
        return true;
    }

    private RosterWriteRow newRosterRow(CourseRow course, UserBrief student, String source,
                                        int status, String reason, Long actorId) {
        RosterWriteRow row = new RosterWriteRow();
        row.setCourseId(course.getId());
        row.setStudentId(student.getId());
        row.setStudentNo(student.getUsername());
        row.setStudentName(student.getRealName());
        Long classId = student.getClassId();
        row.setClassId(classId);
        if (classId != null) {
            ClassOption clazz = mapper.selectClassById(classId);
            if (clazz != null) {
                row.setClassNo(clazz.getClassNo());
                row.setClassName(clazz.getClassName());
            }
        }
        row.setSource(source);
        row.setStatus(status);
        row.setReason(reason);
        row.setCreatedBy(actorId);
        return row;
    }

    private RosterView buildRosterView(CourseRow course) {
        RosterSnapshotRow snapshot = mapper.selectRosterSnapshot(course.getId());
        RosterView view = new RosterView();
        view.setCourseId(course.getId());
        view.setCourseName(course.getCourseName());
        view.setSnapshotted(snapshot != null);
        view.setInitializedAt(snapshot == null ? null : snapshot.getInitializedAt());
        view.setStudents(snapshot == null ? List.of() : mapper.selectRosterStudents(course.getId()));
        return view;
    }

    private Map<String, Object> rosterResult(Long sourceCourseId) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("ok", true);
        result.put("rosterCount", mapper.countActiveRoster(sourceCourseId));
        return result;
    }

    private List<ImportPreviewRow> validateImportRows(List<ImportRow> rows) {
        List<ImportPreviewRow> result = new ArrayList<>();
        Map<String, Integer> firstSeen = new LinkedHashMap<>();
        for (int i = 0; i < rows.size(); i++) {
            ImportRow raw = rows.get(i) == null ? new ImportRow() : rows.get(i);
            List<String> errors = new ArrayList<>();
            String courseCode = trimToNull(raw.getCourseCode());
            String courseName = trimToNull(raw.getCourseName());
            String teacherUsername = trimToNull(raw.getTeacherUsername());
            String classNameInput = trimToNull(raw.getClassName());
            String semester = trimToNull(raw.getSemester());
            String creditText = trimToNull(raw.getCredit());

            if (courseCode == null) {
                errors.add("课程编号不能为空");
            } else if (courseCode.length() > 30) {
                errors.add("课程编号不能超过30个字符");
            }
            if (courseName == null) {
                errors.add("课程名称不能为空");
            } else if (courseName.length() > 100) {
                errors.add("课程名称不能超过100个字符");
            }
            if (semester == null) {
                errors.add("学期不能为空");
            } else if (semester.length() > 20) {
                errors.add("学期不能超过20个字符");
            }
            if (teacherUsername == null) {
                errors.add("教师工号不能为空");
            }
            if (classNameInput == null) {
                errors.add("班级不能为空");
            }

            Long teacherId = null;
            if (teacherUsername != null) {
                UserBrief teacher = mapper.selectEnabledTeacherByUsername(teacherUsername);
                if (teacher == null) {
                    errors.add("授课教师不存在或未启用");
                } else {
                    teacherId = teacher.getId();
                }
            }

            Long classId = null;
            if (classNameInput != null) {
                ClassOption clazz = mapper.selectClassByNo(classNameInput);
                if (clazz == null) {
                    List<ClassOption> sameName = mapper.selectClassesByName(classNameInput);
                    if (sameName.size() == 1) {
                        clazz = sameName.get(0);
                    } else if (sameName.size() > 1) {
                        errors.add("班级名称匹配到多个班级，请填写班级编号");
                    } else {
                        errors.add("班级不存在或名称不匹配");
                    }
                }
                if (clazz != null) {
                    classId = clazz.getId();
                }
            }

            BigDecimal credit = null;
            if (creditText != null) {
                try {
                    credit = new BigDecimal(creditText);
                    if (credit.compareTo(BigDecimal.ZERO) < 0 || credit.compareTo(MAX_CREDIT) > 0) {
                        errors.add("学分须为0到20之间的数字");
                    }
                } catch (NumberFormatException e) {
                    errors.add("学分为无效数字");
                }
            }

            if (courseCode != null && semester != null) {
                String key = (courseCode + "\u0000" + semester).toUpperCase(Locale.ROOT);
                Integer firstIndex = firstSeen.get(key);
                if (firstIndex != null) {
                    errors.add("与第" + (firstIndex + 1) + "行课程编号和学期重复");
                } else {
                    firstSeen.put(key, i);
                    if (mapper.countCourseByCodeSemester(courseCode, semester, null) > 0) {
                        errors.add("该课程编号和学期已存在");
                    }
                }
            }

            ImportPreviewRow row = new ImportPreviewRow();
            row.setRowIndex(i);
            row.setValid(errors.isEmpty());
            row.setErrors(errors);
            row.setTeacherId(teacherId);
            row.setClassId(classId);
            row.setCourseCode(courseCode);
            row.setCourseName(courseName);
            row.setTeacherUsername(teacherUsername);
            row.setClassName(classNameInput);
            row.setSemester(semester);
            row.setCredit(credit);
            result.add(row);
        }
        return result;
    }

    private CourseRow validatedCourse(CourseOfferingForm form, Long excludeId, boolean allowStatus) {
        if (form == null) {
            throw new BizException(400, "请填写课程信息");
        }
        String courseCode = trimToNull(form.getCourseCode());
        String courseName = trimToNull(form.getCourseName());
        String semester = trimToNull(form.getSemester());
        if (courseCode == null) {
            throw new BizException(400, "课程编号不能为空");
        }
        if (courseCode.length() > 30) {
            throw new BizException(400, "课程编号不能超过30个字符");
        }
        if (courseName == null) {
            throw new BizException(400, "课程名称不能为空");
        }
        if (courseName.length() > 100) {
            throw new BizException(400, "课程名称不能超过100个字符");
        }
        if (semester == null) {
            throw new BizException(400, "学期不能为空");
        }
        if (semester.length() > 20) {
            throw new BizException(400, "学期不能超过20个字符");
        }
        if (form.getTeacherId() == null) {
            throw new BizException(400, "请选择授课教师");
        }
        if (form.getClassId() == null) {
            throw new BizException(400, "请选择授课班级");
        }
        UserBrief teacher = mapper.selectUserBasic(form.getTeacherId());
        if (teacher == null || !"TEACHER".equals(teacher.getRole())
                || teacher.getStatus() == null || teacher.getStatus() != 1) {
            throw new BizException(400, "授课教师不存在或未启用");
        }
        ClassOption clazz = mapper.selectClassById(form.getClassId());
        if (clazz == null) {
            throw new BizException(400, "授课班级不存在");
        }
        if (form.getCredit() != null && (form.getCredit().compareTo(BigDecimal.ZERO) < 0
                || form.getCredit().compareTo(MAX_CREDIT) > 0)) {
            throw new BizException(400, "学分须为0到20之间的数字");
        }
        if (mapper.countCourseByCodeSemester(courseCode, semester, excludeId) > 0) {
            throw new BizException(400, "该课程编号和学期已存在");
        }
        CourseRow row = new CourseRow();
        row.setCourseCode(courseCode);
        row.setCourseName(courseName);
        row.setCollege(trimToNull(form.getCollege()));
        row.setCredit(form.getCredit());
        row.setSemester(semester);
        row.setTeacherId(form.getTeacherId());
        row.setClassId(form.getClassId());
        return row;
    }

    private int validStatus(Integer status) {
        if (status == null || (status != 0 && status != 1)) {
            throw new BizException(400, "课程状态只能为0或1");
        }
        return status;
    }

    private String currentAcademicSemester() {
        LocalDate now = LocalDate.now();
        int year = now.getYear();
        int month = now.getMonthValue();
        if (month >= 8) {
            return year + "-" + (year + 1) + "-1";
        }
        if (month == 1) {
            return (year - 1) + "-" + year + "-1";
        }
        return (year - 1) + "-" + year + "-2";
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
