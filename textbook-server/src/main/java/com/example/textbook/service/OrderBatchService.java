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
import com.example.textbook.mapper.OrderInventoryRecordMapper;
import com.example.textbook.mapper.OrderItemMapper;
import com.example.textbook.mapper.OrderReferenceMapper;
import com.example.textbook.mapper.OrderTextbookStockMapper;
import com.example.textbook.mapper.StudentTextbookMapper;
import com.example.textbook.vo.OrderBatchVO;
import com.example.textbook.vo.OrderItemVO;
import com.example.textbook.vo.SelectionCandidateVO;
import com.example.textbook.vo.StudentTextbookVO;
import com.example.textbook.vo.TextbookStockVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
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
    private final OrderInventoryRecordMapper recordMapper;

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
        OrderBatch batch = requireBatch(id);
        requireDraft(batch);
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
        OrderBatch batch = requireBatch(batchId);
        requireDraft(batch);

        SelectionCandidateVO selection = referenceMapper.selectById(dto.getSelectionId());
        if (selection == null) {
            throw new BizException(404, "选用申请不存在");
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
        OrderBatch batch = requireBatch(batchId);
        requireDraft(batch);
        OrderItem item = requireItem(batchId, itemId);
        itemMapper.updatePlan(itemId, quantity, safe(item.getUseOldQty()), safe(item.getUseStockQty()));
        recalculate(batchId);
    }

    @Transactional(rollbackFor = Exception.class)
    public void removeItem(Long batchId, Long itemId) {
        OrderBatch batch = requireBatch(batchId);
        requireDraft(batch);
        requireItem(batchId, itemId);
        if (studentTextbookMapper.countByOrderItemId(itemId) > 0) {
            throw new BizException(400, "该明细已有学生选书记录，不能删除");
        }
        itemMapper.deleteById(itemId, batchId);
        recalculate(batchId);
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteDraft(Long batchId) {
        OrderBatch batch = requireBatch(batchId);
        requireDraft(batch);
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
        OrderBatch batch = requireBatch(batchId);
        requireDraft(batch);
        List<OrderItem> items = itemMapper.selectByBatchId(batchId);
        if (items.isEmpty()) {
            return;
        }

        Map<Long, SelectionCandidateVO> selectionMap = loadSelections(items);
        List<Long> textbookIds = selectionMap.values().stream()
                .map(SelectionCandidateVO::getTextbookId).distinct().toList();
        Map<Long, TextbookStockVO> stockMap = new HashMap<>();
        for (TextbookStockVO stock : stockMapper.selectByIds(textbookIds)) {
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
                return new int[]{safe(stock.getNewAvailable()), safe(stock.getUsedAvailable())};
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
    @Transactional(rollbackFor = Exception.class)
    public void publish(Long batchId) {
        OrderBatch batch = requireBatch(batchId);
        requireDraft(batch);
        validateDeadline(batch.getDeadline());

        if (itemMapper.countByBatchId(batchId) == 0) {
            throw new BizException(400, "批次中没有征订明细，无法发布");
        }

        // 发布前按最新库存再测算一次，避免草稿期间库存变化导致预占失败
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
                TextbookStockVO before = stockMapper.selectById(textbookId);
                if (stockMapper.lockUsedStock(textbookId, useOld) == 0) {
                    throw new BizException(400, "《" + selection.getTextbookTitle()
                            + "》旧书可用量不足，无法预占，请重新测算后再发布");
                }
                int beforeAvailable = safe(before.getUsedAvailable());
                recordMapper.insert(textbookId, OrderInventoryRecordMapper.CHANGE_USED_LOCK, useOld,
                        beforeAvailable, beforeAvailable - useOld, REF_TYPE, item.getId(), operatorId,
                        "征订批次 " + batch.getBatchNo() + " 预占旧书");
            }
            if (useStock > 0) {
                TextbookStockVO before = stockMapper.selectById(textbookId);
                if (stockMapper.lockNewStock(textbookId, useStock) == 0) {
                    throw new BizException(400, "《" + selection.getTextbookTitle()
                            + "》新书可用量不足，无法预占，请重新测算后再发布");
                }
                int beforeAvailable = safe(before.getNewAvailable());
                recordMapper.insert(textbookId, OrderInventoryRecordMapper.CHANGE_NEW_LOCK, useStock,
                        beforeAvailable, beforeAvailable - useStock, REF_TYPE, item.getId(), operatorId,
                        "征订批次 " + batch.getBatchNo() + " 预占新书");
            }
            itemMapper.updateStatus(item.getId(), ITEM_PENDING, ITEM_CONFIRMED);
        }

        if (batchMapper.updateStatus(batchId, BATCH_DRAFT, BATCH_OPEN) == 0) {
            throw new BizException(400, "批次状态已变化，请刷新后重试");
        }
    }

    /**
     * 截止征订：学生不能再选书和缴费。
     */
    @Transactional(rollbackFor = Exception.class)
    public void close(Long batchId) {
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
    @Transactional(rollbackFor = Exception.class)
    public void finish(Long batchId) {
        OrderBatch batch = requireBatch(batchId);
        if (batch.getStatus() == null || batch.getStatus() != BATCH_CLOSED) {
            throw new BizException(400, "只有已截止的批次可以完成");
        }

        List<StudentTextbookVO> undelivered = studentTextbookMapper.selectVoByBatchId(batchId, 1, 0, null);
        if (!undelivered.isEmpty()) {
            throw new BizException(400, "还有 " + undelivered.size() + " 名已缴费学生未领书，请先发放");
        }

        List<OrderItem> items = itemMapper.selectByBatchId(batchId);
        if (items.isEmpty()) {
            throw new BizException(400, "批次中没有征订明细");
        }
        Map<Long, SelectionCandidateVO> selectionMap = loadSelections(items);

        Long operatorId = UserContext.getUserId();
        for (OrderItem item : items) {
            SelectionCandidateVO selection = selectionMap.get(item.getSelectionId());
            if (selection == null) {
                continue;
            }
            Long textbookId = selection.getTextbookId();
            int newIssued = countReceived(item.getId(), 1);
            int oldIssued = countReceived(item.getId(), 2);

            releaseLock(textbookId, selection.getTextbookTitle(), batch.getBatchNo(), item.getId(),
                    operatorId, true, safe(item.getUseStockQty()) - newIssued);
            releaseLock(textbookId, selection.getTextbookTitle(), batch.getBatchNo(), item.getId(),
                    operatorId, false, safe(item.getUseOldQty()) - oldIssued);

            itemMapper.updateStatusForward(item.getId(), ITEM_ISSUED);
        }

        if (batchMapper.updateStatus(batchId, BATCH_CLOSED, BATCH_FINISHED) == 0) {
            throw new BizException(400, "批次状态已变化，请刷新后重试");
        }
    }

    /**
     * 明细确认到货入库（实际采购入库流水由 D 模块的库存模块记录，这里只推进状态）。
     */
    @Transactional(rollbackFor = Exception.class)
    public void stockInItem(Long batchId, Long itemId) {
        OrderBatch batch = requireBatch(batchId);
        if (batch.getStatus() == null || batch.getStatus() < BATCH_OPEN) {
            throw new BizException(400, "批次发布后才能确认到货");
        }
        OrderItem item = requireItem(batchId, itemId);
        if (item.getStatus() != null && item.getStatus() >= ITEM_STOCKED) {
            throw new BizException(400, "该明细已确认到货");
        }
        if (itemMapper.updateStatusForward(itemId, ITEM_STOCKED) == 0) {
            throw new BizException(400, "明细状态已变化，请刷新后重试");
        }
    }

    // ------------------------------------------------------------------ 发放

    /**
     * 发放一本教材给学生：扣减库存、释放对应预占、写库存流水。
     */
    @Transactional(rollbackFor = Exception.class)
    public void deliver(Long studentTextbookId) {
        StudentTextbook record = studentTextbookMapper.selectById(studentTextbookId);
        if (record == null) {
            throw new BizException(404, "选书记录不存在");
        }
        deliverOne(record);
    }

    /**
     * 批量发放该批次中所有已缴费未领书的记录，返回成功与失败统计。
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> deliverBatch(Long batchId) {
        OrderBatch batch = requireBatch(batchId);
        if (batch.getStatus() == null || batch.getStatus() < BATCH_OPEN
                || batch.getStatus() > BATCH_CLOSED) {
            throw new BizException(400, "只有征订中或已截止的批次可以发放");
        }

        List<StudentTextbookVO> pending = studentTextbookMapper.selectVoByBatchId(batchId, 1, 0, null);
        int success = 0;
        List<String> failures = new ArrayList<>();
        for (StudentTextbookVO vo : pending) {
            try {
                deliverOne(studentTextbookMapper.selectById(vo.getId()));
                success++;
            } catch (BizException e) {
                failures.add(vo.getStudentName() + "：" + e.getMessage());
            }
        }
        Map<String, Object> result = new HashMap<>();
        result.put("total", pending.size());
        result.put("success", success);
        result.put("fail", failures.size());
        result.put("failures", failures);
        return result;
    }

    private void deliverOne(StudentTextbook record) {
        if (record.getPayStatus() == null || record.getPayStatus() != 1) {
            throw new BizException(400, "学生尚未缴费，不能发放");
        }
        if (record.getReceiveStatus() != null && record.getReceiveStatus() == 1) {
            throw new BizException(400, "该记录已发放");
        }

        OrderItem item = itemMapper.selectById(record.getOrderItemId());
        if (item == null) {
            throw new BizException(404, "征订明细不存在");
        }
        OrderBatch batch = requireBatch(item.getBatchId());
        if (batch.getStatus() == null || batch.getStatus() < BATCH_OPEN
                || batch.getStatus() > BATCH_CLOSED) {
            throw new BizException(400, "当前批次状态不允许发放");
        }

        SelectionCandidateVO selection = referenceMapper.selectById(item.getSelectionId());
        if (selection == null) {
            throw new BizException(404, "选用申请不存在");
        }
        Long textbookId = selection.getTextbookId();
        boolean oldBook = record.getBookType() != null && record.getBookType() == 2;
        Long operatorId = UserContext.getUserId();

        TextbookStockVO before = stockMapper.selectById(textbookId);
        if (before == null) {
            throw new BizException(404, "教材不存在");
        }
        int deducted = oldBook
                ? stockMapper.deductUsedStock(textbookId, 1)
                : stockMapper.deductNewStock(textbookId, 1);
        if (deducted == 0) {
            throw new BizException(400, "《" + selection.getTextbookTitle() + "》"
                    + (oldBook ? "旧书" : "新书") + "库存不足，请先入库");
        }

        // 发放即消耗该明细发布时预占的名额；预占已释放完时忽略
        if (oldBook) {
            stockMapper.releaseUsedLock(textbookId, 1);
            int beforeStock = safe(before.getUsedStock());
            recordMapper.insert(textbookId, OrderInventoryRecordMapper.CHANGE_USED_ISSUE, -1,
                    beforeStock, beforeStock - 1, REF_TYPE, item.getId(), operatorId,
                    "征订批次 " + batch.getBatchNo() + " 旧书发放出库");
        } else {
            stockMapper.releaseNewLock(textbookId, 1);
            int beforeStock = safe(before.getNewStock());
            recordMapper.insert(textbookId, OrderInventoryRecordMapper.CHANGE_NEW_ISSUE, -1,
                    beforeStock, beforeStock - 1, REF_TYPE, item.getId(), operatorId,
                    "征订批次 " + batch.getBatchNo() + " 新书发放出库");
        }

        if (studentTextbookMapper.deliver(record.getId(), LocalDateTime.now()) == 0) {
            throw new BizException(400, "发放失败，记录状态已变化，请刷新后重试");
        }

        // 该明细下已缴费学生全部领完后，明细推进为已发放
        List<StudentTextbookVO> records = studentTextbookMapper.selectVoByOrderItemId(item.getId());
        long paid = records.stream()
                .filter(vo -> vo.getPayStatus() != null && vo.getPayStatus() == 1).count();
        long received = records.stream()
                .filter(vo -> vo.getReceiveStatus() != null && vo.getReceiveStatus() == 1).count();
        if (paid > 0 && paid == received) {
            itemMapper.updateStatusForward(item.getId(), ITEM_ISSUED);
        }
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
        TextbookStockVO before = stockMapper.selectById(textbookId);
        if (before == null) {
            return;
        }
        int released = newBook
                ? stockMapper.releaseNewLock(textbookId, qty)
                : stockMapper.releaseUsedLock(textbookId, qty);
        if (released == 0) {
            return;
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

    private void requireDraft(OrderBatch batch) {
        if (batch.getStatus() == null || batch.getStatus() != BATCH_DRAFT) {
            throw new BizException(400, "只有草稿状态的批次可以修改");
        }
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
