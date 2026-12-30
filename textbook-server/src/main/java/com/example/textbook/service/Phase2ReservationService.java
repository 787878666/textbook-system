package com.example.textbook.service;

import com.example.textbook.auth.UserContext;
import com.example.textbook.common.BizException;
import com.example.textbook.entity.*;
import com.example.textbook.mapper.*;
import com.example.textbook.vo.TextbookStockVO;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 第二阶段库存归属服务：所有第二阶段的占用、释放、兑现、候补递补与来源预占都在这里完成。
 * 旧整笔流程不调用本类；新流程的教材锁定合计始终等于有效 stock_reservation 之和。
 */
@Service
@RequiredArgsConstructor
public class Phase2ReservationService {

    private final Phase2CoreMapper core;
    private final OrderFulfillmentMapper fulfillment;
    private final OrderTextbookStockMapper stocks;
    private final StudentTextbookMapper studentMapper;
    private final TextbookMapper textbookMapper;
    private final OrderBatchMapper batchMapper;
    private final SysUserMapper userMapper;

    @Value("${phase2.hold-minutes:30}")
    private long holdMinutes;

    private Long val(Map<String, Object> row, String key) {
        Object v = row.get(key);
        if (v == null) return null;
        return v instanceof Number n ? n.longValue() : Long.parseLong(v.toString());
    }

    private int integer(Map<String, Object> row, String key) {
        Object v = row.get(key);
        if (v == null) return 0;
        return v instanceof Number n ? n.intValue() : Integer.parseInt(v.toString());
    }

    private LocalDateTime dateTime(Object v) {
        if (v == null) return null;
        if (v instanceof LocalDateTime d) return d;
        if (v instanceof java.sql.Timestamp t) return t.toLocalDateTime();
        return LocalDateTime.parse(v.toString().replace(' ', 'T'));
    }

    private Long operator(Long fallback) {
        try {
            return UserContext.getUserId();
        } catch (RuntimeException e) {
            return fallback == null ? core.selectAdminId() : fallback;
        }
    }

    public LocalDateTime holdExpiry(LocalDateTime deadline) {
        LocalDateTime expiry = LocalDateTime.now().plusMinutes(Math.max(holdMinutes, 1));
        return deadline != null && deadline.isBefore(expiry) ? deadline : expiry;
    }

    /** 为刚创建（或改选）的未付旧书记录占用一本旧书，写 10 号预占流水。 */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public LocalDateTime holdOldForRecord(Long batchId, Long itemId, Long recordId, Long textbookId,
                                          LocalDateTime deadline) {
        TextbookStockVO before = fulfillment.lockStock(textbookId);
        if (before == null) throw new BizException(404, "教材不存在");
        if (stocks.lockUsedStock(textbookId, 1) != 1) {
            throw new BizException(400, "旧书名额已满，可加入候补等待");
        }
        int beforeAvailable = before.getUsedAvailable() == null ? 0 : before.getUsedAvailable();
        LocalDateTime expiry = holdExpiry(deadline);
        core.insertReservation(batchId, itemId, null, recordId, textbookId, 2, 1,
                "STOCK", "HELD", expiry, null);
        core.insertInventoryWithBiz(textbookId, 10, 1, beforeAvailable, beforeAvailable - 1,
                "ORDER_ITEM", itemId, operator(null), "旧书短时占用（学生未付）", null);
        return expiry;
    }

    /** 支付旧书：只把同一笔 HELD 转 OFFICIAL，绝不重复锁定。 */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public void confirmOldHoldOnPay(Long recordId) {
        List<Map<String, Object>> holds = core.lockHeldReservationsForRecord(recordId);
        if (holds.isEmpty()) throw new BizException(400, "旧书名额预留已失效，请重新选择");
        for (Map<String, Object> hold : holds) {
            LocalDateTime expiry = dateTime(hold.get("expiresAt"));
            if (expiry != null && !expiry.isAfter(LocalDateTime.now())) {
                throw new BizException(400, "旧书短时占用已过期，请重新选择");
            }
            if (core.markReservationOfficial(val(hold, "id")) != 1) {
                throw new BizException(400, "旧书名额预留状态已变化，请刷新后重试");
            }
        }
    }

