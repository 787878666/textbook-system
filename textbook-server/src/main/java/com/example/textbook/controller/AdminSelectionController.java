package com.example.textbook.controller;

import com.example.textbook.common.PageResult;
import com.example.textbook.common.Result;
import com.example.textbook.dto.BatchReviewDTO;
import com.example.textbook.dto.ReviewDTO;
import com.example.textbook.service.SelectionReviewService;
import com.example.textbook.service.TextbookSelectionService;
import com.example.textbook.vo.BatchReviewResultVO;
import com.example.textbook.vo.ReviewVO;
import com.example.textbook.vo.SelectionStatsVO;
import com.example.textbook.vo.SelectionVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/admin/selections")
@RequiredArgsConstructor
public class AdminSelectionController {

    private final TextbookSelectionService selectionService;
    private final SelectionReviewService reviewService;

    @GetMapping
    public Result<PageResult<SelectionVO>> page(
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) String semester,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return Result.ok(selectionService.adminPage(status, semester, keyword, page, size));
    }

    @GetMapping("/{id}")
    public Result<SelectionVO> detail(@PathVariable Long id) {
        return Result.ok(selectionService.adminDetail(id));
    }

    @GetMapping("/stats")
    public Result<SelectionStatsVO> stats() {
        return Result.ok(selectionService.adminStats());
    }

    @GetMapping("/{id}/reviews")
    public Result<List<ReviewVO>> reviews(@PathVariable Long id) {
        return Result.ok(reviewService.history(id));
    }

    @PostMapping("/batch-review")
    public Result<BatchReviewResultVO> batchReview(@Valid @RequestBody BatchReviewDTO dto) {
        return Result.ok(reviewService.batchReview(dto));
    }

    @PostMapping("/{id}/review")
    public Result<Void> review(@PathVariable Long id, @Valid @RequestBody ReviewDTO dto) {
        reviewService.review(id, dto);
        return Result.ok();
    }
}
