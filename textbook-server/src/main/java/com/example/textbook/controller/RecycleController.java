package com.example.textbook.controller;

import com.example.textbook.common.PageResult;
import com.example.textbook.common.Result;
import com.example.textbook.dto.RecycleDTO.*;
import com.example.textbook.entity.RecycleOrder;
import com.example.textbook.mapper.RecycleMapper;
import com.example.textbook.service.RecycleService;
import com.example.textbook.vo.RecycleConflictVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

// 两种角色共享表单和查询，沿用 A 的 URL 鉴权，学生的数据范围在 Service 中限定。
@RestController
@RequiredArgsConstructor
@RequestMapping({"/api/student/recycles", "/api/admin/recycles"})
public class RecycleController {
    private final RecycleService service;

    @GetMapping
    public Result<PageResult<RecycleOrder>> page(@RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer status, @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        return Result.ok(service.page(keyword, status, page, size));
    }

    @GetMapping("/stats")
    public Result<RecycleMapper.Stats> stats() { return Result.ok(service.stats()); }

    @GetMapping("/conflicts")
    public Result<List<RecycleConflictVO>> conflicts(@RequestParam(required = false) Long studentId,
            @RequestParam(required = false) List<Long> textbookIds,
            @RequestParam(required = false) Long excludeOrderId) {
        return Result.ok(service.pendingConflicts(studentId, textbookIds, excludeOrderId));
    }

    @GetMapping("/{id}")
    public Result<RecycleOrder> detail(@PathVariable Long id) { return Result.ok(service.detail(id)); }

    @PostMapping
    public Result<Long> create(@Valid @RequestBody Apply form) { return Result.ok(service.create(form)); }

    @PutMapping("/{id}")
    public Result<Void> edit(@PathVariable Long id, @Valid @RequestBody Apply form) {
        service.edit(id, form);
        return Result.ok();
    }

    @PutMapping("/{id}/withdraw")
    public Result<Void> withdraw(@PathVariable Long id) {
        service.withdraw(id);
        return Result.ok();
    }
}
