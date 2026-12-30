package com.example.textbook.controller;

import com.example.textbook.common.Result;
import com.example.textbook.dto.Phase2CampusRequests.*;
import com.example.textbook.service.Phase2AcademicService;
import com.example.textbook.service.Phase2TeacherService;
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
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminCampusController {

    private final Phase2AcademicService academicService;
    private final Phase2TeacherService teacherService;

    @GetMapping("/course-offerings")
    public Result<List<CourseOfferingVO>> offerings(@RequestParam(required = false) String semester,
                                                    @RequestParam(required = false) String keyword) {
        return Result.ok(academicService.listOfferings(semester, keyword));
    }

    @GetMapping("/course-offerings/options")
    public Result<Map<String, Object>> options() {
        return Result.ok(academicService.options());
    }

    @PostMapping("/course-offerings")
    public Result<Map<String, Object>> create(@RequestBody CourseOfferingForm form) {
        return Result.ok(academicService.create(form));
    }

    @PutMapping("/course-offerings/{id}")
    public Result<Void> update(@PathVariable Long id, @RequestBody CourseOfferingForm form) {
        academicService.update(id, form);
        return Result.ok();
    }

    @PutMapping("/course-offerings/{id}/status")
    public Result<Void> updateStatus(@PathVariable Long id, @RequestBody(required = false) StatusForm form) {
        academicService.updateStatus(id, form == null ? null : form.getStatus());
        return Result.ok();
    }

    @GetMapping("/course-offerings/{courseId}/roster")
    public Result<RosterView> roster(@PathVariable Long courseId) {
        return Result.ok(academicService.getRoster(courseId));
    }

    @GetMapping("/course-offerings/{courseId}/roster/changes")
    public Result<List<RosterChangeVO>> rosterChanges(@PathVariable Long courseId) {
        return Result.ok(academicService.getRosterChanges(courseId));
    }

    @PostMapping("/course-offerings/{courseId}/roster/initialize")
    public Result<RosterView> initializeRoster(@PathVariable Long courseId) {
        return Result.ok(academicService.initializeRoster(courseId));
    }

    @PostMapping("/course-offerings/{courseId}/roster/actions")
    public Result<Map<String, Object>> rosterAction(@PathVariable Long courseId,
                                                    @RequestBody(required = false) RosterActionForm form) {
        return Result.ok(academicService.rosterAction(courseId, form));
    }

    @PostMapping("/course-offerings/import/preview")
    public Result<Map<String, Object>> importPreview(@RequestBody(required = false) ImportForm form) {
        return Result.ok(academicService.previewImport(form));
    }

    @PostMapping("/course-offerings/import/confirm")
    public Result<Map<String, Object>> importConfirm(@RequestBody(required = false) ImportForm form) {
        return Result.ok(academicService.confirmImport(form));
    }

    @GetMapping("/teaching/textbook-requests")
    public Result<List<TextbookRequestVO>> textbookRequests(@RequestParam(required = false) Integer status) {
        return Result.ok(teacherService.adminTextbookRequests(status));
    }

    @PostMapping("/teaching/textbook-requests/{id}/review")
    public Result<Map<String, Object>> reviewTextbookRequest(@PathVariable Long id,
                                                             @RequestBody(required = false) ReviewForm form) {
        return Result.ok(teacherService.reviewTextbookRequest(id, form));
    }

    @GetMapping("/teaching/edition-requests")
    public Result<List<EditionRequestVO>> editionRequests(@RequestParam(required = false) Integer status) {
        return Result.ok(teacherService.adminEditionRequests(status));
    }

    @PostMapping("/teaching/edition-requests/{id}/review")
    public Result<Map<String, Object>> reviewEditionRequest(@PathVariable Long id,
                                                            @RequestBody(required = false) ReviewForm form) {
        return Result.ok(teacherService.reviewEditionRequest(id, form));
    }
}
