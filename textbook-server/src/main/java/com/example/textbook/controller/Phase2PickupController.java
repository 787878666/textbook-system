package com.example.textbook.controller;

import com.example.textbook.common.Result;
import com.example.textbook.dto.Phase2PickupRequests;
import com.example.textbook.service.Phase2PickupService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/admin/pickup")
public class Phase2PickupController {

    private final Phase2PickupService pickupService;

    @GetMapping("/slots")
    public Result<List<Map<String, Object>>> slots(@RequestParam Long batchId) {
        return Result.ok(pickupService.adminSlots(batchId));
    }

    @PostMapping("/slots")
    public Result<Map<String, Object>> create(@RequestBody Phase2PickupRequests.CreateSlot req) {
        Long id = pickupService.createSlot(req.getBatchId(), req.getLocation(), req.getStartTime(),
                req.getEndTime(), req.getCapacity());
        return Result.ok(Map.of("id", id));
    }

    @DeleteMapping("/slots/{id}")
    public Result<Void> deactivate(@PathVariable Long id) {
        pickupService.deactivateSlot(id);
        return Result.ok();
    }
}
