package com.example.textbook.service;

import com.example.textbook.auth.UserContext;
import com.example.textbook.common.BizException;
import com.example.textbook.entity.Textbook;
import com.example.textbook.mapper.InventoryRecordMapper;
import com.example.textbook.mapper.TextbookMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class InventoryService {
    private final TextbookMapper books;
    private final InventoryRecordMapper records;

    // 只由 C 的确认到货入口调用。以明细 1 -> 2 的状态流转防止同批次重复入库。
    @Transactional(rollbackFor = Exception.class)
    public void confirmArrival(Long batchId, Long itemId) {
        var item = records.lockArrival(batchId, itemId);
        if (item == null) throw new BizException(404, "征订明细不存在或不属于该批次");
        if (item.batchStatus() != 1 && item.batchStatus() != 2) throw new BizException("当前批次不能确认到货");
        if (item.itemStatus() != 1 || records.markArrived(itemId) != 1) {
            throw new BizException("明细未确认或已经入库，请刷新后重试");
        }
        // 已有库存完全满足的明细，只确认状态，不新增库存或零数量流水。
        if (item.purchaseQty() > 0) {
            receive(item.textbookId(), item.purchaseQty(), false, itemId, "采购入库 " + item.batchNo());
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
