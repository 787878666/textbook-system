package com.example.textbook.controller;

import com.example.textbook.common.Result;
import com.example.textbook.dto.MarketRequests.*;
import com.example.textbook.service.MarketService;
import com.example.textbook.service.MarketShelfService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequiredArgsConstructor
public class MarketController {
    private static final String STUDENT = "/api/student/market";
    private static final String ADMIN = "/api/admin/market/reports";
    private final MarketService market;
    private final MarketShelfService shelf;

    @PostMapping(STUDENT + "/shelf")
    public Result<List<Map<String,Object>>> shelf() {
        market.expire();
        return Result.ok(shelf.shelf());
    }

    @PostMapping(STUDENT + "/copies")
    public Result<Long> add(@Valid @RequestBody Copy form) {
        return Result.ok(shelf.add(form));
    }

    @PostMapping(STUDENT + "/copies/{id}/recycle")
    public Result<Long> recycle(@PathVariable long id) {
        return Result.ok(shelf.recycle(id));
    }

    @PostMapping(STUDENT + "/listings")
    public Result<Long> publish(@Valid @RequestBody Listing form) {
        return Result.ok(market.publish(form));
    }

    @GetMapping(STUDENT + "/listings")
    public Result<List<Map<String,Object>>> listings() {
        market.expire();
        return Result.ok(market.listings());
    }

    @GetMapping(STUDENT + "/listings/{id}")
    public Result<Map<String,Object>> detail(@PathVariable long id) {
        market.expire();
        return Result.ok(market.detail(id));
    }

    @PostMapping(STUDENT + "/listings/{id}/remove")
    public Result<Void> remove(@PathVariable long id) {
        market.remove(id);
        return Result.ok();
    }

    @PostMapping(STUDENT + "/listings/{id}/reserve")
    public Result<Long> reserve(@PathVariable long id) {
        return Result.ok(market.reserve(id));
    }

    @GetMapping(STUDENT + "/trades")
    public Result<List<Map<String,Object>>> trades() {
        market.expire();
        return Result.ok(market.trades());
    }

    @GetMapping(STUDENT + "/trades/{id}")
    public Result<Map<String,Object>> trade(@PathVariable long id) {
        market.expire();
        return Result.ok(market.trade(id));
    }

    @PostMapping(STUDENT + "/trades/{id}/cancel")
    public Result<Void> cancel(@PathVariable long id) {
        market.transition(id, MarketService.Action.CANCEL);
        return Result.ok();
    }

    @PostMapping(STUDENT + "/trades/{id}/deliver")
    public Result<Void> deliver(@PathVariable long id) {
        market.transition(id, MarketService.Action.DELIVER);
        return Result.ok();
    }

    @PostMapping(STUDENT + "/trades/{id}/receive")
    public Result<Void> receive(@PathVariable long id) {
        market.transition(id, MarketService.Action.RECEIVE);
        return Result.ok();
    }

    @PostMapping(STUDENT + "/listings/{id}/report")
    public Result<Long> report(@PathVariable long id, @Valid @RequestBody Report form) {
        return Result.ok(market.report(id, form.reason()));
    }

    @PostMapping(STUDENT + "/trades/{id}/dispute")
    public Result<Long> dispute(@PathVariable long id, @Valid @RequestBody Report form) {
        return Result.ok(market.dispute(id, form.reason()));
    }

    @GetMapping(STUDENT + "/reports")
    public Result<List<Map<String,Object>>> reports() {
        return Result.ok(market.myReports());
    }

    @GetMapping(ADMIN)
    public Result<List<Map<String,Object>>> pending() {
        return Result.ok(market.pending());
    }

    @PostMapping(ADMIN + "/{id}")
    public Result<Void> resolve(@PathVariable long id, @Valid @RequestBody Resolution form) {
        market.resolve(id, form);
        return Result.ok();
    }
}
