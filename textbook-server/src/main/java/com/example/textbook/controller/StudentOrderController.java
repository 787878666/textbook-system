package com.example.textbook.controller;

import com.example.textbook.common.Result;
import com.example.textbook.dto.StudentOrderDTO;
import com.example.textbook.service.StudentTextbookService;
import com.example.textbook.vo.OrderItemVO;
import com.example.textbook.vo.StudentPendingVO;
import com.example.textbook.vo.StudentTextbookVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 学生端：选新书 / 选旧书、缴费、查看领书状态（成员 C 模块）。
 */
@RestController
@RequestMapping("/api/student/orders")
@RequiredArgsConstructor
public class StudentOrderController {

    private final StudentTextbookService studentTextbookService;

    /** 我的选书记录 */
    @GetMapping
    public Result<List<StudentTextbookVO>> myOrders() {
        return Result.ok(studentTextbookService.myOrders());
    }

    /** 我所在班级当前可选择的征订明细 */
    @GetMapping("/pending-items")
    public Result<List<OrderItemVO>> pendingItems() {
        return Result.ok(studentTextbookService.pendingItems());
    }

    /** 当前可选明细及页面状态（可读只读历史、无书、全部已选） */
    @GetMapping("/pending-summary")
    public Result<StudentPendingVO> pendingSummary() {
        return Result.ok(studentTextbookService.pendingSummary());
    }

    /** 选书：新书或旧书 */
    @PostMapping
    public Result<Map<String, Object>> choose(@Valid @RequestBody StudentOrderDTO dto) {
        return Result.ok(Map.of("id", studentTextbookService.choose(dto)));
    }

    /** 改选（未缴费时） */
    @PutMapping("/{id}/book-type")
    public Result<Void> changeBookType(@PathVariable Long id, @RequestBody Map<String, Integer> body) {
        Integer bookType = body == null ? null : body.get("bookType");
        studentTextbookService.changeBookType(id, bookType);
        return Result.ok();
    }

    /** 取消选书（未缴费时） */
    @DeleteMapping("/{id}")
    public Result<Void> cancel(@PathVariable Long id) {
        studentTextbookService.cancel(id);
        return Result.ok();
    }

    /** 缴费 */
    @PostMapping("/{id}/pay")
    public Result<Void> pay(@PathVariable Long id,
                            @Valid @RequestBody(required = false) StudentOrderDTO.PaymentQuote quote) {
        studentTextbookService.pay(id, quote);
        return Result.ok();
    }
}
