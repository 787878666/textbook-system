package com.example.textbook.service;

import com.example.textbook.auth.UserContext;
import com.example.textbook.common.BizException;
import com.example.textbook.entity.OrderBatch;
import com.example.textbook.entity.OrderItem;
import com.example.textbook.entity.StudentTextbook;
import com.example.textbook.mapper.OrderFulfillmentMapper;
import com.example.textbook.mapper.Phase2CoreMapper;
import com.example.textbook.mapper.OrderInventoryRecordMapper;
import com.example.textbook.mapper.OrderItemMapper;
import com.example.textbook.mapper.OrderReferenceMapper;
import com.example.textbook.mapper.OrderTextbookStockMapper;
import com.example.textbook.mapper.StudentTextbookMapper;
import com.example.textbook.vo.SelectionCandidateVO;
import com.example.textbook.vo.StudentTextbookVO;
import com.example.textbook.vo.TextbookStockVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.example.textbook.service.OrderBatchService.*;

/** 单笔与整批共用同一条扣库路径。批量发放中不另开事务，避免只交付半个批次。 */
@Service
@RequiredArgsConstructor
public class DeliverService {
    private static final String REF_TYPE = "ORDER_ITEM";

    private final OrderItemMapper itemMapper;
    private final StudentTextbookMapper studentTextbookMapper;
    private final OrderReferenceMapper referenceMapper;
    private final OrderTextbookStockMapper stockMapper;
    private final OrderInventoryRecordMapper recordMapper;
    private final OrderFulfillmentMapper fulfillmentMapper;
    private final Phase2CoreMapper phase2Core;
    private final Phase2ReservationService phase2Reservations;

    /**
     * 发放一本教材给学生：只消耗本明细的预占或本明细已到货的未锁现货，扣库、流水、领取状态同一事务。
     */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public void deliverOne(Long studentTextbookId) {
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
                deliverOne(vo.getId(), batch);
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
        if (safe(record.getAfterSaleStatus()) != 0) {
            throw new BizException(400, "该记录已进入模拟退款流程，不能发放");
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
        if (phase2Batch(batch)) {
            phase2Reservations.consumeForDelivery(record, item.getId(), selection.getTextbookId(),
                    selection.getTextbookTitle(), UserContext.getUserId());
            markDelivered(recordId);
            phase2Core.markItemIssuedIfDone(item.getId());
            phase2Core.closePickupIfSettled(record.getStudentId(), batch.getId(), "COMPLETED");
            return;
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

        markDelivered(recordId);
        // 仍有未缴费或未领书记录、采购未到齐时保留原状态。截止后由完成批次处理弃购。
        if ((purchased == 0 || arrived) && fulfillmentMapper.lockRecordsByItem(item.getId()).stream()
                .allMatch(row -> safe(row.getPayStatus()) == 1 && safe(row.getReceiveStatus()) == 1)) {
            fulfillmentMapper.markIssued(item.getId());
        }
    }

    private void markDelivered(Long recordId) {
        if (studentTextbookMapper.deliver(recordId, LocalDateTime.now()) != 1) {
            throw new BizException(400, "发放失败，记录状态已变化，请刷新后重试");
        }
    }

    private int receivedCount(List<StudentTextbook> records, int bookType) {
        return (int) records.stream()
                .filter(r -> r.getReceiveStatus() != null && r.getReceiveStatus() == 1)
                .filter(r -> r.getBookType() != null && r.getBookType() == bookType).count();
    }

    private int safe(Integer value) {
        return value == null ? 0 : value;
    }
}
