package com.example.textbook.service;

import com.example.textbook.mapper.Phase2CampusMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class Phase2NotificationService {

    private final Phase2CampusMapper mapper;

    @Transactional(rollbackFor = Exception.class)
    public void notify(Long userId, String title, String content, String bizType, Long bizId, String targetPath) {
        if (userId == null) {
            return;
        }
        insertOne(userId, title, content, bizType, bizId, targetPath);
    }

    @Transactional(rollbackFor = Exception.class)
    public void notifyUser(Long userId, String title, String content, String bizType, Long bizId, String targetPath) {
        notify(userId, title, content, bizType, bizId, targetPath);
    }

    @Transactional(rollbackFor = Exception.class)
    public void notifyUsers(Collection<Long> userIds, String title, String content,
                            String bizType, Long bizId, String targetPath) {
        if (userIds == null || userIds.isEmpty()) {
            return;
        }
        Set<Long> distinct = new LinkedHashSet<>();
        for (Long id : userIds) {
            if (id != null) {
                distinct.add(id);
            }
        }
        for (Long userId : distinct) {
            insertOne(userId, title, content, bizType, bizId, targetPath);
        }
    }

    private void insertOne(Long userId, String title, String content, String bizType, Long bizId, String targetPath) {
        String safeTitle = clip(title == null || title.isBlank() ? "站内通知" : title, 150);
        String safeContent = clip(content == null ? "" : content, 500);
        mapper.insertNotification(userId, safeTitle, safeContent, clip(bizType, 30), bizId, clip(targetPath, 150));
    }

    private String clip(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
