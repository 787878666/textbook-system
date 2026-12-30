package com.example.textbook.controller;

import com.example.textbook.common.Result;
import com.example.textbook.dto.Phase2PickupRequests;
import com.example.textbook.entity.SupplementOrder;
import com.example.textbook.service.Phase2PickupService;
import com.example.textbook.service.Phase2StudentService;
import com.example.textbook.service.Phase2SupplementService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequiredArgsConstructor
public class StudentPurchaseController {

    private final Phase2StudentService studentService;
    private final Phase2PickupService pickupService;
    private final Phase2SupplementService supplementService;

    @GetMapping("/api/student/purchase/overview")
    public Result<Map<String, Object>> overview(@RequestParam(required = false) String semester) {
        return Result.ok(studentService.overview(semester));
    }

    @PostMapping("/api/student/purchase/items/{itemId}/self")
    public Result<Map<String, Object>> markSelf(@PathVariable Long itemId,
                                                @RequestBody(required = false) Map<String, Object> body) {
        Object note = body == null ? null : body.get("note");
        return Result.ok(studentService.markSelf(itemId, note == null ? null : note.toString()));
    }

    @DeleteMapping("/api/student/purchase/items/{itemId}/self")
    public Result<Void> removeSelf(@PathVariable Long itemId) {
        studentService.removeSelf(itemId);
        return Result.ok();
    }

    @PostMapping("/api/student/purchase/items/{itemId}/waitlist")
    public Result<Map<String, Object>> waitlist(@PathVariable Long itemId,
                                                @RequestBody(required = false) Map<String, Long> body) {
        return Result.ok(studentService.joinWaitlist(itemId, body == null ? null : body.get("replaceRecordId")));
    }

    @DeleteMapping("/api/student/purchase/waitlist/{id}")
    public Result<Void> cancelWaitlist(@PathVariable Long id) {
        studentService.cancelWaitlist(id);
        return Result.ok();
    }

    @GetMapping("/api/student/purchase/pickup")
    public Result<Map<String, Object>> pickup(@RequestParam Long batchId) {
        return Result.ok(pickupService.studentPickup(batchId));
    }

    @PostMapping("/api/student/purchase/pickup/appointments")
    public Result<Map<String, Object>> bookPickup(@RequestBody Phase2PickupRequests.Book req) {
        return Result.ok(Map.of("id", pickupService.book(req == null ? null : req.getSlotId())));
    }

    @DeleteMapping("/api/student/purchase/pickup/appointments/{id}")
    public Result<Void> cancelAppointment(@PathVariable Long id) {
        pickupService.cancel(id);
        return Result.ok();
    }

    @GetMapping("/api/student/supplements")
    public Result<List<SupplementOrder>> mySupplements() {
        return Result.ok(supplementService.mySupplements());
    }

    @PostMapping("/api/student/supplements/{id}/pay")
    public Result<Map<String, Object>> paySupplement(@PathVariable Long id) {
        return Result.ok(supplementService.pay(id));
    }

    @PostMapping("/api/student/supplements/{id}/cancel")
    public Result<Void> cancelSupplement(@PathVariable Long id) {
        supplementService.cancel(id);
        return Result.ok();
    }
}
