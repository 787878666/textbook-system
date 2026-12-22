package com.example.textbook.controller;

import com.example.textbook.common.Result;
import com.example.textbook.dto.RecycleDTO.*;
import com.example.textbook.entity.Textbook;
import com.example.textbook.service.RecycleService;
import com.example.textbook.service.TextbookService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.math.BigDecimal;
import java.util.List;

@RestController
@RequiredArgsConstructor
public class RecycleActionController {
    private final RecycleService service;
    private final TextbookService textbooks;

    public record BookOption(Long id, String isbn, String title, String edition, String author,
                             String publisher, BigDecimal recyclePrice, int status) {
        BookOption(Textbook b) {
            this(b.getId(), b.getIsbn(), b.getTitle(), b.getEdition(), b.getAuthor(), b.getPublisher(),
                    b.getRecyclePrice(), b.getStatus());
        }
    }

    // 回收允许停用教材，不能复用 B 的教师选书下拉框，也不向学生暴露库存。
    @GetMapping({"/api/student/recycles/books", "/api/admin/recycles/books"})
    public Result<List<BookOption>> options(@RequestParam(required = false) String keyword) {
        return Result.ok(textbooks.page(keyword, null, 1, 50).list().stream().map(BookOption::new).toList());
    }

    @PostMapping("/api/admin/recycles/{id}/check")
    public Result<Void> check(@PathVariable Long id, @Valid @RequestBody Inspection form) {
        service.inspect(id, form);
        return Result.ok();
    }

    @PostMapping("/api/admin/recycles/{id}/pay")
    public Result<Void> pay(@PathVariable Long id, @Valid @RequestBody Payment form) {
        service.pay(id, form.method());
        return Result.ok();
    }
}