    private void releaseRow(Map<String, Object> row, String newStatus, Long operatorId, String reason) {
        Long id = val(row, "id");
        Long textbookId = val(row, "textbookId");
        int qty = integer(row, "quantity");
        if (qty <= 0) return;
        TextbookStockVO before = fulfillment.lockStock(textbookId);
        if (before == null) throw new BizException(404, "教材不存在，无法释放预占");
        if (stocks.releaseUsedLock(textbookId, qty) != 1) {
            throw new BizException(400, "旧书预占与教材锁定不一致，已回滚");
        }
        if (core.closeReservation(id, "HELD", newStatus) != 1) {
            throw new BizException(400, "预占状态已变化，请刷新后重试");
        }
        int beforeAvailable = before.getUsedAvailable() == null ? 0 : before.getUsedAvailable();
        core.insertInventoryWithBiz(textbookId, 11, qty, beforeAvailable, beforeAvailable + qty,
                "ORDER_ITEM", val(row, "orderItemId"), operatorId, reason, null);
    }

    private void releaseSupplementRow(Map<String, Object> row, String newStatus, Long operatorId, String reason) {
        Long id = val(row, "id");
        Long textbookId = val(row, "textbookId");
        int qty = integer(row, "quantity");
        TextbookStockVO before = fulfillment.lockStock(textbookId);
        if (before == null) throw new BizException(404, "教材不存在，无法释放预占");
        if (stocks.releaseUsedLock(textbookId, qty) != 1) {
            throw new BizException(400, "增补旧书预占与教材锁定不一致，已回滚");
        }
        if (core.closeReservation(id, "HELD", newStatus) != 1) {
            throw new BizException(400, "预占状态已变化，请刷新后重试");
        }
        int beforeAvailable = before.getUsedAvailable() == null ? 0 : before.getUsedAvailable();
        core.insertInventoryWithBiz(textbookId, 11, qty, beforeAvailable, beforeAvailable + qty,
                "SUPPLEMENT", val(row, "supplementOrderId"), operatorId, reason, null);
    }

    /**
     * 释放一条未付记录的全部旧书短时占用；取消/改选时递补下一位候补。
     * 候补只获得新的短时名额，不收费、不改书种。
     */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public void releaseForRecord(Long recordId, String waitlistFinalStatus) {
        Long op = operator(null);
        Map<String, Object> offered = core.selectWaitlistByRecord(recordId);
        if (offered != null && "OFFERED".equals(offered.get("status"))) {
            core.updateWaitlist(val(offered, "id"), "OFFERED", waitlistFinalStatus, null);
        }
        List<Map<String, Object>> holds = core.lockHeldReservationsForRecord(recordId);
        int freed = 0;
        Long itemId = null;
        for (Map<String, Object> hold : holds) {
            int qty = integer(hold, "quantity");
            if (qty <= 0) continue;
            itemId = val(hold, "orderItemId");
            releaseRow(hold, "RELEASED", op, "学生取消/改选或预占过期释放旧书");
            freed += qty;
        }
        if (freed > 0 && itemId != null) {
            promoteWaitlist(itemId, freed, op);
        }
    }

    /** 退选只撤销征订中的未付选择。已付款、已结算和历史订单继续履约。 */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public void releaseOnRosterExit(Long courseId, Long studentId) {
        for (OrderItem item : core.selectOpenCourseItems(courseId)) {
            OrderBatch batch = fulfillment.lockBatchShared(item.getBatchId());
            if (batch == null || !Integer.valueOf(1).equals(batch.getStatus())) continue;
            if (fulfillment.lockItemInBatch(batch.getId(), item.getId()) == null) continue;
            StudentTextbook record = studentMapper.selectByItemAndStudent(item.getId(), studentId);
            if (record != null && Integer.valueOf(1).equals(record.getPayStatus())) continue;
            Map<String, Object> waiting = core.selectWaitlist(item.getId(), studentId);
            if (waiting != null && "WAITING".equals(waiting.get("status"))) {
                core.updateWaitlist(val(waiting, "id"), "WAITING", "CANCELLED", null);
            }
            if (record != null) {
                if (Integer.valueOf(2).equals(record.getBookType())) releaseForRecord(record.getId(), "CANCELLED");
                if (studentMapper.deleteUnpaid(record.getId()) != 1) {
                    throw new BizException(400, "选书记录已变化，请刷新后再调整名单");
                }
            }
            core.deleteSelfSupply(item.getId(), studentId);
        }
    }

