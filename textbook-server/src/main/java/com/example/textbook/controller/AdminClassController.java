package com.example.textbook.controller;

import com.example.textbook.common.PageResult;
import com.example.textbook.common.Result;
import com.example.textbook.dto.ClassDTO;
import com.example.textbook.entity.SysClass;
import com.example.textbook.service.SysClassService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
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
@RequestMapping("/api/admin/classes")
@RequiredArgsConstructor
public class AdminClassController {

    private final SysClassService classService;

    @GetMapping
    public Result<PageResult<SysClass>> page(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return Result.ok(classService.page(keyword, page, size));
    }

    /**
     * 班级下拉选项：登录后任意角色可用（教师申报、学生信息等会用到）。
     */
    @GetMapping("/options")
    public Result<List<SysClass>> options() {
        return Result.ok(classService.options());
    }

    @PostMapping
    public Result<Map<String, Object>> create(@Valid @RequestBody ClassDTO dto) {
        Long id = classService.create(dto);
        return Result.ok(Map.of("id", id));
    }

    @PutMapping("/{id}")
    public Result<Void> update(@PathVariable Long id, @Valid @RequestBody ClassDTO dto) {
        classService.update(id, dto);
        return Result.ok();
    }

    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        classService.delete(id);
        return Result.ok();
    }
}