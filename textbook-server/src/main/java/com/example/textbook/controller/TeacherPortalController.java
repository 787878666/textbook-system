package com.example.textbook.controller;

import com.example.textbook.common.PageResult;
import com.example.textbook.common.Result;
import com.example.textbook.dto.TextbookFeedbackDTO;
import com.example.textbook.service.TeacherPortalService;
import com.example.textbook.vo.TeacherFulfillmentVO;
import com.example.textbook.vo.TeacherHistoryVO;
import com.example.textbook.vo.TextbookFeedbackVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/teacher/portal")
@RequiredArgsConstructor
public class TeacherPortalController {

    private final TeacherPortalService portalService;

    @GetMapping("/fulfillment")
    public Result<List<TeacherFulfillmentVO>> fulfillment() {
        return Result.ok(portalService.fulfillment());
    }

    @GetMapping("/history")
    public Result<PageResult<TeacherHistoryVO>> history(
            @RequestParam(required = false) Integer result,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return Result.ok(portalService.history(result, keyword, page, size));
    }

    @GetMapping("/feedbacks")
    public Result<PageResult<TextbookFeedbackVO>> feedbacks(
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return Result.ok(portalService.feedbackPage(page, size));
    }

    @PostMapping("/feedbacks")
    public Result<Map<String, Object>> createFeedback(@Valid @RequestBody TextbookFeedbackDTO dto) {
        return Result.ok(Map.of("id", portalService.createFeedback(dto)));
    }
}
