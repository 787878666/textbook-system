package com.example.textbook.service;

import com.example.textbook.auth.UserContext;
import com.example.textbook.common.BizException;
import com.example.textbook.entity.OrderBatch;
import com.example.textbook.entity.OrderItem;
import com.example.textbook.entity.StudentTextbook;
import com.example.textbook.entity.Textbook;
import com.example.textbook.mapper.InventoryRecordMapper;
import com.example.textbook.mapper.OrderFulfillmentMapper;
import com.example.textbook.mapper.TextbookMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class InventoryService {
    private final TextbookMapper books;
    private final InventoryRecordMapper records;
    private final OrderFulfillmentMapper fulfillment;

    /**
     * 整笔确认到货。已提前发出的现货不关闭到货入口；采购数量仅在确认到货时入账一次。
     */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public void confirmArrival(Long batchId, Long itemId) {
        OrderBatch batch = fulfillment.lockBatch(batchId);
        if (batch == null) throw new BizException(404, "征订批次不存在");
        if (batch.getFlowMode() != null && batch.getFlowMode() == 1) {
            throw new BizException(400, "新批次请通过采购与验收入口按收货单分次签收，不能让旧入口重复入库");
        }
        if (batch.getStatus() == null || (batch.getStatus() != 1 && batch.getStatus() != 2)) {
            throw new BizException("当前批次不能确认到货");
        }
        OrderItem item = fulfillment.lockItemInBatch(batchId, itemId);
        if (item == null) throw new BizException(404, "征订明细不存在或不属于该批次");
        if (item.getStatus() == null || item.getStatus() != 1 || records.markArrived(itemId) != 1) {
            throw new BizException("明细未确认或已经入库，请刷新后重试");
        }
        // 与发放保持 明细 → 领取记录 → 教材 的加锁顺序。
        List<StudentTextbook> recordsByItem = fulfillment.lockRecordsByItem(itemId);
        // 已有库存完全满足的明细，只确认状态，不新增库存或零数量流水。
        if (item.getPurchaseQty() != null && item.getPurchaseQty() > 0) {
            receive(records.itemTextbookId(itemId), item.getPurchaseQty(), false, itemId, "采购入库 " + batch.getBatchNo());
        }
        long paid = recordsByItem.stream().filter(r -> r.getPayStatus() != null && r.getPayStatus() == 1).count();
        long received = recordsByItem.stream().filter(r -> r.getReceiveStatus() != null && r.getReceiveStatus() == 1).count();
        if (paid > 0 && paid == received) {
            fulfillment.markIssued(itemId);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void receiveUsed(Long bookId, int quantity, Long resultId, String orderNo) {
        receive(bookId, quantity, true, resultId, "旧书验收入库 " + orderNo);
    }

    private void receive(Long id, int quantity, boolean used, Long refId, String remark) {
        Textbook book = books.lock(id);
        if (book == null) throw new BizException("教材不存在");
        int before = used ? book.getUsedStock() : book.getNewStock();
        if (quantity <= 0 || before > Integer.MAX_VALUE - quantity) throw new BizException("库存数量超出范围");
        int changed = used ? books.addUsed(id, quantity) : books.addNew(id, quantity);
        if (changed != 1 || records.insert(id, used ? 8 : 1, quantity, before, before + quantity,
                used ? "RECYCLE" : "ORDER_ITEM", refId, UserContext.getUserId(), remark) != 1) {
            throw new BizException("库存入账失败，请重试");
        }
    }
}
