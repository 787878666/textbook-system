package com.example.textbook.controller;

import com.example.textbook.common.PageResult;
import com.example.textbook.common.Result;
import com.example.textbook.dto.OrderBatchDTO;
import com.example.textbook.dto.OrderItemCreateDTO;
import com.example.textbook.dto.OrderItemQuantityDTO;
import com.example.textbook.service.OrderBatchService;
import com.example.textbook.vo.OrderBatchVO;
import com.example.textbook.vo.OrderItemVO;
import com.example.textbook.vo.SelectionCandidateVO;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 教务端：征订批次管理（成员 C 模块）。
 */
@RestController
@RequestMapping("/api/admin/order-batches")
@RequiredArgsConstructor
public class AdminOrderBatchController {

    private final OrderBatchService batchService;

    @GetMapping
    public Result<PageResult<OrderBatchVO>> page(
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) String semester,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return Result.ok(batchService.page(status, semester, keyword, page, size));
    }

    @PostMapping
    public Result<Map<String, Object>> create(@Valid @RequestBody OrderBatchDTO dto) {
        return Result.ok(Map.of("id", batchService.create(dto)));
    }

    @GetMapping("/{id}")
    public Result<OrderBatchVO> detail(@PathVariable Long id) {
        return Result.ok(batchService.detail(id));
    }

    @PutMapping("/{id}")
    public Result<Void> updateDraft(@PathVariable Long id, @Valid @RequestBody OrderBatchDTO dto) {
        batchService.updateDraft(id, dto);
        return Result.ok();
    }

    @DeleteMapping("/{id}")
    public Result<Void> deleteDraft(@PathVariable Long id) {
        batchService.deleteDraft(id);
        return Result.ok();
    }

    // ---------------------------------------------------------------- 明细

    @GetMapping("/{id}/items")
    public Result<List<OrderItemVO>> items(@PathVariable Long id) {
        return Result.ok(batchService.items(id));
    }

    @PostMapping("/{id}/items")
    public Result<Map<String, Object>> addItem(@PathVariable Long id,
                                               @Valid @RequestBody OrderItemCreateDTO dto) {
        return Result.ok(Map.of("id", batchService.addItem(id, dto)));
    }

    @PutMapping("/{id}/items/{itemId}")
    public Result<Void> updateItemQuantity(@PathVariable Long id,
                                           @PathVariable Long itemId,
                                           @Valid @RequestBody OrderItemQuantityDTO dto) {
        batchService.updateItemQuantity(id, itemId, dto.getQuantity());
        return Result.ok();
    }

    @DeleteMapping("/{id}/items/{itemId}")
    public Result<Void> removeItem(@PathVariable Long id, @PathVariable Long itemId) {
        batchService.removeItem(id, itemId);
        return Result.ok();
    }

    @PostMapping("/{id}/recalculate")
    public Result<Void> recalculate(@PathVariable Long id) {
        batchService.recalculate(id);
        return Result.ok();
    }

    // ---------------------------------------------------------------- 状态流转

    @PostMapping("/{id}/publish")
    public Result<Void> publish(@PathVariable Long id) {
        batchService.publish(id);
        return Result.ok();
    }

    @PostMapping("/{id}/close")
    public Result<Void> close(@PathVariable Long id) {
        batchService.close(id);
        return Result.ok();
    }

    @PostMapping("/{id}/finish")
    public Result<Void> finish(@PathVariable Long id) {
        batchService.finish(id);
        return Result.ok();
    }

    @PostMapping("/{id}/items/{itemId}/stock-in")
    public Result<Void> stockInItem(@PathVariable Long id, @PathVariable Long itemId) {
        batchService.stockInItem(id, itemId);
        return Result.ok();
    }

    // ---------------------------------------------------------------- 发放

    @GetMapping("/{id}/students")
    public Result<List<StudentTextbookVO>> students(
            @PathVariable Long id,
            @RequestParam(required = false) Integer payStatus,
            @RequestParam(required = false) Integer receiveStatus,
            @RequestParam(required = false) Integer bookType) {
        return Result.ok(batchService.students(id, payStatus, receiveStatus, bookType));
    }

    @PostMapping("/students/{recordId}/deliver")
    public Result<Void> deliver(@PathVariable Long recordId) {
        batchService.deliver(recordId);
        return Result.ok();
    }

    @PostMapping("/{id}/deliver")
    public Result<Map<String, Object>> deliverBatch(@PathVariable Long id) {
        return Result.ok(batchService.deliverBatch(id));
    }

    // ---------------------------------------------------------------- 候选选用申请

    @GetMapping("/options/selections")
    public Result<List<SelectionCandidateVO>> candidates(@RequestParam String semester) {
        return Result.ok(batchService.candidates(semester));
    }
}
