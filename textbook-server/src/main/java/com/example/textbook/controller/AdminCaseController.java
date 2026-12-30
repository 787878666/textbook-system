package com.example.textbook.controller;

import com.example.textbook.common.PageResult;
import com.example.textbook.common.Result;
import com.example.textbook.dto.Phase2CampusRequests.AdminCaseForm;
import com.example.textbook.dto.Phase2CampusRequests.CaseVO;
import com.example.textbook.service.Phase2CaseService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/cases")
@RequiredArgsConstructor
public class AdminCaseController {

    private final Phase2CaseService caseService;

    @GetMapping
    public Result<PageResult<CaseVO>> page(@RequestParam(required = false) String status,
                                           @RequestParam(required = false) String category,
                                           @RequestParam(required = false) String semester,
                                           @RequestParam(required = false) Integer page,
                                           @RequestParam(required = false) Integer size) {
        return Result.ok(caseService.adminPage(status, category, semester, page, size));
    }

    @GetMapping("/{id}")
    public Result<CaseVO> detail(@PathVariable Long id) {
        return Result.ok(caseService.adminDetail(id));
    }

    @PostMapping("/{id}/accept")
    public Result<Void> accept(@PathVariable Long id, @RequestBody(required = false) AdminCaseForm form) {
        caseService.accept(id, form);
        return Result.ok();
    }

    @PostMapping("/{id}/need-info")
    public Result<Void> needInfo(@PathVariable Long id, @RequestBody(required = false) AdminCaseForm form) {
        caseService.needInfo(id, form);
        return Result.ok();
    }

    @PostMapping("/{id}/reject")
    public Result<Void> reject(@PathVariable Long id, @RequestBody(required = false) AdminCaseForm form) {
        caseService.reject(id, form);
        return Result.ok();
    }

    @PostMapping("/{id}/resolve")
    public Result<Void> resolve(@PathVariable Long id, @RequestBody(required = false) AdminCaseForm form) {
        caseService.resolve(id, form);
        return Result.ok();
    }
}
