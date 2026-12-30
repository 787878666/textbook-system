package com.example.textbook.service;

import com.example.textbook.auth.UserContext;
import com.example.textbook.common.BizException;
import com.example.textbook.entity.DemandSettlement;
import com.example.textbook.entity.OrderBatch;
import com.example.textbook.entity.OrderItem;
import com.example.textbook.entity.PurchaseSource;
import com.example.textbook.mapper.*;
import com.example.textbook.vo.TextbookStockVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

/**
 * 教务截止冻结与最终结案。只依据已付份额产生库存与采购缺口，不读预测人数来定采购。
 */
@Service
@RequiredArgsConstructor
public class Phase2SettlementService {

    private final Phase2CoreMapper core;
    private final OrderFulfillmentMapper fulfillment;
    private final OrderBatchMapper batchMapper;
    private final OrderTextbookStockMapper stocks;
    private final Phase2ReservationService reservations;

    private Long lng(Object v) {
        return v == null ? null : (v instanceof Number n ? n.longValue() : Long.parseLong(v.toString()));
    }

    private int integer(Object v) {
        return v == null ? 0 : (v instanceof Number n ? n.intValue() : Integer.parseInt(v.toString()));
    }

    private String text(Object v) {
        return v == null ? null : v.toString();
    }

    private LocalDate localDate(Object v) {
        if (v == null) return null;
        if (v instanceof LocalDate d) return d;
        if (v instanceof Date d) return d.toLocalDate();
        if (v instanceof Timestamp t) return t.toLocalDateTime().toLocalDate();
        return LocalDate.parse(v.toString().substring(0, 10));
    }

    private void ensureRoster(Long courseId, Long classId, Long userId) {
        if (core.selectRosterSnapshot(courseId) != null) return;
        int created = core.insertRosterSnapshot(courseId, userId);
        if (created == 1) {
            core.insertRosterFromClass(courseId, classId, userId);
            core.refreshRosterSnapshotCount(courseId);
        }
    }

