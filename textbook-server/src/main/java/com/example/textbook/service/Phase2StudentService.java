package com.example.textbook.service;

import com.example.textbook.auth.UserContext;
import com.example.textbook.common.BizException;
import com.example.textbook.entity.*;
import com.example.textbook.mapper.*;
import com.example.textbook.vo.OrderItemVO;
import com.example.textbook.vo.TextbookStockVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.*;

/**
 * 第二阶段学生购书页聚合与自备/候补入口。所有金额由服务端单价快照计算。
 */
@Service
@RequiredArgsConstructor
public class Phase2StudentService {

    private final Phase2CoreMapper core;
    private final Phase2ReservationService reservations;
    private final OrderItemMapper itemMapper;
    private final StudentTextbookMapper studentMapper;
    private final OrderFulfillmentMapper fulfillment;
    private final SysUserMapper userMapper;

    private Long lng(Object v) {
        return v == null ? null : (v instanceof Number n ? n.longValue() : Long.parseLong(v.toString()));
    }

    private int integer(Object v) {
        return v == null ? 0 : (v instanceof Number n ? n.intValue() : Integer.parseInt(v.toString()));
    }

    private BigDecimal money(BigDecimal v) {
        return v == null ? null : v.setScale(2, RoundingMode.HALF_UP);
    }

    private BigDecimal oldMoney(BigDecimal v) {
        return v == null ? null : v.multiply(new BigDecimal("0.5")).setScale(2, RoundingMode.HALF_UP);
    }

    private SysUser requireStudent() {
        SysUser user = userMapper.selectById(UserContext.getUserId());
        if (user == null) throw new BizException(401, "用户不存在");
        if (!"STUDENT".equals(user.getRole())) throw new BizException(403, "仅学生可访问购书清单");
        if (user.getStatus() == null || user.getStatus() != 1) throw new BizException(403, "账号已被禁用");
        return user;
    }

    public Map<String, Object> overview(String requestedSemester) {
        SysUser user = requireStudent();
        LocalDateTime now = LocalDateTime.now();
        reservations.expireDueNow(now);
        Long studentId = user.getId();
        String semester = requestedSemester == null ? null : requestedSemester.trim();
        if (semester == null || semester.isEmpty()) semester = core.selectDefaultSemester(studentId);
        List<Map<String, Object>> cards = new ArrayList<>();
        if (semester != null) {
            for (Map<String, Object> row : core.selectPurchaseCards(studentId, semester)) {
                cards.add(buildCard(row, user, now));
            }
        }
        Map<Long, Boolean> courseResponded = new LinkedHashMap<>();
        LocalDateTime nearest = null;
        for (Map<String, Object> card : cards) {
            Long courseId = lng(card.get("courseId"));
            boolean responded = "SELECTED".equals(card.get("choiceState")) || "SELF".equals(card.get("choiceState"));
            courseResponded.merge(courseId, responded, Boolean::logicalAnd);
            if (integer(card.get("batchStatus")) == 1 && card.get("deadline") instanceof LocalDateTime d
                    && d.isAfter(now) && (nearest == null || d.isBefore(nearest))) {
                nearest = d;
            }
        }
        int total = courseResponded.size();
        int confirmed = (int) courseResponded.values().stream().filter(Boolean::booleanValue).count();
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("courseCount", total);
        summary.put("confirmedCourses", confirmed);
        summary.put("pendingCourses", total - confirmed);
        summary.put("nearestDeadline", nearest);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("semester", semester);
        out.put("summary", summary);
        out.put("cards", cards);
        return out;
    }