    /** 候补递补：释放的库存重新锁给队列最前者，生成未付记录与短时预占。 */
    private void promoteWaitlist(Long itemId, int slots, Long operatorId) {
        Map<String, Object> item = core.selectItemDetail(itemId);
        if (item == null) return;
        Long batchId = val(item, "batchId");
        Long courseId = val(item, "courseId");
        Long textbookId = val(item, "textbookId");
        OrderBatch batch = batchMapper.selectById(batchId);
        LocalDateTime now = LocalDateTime.now();
        int remaining = slots;
        while (remaining > 0 && batch != null && batch.getStatus() != null && batch.getStatus() == 1
                && batch.getDeadline() != null && batch.getDeadline().isAfter(now)) {
            Map<String, Object> wait = core.lockFirstWaiting(itemId);
            if (wait == null) break;
            Long waitId = val(wait, "id");
            Long studentId = val(wait, "studentId");
            SysUser student = userMapper.selectById(studentId);
            boolean eligible = student != null && "STUDENT".equals(student.getRole())
                    && student.getStatus() != null && student.getStatus() == 1
                    && core.countRosterActiveStudent(courseId, studentId) > 0;
            if (!eligible) {
                core.updateWaitlist(waitId, "WAITING", "CANCELLED", null);
                continue;
            }
            if (studentMapper.selectByItemAndStudent(itemId, studentId) != null
                    || core.selectSelfSupply(itemId, studentId) != null) {
                core.updateWaitlist(waitId, "WAITING", "CANCELLED", null);
                continue;
            }
            LocalDateTime expiry = holdExpiry(batch.getDeadline());
            TextbookStockVO before = fulfillment.lockStock(textbookId);
            if (before == null || stocks.lockUsedStock(textbookId, 1) != 1) break;
            int beforeAvailable = before.getUsedAvailable() == null ? 0 : before.getUsedAvailable();
            StudentTextbook record = new StudentTextbook();
            record.setOrderItemId(itemId);
            record.setStudentId(studentId);
            record.setBookType(2);
            studentMapper.insert(record);
            core.insertReservation(batchId, itemId, null, record.getId(), textbookId, 2, 1,
                    "STOCK", "HELD", expiry, null);
            if (core.updateWaitlist(waitId, "WAITING", "OFFERED", record.getId()) != 1) {
                throw new BizException(400, "候补队列状态已变化，请刷新后重试");
            }
            core.insertInventoryWithBiz(textbookId, 10, 1, beforeAvailable, beforeAvailable - 1,
                    "ORDER_ITEM", itemId, operatorId, "旧书候补递补短时占用", null);
            String title = String.valueOf(item.get("title"));
            core.insertNotification(studentId, "旧书候补名额已释放",
                    "《" + title + "》有旧书名额，已为您保留至 " + expiry
                            + "，请及时确认并完成模拟缴费；不会自动改选新书或自动扣费。",
                    "WAITLIST", waitId, "/student/textbooks");
            remaining--;
        }
    }

    /** 教务截止时释放所有未付短时占用；不递补、不产生新候补。 */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public void releaseAllUnpaidAtClose(Long batchId) {
        Long op = operator(null);
        List<Map<String, Object>> holds = core.lockHeldReservationsByBatch(batchId);
        for (Map<String, Object> hold : holds) {
            if (integer(hold, "quantity") <= 0) continue;
            StudentTextbook record = fulfillment.lockRecord(val(hold, "studentTextbookId"));
            if (record != null && record.getPayStatus() != null && record.getPayStatus() == 0) {
                releaseRow(hold, "RELEASED", op, "征订截止释放未付旧书短时占用");
            }
        }
        core.cancelWaitlistForBatch(batchId);
    }

