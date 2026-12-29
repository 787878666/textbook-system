package com.example.textbook.service;

import com.example.textbook.auth.UserContext;
import com.example.textbook.common.BizException;
import com.example.textbook.common.PageResult;
import com.example.textbook.dto.SelectionDTO;
import com.example.textbook.entity.SysClass;
import com.example.textbook.entity.TextbookSelection;
import com.example.textbook.mapper.SelectionReferenceMapper;
import com.example.textbook.mapper.SysClassMapper;
import com.example.textbook.mapper.TextbookSelectionMapper;
import com.example.textbook.vo.CourseOptionVO;
import com.example.textbook.vo.SelectionStatsVO;
import com.example.textbook.vo.SelectionVO;
import com.example.textbook.vo.TeacherCourseOverviewVO;
import com.example.textbook.vo.TextbookOptionVO;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class TextbookSelectionService {

    private final TextbookSelectionMapper selectionMapper;
    private final SelectionReferenceMapper referenceMapper;
    private final SysClassMapper classMapper;

    public PageResult<SelectionVO> teacherPage(Integer status, String semester, String keyword,
                                               Integer page, Integer size) {
        return pageForTeacher(UserContext.getUserId(), status, semester, keyword, page, size);
    }

    public PageResult<SelectionVO> adminPage(Integer status, String semester, String keyword,
                                             Integer page, Integer size) {
        return pageForTeacher(null, status, semester, keyword, page, size);
    }

    public SelectionVO teacherDetail(Long id) {
        SelectionVO vo = requireDetail(id);
        if (!UserContext.getUserId().equals(vo.getTeacherId())) {
            throw new BizException(403, "只能查看自己的申报记录");
        }
        return vo;
    }

    public SelectionVO adminDetail(Long id) {
        return requireDetail(id);
    }

    public SelectionStatsVO adminStats() {
        return selectionMapper.selectStats(null);
    }

    public SelectionStatsVO teacherStats() {
        return selectionMapper.selectStats(UserContext.getUserId());
    }

    public List<CourseOptionVO> courseOptions() {
        return referenceMapper.selectTeacherCourses(UserContext.getUserId());
    }

    public List<TeacherCourseOverviewVO> teacherCourseOverview() {
        return referenceMapper.selectTeacherCourseOverview(UserContext.getUserId());
    }

    public List<TextbookOptionVO> textbookOptions() {
        return referenceMapper.selectActiveTextbooks();
    }

    @Transactional(rollbackFor = Exception.class)
    public Long create(SelectionDTO dto) {
        Long teacherId = UserContext.getUserId();
        SelectionDTO normalized = validateAndNormalize(dto, teacherId);
        TextbookSelection selection = new TextbookSelection();
        selection.setCourseId(normalized.getCourseId());
        selection.setTextbookId(normalized.getTextbookId());
        selection.setTeacherId(teacherId);
        selection.setClassId(normalized.getClassId());
        selection.setSemester(normalized.getSemester());
        selection.setStudentCount(normalized.getStudentCount());
        selection.setReason(normalized.getReason());
        selection.setBookRole(normalized.getBookRole());
        selection.setAcceptOldEdition(normalized.getAcceptOldEdition());
        selection.setLatestUseDate(normalized.getLatestUseDate());
        try {
            selectionMapper.insert(selection);
        } catch (DuplicateKeyException e) {
            throw new BizException(400, "该课程、班级和学期已存在申报记录");
        }
        return selection.getId();
    }

    @Transactional(rollbackFor = Exception.class)
    public void resubmit(Long id, SelectionDTO dto) {
        Long teacherId = UserContext.getUserId();
        TextbookSelection existing = selectionMapper.selectById(id);
        if (existing == null) {
            throw new BizException(404, "申报记录不存在");
        }
        if (!teacherId.equals(existing.getTeacherId())) {
            throw new BizException(403, "只能修改自己的申报记录");
        }
        if (existing.getStatus() != null && existing.getStatus() == 1) {
            throw new BizException(400, "已通过的申报不能修改");
        }
        SelectionDTO normalized = validateAndNormalize(dto, teacherId, id);
        int updated;
        try {
            updated = selectionMapper.resubmit(id, teacherId, normalized);
        } catch (DuplicateKeyException e) {
            throw new BizException(400, "该课程、班级和学期已存在申报记录");
        }
        if (updated == 0) {
            throw new BizException(400, "申报状态已变化，请刷新后重试");
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void withdraw(Long id) {
        Long teacherId = UserContext.getUserId();
        TextbookSelection existing = selectionMapper.selectById(id);
        if (existing == null) {
            throw new BizException(404, "申报记录不存在");
        }
        if (!teacherId.equals(existing.getTeacherId())) {
            throw new BizException(403, "只能撤回自己的申报记录");
        }
        if (existing.getStatus() == null || existing.getStatus() != 0) {
            throw new BizException(400, "只有待审核的申报可以撤回");
        }
        if (selectionMapper.withdraw(id, teacherId) == 0) {
            throw new BizException(400, "申报状态已变化，请刷新后重试");
        }
    }

    private PageResult<SelectionVO> pageForTeacher(Long teacherId, Integer status, String semester,
                                                   String keyword, Integer page, Integer size) {
        int p = (page == null || page < 1) ? 1 : page;
        int s = (size == null || size < 1) ? 10 : Math.min(size, 100);
        String sem = trimToNull(semester);
        String kw = trimToNull(keyword);
        long total = selectionMapper.countPage(teacherId, status, sem, kw);
        List<SelectionVO> list = selectionMapper.selectPage(
                teacherId, status, sem, kw, (p - 1) * s, s);
        return new PageResult<>(total, list);
    }

    private SelectionVO requireDetail(Long id) {
        SelectionVO vo = selectionMapper.selectVoById(id);
        if (vo == null) {
            throw new BizException(404, "申报记录不存在");
        }
        return vo;
    }

    private SelectionDTO validateAndNormalize(SelectionDTO dto, Long teacherId) {
        return validateAndNormalize(dto, teacherId, null);
    }

    private SelectionDTO validateAndNormalize(SelectionDTO dto, Long teacherId, Long excludeId) {
        CourseOptionVO course = referenceMapper.selectTeacherCourse(dto.getCourseId(), teacherId);
        if (course == null) {
            throw new BizException(400, "所选课程不存在、已停用或不属于当前教师");
        }
        String semester = dto.getSemester() == null ? "" : dto.getSemester().trim();
        if (!semester.equals(course.getSemester())) {
            throw new BizException(400, "申报学期必须与课程所属学期一致");
        }
        SysClass sysClass = classMapper.selectById(dto.getClassId());
        if (sysClass == null) {
            throw new BizException(400, "所选班级不存在");
        }
        if (course.getClassId() != null && !course.getClassId().equals(dto.getClassId())) {
            throw new BizException(400, "所选班级与该课程的授课班级不一致");
        }
        TextbookOptionVO textbook = referenceMapper.selectActiveTextbook(dto.getTextbookId());
        if (textbook == null) {
            throw new BizException(400, "所选教材不存在或已停用");
        }
        if (selectionMapper.countDuplicate(course.getId(), dto.getClassId(), semester, excludeId) > 0) {
            throw new BizException(400, "该课程、班级和学期已存在申报记录");
        }

        SelectionDTO normalized = new SelectionDTO();
        normalized.setCourseId(dto.getCourseId());
        normalized.setTextbookId(dto.getTextbookId());
        normalized.setClassId(dto.getClassId());
        normalized.setSemester(semester);
        normalized.setStudentCount(dto.getStudentCount());
        normalized.setReason(trimToNull(dto.getReason()));
        normalized.setBookRole(dto.getBookRole());
        normalized.setAcceptOldEdition(dto.getAcceptOldEdition());
        normalized.setLatestUseDate(dto.getLatestUseDate());
        return normalized;
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