    private Map<String, Object> buildCard(Map<String, Object> row, SysUser user, LocalDateTime now) {
        Long studentId = user.getId();
        Long itemId = lng(row.get("orderItemId"));
        Long textbookId = lng(row.get("textbookId"));
        int flowMode = integer(row.get("flowMode"));
        int batchStatus = integer(row.get("batchStatus"));
        LocalDateTime deadline = (LocalDateTime) row.get("deadline");
        BigDecimal unitPrice = row.get("unitPrice") instanceof BigDecimal b ? b
                : row.get("listPrice") instanceof BigDecimal b2 ? b2 : null;
        unitPrice = money(unitPrice);

        StudentTextbook rec = core.selectStudentRecord(itemId, studentId);
        Map<String, Object> self = core.selectSelfSupply(itemId, studentId);
        Map<String, Object> wait = core.selectWaitlist(itemId, studentId);
        Map<String, Object> card = new LinkedHashMap<>();
        for (String key : List.of("orderItemId", "selectionId", "batchId", "batchNo", "batchName", "batchStatus",
                "deadline", "semester", "courseId", "courseCode", "courseName", "teacherName", "textbookId",
                "title", "author", "publisher", "isbn", "edition", "bookRole", "acceptOldEdition", "latestUseDate")) {
            card.put(key, row.get(key));
        }
        card.put("flowMode", flowMode);
        card.put("batchStatusName", switch (batchStatus) {
            case 0 -> "草稿"; case 1 -> "征订中"; case 2 -> "已截止"; case 3 -> "已完成"; default -> "未知";
        });
        card.put("unitPrice", unitPrice);
        card.put("newPrice", unitPrice);
        card.put("oldPrice", oldMoney(unitPrice));
        int usedStock = integer(row.get("usedStock"));
        int usedLocked = integer(row.get("usedLockedStock"));
        int newStock = integer(row.get("newStock"));
        int newLocked = integer(row.get("newLockedStock"));
        card.put("oldAvailable", Math.max(usedStock - usedLocked, 0));
        card.put("newAvailable", Math.max(newStock - newLocked, 0));
        card.put("forecastQty", integer(row.get("forecastQty")));

        String choiceState = "NOT_SELECTED";
        if (rec != null) {
            choiceState = "SELECTED";
            boolean old = rec.getBookType() != null && rec.getBookType() == 2;
            BigDecimal due = old ? oldMoney(unitPrice) : unitPrice;
            if (unitPrice == null && rec.getBookType() != null) {
                // 没有报价时保持 null，让页面显示“—”，绝不由前端猜价。
                due = null;
            }
            card.put("recordId", rec.getId());
            card.put("bookType", rec.getBookType());
            card.put("bookTypeName", old ? "旧书" : "新书");
            card.put("payStatus", rec.getPayStatus());
            card.put("payAmount", rec.getPayAmount());
            card.put("amountDue", due);
            card.put("afterSaleStatus", rec.getAfterSaleStatus());
            if (rec.getPayStatus() != null && rec.getPayStatus() == 0 && old) {
                card.put("holdExpiresAt", core.selectHoldExpiry(rec.getId()));
            }
            if (wait != null && "OFFERED".equals(wait.get("status"))) {
                card.put("waitlistId", lng(wait.get("id")));
                card.put("waitlistStatus", "OFFERED");
            }
        } else if (self != null) {
            choiceState = "SELF";
            card.put("selfId", lng(self.get("id")));
            card.put("selfNote", self.get("note"));
        } else if (wait != null && ("WAITING".equals(wait.get("status")) || "OFFERED".equals(wait.get("status")))) {
            choiceState = "WAITLIST";
            card.put("waitlistId", lng(wait.get("id")));
            card.put("waitlistStatus", wait.get("status"));
        }
        card.put("choiceState", choiceState);

        if (flowMode == 1) {
            int roster = (int) core.countActiveRoster(lng(row.get("courseId")));
            long chosen = core.countAllRecords(itemId);
            long selfCount = core.countSelfSupply(itemId);
            card.put("rosterQty", roster);
            card.put("newRemain", Math.max(roster - (int) chosen - (int) selfCount, 0));
            card.put("oldRemain", Math.max(usedStock - usedLocked, 0));
            DemandSettlement settlement = core.selectSettlementByItem(itemId);
            long shortage = 0;
            if (settlement != null) {
                long received = core.sumReceivedBySettlement(settlement.getId());
                shortage = Math.max(integer(settlement.getPurchaseNewQty()) - integer(settlement.getCancelledPurchaseQty()) - received, 0);
            }
            card.put("shortageQty", shortage);
        } else {
            int forecast = integer(row.get("forecastQty"));
            int useOld = integer(row.get("useOldQty"));
            int useStock = integer(row.get("useStockQty"));
            card.put("rosterQty", forecast);
            int oldChosen = integer(row.get("oldChosenCount"));
            int newChosen = integer(row.get("newChosenCount"));
            int newQuota = Math.max(useStock + Math.max(forecast - useOld - useStock, 0), 0);
            card.put("oldRemain", Math.max(useOld - oldChosen, 0));
            card.put("newRemain", Math.max(newQuota - newChosen, 0));
            card.put("shortageQty", 0);
        }

        boolean open = batchStatus == 1 && deadline != null && deadline.isAfter(now);
        boolean canWrite = open && user.getClassId() != null && (flowMode == 0
                ? user.getClassId().equals(lng(row.get("classId")))
                : core.countRosterActiveStudent(lng(row.get("courseId")), studentId) > 0);
        boolean unpaidRecord = rec == null || (integer(rec.getPayStatus()) == 0 && integer(rec.getReceiveStatus()) == 0);
        boolean actionable = canWrite && unpaidRecord && (rec == null || integer(rec.getAfterSaleStatus()) == 0);
        card.put("actionable", actionable);

        String stage;
        String stageText;
        if (rec != null) {
            stage = stageCode(rec, flowMode, batchStatus);
            stageText = stageText(rec, stage);
        } else if (self != null) {
            stage = "SELF";
            stageText = "已自备，不计入采购";
        } else if (wait != null && ("WAITING".equals(wait.get("status")) || "OFFERED".equals(wait.get("status")))) {
            stage = "WAITLIST";
            stageText = "OFFERED".equals(wait.get("status")) ? "候补名额待确认付款" : "旧书候补中，不占库存、不收费";
        } else {
            stage = "NOT_SELECTED";
            stageText = open ? "待选择或登记自备" : "未参与本批次";
        }
        card.put("fulfillmentStage", stage);
        card.put("fulfillmentText", stageText);
        return card;
    }

