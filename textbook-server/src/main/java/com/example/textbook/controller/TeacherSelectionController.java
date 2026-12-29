package com.example.textbook.controller;

import com.example.textbook.common.PageResult;
import com.example.textbook.common.Result;
import com.example.textbook.dto.SelectionDTO;
import com.example.textbook.service.TextbookSelectionService;
import com.example.textbook.vo.CourseOptionVO;
import com.example.textbook.vo.SelectionStatsVO;
import com.example.textbook.vo.SelectionVO;
import com.example.textbook.vo.TeacherCourseOverviewVO;
import com.example.textbook.vo.TextbookOptionVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/teacher/selections")
@RequiredArgsConstructor
public class TeacherSelectionController {

    private final TextbookSelectionService selectionService;

    @GetMapping
    public Result<PageResult<SelectionVO>> page(
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) String semester,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return Result.ok(selectionService.teacherPage(status, semester, keyword, page, size));
    }

    @GetMapping("/stats")
    public Result<SelectionStatsVO> stats() {
        return Result.ok(selectionService.teacherStats());
    }

    @GetMapping("/overview/courses")
    public Result<List<TeacherCourseOverviewVO>> courseOverview() {
        return Result.ok(selectionService.teacherCourseOverview());
    }

    @GetMapping("/{id}")
    public Result<SelectionVO> detail(@PathVariable Long id) {
        return Result.ok(selectionService.teacherDetail(id));
    }

    @PostMapping
    public Result<Map<String, Object>> create(@Valid @RequestBody SelectionDTO dto) {
        return Result.ok(Map.of("id", selectionService.create(dto)));
    }

    @PutMapping("/{id}")
    public Result<Void> resubmit(@PathVariable Long id, @Valid @RequestBody SelectionDTO dto) {
        selectionService.resubmit(id, dto);
        return Result.ok();
    }

    @PutMapping("/{id}/withdraw")
    public Result<Void> withdraw(@PathVariable Long id) {
        selectionService.withdraw(id);
        return Result.ok();
    }

    @GetMapping("/options/courses")
    public Result<List<CourseOptionVO>> courseOptions() {
        return Result.ok(selectionService.courseOptions());
    }

    @GetMapping("/options/textbooks")
    public Result<List<TextbookOptionVO>> textbookOptions() {
        return Result.ok(selectionService.textbookOptions());
    }
}