    /** 新书现货分配：锁定给本明细，并保留可追溯到来源的正式预占。 */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public void allocateNewStock(Long batchId, Long itemId, Long textbookId, int qty, Long operatorId, String remark) {
        if (qty <= 0) return;
        TextbookStockVO before = fulfillment.lockStock(textbookId);
        if (before == null || stocks.lockNewStock(textbookId, qty) != 1) {
            throw new BizException(400, "新书现货可用量不足，无法按已付份额锁定");
        }
        int beforeAvailable = before.getNewAvailable() == null ? 0 : before.getNewAvailable();
        core.insertReservation(batchId, itemId, null, null, textbookId, 1, qty,
                "STOCK", "OFFICIAL", null, null);
        core.insertInventoryWithBiz(textbookId, 6, qty, beforeAvailable, beforeAvailable - qty,
                "ORDER_ITEM", itemId, operatorId, remark, null);
    }

    /** 发放一本已付新/旧书：消费对应归属预占、扣库存、写流水由调用方更新领取。 */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public void consumeForDelivery(StudentTextbook record, Long itemId, Long textbookId, String title, Long operatorId) {
        int type = record.getBookType();
        Map<String, Object> reservation = core.lockOfficialReservation(itemId, type, record.getId());
        if (reservation == null) {
            throw new BizException(400, "《" + title + "》本明细尚无可用配给，请等待结算或补货到账");
        }
        TextbookStockVO before = fulfillment.lockStock(textbookId);
        if (before == null) throw new BizException(404, "教材不存在");
        int changed = type == 2
                ? core.consumeUsedStockAndLock(textbookId, 1)
                : core.consumeNewStockAndLock(textbookId, 1);
        if (changed != 1) {
            throw new BizException(400, "《" + title + "》" + (type == 2 ? "旧书" : "新书") + "库存或本明细预占不足，已回滚");
        }
        if (core.consumeReservation(val(reservation, "id"), 1) != 1) {
            throw new BizException(400, "本明细预占状态已变化，请刷新后重试");
        }
        int beforeStock = type == 2 ? before.getUsedStock() : before.getNewStock();
        core.insertInventoryWithBiz(textbookId, type == 2 ? 12 : 2, -1, beforeStock, beforeStock - 1,
                "ORDER_ITEM", itemId, operatorId,
                "《" + title + "》" + (type == 2 ? "旧书" : "新书") + "发放出库", "DELIVERY:" + record.getId());
    }

    // 新书按明细共用，未分配到个人之前不能把部分到货说成每个人都能领。
    public String pickupStage(Long itemId, Long recordId, int type) {
        if (type == 2) return core.hasOwnOldBook(recordId) > 0 ? "READY_FOR_PICKUP" : "WAIT_ALLOCATION";
        long allocated = core.countOfficialReservations(itemId, 1);
        if (allocated == 0) return "WAIT_ALLOCATION";
        return allocated >= core.countActivePaidUnreceivedNew(itemId) ? "READY_FOR_PICKUP" : "PARTIAL";
    }