    private String stageCode(StudentTextbook rec, int flowMode, int batchStatus) {
        if (flowMode == 1) {
            int after = rec.getAfterSaleStatus() == null ? 0 : rec.getAfterSaleStatus();
            if (after == 2) return "REFUNDED";
            if (after == 1) return "REFUND_PENDING";
            if (rec.getReceiveStatus() != null && rec.getReceiveStatus() == 1) return "RECEIVED";
            if (rec.getPayStatus() == null || rec.getPayStatus() == 0) return "WAIT_PAYMENT";
            if (batchStatus == OrderBatchService.BATCH_OPEN) return "WAIT_SETTLEMENT";
            return reservations.pickupStage(rec.getOrderItemId(), rec.getId(), rec.getBookType());
        }
        if (rec.getReceiveStatus() != null && rec.getReceiveStatus() == 1) return "RECEIVED";
        return rec.getPayStatus() != null && rec.getPayStatus() == 1 ? "PAID_WAIT" : "WAIT_PAYMENT";
    }

    private String stageText(StudentTextbook rec, String code) {
        return switch (code) {
            case "REFUNDED" -> "已模拟退款";
            case "REFUND_PENDING" -> "模拟退款处理中";
            case "RECEIVED" -> "已领取";
            case "WAIT_SETTLEMENT" -> "已付款，等待征订截止结算";
            case "READY_FOR_PICKUP" -> "已备书，可按预约领取";
            case "PARTIAL" -> "部分到货，请等教务确认可领名单";
            case "WAIT_ALLOCATION" -> "已付款，待备货/补货到账";
            case "PAID_WAIT" -> "已付款，等待库存发放";
            case "WAIT_PAYMENT" -> {
                if (rec.getBookType() != null && rec.getBookType() == 2 && rec.getPayStatus() != null && rec.getPayStatus() == 0) {
                    LocalDateTime expiry = core.selectHoldExpiry(rec.getId());
                    if (expiry != null) yield "待付款，旧书名额保留至 " + expiry.toString().replace('T', ' ');
                }
                yield "待确认付款";
            }
            default -> "处理中";
        };
    }

