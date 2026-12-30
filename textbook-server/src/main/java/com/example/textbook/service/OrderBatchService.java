package com.example.textbook.service;

import com.example.textbook.auth.UserContext;
import com.example.textbook.common.BizException;
import com.example.textbook.common.PageResult;
import com.example.textbook.dto.OrderBatchDTO;
import com.example.textbook.dto.OrderItemCreateDTO;
import com.example.textbook.entity.OrderBatch;
import com.example.textbook.entity.OrderItem;
import com.example.textbook.entity.StudentTextbook;
import com.example.textbook.mapper.OrderBatchMapper;
import com.example.textbook.mapper.OrderFulfillmentMapper;
import com.example.textbook.mapper.OrderInventoryRecordMapper;
import com.example.textbook.mapper.OrderItemMapper;
import com.example.textbook.mapper.OrderReferenceMapper;
import com.example.textbook.mapper.OrderTextbookStockMapper;
import com.example.textbook.mapper.Phase2CoreMapper;
import com.example.textbook.mapper.StudentTextbookMapper;
import com.example.textbook.vo.OrderBatchVO;
import com.example.textbook.vo.OrderItemVO;
import com.example.textbook.vo.SelectionCandidateVO;
import com.example.textbook.vo.StudentTextbookVO;
import com.example.textbook.vo.TextbookStockVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * 征订批次：创建与测算、发布（预占库存）、截止、完成（释放剩余预占）、发放。
 * <p>
 * 测算口径（order_item）：
 * 需求数量 quantity（默认取选用申请的预计用书人数）
 * → 旧书满足 use_old_qty = min(需求, 旧书可用量)
 * → 新书库存满足 use_stock_qty = min(剩余需求, 新书可用量)
 * → 需采购 purchase_qty = quantity - use_old_qty - use_stock_qty（数据库生成列）
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrderBatchService {

    /** 批次状态：0草稿 1征订中 2已截止 3已完成 */
    public static final int BATCH_DRAFT = 0;
    public static final int BATCH_OPEN = 1;
    public static final int BATCH_CLOSED = 2;
    public static final int BATCH_FINISHED = 3;

    /** 明细状态：0待确认 1已确认 2已入库 3已发放 */
    public static final int ITEM_PENDING = 0;
    public static final int ITEM_CONFIRMED = 1;
    public static final int ITEM_STOCKED = 2;
    public static final int ITEM_ISSUED = 3;

    private static final String REF_TYPE = "ORDER_ITEM";

    private final OrderBatchMapper batchMapper;
    private final OrderItemMapper itemMapper;
    private final StudentTextbookMapper studentTextbookMapper;
    private final OrderReferenceMapper referenceMapper;
    private final OrderTextbookStockMapper stockMapper;
    private final InventoryService inventoryService;
    private final OrderInventoryRecordMapper recordMapper;
    private final OrderFulfillmentMapper fulfillmentMapper;
    private final Phase2CoreMapper phase2Core;
    private final Phase2ReservationService phase2Reservations;
    private final Phase2SettlementService phase2Settlement;

    // ------------------------------------------------------------------ 查询

    public PageResult<OrderBatchVO> page(Integer status, String semester, String keyword,
                                         Integer page, Integer size) {
        int p = (page == null || page < 1) ? 1 : page;
        int s = (size == null || size < 1) ? 10 : Math.min(size, 100);
        String sem = trimToNull(semester);
        String kw = trimToNull(keyword);
        long total = batchMapper.countPage(status, sem, kw);
        List<OrderBatchVO> list = batchMapper.selectPage(status, sem, kw, (p - 1) * s, s);
        return new PageResult<>(total, list);
    }

    public OrderBatchVO detail(Long id) {
        OrderBatchVO vo = batchMapper.selectVoById(id);
        if (vo == null) {
            throw new BizException(404, "征订批次不存在");
        }
        return vo;
    }

    public List<OrderItemVO> items(Long batchId) {
        requireBatch(batchId);
        return fillOldRemain(itemMapper.selectVoByBatchId(batchId));
    }

    public List<SelectionCandidateVO> candidates(String semester) {
        String sem = trimToNull(semester);
        if (sem == null) {
            throw new BizException(400, "请先选择学期");
        }
        return referenceMapper.selectCandidates(sem);
    }

    public List<StudentTextbookVO> students(Long batchId, Integer payStatus,
                                            Integer receiveStatus, Integer bookType) {
        requireBatch(batchId);
        return studentTextbookMapper.selectVoByBatchId(batchId, payStatus, receiveStatus, bookType);
    }

    // ------------------------------------------------------------------ 草稿维护

    @Transactional(rollbackFor = Exception.class)
    public Long create(OrderBatchDTO dto) {
        if (dto.getSelectionIds() == null || dto.getSelectionIds().isEmpty()) {
            throw new BizException(400, "请至少选择一条已通过的选用申请");
        }
        String semester = dto.getSemester().trim();
        validateDeadline(dto.getDeadline());

        List<Long> uniqueIds = new ArrayList<>(new LinkedHashSet<>(dto.getSelectionIds()));
        List<SelectionCandidateVO> selections = referenceMapper.selectByIds(uniqueIds);
        if (selections.size() != uniqueIds.size()) {
            throw new BizException(400, "存在无效的选用申请，请刷新后重试");
        }
        for (SelectionCandidateVO s : selections) {
            if (!Integer.valueOf(1).equals(s.getActiveVersion())) {
                throw new BizException(400, "教材已换版，请重新选择有效申报");
            }
            if (s.getStatus() == null || s.getStatus() != 1) {
                throw new BizException(400, "只有已通过审核的选用申请才能加入征订批次");
            }
            if (!semester.equals(s.getSemester())) {
                throw new BizException(400, "选用申请《" + s.getTextbookTitle() + "》不属于学期 " + semester);
            }
            if (itemMapper.countBySelectionId(s.getId()) > 0) {
                throw new BizException(400, "选用申请《" + s.getTextbookTitle() + "》已被其他征订批次收录");
            }
        }

        OrderBatch batch = new OrderBatch();
        batch.setBatchNo(generateBatchNo());
        batch.setBatchName(dto.getBatchName().trim());
        batch.setSemester(semester);
        batch.setDeadline(dto.getDeadline());
        batch.setStatus(BATCH_DRAFT);
        batch.setCreatorId(UserContext.getUserId());
        batch.setRemark(trimToNull(dto.getRemark()));
        batch.setFlowMode(1);
        batchMapper.insert(batch);

        for (SelectionCandidateVO s : selections) {
            OrderItem item = new OrderItem();
            item.setBatchId(batch.getId());
            item.setSelectionId(s.getId());
            item.setQuantity(defaultQuantity(s));
            item.setUseOldQty(0);
            item.setUseStockQty(0);
            item.setUnitPrice(s.getPrice());
            item.setStatus(ITEM_PENDING);
            itemMapper.insert(item);
        }

        recalculate(batch.getId());
        return batch.getId();
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateDraft(Long id, OrderBatchDTO dto) {
        OrderBatch batch = lockDraft(id);
        String semester = dto.getSemester().trim();
        if (!semester.equals(batch.getSemester())) {
            throw new BizException(400, "批次学期不能修改，如需更换请删除后重新创建");
        }
        validateDeadline(dto.getDeadline());
        batchMapper.updateDraft(id, dto.getBatchName().trim(), semester,
                dto.getDeadline(), trimToNull(dto.getRemark()));
    }

    @Transactional(rollbackFor = Exception.class)
    public Long addItem(Long batchId, OrderItemCreateDTO dto) {
        OrderBatch batch = lockDraft(batchId);

        SelectionCandidateVO selection = referenceMapper.selectById(dto.getSelectionId());
        if (selection == null) {
            throw new BizException(404, "选用申请不存在");
        }
        if (!Integer.valueOf(1).equals(selection.getActiveVersion())) {
            throw new BizException(400, "教材已换版，请重新选择有效申报");
        }
        if (selection.getStatus() == null || selection.getStatus() != 1) {
            throw new BizException(400, "只有已通过审核的选用申请才能加入征订批次");
        }
        if (!batch.getSemester().equals(selection.getSemester())) {
            throw new BizException(400, "该选用申请不属于本批次学期");
        }
        if (itemMapper.countBySelectionId(selection.getId()) > 0) {
            throw new BizException(400, "该选用申请已被其他征订批次收录");
        }

        OrderItem item = new OrderItem();
        item.setBatchId(batchId);
        item.setSelectionId(selection.getId());
        item.setQuantity(dto.getQuantity() != null ? dto.getQuantity() : defaultQuantity(selection));
        item.setUseOldQty(0);
        item.setUseStockQty(0);
        item.setUnitPrice(selection.getPrice());
        item.setStatus(ITEM_PENDING);
        itemMapper.insert(item);

        recalculate(batchId);
        return item.getId();
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateItemQuantity(Long batchId, Long itemId, Integer quantity) {
        lockDraft(batchId);
        OrderItem item = requireItem(batchId, itemId);
        // 先按新数量收敛旧库存/新库存占用，避免调小需求时触发 chk_use_qty 检查约束，
        // 随后再按整批库存重新测算。
        int useOld = Math.min(safe(item.getUseOldQty()), quantity);
        int useStock = Math.min(safe(item.getUseStockQty()), quantity - useOld);
        itemMapper.updatePlan(itemId, quantity, useOld, useStock);
        recalculate(batchId);
    }

    @Transactional(rollbackFor = Exception.class)
    public void removeItem(Long batchId, Long itemId) {
        lockDraft(batchId);
        requireItem(batchId, itemId);
        if (studentTextbookMapper.countByOrderItemId(itemId) > 0) {
            throw new BizException(400, "该明细已有学生选书记录，不能删除");
        }
        itemMapper.deleteById(itemId, batchId);
        recalculate(batchId);
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteDraft(Long batchId) {
        lockDraft(batchId);
        for (OrderItem item : itemMapper.selectByBatchId(batchId)) {
            if (studentTextbookMapper.countByOrderItemId(item.getId()) > 0) {
                throw new BizException(400, "批次中已有学生选书记录，不能删除");
            }
            itemMapper.deleteById(item.getId(), batchId);
        }
        batchMapper.deleteDraft(batchId);
    }

    // ------------------------------------------------------------------ 测算

    /**
     * 按当前库存重新测算整批明细的旧书满足量与新书库存满足量。
     * 草稿阶段不占库存，重复测算结果会随库存变化。
     */
    @Transactional(rollbackFor = Exception.class)
    public void recalculate(Long batchId) {
        lockDraft(batchId);
        List<OrderItem> items = itemMapper.selectByBatchId(batchId);
        if (items.isEmpty()) {
            return;
        }

        Map<Long, SelectionCandidateVO> selectionMap = loadSelections(items);
        List<Long> textbookIds = selectionMap.values().stream()
                .map(SelectionCandidateVO::getTextbookId).distinct().toList();
        Map<Long, TextbookStockVO> stockMap = new HashMap<>();
        if (textbookIds.isEmpty()) {
            throw new BizException(400, "明细关联的选用申请不存在，请重新创建批次");
        }
        for (TextbookStockVO stock : stockMapper.selectAllocatable(textbookIds)) {
            stockMap.put(stock.getId(), stock);
        }

        // 同一教材在批次内可能被多条明细引用，可用库存按明细顺序依次分配
        Map<Long, int[]> pool = new HashMap<>();
        for (OrderItem item : items) {
            SelectionCandidateVO selection = selectionMap.get(item.getSelectionId());
            if (selection == null) {
                throw new BizException(400, "明细关联的选用申请不存在，请重新创建批次");
            }
            int[] available = pool.computeIfAbsent(selection.getTextbookId(), id -> {
                TextbookStockVO stock = stockMap.get(id);
                if (stock == null) {
                    throw new BizException(400, "教材不存在，无法测算");
                }
                return new int[]{Math.max(0, safe(stock.getNewAvailable())), Math.max(0, safe(stock.getUsedAvailable()))};
            });

            int quantity = safe(item.getQuantity());
            int useOld = Math.min(quantity, available[1]);
            available[1] -= useOld;
            int rest = quantity - useOld;
            int useStock = Math.min(rest, available[0]);
            available[0] -= useStock;

            if (safe(item.getQuantity()) != quantity
                    || safe(item.getUseOldQty()) != useOld
                    || safe(item.getUseStockQty()) != useStock) {
                itemMapper.updatePlan(item.getId(), quantity, useOld, useStock);
            }
        }
    }

    // ------------------------------------------------------------------ 状态流转

    /**
     * 发布征订：明细确认并预占库存（写库存流水）。
     */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public void publish(Long batchId) {
        OrderBatch batch = lockDraft(batchId);
        validateDeadline(batch.getDeadline());
        // 草稿创建后教师仍可申请换版，发布时重新锁定校验，历史订单不变。
        for (OrderItem item : itemMapper.selectByBatchId(batchId)) {
            if (referenceMapper.lockPublishableSelection(item.getSelectionId()) == null) {
                throw new BizException(400, "草稿含已换版或失效的申报，请移除旧明细并选择最新教材");
            }
        }
        if (phase2Batch(batch)) {
            publishPhase2(batch);
            return;
        }

        List<OrderItem> originalItems = itemMapper.selectByBatchId(batchId);
        if (originalItems.isEmpty()) {
            throw new BizException(400, "批次中没有征订明细，无法发布");
        }
        // 统一按教材编号顺序加锁，再按当前已提交的库存测算与预占。
        Map<Long, SelectionCandidateVO> originalSelections = loadSelections(originalItems);
        List<Long> textbookIds = originalSelections.values().stream()
                .map(SelectionCandidateVO::getTextbookId).distinct().sorted().toList();
        if (textbookIds.isEmpty() || fulfillmentMapper.lockStocksByIds(textbookIds).size() != textbookIds.size()) {
            throw new BizException(400, "教材不存在，无法发布");
        }

        recalculate(batchId);
        List<OrderItem> items = itemMapper.selectByBatchId(batchId);
        Map<Long, SelectionCandidateVO> selectionMap = loadSelections(items);

        Long operatorId = UserContext.getUserId();
        for (OrderItem item : items) {
            SelectionCandidateVO selection = selectionMap.get(item.getSelectionId());
            Long textbookId = selection.getTextbookId();
            int useOld = safe(item.getUseOldQty());
            int useStock = safe(item.getUseStockQty());

            if (useOld > 0) {
                TextbookStockVO before = fulfillmentMapper.lockStock(textbookId);
                if (before == null || stockMapper.lockUsedStock(textbookId, useOld) == 0) {
                    throw new BizException(400, "《" + selection.getTextbookTitle()
                            + "》旧书可用量不足，无法预占，请重新测算后再发布");
                }
                int beforeAvailable = safe(before.getUsedAvailable());
                recordMapper.insert(textbookId, OrderInventoryRecordMapper.CHANGE_USED_LOCK, useOld,
                        beforeAvailable, beforeAvailable - useOld, REF_TYPE, item.getId(), operatorId,
                        "征订批次 " + batch.getBatchNo() + " 预占旧书");
            }
            if (useStock > 0) {
                TextbookStockVO before = fulfillmentMapper.lockStock(textbookId);
                if (before == null || stockMapper.lockNewStock(textbookId, useStock) == 0) {
                    throw new BizException(400, "《" + selection.getTextbookTitle()
                            + "》新书可用量不足，无法预占，请重新测算后再发布");
                }
                int beforeAvailable = safe(before.getNewAvailable());
                recordMapper.insert(textbookId, OrderInventoryRecordMapper.CHANGE_NEW_LOCK, useStock,
                        beforeAvailable, beforeAvailable - useStock, REF_TYPE, item.getId(), operatorId,
                        "征订批次 " + batch.getBatchNo() + " 预占新书");
            }
            if (itemMapper.updateStatus(item.getId(), ITEM_PENDING, ITEM_CONFIRMED) != 1) {
                throw new BizException(400, "明细状态已变化，请刷新后重试");
            }
        }

        if (batchMapper.updateStatus(batchId, BATCH_DRAFT, BATCH_OPEN) == 0) {
            throw new BizException(400, "批次状态已变化，请刷新后重试");
        }
    }

    /**
     * 截止征订：学生不能再选书和缴费。
     */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public void close(Long batchId) {
        OrderBatch seed = requireBatch(batchId);
        if (phase2Batch(seed)) {
            phase2Settlement.close(batchId);
            return;
        }
        OrderBatch batch = requireBatch(batchId);
        if (batch.getStatus() == null || batch.getStatus() != BATCH_OPEN) {
            throw new BizException(400, "只有征订中的批次可以截止");
        }
        if (batchMapper.updateStatus(batchId, BATCH_OPEN, BATCH_CLOSED) == 0) {
            throw new BizException(400, "批次状态已变化，请刷新后重试");
        }
    }

    /**
     * 完成批次：释放未用完的库存预占，明细推进为已发放。
     */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public void finish(Long batchId) {
        OrderBatch batch = fulfillmentMapper.lockBatch(batchId);
        if (batch == null) {
            throw new BizException(404, "征订批次不存在");
        }
        if (phase2Batch(batch)) {
            phase2Settlement.finish(batch);
            return;
        }
        if (batch.getStatus() == null || batch.getStatus() != BATCH_CLOSED) {
            throw new BizException(400, "只有已截止的批次可以完成");
        }

        List<OrderItem> items = fulfillmentMapper.lockItemsByBatch(batchId);
        if (items.isEmpty()) {
            throw new BizException(400, "批次中没有征订明细");
        }
        Map<Long, SelectionCandidateVO> selectionMap = loadSelections(items);
        Map<Long, List<StudentTextbook>> recordsByItem = new HashMap<>();
        int undelivered = 0;
        for (OrderItem item : items) {
            if (selectionMap.get(item.getSelectionId()) == null) {
                throw new BizException(400, "明细关联的选用申请不存在，不能完成批次");
            }
            List<StudentTextbook> records = fulfillmentMapper.lockRecordsByItem(item.getId());
            recordsByItem.put(item.getId(), records);
            undelivered += (int) records.stream()
                    .filter(r -> r.getPayStatus() != null && r.getPayStatus() == 1)
                    .filter(r -> r.getReceiveStatus() == null || r.getReceiveStatus() != 1).count();
        }
        if (undelivered > 0) {
            throw new BizException(400, "还有 " + undelivered + " 名已缴费学生未领书，请先发放");
        }
        for (OrderItem item : items) {
            if (safe(item.getPurchaseQty()) > 0 && (item.getStatus() == null || item.getStatus() < ITEM_STOCKED)) {
                SelectionCandidateVO selection = selectionMap.get(item.getSelectionId());
                throw new BizException(400, "《" + selection.getTextbookTitle() + "》尚有采购未到货，不能完成批次");
            }
        }

        List<Long> textbookIds = selectionMap.values().stream()
                .map(SelectionCandidateVO::getTextbookId).distinct().sorted().toList();
        fulfillmentMapper.lockStocksByIds(textbookIds);

        Long operatorId = UserContext.getUserId();
        for (OrderItem item : items) {
            SelectionCandidateVO selection = selectionMap.get(item.getSelectionId());
            List<StudentTextbook> records = recordsByItem.get(item.getId());
            int newReceived = (int) records.stream()
                    .filter(r -> r.getReceiveStatus() != null && r.getReceiveStatus() == 1)
                    .filter(r -> r.getBookType() != null && r.getBookType() == 1).count();
            int oldReceived = (int) records.stream()
                    .filter(r -> r.getReceiveStatus() != null && r.getReceiveStatus() == 1)
                    .filter(r -> r.getBookType() != null && r.getBookType() == 2).count();

            // 只释放本明细尚未消耗的发布预占；采购入库不增加锁定，已发采购副本也不得重复释放。
            releaseLock(selection.getTextbookId(), selection.getTextbookTitle(), batch.getBatchNo(), item.getId(),
                    operatorId, true, Math.max(safe(item.getUseStockQty()) - newReceived, 0));
            releaseLock(selection.getTextbookId(), selection.getTextbookTitle(), batch.getBatchNo(), item.getId(),
                    operatorId, false, Math.max(safe(item.getUseOldQty()) - oldReceived, 0));

            if (item.getStatus() == null || item.getStatus() != ITEM_ISSUED) {
                if (fulfillmentMapper.markIssued(item.getId()) != 1) {
                    throw new BizException(400, "明细状态已变化，请刷新后重试");
                }
            }
        }

        if (batchMapper.updateStatus(batchId, BATCH_CLOSED, BATCH_FINISHED) == 0) {
            throw new BizException(400, "批次状态已变化，请刷新后重试");
        }
    }

    /**
     * 同一事务内确认整单到货、增加采购实物库存并记流水。
     */
    @Transactional(rollbackFor = Exception.class)
    public void stockInItem(Long batchId, Long itemId) {
        OrderBatch batch = requireBatch(batchId);
        if (phase2Batch(batch)) {
            throw new BizException(400, "新批次请通过采购与验收入口按收货单分次签收，不能整笔入库");
        }
        inventoryService.confirmArrival(batchId, itemId);
    }

    // ------------------------------------------------------------------ 发放

    /**
     * 发放一本教材给学生：只消耗本明细的预占或本明细已到货的未锁现货，扣库、流水、领取状态同一事务。
     */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public void deliver(Long studentTextbookId) {
        StudentTextbook seed = studentTextbookMapper.selectById(studentTextbookId);
        if (seed == null) {
            throw new BizException(404, "选书记录不存在");
        }
        OrderItem seedItem = itemMapper.selectById(seed.getOrderItemId());
        if (seedItem == null) {
            throw new BizException(404, "征订明细不存在");
        }
        OrderBatch batch = fulfillmentMapper.lockBatch(seedItem.getBatchId());
        if (batch == null) {
            throw new BizException(404, "征订批次不存在");
        }
        requireDeliverableBatch(batch);
        if (phase2Batch(batch)) {
            deliverOnePhase2(studentTextbookId, batch);
            return;
        }
        deliverOne(studentTextbookId, batch);
    }

    /**
     * 批量发放全部已缴费未领书记录。任一项失败则整批回滚，不保留部分成功。
     */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public Map<String, Object> deliverBatch(Long batchId) {
        OrderBatch batch = fulfillmentMapper.lockBatch(batchId);
        if (batch == null) {
            throw new BizException(404, "征订批次不存在");
        }
        requireDeliverableBatch(batch);

        List<StudentTextbookVO> pending = new ArrayList<>(studentTextbookMapper.selectVoByBatchId(batchId, 1, 0, null));
        if (phase2Batch(batch)) {
            pending.removeIf(v -> v.getAfterSaleStatus() != null && v.getAfterSaleStatus() != 0);
        }
        pending.sort(java.util.Comparator.comparing(StudentTextbookVO::getOrderItemId)
                .thenComparing(StudentTextbookVO::getId));
        try {
            for (StudentTextbookVO vo : pending) {
                if (phase2Batch(batch)) {
                    deliverOnePhase2(vo.getId(), batch);
                } else {
                    deliverOne(vo.getId(), batch);
                }
            }
        } catch (BizException e) {
            throw batchRollback(e.getMessage());
        } catch (DataAccessException e) {
            throw new BizException(400, "批量发放失败，整批已全部回滚，成功 0 本：发放写入失败，请重试");
        }
        Map<String, Object> result = new HashMap<>();
        result.put("total", pending.size());
        result.put("success", pending.size());
        result.put("fail", 0);
        result.put("failures", List.of());
        return result;
    }

    private void requireDeliverableBatch(OrderBatch batch) {
        if (phase2Batch(batch) && Integer.valueOf(BATCH_OPEN).equals(batch.getStatus())) {
            throw new BizException(400, "请先截止征订并核对结算，再发放教材");
        }
        if (batch.getStatus() == null || batch.getStatus() < BATCH_OPEN
                || batch.getStatus() > BATCH_CLOSED) {
            throw new BizException(400, "当前批次状态不允许发放");
        }
    }

    private BizException batchRollback(String reason) {
        return new BizException(400, "批量发放失败，整批已全部回滚，成功 0 本：" + reason);
    }

    private boolean phase2Batch(OrderBatch batch) {
        return batch != null && batch.getFlowMode() != null && batch.getFlowMode() == 1;
    }

    private void publishPhase2(OrderBatch batch) {
        Long batchId = batch.getId();
        List<OrderItem> items = itemMapper.selectByBatchId(batchId);
        if (items.isEmpty()) throw new BizException(400, "批次中没有征订明细，无法发布");
        Long operatorId = UserContext.getUserId();
        java.util.Set<Long> notified = new java.util.HashSet<>();
        for (OrderItem item : items) {
            java.util.Map<String, Object> detail = phase2Core.selectItemDetail(item.getId());
            if (detail == null) throw new BizException(400, "明细关联的选用申请或教材不存在，无法发布");
            Long courseId = ((Number) detail.get("courseId")).longValue();
            Long classId = ((Number) detail.get("classId")).longValue();
            if (phase2Core.selectRosterSnapshot(courseId) == null) {
                if (phase2Core.insertRosterSnapshot(courseId, operatorId) == 1) {
                    phase2Core.insertRosterFromClass(courseId, classId, operatorId);
                    phase2Core.refreshRosterSnapshotCount(courseId);
                }
            }
            if (item.getStatus() == null || item.getStatus() == 0) {
                phase2Core.confirmItem(item.getId());
            }
            for (Long studentId : phase2Core.selectActiveRosterStudentIds(courseId)) {
                if (notified.add(studentId)) {
                    phase2Core.insertNotification(studentId, "教材征订已发布",
                            "《" + detail.get("courseName") + "》教材确认已开放，请在截止前完成选择或登记自备。",
                            "BATCH", batchId, "/student/textbooks");
                }
            }
        }
        if (batchMapper.updateStatus(batchId, BATCH_DRAFT, BATCH_OPEN) != 1) {
            throw new BizException(400, "批次状态已变化，请刷新后重试");
        }
    }

    /** 新流程发书只消费本明细的正式预占，不碰其他班级或其他来源的库存。 */
    private void deliverOnePhase2(Long recordId, OrderBatch batch) {
        StudentTextbook record = fulfillmentMapper.lockRecord(recordId);
        if (record == null) throw new BizException(404, "选书记录不存在");
        if (record.getPayStatus() == null || record.getPayStatus() != 1) {
            throw new BizException(400, "学生尚未缴费，不能发放");
        }
        if (record.getReceiveStatus() != null && record.getReceiveStatus() == 1) {
            throw new BizException(400, "该记录已发放");
        }
        if (record.getAfterSaleStatus() != null && record.getAfterSaleStatus() != 0) {
            throw new BizException(400, "该记录已进入模拟退款流程，不能发放");
        }
        Integer bookType = record.getBookType();
        if (bookType == null || (bookType != 1 && bookType != 2)) {
            throw new BizException(400, "选书类型不正确，不能发放");
        }
        OrderItem item = fulfillmentMapper.lockItemInBatch(batch.getId(), record.getOrderItemId());
        if (item == null) throw new BizException(404, "征订明细不存在或不属于当前批次");
        SelectionCandidateVO selection = referenceMapper.selectById(item.getSelectionId());
        if (selection == null) throw new BizException(404, "选用申请不存在");
        phase2Reservations.consumeForDelivery(record, item.getId(), selection.getTextbookId(),
                selection.getTextbookTitle(), UserContext.getUserId());
        if (studentTextbookMapper.deliver(recordId, LocalDateTime.now()) != 1) {
            throw new BizException(400, "发放失败，记录状态已变化，请刷新后重试");
        }
        phase2Core.markItemIssuedIfDone(item.getId());
        phase2Core.closePickupIfSettled(record.getStudentId(), batch.getId(), "COMPLETED");
    }

    private void deliverOne(Long recordId, OrderBatch batch) {
        StudentTextbook record = fulfillmentMapper.lockRecord(recordId);
        if (record == null) {
            throw new BizException(404, "选书记录不存在");
        }
        if (record.getPayStatus() == null || record.getPayStatus() != 1) {
            throw new BizException(400, "学生尚未缴费，不能发放");
        }
        if (record.getReceiveStatus() != null && record.getReceiveStatus() == 1) {
            throw new BizException(400, "该记录已发放");
        }
        Integer bookType = record.getBookType();
        if (bookType == null || (bookType != 1 && bookType != 2)) {
            throw new BizException(400, "选书类型不正确，不能发放");
        }

        OrderItem item = fulfillmentMapper.lockItemInBatch(batch.getId(), record.getOrderItemId());
        if (item == null) {
            throw new BizException(404, "征订明细不存在");
        }
        SelectionCandidateVO selection = referenceMapper.selectById(item.getSelectionId());
        if (selection == null) {
            throw new BizException(404, "选用申请不存在");
        }
        Long textbookId = selection.getTextbookId();
        boolean oldBook = bookType == 2;
        Long operatorId = UserContext.getUserId();
        List<StudentTextbook> records = fulfillmentMapper.lockRecordsByItem(item.getId());
        int oldReceived = receivedCount(records, 2);
        int newReceived = receivedCount(records, 1);

        int plannedStock = safe(item.getUseStockQty());
        int plannedOld = safe(item.getUseOldQty());
        int purchased = safe(item.getPurchaseQty());
        boolean arrived = item.getStatus() != null && item.getStatus() >= ITEM_STOCKED;
        // 到货的采购副本不增加锁定，只允许本明细在发布预占耗尽后使用。
        int newQuota = plannedStock + (arrived ? purchased : 0);
        int alreadyDelivered = oldBook ? oldReceived : newReceived;
        int quota = oldBook ? plannedOld : newQuota;
        if (alreadyDelivered >= quota) {
            String product = oldBook ? "旧书" : "新书";
            String extra = !oldBook && !arrived && purchased > 0 ? "，尚有采购未到货，请先确认到货" : "";
            throw new BizException(400, "《" + selection.getTextbookTitle() + "》本明细" + product
                    + "可发数量已用完（预占或已到货数量不足）" + extra);
        }

        TextbookStockVO before = fulfillmentMapper.lockStock(textbookId);
        if (before == null) {
            throw new BizException(404, "教材不存在");
        }
        // 历史批次可能已将这批到货重复预占。不能通过发放使在库低于其他明细的锁定量。
        if (!oldBook && alreadyDelivered >= plannedStock && safe(before.getNewAvailable()) <= 0) {
            throw new BizException(400, "本批到货没有可发的新书库存，请核对其他批次预占");
        }
        int deducted = oldBook
                ? stockMapper.deductUsedStock(textbookId, 1)
                : stockMapper.deductNewStock(textbookId, 1);
        if (deducted != 1) {
            throw new BizException(400, "《" + selection.getTextbookTitle() + "》"
                    + (oldBook ? "旧书" : "新书") + "库存不足，请先入库");
        }

        // 先消耗本明细发布时锁定的份额；超过该份额的只能来自本明细已确认到货的采购副本，不再解锁他处。
        int planned = oldBook ? plannedOld : plannedStock;
        if (alreadyDelivered < planned) {
            int released = oldBook
                    ? stockMapper.releaseUsedLock(textbookId, 1)
                    : stockMapper.releaseNewLock(textbookId, 1);
            if (released != 1) {
                throw new BizException(400, "《" + selection.getTextbookTitle() + "》预占数量与库存锁定不一致，已回滚");
            }
        }
        int beforeStock = oldBook ? safe(before.getUsedStock()) : safe(before.getNewStock());
        int flowType = oldBook ? OrderInventoryRecordMapper.CHANGE_USED_ISSUE : OrderInventoryRecordMapper.CHANGE_NEW_ISSUE;
        int inserted = recordMapper.insert(textbookId, flowType, -1, beforeStock, beforeStock - 1,
                REF_TYPE, item.getId(), operatorId,
                "征订批次 " + batch.getBatchNo() + (oldBook ? " 旧书发放出库" : " 新书发放出库"));
        if (inserted != 1) {
            throw new BizException(400, "库存流水保存失败，已回滚");
        }

        if (studentTextbookMapper.deliver(recordId, LocalDateTime.now()) != 1) {
            throw new BizException(400, "发放失败，记录状态已变化，请刷新后重试");
        }

        // 采购未到货时，即使当前已缴费学生都已提前领完，也保持待入库状态以便后续到货。
        List<StudentTextbook> current = fulfillmentMapper.lockRecordsByItem(item.getId());
        long paid = current.stream().filter(r -> r.getPayStatus() != null && r.getPayStatus() == 1).count();
        long received = current.stream().filter(r -> r.getReceiveStatus() != null && r.getReceiveStatus() == 1).count();
        boolean purchaseReady = purchased <= 0 || arrived;
        if (paid > 0 && paid == received && purchaseReady) {
            fulfillmentMapper.markIssued(item.getId());
        }
    }

    private int receivedCount(List<StudentTextbook> records, int bookType) {
        return (int) records.stream()
                .filter(r -> r.getReceiveStatus() != null && r.getReceiveStatus() == 1)
                .filter(r -> r.getBookType() != null && r.getBookType() == bookType).count();
    }

    // ------------------------------------------------------------------ 内部方法

    private Map<Long, SelectionCandidateVO> loadSelections(List<OrderItem> items) {
        List<Long> selectionIds = items.stream().map(OrderItem::getSelectionId).distinct().toList();
        Map<Long, SelectionCandidateVO> map = new HashMap<>();
        for (SelectionCandidateVO s : referenceMapper.selectByIds(selectionIds)) {
            map.put(s.getId(), s);
        }
        return map;
    }

    private void releaseLock(Long textbookId, String title, String batchNo, Long itemId,
                             Long operatorId, boolean newBook, int qty) {
        if (qty <= 0) {
            return;
        }
        TextbookStockVO before = fulfillmentMapper.lockStock(textbookId);
        if (before == null) {
            throw new BizException(400, "《" + title + "》教材不存在，无法释放预占，已回滚");
        }
        int released = newBook
                ? stockMapper.releaseNewLock(textbookId, qty)
                : stockMapper.releaseUsedLock(textbookId, qty);
        if (released != 1) {
            throw new BizException(400, "《" + title + "》" + (newBook ? "新书" : "旧书")
                    + "预占数量与库存锁定不一致，已回滚");
        }
        if (newBook) {
            int beforeAvailable = safe(before.getNewAvailable());
            recordMapper.insert(textbookId, OrderInventoryRecordMapper.CHANGE_NEW_UNLOCK, qty,
                    beforeAvailable, beforeAvailable + qty, REF_TYPE, itemId, operatorId,
                    "征订批次 " + batchNo + " 释放新书预占");
        } else {
            int beforeAvailable = safe(before.getUsedAvailable());
            recordMapper.insert(textbookId, OrderInventoryRecordMapper.CHANGE_USED_UNLOCK, qty,
                    beforeAvailable, beforeAvailable + qty, REF_TYPE, itemId, operatorId,
                    "征订批次 " + batchNo + " 释放旧书预占");
        }
        log.info("批次 {} 释放《{}》{}预占 {} 本", batchNo, title, newBook ? "新书" : "旧书", qty);
    }

    private int countReceived(Long orderItemId, int bookType) {
        return (int) studentTextbookMapper.selectVoByOrderItemId(orderItemId).stream()
                .filter(vo -> vo.getBookType() != null && vo.getBookType() == bookType)
                .filter(vo -> vo.getReceiveStatus() != null && vo.getReceiveStatus() == 1)
                .count();
    }

    private OrderBatch requireBatch(Long id) {
        OrderBatch batch = batchMapper.selectById(id);
        if (batch == null) {
            throw new BizException(404, "征订批次不存在");
        }
        return batch;
    }

    private OrderItem requireItem(Long batchId, Long itemId) {
        OrderItem item = itemMapper.selectById(itemId);
        if (item == null || !item.getBatchId().equals(batchId)) {
            throw new BizException(404, "征订明细不存在");
        }
        return item;
    }

    private OrderBatch lockDraft(Long id) {
        OrderBatch batch = fulfillmentMapper.lockBatch(id);
        if (batch == null) {
            throw new BizException(404, "征订批次不存在");
        }
        if (batch.getStatus() == null || batch.getStatus() != BATCH_DRAFT) {
            throw new BizException(400, "只有草稿状态的批次可以修改");
        }
        return batch;
    }

    private void validateDeadline(LocalDateTime deadline) {
        if (deadline == null) {
            throw new BizException(400, "请设置学生确认缴费截止时间");
        }
        if (deadline.isBefore(LocalDateTime.now())) {
            throw new BizException(400, "截止时间必须晚于当前时间");
        }
    }

    private int defaultQuantity(SelectionCandidateVO selection) {
        int count = selection.getStudentCount() != null && selection.getStudentCount() > 0
                ? selection.getStudentCount()
                : (selection.getClassStudentCount() != null ? selection.getClassStudentCount() : 1);
        return Math.min(Math.max(count, 1), 1000);
    }

    private List<OrderItemVO> fillOldRemain(List<OrderItemVO> items) {
        for (OrderItemVO vo : items) {
            vo.setOldRemain(Math.max(safe(vo.getUseOldQty()) - safe(vo.getOldChosenCount()), 0));
        }
        return items;
    }

    private String generateBatchNo() {
        String prefix = "XD" + LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE);
        long seq = batchMapper.countByBatchNoPrefix(prefix) + 1;
        for (int i = 0; i < 100; i++) {
            String batchNo = prefix + String.format("%03d", seq + i);
            if (batchMapper.selectByBatchNo(batchNo) == null) {
                return batchNo;
            }
        }
        throw new BizException(500, "批次号生成失败，请重试");
    }

    private int safe(Integer value) {
        return value == null ? 0 : value;
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
