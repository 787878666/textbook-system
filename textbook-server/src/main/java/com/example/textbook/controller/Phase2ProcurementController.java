package com.example.textbook.controller;

import com.example.textbook.common.Result;
import com.example.textbook.dto.Phase2ProcurementRequests;
import com.example.textbook.dto.Phase2SupplementRequests;
import com.example.textbook.entity.SupplementOrder;
import com.example.textbook.service.Phase2ProcurementService;
import com.example.textbook.service.Phase2SettlementService;
import com.example.textbook.service.Phase2SupplementService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequiredArgsConstructor
public class Phase2ProcurementController {

    private final Phase2ProcurementService procurementService;
    private final Phase2SettlementService settlementService;
    private final Phase2SupplementService supplementService;

    @GetMapping("/api/admin/procurement/summary")
    public Result<Map<String, Object>> summary() {
        return Result.ok(procurementService.summary());
    }

    @GetMapping("/api/admin/procurement/orders")
    public Result<List<Map<String, Object>>> orders(@RequestParam(required = false) String status,
                                                    @RequestParam(required = false) String keyword) {
        return Result.ok(procurementService.orders(status, keyword));
    }

    @PostMapping("/api/admin/procurement/orders")
    public Result<Map<String, Object>> createOrder(@RequestBody Phase2ProcurementRequests.OrderCreate req) {
        return Result.ok(procurementService.createOrder(req));
    }

    @GetMapping("/api/admin/procurement/orders/{id}")
    public Result<Map<String, Object>> orderDetail(@PathVariable Long id) {
        return Result.ok(procurementService.orderDetail(id));
    }

    @PostMapping("/api/admin/procurement/orders/{id}/receipts")
    public Result<Map<String, Object>> receive(@PathVariable Long id,
                                               @RequestBody Phase2ProcurementRequests.ReceiptCreate req) {
        return Result.ok(procurementService.receive(id, req));
    }

    @PostMapping("/api/admin/procurement/lines/{lineId}/cancel-remaining")
    public Result<Map<String, Object>> cancelRemaining(@PathVariable Long lineId,
                                                       @RequestBody Phase2ProcurementRequests.CancelRemaining req) {
        return Result.ok(procurementService.cancelRemaining(lineId, req));
    }

    @GetMapping("/api/admin/procurement/refunds")
    public Result<List<Map<String, Object>>> pendingRefunds() {
        return Result.ok(procurementService.pendingRefunds());
    }

    @PostMapping("/api/admin/procurement/refunds/{recordId}/complete")
    public Result<Map<String, Object>> completeRefund(@PathVariable Long recordId) {
        return Result.ok(procurementService.completeRefund(recordId));
    }

    @GetMapping("/api/admin/procurement/batches/{batchId}/settlement")
    public Result<Map<String, Object>> settlement(@PathVariable Long batchId) {
        return Result.ok(settlementService.settlementView(batchId));
    }

    @GetMapping("/api/admin/supplements")
    public Result<List<SupplementOrder>> supplements(@RequestParam(required = false) String status) {
        return Result.ok(supplementService.adminList(status));
    }

    @GetMapping("/api/admin/cases/{caseId}/supplement/options")
    public Result<List<Phase2SupplementService.BookOption>> supplementOptions(@PathVariable Long caseId) {
        return Result.ok(supplementService.options(caseId));
    }

    @PostMapping("/api/admin/cases/{caseId}/supplement")
    public Result<Map<String, Object>> createSupplement(@PathVariable Long caseId,
                                                        @RequestBody Phase2SupplementRequests.Create req) {
        return Result.ok(supplementService.createFromCase(caseId, req));
    }

    @PostMapping("/api/admin/supplements/{id}/deliver")
    public Result<Map<String, Object>> deliverSupplement(@PathVariable Long id) {
        return Result.ok(supplementService.deliver(id));
    }
}
