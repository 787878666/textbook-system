package com.example.textbook.controller;

import com.example.textbook.auth.UserContext;
import com.example.textbook.common.BizException;
import com.example.textbook.common.Result;
import com.example.textbook.dto.Phase2CampusRequests.NotificationVO;
import com.example.textbook.mapper.Phase2CampusMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final Phase2CampusMapper mapper;

    @GetMapping
    public Result<List<NotificationVO>> list(@RequestParam(required = false, defaultValue = "false") boolean unreadOnly) {
        return Result.ok(mapper.selectNotifications(UserContext.getUserId(), unreadOnly, null));
    }

    @GetMapping("/unread-count")
    public Result<Map<String, Object>> unreadCount() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("count", mapper.countUnreadNotifications(UserContext.getUserId()));
        return Result.ok(result);
    }

    @PostMapping("/{id}/read")
    public Result<Void> read(@PathVariable Long id) {
        Long userId = UserContext.getUserId();
        Map<String, Object> owner = mapper.selectNotificationOwner(id);
        if (owner == null) {
            throw new BizException(404, "通知不存在");
        }
        Object ownerValue = owner.get("userId");
        if (!(ownerValue instanceof Number) || ((Number) ownerValue).longValue() != userId.longValue()) {
            throw new BizException(403, "无权操作该通知");
        }
        mapper.markNotificationRead(id, userId);
        return Result.ok();
    }

    @PostMapping("/read-all")
    public Result<Map<String, Object>> readAll() {
        int updated = mapper.markAllNotificationsRead(UserContext.getUserId());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("updated", updated);
        return Result.ok(result);
    }
}
