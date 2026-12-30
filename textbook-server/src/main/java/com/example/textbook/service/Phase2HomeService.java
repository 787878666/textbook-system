package com.example.textbook.service;

import com.example.textbook.auth.UserContext;
import com.example.textbook.common.BizException;
import com.example.textbook.dto.Phase2CampusRequests.*;
import com.example.textbook.mapper.Phase2CampusMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class Phase2HomeService {

    private final Phase2CampusMapper mapper;
    private final Phase2TeacherService teacherService;

    public Map<String, Object> dashboard() {
        Long userId = UserContext.getUserId();
        UserBrief user = mapper.selectUserBasic(userId);
        if (user == null) {
            throw new BizException(404, "当前用户不存在");
        }
        String role = user.getRole();
        List<HomeTodoVO> todos = new ArrayList<>();
        switch (role == null ? "" : role) {
            case "STUDENT" -> {
                StudentHomeCounts counts = mapper.selectStudentHomeCounts(userId);
                todos.add(todo("pending-selection", "待选课程",
                        counts.getPendingSelection() > 0 ? "有 " + counts.getPendingSelection() + " 项教材待确认或登记自备" : "暂无待选教材",
                        counts.getPendingSelection(), "warning", "/student/textbooks", "去选书"));
                todos.add(todo("unpaid-textbooks", "待缴记录",
                        counts.getUnpaidCount() > 0 ? "有 " + counts.getUnpaidCount() + " 条教材记录待缴费" : "暂无待缴记录",
                        counts.getUnpaidCount(), "warning", "/student/textbooks", "去缴费"));
                todos.add(todo("paid-to-pickup", "已付待领",
                        counts.getPaidUnreceived() > 0 ? "有 " + counts.getPaidUnreceived() + " 条教材记录已缴费待领取" : "暂无待领教材",
                        counts.getPaidUnreceived(), "success", "/student/textbooks", "去领书"));
                todos.add(todo("active-cases", "进行中需求",
                        counts.getActiveCases() > 0 ? "有 " + counts.getActiveCases() + " 条需求工单正在处理" : "暂无进行中的需求单",
                        counts.getActiveCases(), "warning", "/student/cases", "查看进度"));
            }
            case "TEACHER" -> {
                TeacherHomeCounts counts = mapper.selectTeacherHomeCounts(userId);
                long shortageItems = teacherService.courses().stream()
                        .flatMap(course -> course.getItems().stream())
                        .filter(item -> item.getShortageQty() != null && item.getShortageQty() > 0)
                        .count();
                todos.add(todo("pending-selections", "待审选用申报",
                        counts.getPendingSelections() > 0 ? "有 " + counts.getPendingSelections() + " 项本人申报等待审核" : "暂无待审申报",
                        counts.getPendingSelections(), "warning", "/teacher/selections", "查看申报"));
                todos.add(todo("pending-questions", "待答复教材问题",
                        counts.getPendingQuestions() > 0 ? "有 " + counts.getPendingQuestions() + " 条教材问题工单等待答复" : "暂无待答复问题",
                        counts.getPendingQuestions(), "danger", "/teacher/workbench", "去答复"));
                todos.add(todo("shortage-items", "待催办采购缺口",
                        shortageItems > 0 ? "有 " + shortageItems + " 项教材明细存在采购缺口" : "暂无采购缺口",
                        shortageItems, "danger", "/teacher/workbench", "查看工作台"));
            }
            case "ADMIN" -> {
                AdminHomeCounts counts = mapper.selectAdminHomeCounts();
                todos.add(todo("pending-selections", "待审核选用申报",
                        counts.getPendingSelections() > 0 ? "有 " + counts.getPendingSelections() + " 项选用申报等待审核" : "暂无待审核选用申报",
                        counts.getPendingSelections(), "warning", "/admin/selections", "去审核"));
                todos.add(todo("pending-cases", "待受理需求",
                        counts.getPendingCases() > 0 ? "有 " + counts.getPendingCases() + " 条需求工单等待受理" : "暂无待受理需求",
                        counts.getPendingCases(), "warning", "/admin/cases", "去受理"));
                todos.add(todo("open-batches", "待完成批次",
                        counts.getOpenBatches() > 0 ? "有 " + counts.getOpenBatches() + " 个已截止批次尚未完成" : "暂无待完成批次",
                        counts.getOpenBatches(), "warning", "/admin/order-batches", "查看批次"));
                todos.add(todo("procurement-gaps", "待采购需求",
                        counts.getProcurementGaps() > 0 ? "有 " + counts.getProcurementGaps() + " 项采购缺口待处理" : "暂无待采购需求",
                        counts.getProcurementGaps(), "danger", "/admin/procurement", "去采购"));
            }
            default -> {
            }
        }
        List<NotificationVO> notifications = mapper.selectNotifications(userId, false, 5);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("role", role);
        result.put("displayName", user.getRealName());
        result.put("todos", todos);
        result.put("notifications", notifications == null ? List.of() : notifications);
        return result;
    }

    private HomeTodoVO todo(String key, String title, String description, long count, String activeTone,
                            String path, String actionLabel) {
        HomeTodoVO item = new HomeTodoVO();
        item.setKey(key);
        item.setTitle(title);
        item.setDescription(description);
        item.setCount(count);
        item.setTone(count > 0 ? activeTone : "info");
        item.setPath(path);
        item.setActionLabel(actionLabel);
        return item;
    }
}
