package com.example.textbook.controller;

import com.example.textbook.common.Result;
import com.example.textbook.dto.Phase2CampusRequests.*;
import com.example.textbook.service.Phase2TeacherService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/teacher/workspace")
@RequiredArgsConstructor
public class TeacherWorkspaceController {

    private final Phase2TeacherService teacherService;

    @GetMapping("/courses")
    public Result<List<TeacherCourseVO>> courses() {
        return Result.ok(teacherService.courses());
    }

    @GetMapping("/reusable")
    public Result<List<ReusableVO>> reusable() {
        return Result.ok(teacherService.reusable());
    }

    @PostMapping("/reuse")
    public Result<Map<String, Object>> reuse(@RequestBody(required = false) ReuseForm form) {
        return Result.ok(teacherService.reuse(form));
    }

    @GetMapping("/textbook-requests")
    public Result<List<TextbookRequestVO>> textbookRequests() {
        return Result.ok(teacherService.textbookRequests());
    }

    @PostMapping("/textbook-requests")
    public Result<Map<String, Object>> createTextbookRequest(@RequestBody(required = false) TextbookRequestForm form) {
        return Result.ok(teacherService.createTextbookRequest(form));
    }

    @GetMapping("/edition-requests")
    public Result<List<EditionRequestVO>> editionRequests() {
        return Result.ok(teacherService.editionRequests());
    }

    @PostMapping("/edition-requests")
    public Result<Map<String, Object>> createEditionRequest(@RequestBody(required = false) EditionRequestForm form) {
        return Result.ok(teacherService.createEditionRequest(form));
    }

    @GetMapping("/questions")
    public Result<List<CaseVO>> questions() {
        return Result.ok(teacherService.questions());
    }

    @PostMapping("/questions/{caseId}/reply")
    public Result<Map<String, Object>> replyQuestion(@PathVariable Long caseId,
                                                     @RequestBody(required = false) CaseEventForm form) {
        return Result.ok(teacherService.replyQuestion(caseId, form));
    }

    @PostMapping("/reminders")
    public Result<Map<String, Object>> remind(@RequestBody(required = false) ReminderForm form) {
        return Result.ok(teacherService.remind(form));
    }

    @GetMapping("/reminders")
    public Result<List<ReminderVO>> reminders(@RequestParam(required = false) Integer limit) {
        return Result.ok(teacherService.reminders(limit));
    }
}