    /**
     * 合格到货入新书库，并按采购行来源顺序锁给原缺口明细；拒收完全不调用。
     */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public void receiveQualifiedPurchaseLine(PurchaseOrderLine line, int qualified, Long receiptLineId, Long operatorId) {
        if (qualified <= 0) return;
        TextbookStockVO stock = fulfillment.lockStock(line.getTextbookId());
        if (stock == null) throw new BizException(404, "采购行教材不存在");
        int beforeStock = stock.getNewStock() == null ? 0 : stock.getNewStock();
        if (beforeStock > Integer.MAX_VALUE - qualified) throw new BizException(400, "库存数量超出范围");
        if (textbookMapper.addNew(line.getTextbookId(), qualified) != 1) {
            throw new BizException(400, "合格到货入库失败，请重试");
        }
        core.insertInventoryWithBiz(line.getTextbookId(), 1, qualified, beforeStock, beforeStock + qualified,
                "RECEIPT_LINE", receiptLineId, operatorId,
                "采购合格入库 " + line.getIsbn(), "RECEIPT_LINE:" + receiptLineId);
        List<PurchaseSource> sources = core.lockPurchaseSources(line.getId());
        int left = qualified;
        int availableForLock = (stock.getNewAvailable() == null ? 0 : stock.getNewAvailable()) + qualified;
        for (PurchaseSource source : sources) {
            if (left <= 0) break;
            int open = source.getQuantity() - safe(source.getReceivedQty()) - safe(source.getCancelledQty());
            int alloc = Math.min(left, Math.max(open, 0));
            if (alloc <= 0) continue;
            if (core.addSourceReceived(source.getId(), alloc) != 1) {
                throw new BizException(400, "采购来源收货数量超过分配量，已回滚");
            }
            if (source.getSettlementId() != null) {
                DemandSettlement settlement = core.lockSettlementForUpdate(source.getSettlementId());
                if (settlement == null) throw new BizException(404, "结算来源不存在");
                if (stocks.lockNewStock(line.getTextbookId(), alloc) != 1) {
                    throw new BizException(400, "新书预占失败，已回滚");
                }
                core.insertReservation(settlement.getBatchId(), settlement.getOrderItemId(), null, null,
                        line.getTextbookId(), 1, alloc, "PURCHASE", "OFFICIAL", null, line.getId());
                core.insertInventoryWithBiz(line.getTextbookId(), 6, alloc, availableForLock, availableForLock - alloc,
                        "ORDER_ITEM", settlement.getOrderItemId(), operatorId,
                        "采购到货按来源锁定给 " + settlement.getClassName(), null);
                availableForLock -= alloc;
            } else if (source.getSupplementOrderId() != null) {
                SupplementOrder supplement = core.lockSupplement(source.getSupplementOrderId());
                if (supplement == null || !Integer.valueOf(1).equals(supplement.getPayStatus())) {
                    throw new BizException(400, "增补来源未支付或不存在，不能入库");
                }
                if (stocks.lockNewStock(line.getTextbookId(), alloc) != 1) {
                    throw new BizException(400, "增补新书预占失败，已回滚");
                }
                core.insertReservation(null, null, supplement.getId(), null,
                        line.getTextbookId(), 1, alloc, "PURCHASE", "OFFICIAL", null, line.getId());
                core.insertInventoryWithBiz(line.getTextbookId(), 6, alloc, availableForLock, availableForLock - alloc,
                        "SUPPLEMENT", supplement.getId(), operatorId, "增补采购合格到货锁定", null);
                availableForLock -= alloc;
                core.updateSupplementStatus(supplement.getId(), "READY", "PURCHASE");
                core.insertNotification(supplement.getStudentId(), "增补教材已到库",
                        "您的增补单《" + supplement.getTitle() + "》已备齐，请按教务通知领取。",
                        "SUPPLEMENT", supplement.getId(), "/student/textbooks");
            }
            left -= alloc;
        }
        if (left != 0) {
            throw new BizException(400, "采购行来源分配少于合格数，无法确定入库归属，已回滚");
        }
    }