    /**
     * 教务截止：先冻结名单口径与实际已付/未付/自备/未响应，再释放未付占用并分配现货。
     */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public void close(Long batchId) {
        OrderBatch batch = fulfillment.lockBatch(batchId);
        if (batch == null) throw new BizException(404, "征订批次不存在");
        if (batch.getStatus() == null || batch.getStatus() != OrderBatchService.BATCH_OPEN) {
            throw new BizException(400, "只有征订中的批次可以截止");
        }
        List<OrderItem> items = fulfillment.lockItemsByBatch(batchId);
        if (items.isEmpty()) throw new BizException(400, "批次中没有征订明细");
        Long operatorId = UserContext.getUserId();

        Map<Long, Map<String, Object>> details = new HashMap<>();
        for (OrderItem item : items) {
            Map<String, Object> d = core.selectItemDetail(item.getId());
            if (d == null) throw new BizException(400, "明细关联的教材或课程不存在，无法截止");
            details.put(item.getId(), d);
            ensureRoster(lng(d.get("courseId")), lng(d.get("classId")), operatorId);
        }

        class Snapshot {
            OrderItem item;
            Map<String, Object> detail;
            long paidNew;
            long paidOld;
            long unpaid;
            long responded;
            int self;
            int roster;
            BigDecimal paidAmount;
        }
        Map<Long, Snapshot> snapshots = new LinkedHashMap<>();
        for (OrderItem item : items) {
            Map<String, Object> d = details.get(item.getId());
            Snapshot s = new Snapshot();
            s.item = item;
            s.detail = d;
            s.paidNew = core.countPaidRecords(item.getId(), 1);
            s.paidOld = core.countPaidRecords(item.getId(), 2);
            s.unpaid = core.countUnpaidRecords(item.getId());
            s.self = (int) core.countSelfSupply(item.getId());
            s.roster = (int) core.countActiveRoster(lng(d.get("courseId")));
            s.responded = core.countRosterResponded(lng(d.get("courseId")), item.getId());
            s.paidAmount = Optional.ofNullable(core.sumPaidAmount(item.getId())).orElse(BigDecimal.ZERO);
            snapshots.put(item.getId(), s);
        }

        // 冻结前已存在未付旧书占用全部释放并删除未付记录；候补不再递补，直接取消。
        reservations.releaseAllUnpaidAtClose(batchId);
        if (core.deleteUnpaidRecordsByBatch(batchId) > 0) core.recountChoices(batchId);

        List<Long> textbookIds = details.values().stream().map(d -> lng(d.get("textbookId"))).distinct().sorted().toList();
        // 先按教材顺序锁实物行，再扣除旧批次已到未发的采购量。新批到货已写实体锁。
        fulfillment.lockStocksByIds(textbookIds);
        Map<Long, Integer> available = new HashMap<>();
        for (TextbookStockVO stock : stocks.selectAllocatable(textbookIds)) {
            available.put(stock.getId(), Math.max(stock.getNewAvailable() == null ? 0 : stock.getNewAvailable(), 0));
        }

        List<Snapshot> priority = new ArrayList<>(snapshots.values());
        priority.sort(Comparator
                .comparing((Snapshot s) -> localDate(s.detail.get("latestUseDate")), Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(s -> lng(s.detail.get("selectionId")), Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(s -> s.item.getId()));

        for (Snapshot s : snapshots.values()) {
            long oldFormal = core.countOfficialReservations(s.item.getId(), 2);
            // 兼容升级前在征订中已经成功领取的旧书，其占用已被消费。
            if (oldFormal + core.countOldDelivered(s.item.getId()) != s.paidOld) {
                throw new BizException(400, "《" + text(s.detail.get("title")) + "》已付旧书与正式预占不一致，已回滚，请核对");
            }
        }

        for (Snapshot s : priority) {
            Long textbookId = lng(s.detail.get("textbookId"));
            int canAllocate = Math.min(s.paidNew > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) s.paidNew,
                    available.getOrDefault(textbookId, 0));
            if (canAllocate > 0) {
                reservations.allocateNewStock(batchId, s.item.getId(), textbookId, canAllocate, operatorId,
                        "截止按已付新书份额分配现货 " + batch.getBatchNo());
                available.put(textbookId, available.getOrDefault(textbookId, 0) - canAllocate);
            }
            DemandSettlement settlement = new DemandSettlement();
            settlement.setBatchId(batchId);
            settlement.setOrderItemId(s.item.getId());
            settlement.setSelectionId(lng(s.detail.get("selectionId")));
            settlement.setTextbookId(textbookId);
            settlement.setIsbn(text(s.detail.get("isbn")));
            settlement.setTitle(text(s.detail.get("title")));
            settlement.setEdition(text(s.detail.get("edition")));
            settlement.setCourseId(lng(s.detail.get("courseId")));
            settlement.setClassId(lng(s.detail.get("classId")));
            settlement.setClassName(text(s.detail.get("className")));
            settlement.setTeacherId(lng(s.detail.get("teacherId")));
            settlement.setLatestUseDate(localDate(s.detail.get("latestUseDate")));
            settlement.setForecastQty(integer(s.detail.get("forecastQty")));
            settlement.setRosterQty(s.roster);
            settlement.setDeadlineAt(batch.getDeadline());
            settlement.setPaidNewQty((int) s.paidNew);
            settlement.setPaidOldQty((int) s.paidOld);
            settlement.setPaidAmount(s.paidAmount);
            settlement.setUnpaidQty((int) s.unpaid);
            // 未付记录已删除前先统计“已回应”：未付属于已回应未付款，不能并入未响应。
            settlement.setUnresponsiveQty((int) Math.max(s.roster - s.responded, 0));
            settlement.setSelfQty(s.self);
            settlement.setStockNewAlloc(canAllocate);
            settlement.setStockOldAlloc((int) s.paidOld);
            settlement.setOldShortageQty(0);
            settlement.setPurchaseNewQty((int) Math.max(s.paidNew - canAllocate, 0));
            settlement.setStatus("FROZEN");
            core.insertSettlement(settlement);
        }

        if (batchMapper.updateStatus(batchId, OrderBatchService.BATCH_OPEN, OrderBatchService.BATCH_CLOSED) != 1) {
            throw new BizException(400, "批次状态已变化，请刷新后重试");
        }
    }

    /** 新流程完成批次：已付有去向、采购无欠交、预占归零、问题单闭环缺一不可。 */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public void finish(OrderBatch batch) {
        if (batch == null) throw new BizException(404, "征订批次不存在");
        if (batch.getStatus() == null || batch.getStatus() != OrderBatchService.BATCH_CLOSED) {
            throw new BizException(400, "只有已截止的批次可以完成");
        }
        Long batchId = batch.getId();
        long paidUnreceived = core.countPaidUnreceivedByBatch(batchId);
        if (paidUnreceived > 0) throw new BizException(400, "还有 " + paidUnreceived + " 名已缴费学生未领书，请先发放");
        long pendingRefund = core.countPendingRefundByBatch(batchId);
        if (pendingRefund > 0) throw new BizException(400, "还有 " + pendingRefund + " 笔模拟退款待处理，不能完成批次");
        long activeReservations = core.countActiveReservationsByBatch(batchId);
        if (activeReservations > 0) throw new BizException(400, "批次仍有 " + activeReservations + " 本有效预占，请先发放或处理");
        long blockingCases = core.countBlockingCases(batchId);
        if (blockingCases > 0) throw new BizException(400, "批次关联仍有 " + blockingCases + " 张未闭环需求单，不能完成批次");

        List<PurchaseSource> unreceived = core.selectUnreceivedSourcesByBatch(batchId);
        if (!unreceived.isEmpty()) {
            int shortage = unreceived.stream().mapToInt(s -> Math.max(
                    s.getQuantity() - safe(s.getReceivedQty()) - safe(s.getCancelledQty()), 0)).sum();
            throw new BizException(400, "采购单仍有 " + shortage + " 本欠交或未取消余量，不能完成批次");
        }
        for (DemandSettlement s : core.selectSettlementsByBatch(batchId)) {
            long received = core.sumReceivedBySettlement(s.getId());
            long covered = safe(s.getStockNewAlloc()) + received + safe(s.getCancelledPurchaseQty());
            if (covered != safe(s.getPaidNewQty())) {
                throw new BizException(400, "《" + s.getTitle() + "》仍有欠交或未结清采购，不能完成批次");
            }
        }

        core.markBatchItemsIssued(batchId);
        if (batchMapper.updateStatus(batchId, OrderBatchService.BATCH_CLOSED, OrderBatchService.BATCH_FINISHED) != 1) {
            throw new BizException(400, "批次状态已变化，请刷新后重试");
        }
    }

    /** 结算及来源覆盖查询，供教务查看。 */
    public Map<String, Object> settlementView(Long batchId) {
        OrderBatch batch = batchMapper.selectById(batchId);
        if (batch == null) throw new BizException(404, "征订批次不存在");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("batchId", batchId);
        out.put("batchNo", batch.getBatchNo());
        out.put("batchName", batch.getBatchName());
        out.put("status", batch.getStatus());
        out.put("flowMode", batch.getFlowMode());
        List<Map<String, Object>> rows = new ArrayList<>();
        for (DemandSettlement s : core.selectSettlementsByBatch(batchId)) {
            long received = core.sumReceivedBySettlement(s.getId());
            long ordered = core.sumActiveOrderedBySettlement(s.getId());
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", s.getId());
            m.put("orderItemId", s.getOrderItemId());
            m.put("textbookId", s.getTextbookId());
            m.put("title", s.getTitle());
            m.put("isbn", s.getIsbn());
            m.put("edition", s.getEdition());
            m.put("className", s.getClassName());
            m.put("latestUseDate", s.getLatestUseDate());
            m.put("forecastQty", s.getForecastQty());
            m.put("rosterQty", s.getRosterQty());
            m.put("paidNewQty", s.getPaidNewQty());
            m.put("paidOldQty", s.getPaidOldQty());
            m.put("paidAmount", s.getPaidAmount());
            m.put("unpaidQty", s.getUnpaidQty());
            m.put("unresponsiveQty", s.getUnresponsiveQty());
            m.put("selfQty", s.getSelfQty());
            m.put("stockNewAlloc", s.getStockNewAlloc());
            m.put("stockOldAlloc", s.getStockOldAlloc());
            m.put("purchaseNewQty", s.getPurchaseNewQty());
            m.put("cancelledPurchaseQty", s.getCancelledPurchaseQty());
            m.put("receivedQty", received);
            m.put("orderedQty", ordered);
            m.put("remainingPurchaseQty", Math.max(safe(s.getPurchaseNewQty()) - safe(s.getCancelledPurchaseQty()) - received, 0));
            rows.add(m);
        }
        out.put("settlements", rows);
        return out;
    }

    private int safe(Integer v) {
        return v == null ? 0 : v;
    }
}
