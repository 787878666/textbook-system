package com.example.textbook.controller;

import com.example.textbook.common.BizException;
import com.example.textbook.common.PageResult;
import com.example.textbook.common.Result;
import com.example.textbook.mapper.InventoryRecordMapper;
import com.example.textbook.mapper.InventoryRecordMapper.Filter;
import com.example.textbook.vo.InventoryRecordVO;
import com.example.textbook.vo.InventoryUsedReportVO;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/admin/inventory/records")
public class AdminInventoryController {
    private final InventoryRecordMapper records;

    @GetMapping
    public Result<PageResult<InventoryRecordVO>> page(@ModelAttribute Filter filter,
            @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "10") int size) {
        validate(filter);
        int limit = Math.max(1, Math.min(size, 100));
        return Result.ok(new PageResult<>(records.count(filter),
                records.page(filter, (Math.max(page, 1) - 1L) * limit, limit)));
    }

    @GetMapping("/stats")
    public Result<InventoryRecordMapper.Stats> stats(@ModelAttribute Filter filter) {
        validate(filter);
        return Result.ok(records.stats(filter));
    }

    @GetMapping("/used-report")
    public Result<InventoryUsedReportVO> usedReport(@ModelAttribute Filter filter) {
        validate(filter);
        var flows = records.usedFlowStats(filter);
        return Result.ok(new InventoryUsedReportVO(flows.recycled(), flows.issued(), flows.scrapped(),
                records.usedAvailable(filter)));
    }

    private void validate(Filter filter) {
        if (filter.startDate() != null && filter.endDate() != null && filter.startDate().isAfter(filter.endDate())) {
            throw new BizException("开始日期不能晚于结束日期");
        }
    }
}