    /** 增补旧书创建时短时预占，未付过期释放。 */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public void holdOldForSupplement(SupplementOrder supplement) {
        TextbookStockVO before = fulfillment.lockStock(supplement.getTextbookId());
        if (before == null) throw new BizException(404, "教材不存在");
        if (stocks.lockUsedStock(supplement.getTextbookId(), 1) != 1) {
            throw new BizException(400, "旧书暂无可用库存，无法创建旧书增补单");
        }
        int beforeAvailable = before.getUsedAvailable() == null ? 0 : before.getUsedAvailable();
        core.insertReservation(null, null, supplement.getId(), null, supplement.getTextbookId(), 2, 1,
                "STOCK", "HELD", supplement.getExpiresAt(), null);
        core.insertInventoryWithBiz(supplement.getTextbookId(), 10, 1, beforeAvailable, beforeAvailable - 1,
                "SUPPLEMENT", supplement.getId(), supplement.getCreatedBy(), "增补旧书短时占用", null);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public void releaseSupplementHold(Long supplementId, Long operatorId, String reason) {
        List<Map<String, Object>> holds = core.lockHeldReservationsForSupplement(supplementId);
        for (Map<String, Object> hold : holds) {
            if (integer(hold, "quantity") > 0) releaseSupplementRow(hold, "RELEASED", operatorId, reason);
        }
    }

    /** 增补单付款：旧书只转换短时预占；新书有现货即锁定，否则等独立增补采购。 */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public void allocateSupplementAfterPay(SupplementOrder supplement) {
        if (supplement.getBookType() != null && supplement.getBookType() == 2) {
            List<Map<String, Object>> holds = core.lockHeldReservationsForSupplement(supplement.getId());
            if (holds.isEmpty()) throw new BizException(400, "旧书增补名额已失效，请联系教务重新处理");
            for (Map<String, Object> hold : holds) {
                LocalDateTime expiry = dateTime(hold.get("expiresAt"));
                if (expiry != null && !expiry.isAfter(LocalDateTime.now())) {
                    throw new BizException(400, "旧书增补预留已过期，请联系教务重新处理");
                }
                core.markReservationOfficial(val(hold, "id"));
            }
            core.updateSupplementStatus(supplement.getId(), "READY", "STOCK");
            return;
        }
        TextbookStockVO before = fulfillment.lockStock(supplement.getTextbookId());
        if (before == null) throw new BizException(404, "教材不存在");
        TextbookStockVO pool = stocks.selectAllocatable(List.of(supplement.getTextbookId())).get(0);
        if (pool.getNewAvailable() != null && pool.getNewAvailable() >= 1
                && stocks.lockNewStock(supplement.getTextbookId(), 1) == 1) {
            int beforeAvailable = before.getNewAvailable();
            core.insertReservation(null, null, supplement.getId(), null, supplement.getTextbookId(), 1, 1,
                    "STOCK", "OFFICIAL", null, null);
            core.insertInventoryWithBiz(supplement.getTextbookId(), 6, 1, beforeAvailable, beforeAvailable - 1,
                    "SUPPLEMENT", supplement.getId(), UserContext.getUserId(), "增补新书使用现货锁定", null);
            core.updateSupplementStatus(supplement.getId(), "READY", "STOCK");
        } else {
            core.updateSupplementStatus(supplement.getId(), "TO_PURCHASE", null);
        }
    }

    /** 增补领取：只消费增补自己的预占，不改原批次预占。 */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public void consumeForSupplementDelivery(SupplementOrder supplement, Long operatorId) {
        Map<String, Object> reservation = core.lockOfficialReservationForSupplement(supplement.getId(), supplement.getBookType());
        if (reservation == null) throw new BizException(400, "增补单尚无到库配给，不能发放");
        TextbookStockVO before = fulfillment.lockStock(supplement.getTextbookId());
        if (before == null) throw new BizException(404, "教材不存在");
        boolean old = supplement.getBookType() == 2;
        int changed = old ? core.consumeUsedStockAndLock(supplement.getTextbookId(), 1)
                : core.consumeNewStockAndLock(supplement.getTextbookId(), 1);
        if (changed != 1 || core.consumeReservation(val(reservation, "id"), 1) != 1) {
            throw new BizException(400, "增补预占或教材库存不足，已回滚");
        }
        int beforeStock = old ? before.getUsedStock() : before.getNewStock();
        core.insertInventoryWithBiz(supplement.getTextbookId(), old ? 12 : 2, -1, beforeStock, beforeStock - 1,
                "SUPPLEMENT", supplement.getId(), operatorId,
                "增补单 " + supplement.getSupplementNo() + (old ? " 旧书发放" : " 新书发放"),
                "SUPPLEMENT:" + supplement.getId());
    }

    // ------------------------------------------------------------------ 过期处理

    @Transactional(rollbackFor = Exception.class)
    public int expireDueNow(LocalDateTime now) {
        return expireInternal(now);
    }

    @Scheduled(fixedDelay = 60000, initialDelay = 60000)
    @Transactional(rollbackFor = Exception.class)
    public void scheduledExpire() {
        expireInternal(LocalDateTime.now());
    }

    private int expireInternal(LocalDateTime now) {
        int expired = 0;
        Long op = operator(null);
        for (Map<String, Object> candidate : core.selectExpiredHolds(now)) {
            Long reservationId = val(candidate, "id");
            Long recordId = val(candidate, "studentTextbookId");
            Long supplementId = val(candidate, "supplementOrderId");
            if (recordId != null) {
                StudentTextbook pre = studentMapper.selectById(recordId);
                if (pre == null) {
                    Map<String, Object> hold = core.lockReservation(reservationId);
                    if (hold != null && "HELD".equals(hold.get("status")) && integer(hold, "quantity") > 0) {
                        releaseRow(hold, "RELEASED", op, "过期预占对应记录不存在，释放占用");
                        expired++;
                    }
                    continue;
                }
                Map<String, Object> item = core.selectItemDetail(pre.getOrderItemId());
                if (item != null) {
                    Long batchId = val(item, "batchId");
                    // 与缴费/取消/截止保持 批次共享锁 → 明细 → 记录 → 预占 的顺序。
                    fulfillment.lockBatchShared(batchId);
                    fulfillment.lockItemInBatch(batchId, pre.getOrderItemId());
                }
                StudentTextbook record = fulfillment.lockRecord(recordId);
                Map<String, Object> hold = core.lockReservation(reservationId);
                if (hold == null || !"HELD".equals(hold.get("status")) || integer(hold, "quantity") <= 0) continue;
                LocalDateTime expiry = dateTime(hold.get("expiresAt"));
                if (expiry != null && expiry.isAfter(now)) continue;
                if (record == null) {
                    releaseRow(hold, "RELEASED", op, "过期预占对应记录不存在，释放占用");
                    expired++;
                } else if (Integer.valueOf(0).equals(record.getPayStatus())) {
                    Map<String, Object> offered = core.selectWaitlistByRecord(recordId);
                    if (offered != null && "OFFERED".equals(offered.get("status"))) {
                        core.updateWaitlist(val(offered, "id"), "OFFERED", "EXPIRED", null);
                    }
                    releaseRow(hold, "RELEASED", op, "旧书短时占用超时自动释放");
                    studentMapper.deleteUnpaid(recordId);
                    promoteWaitlist(val(hold, "orderItemId"), integer(hold, "quantity"), op);
                    expired++;
                }
            } else if (supplementId != null) {
                SupplementOrder supplement = core.lockSupplement(supplementId);
                Map<String, Object> hold = core.lockReservation(reservationId);
                if (supplement != null && hold != null && "HELD".equals(hold.get("status"))
                        && integer(hold, "quantity") > 0 && Integer.valueOf(0).equals(supplement.getPayStatus())
                        && "PENDING_PAYMENT".equals(supplement.getStatus())) {
                    LocalDateTime expiry = dateTime(hold.get("expiresAt"));
                    if (expiry != null && expiry.isAfter(now)) continue;
                    releaseSupplementRow(hold, "RELEASED", op, "增补单旧书短时占用超时释放");
                    core.updateSupplementStatus(supplementId, "EXPIRED", null);
                    core.insertNotification(supplement.getStudentId(), "增补缴费已过期",
                            "您的增补单《" + supplement.getTitle() + "》超时未确认，名额已释放，可重新联系教务。",
                            "SUPPLEMENT", supplementId, "/student/cases");
                    expired++;
                }
            }
        }
        // 新书增补未付时没有库存预占，需要独立检查截止时间。
        for (Long id : core.lockExpiredNewSupplements(now)) {
            if (core.expireNewSupplement(id, now) == 1) {
                SupplementOrder order = core.selectSupplement(id);
                core.insertNotification(order.getStudentId(), "增补缴费已过期",
                        "《" + order.getTitle() + "》增补单已过期，可联系教务重新办理。",
                        "SUPPLEMENT", id, "/student/cases");
                expired++;
            }
        }
        return expired;
    }

    private int safe(Integer v) {
        return v == null ? 0 : v;
    }
}
