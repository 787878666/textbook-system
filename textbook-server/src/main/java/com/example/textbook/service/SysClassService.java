package com.example.textbook.service;

import com.example.textbook.common.BizException;
import com.example.textbook.common.PageResult;
import com.example.textbook.dto.ClassDTO;
import com.example.textbook.entity.SysClass;
import com.example.textbook.mapper.SysClassMapper;
import com.example.textbook.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class SysClassService {

    private final SysClassMapper classMapper;
    private final SysUserMapper userMapper;

    public PageResult<SysClass> page(String keyword, Integer page, Integer size) {
        int p = (page == null || page < 1) ? 1 : page;
        int s = (size == null || size < 1) ? 10 : Math.min(size, 100);
        String kw = trimToNull(keyword);
        long total = classMapper.countPage(kw);
        List<SysClass> list = classMapper.selectPage(kw, (p - 1) * s, s);
        return new PageResult<>(total, list);
    }

    public List<SysClass> options() {
        return classMapper.selectOptions();
    }

    @Transactional(rollbackFor = Exception.class)
    public Long create(ClassDTO dto) {
        String classNo = trimToNull(dto.getClassNo());
        if (classNo == null) {
            throw new BizException(400, "班级编号不能为空");
        }
        if (classMapper.countByClassNo(classNo, null) > 0) {
            throw new BizException(400, "班级编号已存在");
        }

        SysClass sysClass = new SysClass();
        sysClass.setClassNo(classNo);
        sysClass.setClassName(dto.getClassName().trim());
        sysClass.setCollege(dto.getCollege().trim());
        sysClass.setMajor(dto.getMajor().trim());
        sysClass.setGrade(normalizeGrade(dto.getGrade()));
        sysClass.setStudentCount(normalizeCount(dto.getStudentCount()));
        classMapper.insert(sysClass);
        return sysClass.getId();
    }

    @Transactional(rollbackFor = Exception.class)
    public void update(Long id, ClassDTO dto) {
        SysClass existing = classMapper.selectById(id);
        if (existing == null) {
            throw new BizException(404, "班级不存在");
        }
        String classNo = trimToNull(dto.getClassNo());
        if (classNo == null) {
            throw new BizException(400, "班级编号不能为空");
        }
        if (classMapper.countByClassNo(classNo, id) > 0) {
            throw new BizException(400, "班级编号已存在");
        }

        SysClass sysClass = new SysClass();
        sysClass.setId(id);
        sysClass.setClassNo(classNo);
        sysClass.setClassName(dto.getClassName().trim());
        sysClass.setCollege(dto.getCollege().trim());
        sysClass.setMajor(dto.getMajor().trim());
        sysClass.setGrade(normalizeGrade(dto.getGrade()));
        sysClass.setStudentCount(normalizeCount(dto.getStudentCount()));
        classMapper.update(sysClass);
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        SysClass existing = classMapper.selectById(id);
        if (existing == null) {
            throw new BizException(404, "班级不存在");
        }
        if (userMapper.countByClassId(id) > 0) {
            throw new BizException(400, "该班级下还有用户，无法删除");
        }
        if (classMapper.countCourseByClassId(id) > 0) {
            throw new BizException(400, "该班级还有授课课程，无法删除");
        }
        classMapper.deleteById(id);
    }

    private Integer normalizeGrade(Integer grade) {
        if (grade == null || grade < 1900 || grade > 2100) {
            throw new BizException(400, "年级需为 1900~2100 之间的年份，如 2024");
        }
        return grade;
    }

    private Integer normalizeCount(Integer count) {
        if (count == null) {
            return 0;
        }
        if (count < 0 || count > 1000) {
            throw new BizException(400, "班级人数需在 0~1000 之间");
        }
        return count;
    }

    private String trimToNull(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }
}