    private OrderItemVO lockEligibleItem(Long itemId, Long studentId) {
        if (itemId == null) throw new BizException(400, "请选择教材");
        OrderItemVO seed = itemMapper.selectVoById(itemId);
        if (seed == null) throw new BizException(404, "征订明细不存在");
        if (seed.getFlowMode() == null || seed.getFlowMode() != 1) throw new BizException(400, "旧整笔批次不通过此入口办理");
        fulfillment.lockBatchShared(seed.getBatchId());
        itemMapper.selectByIdForUpdate(itemId);
        OrderItemVO item = itemMapper.selectVoById(itemId);
        if (item == null) throw new BizException(404, "征订明细不存在");
        if (item.getBatchStatus() == null || item.getBatchStatus() != 1
                || item.getDeadline() == null || !item.getDeadline().isAfter(LocalDateTime.now())) {
            throw new BizException(400, "征订已截止或不在征订中，不能办理");
        }
        if (core.countRosterActiveStudent(item.getCourseId(), studentId) == 0) {
            throw new BizException(403, "只能办理本人应确认名单内的课程教材");
        }
        return item;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public Map<String, Object> markSelf(Long itemId, String note) {
        SysUser user = requireStudent();
        Long studentId = user.getId();
        OrderItemVO item = lockEligibleItem(itemId, studentId);
        StudentTextbook rec = studentMapper.selectByItemAndStudent(itemId, studentId);
        if (rec != null) {
            rec = studentMapper.selectByIdForUpdate(rec.getId());
            if (rec == null) rec = studentMapper.selectByItemAndStudent(itemId, studentId);
            if (rec != null && rec.getPayStatus() != null && rec.getPayStatus() == 1) {
                throw new BizException(400, "已缴费的教材不能改为自备，可提交需求单咨询");
            }
            if (rec != null) {
                if (rec.getBookType() != null && rec.getBookType() == 2) {
                    reservations.releaseForRecord(rec.getId(), "CANCELLED");
                }
                if (studentMapper.deleteUnpaid(rec.getId()) != 1) {
                    throw new BizException(400, "选书记录状态已变化，请刷新后重试");
                }
            }
        }
        Map<String, Object> wait = core.selectWaitlist(itemId, studentId);
        if (wait != null && ("WAITING".equals(wait.get("status")) || "OFFERED".equals(wait.get("status")))) {
            Map<String, Object> lockedWait = core.lockWaitlist(lng(wait.get("id")));
            if (lockedWait != null && ("WAITING".equals(lockedWait.get("status")) || "OFFERED".equals(lockedWait.get("status")))) {
                core.updateWaitlist(lng(lockedWait.get("id")), String.valueOf(lockedWait.get("status")), "CANCELLED", null);
            }
        }
        core.upsertSelfSupply(itemId, studentId, note == null ? null : note.trim());
        Map<String, Object> saved = core.selectSelfSupply(itemId, studentId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("selfId", lng(saved.get("id")));
        out.put("ok", true);
        return out;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public void removeSelf(Long itemId) {
        SysUser user = requireStudent();
        lockEligibleItem(itemId, user.getId());
        core.deleteSelfSupply(itemId, user.getId());
    }

    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public Map<String, Object> joinWaitlist(Long itemId) {
        return joinWaitlist(itemId, null);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public Map<String, Object> joinWaitlist(Long itemId, Long replaceRecordId) {
        SysUser user = requireStudent();
        Long studentId = user.getId();
        OrderItemVO item = lockEligibleItem(itemId, studentId);
        StudentTextbook selected = studentMapper.selectByItemAndStudent(itemId, studentId);
        if (replaceRecordId != null) {
            // 改等旧书只允许替换本人本明细的未付新书。后续任何校验失败都恢复原选择。
            if (selected == null || !replaceRecordId.equals(selected.getId())
                    || !Integer.valueOf(1).equals(selected.getBookType())
                    || studentMapper.deleteUnpaid(replaceRecordId) != 1) {
                throw new BizException(400, "选书记录已变化，请刷新后重新确认");
            }
        } else if (selected != null) {
            throw new BizException(400, "您已选择这本教材，无需候补");
        }
        if (core.selectSelfSupply(itemId, studentId) != null) {
            throw new BizException(400, "您已登记自备这本教材，无需候补");
        }
        TextbookStockVO stock = fulfillment.lockStock(item.getTextbookId());
        if (stock != null && stock.getUsedAvailable() != null && stock.getUsedAvailable() > 0) {
            throw new BizException(400, "当前旧书仍有可用名额，请直接选择旧书");
        }
        Map<String, Object> existing = core.selectWaitlist(itemId, studentId);
        if (existing != null) {
            String status = String.valueOf(existing.get("status"));
            if ("WAITING".equals(status) || "OFFERED".equals(status)) return waitlistResult(existing);
            Map<String, Object> locked = core.lockWaitlist(lng(existing.get("id")));
            if (locked != null && ("CANCELLED".equals(locked.get("status")) || "EXPIRED".equals(locked.get("status")))) {
                core.reactivateWaitlist(lng(locked.get("id")));
            }
        } else {
            core.insertWaitlist(itemId, studentId);
        }
        Map<String, Object> current = core.selectWaitlist(itemId, studentId);
        if (current == null || !"WAITING".equals(current.get("status"))) {
            throw new BizException(400, "候补未成功，请刷新后重试");
        }
        return waitlistResult(current);
    }

    private Map<String, Object> waitlistResult(Map<String, Object> w) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", lng(w.get("id")));
        out.put("status", w.get("status"));
        out.put("ok", true);
        return out;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public void cancelWaitlist(Long waitlistId) {
        SysUser user = requireStudent();
        if (waitlistId == null) throw new BizException(400, "请选择候补记录");
        Map<String, Object> seed = core.selectWaitlistById(waitlistId);
        if (seed == null) throw new BizException(404, "候补记录不存在");
        if (!user.getId().equals(lng(seed.get("studentId")))) throw new BizException(403, "只能取消本人的候补");
        Long itemId = lng(seed.get("orderItemId"));
        if ("OFFERED".equals(seed.get("status"))) {
            Long recordId = lng(seed.get("offeredRecordId"));
            StudentTextbook rec = recordId == null ? null : studentMapper.selectById(recordId);
            if (rec != null) {
                OrderItemVO item = lockEligibleItem(itemId, user.getId());
                StudentTextbook locked = studentMapper.selectByIdForUpdate(recordId);
                if (locked != null) {
                    if (locked.getPayStatus() != null && locked.getPayStatus() == 1) {
                        throw new BizException(400, "候补名额已付款，不能取消候补");
                    }
                    reservations.releaseForRecord(recordId, "CANCELLED");
                    studentMapper.deleteUnpaid(recordId);
                }
            }
            return;
        }
        Map<String, Object> locked = core.lockWaitlist(waitlistId);
        if (locked == null) throw new BizException(404, "候补记录不存在");
        if ("WAITING".equals(locked.get("status"))) {
            core.updateWaitlist(waitlistId, "WAITING", "CANCELLED", null);
        }
    }
}
