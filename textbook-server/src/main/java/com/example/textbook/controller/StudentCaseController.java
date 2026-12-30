package com.example.textbook.controller;

import com.example.textbook.common.Result;
import com.example.textbook.dto.Phase2CampusRequests.*;
import com.example.textbook.service.Phase2CaseService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/student/cases")
@RequiredArgsConstructor
public class StudentCaseController {

    private final Phase2CaseService caseService;

    @GetMapping("/courses")
    public Result<List<Map<String, Object>>> courses() {
        return Result.ok(caseService.courses());
    }

    @GetMapping
    public Result<List<CaseVO>> list() {
        return Result.ok(caseService.studentCases());
    }

    @PostMapping
    public Result<Map<String, Object>> create(@RequestBody(required = false) StudentCaseForm form) {
        return Result.ok(caseService.create(form));
    }

    @PostMapping("/{id}/supplement-info")
    public Result<Void> supplementInfo(@PathVariable Long id, @RequestBody(required = false) CaseEventForm form) {
        caseService.supplementInfo(id, form);
        return Result.ok();
    }

    @PostMapping("/{id}/confirm")
    public Result<Void> confirm(@PathVariable Long id) {
        caseService.confirm(id);
        return Result.ok();
    }

    @PostMapping("/{id}/feedback")
    public Result<Void> feedback(@PathVariable Long id, @RequestBody(required = false) CaseEventForm form) {
        caseService.feedback(id, form);
        return Result.ok();
    }
}
