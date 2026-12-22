package com.example.textbook.controller;

import com.example.textbook.common.PageResult;
import com.example.textbook.common.Result;
import com.example.textbook.dto.TextbookDTO;
import com.example.textbook.entity.Textbook;
import com.example.textbook.mapper.TextbookMapper;
import com.example.textbook.service.TextbookService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/textbooks")
@RequiredArgsConstructor
public class AdminTextbookController {
    private final TextbookService service;

    @GetMapping
    public Result<PageResult<Textbook>> page(@RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer status, @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        return Result.ok(service.page(keyword, status, page, size));
    }

    @GetMapping("/stats")
    public Result<TextbookMapper.Stats> stats() { return Result.ok(service.stats()); }

    @PostMapping
    public Result<Long> create(@Valid @RequestBody TextbookDTO dto) {
        return Result.ok(service.save(null, dto));
    }

    @PutMapping("/{id}")
    public Result<Void> update(@PathVariable Long id, @Valid @RequestBody TextbookDTO dto) {
        service.save(id, dto);
        return Result.ok();
    }

    @PutMapping("/{id}/status")
    public Result<Void> status(@PathVariable Long id, @Valid @RequestBody TextbookDTO.Status dto) {
        service.changeStatus(id, dto.status());
        return Result.ok();
    }
}
