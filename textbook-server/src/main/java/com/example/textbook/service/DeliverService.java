package com.example.textbook.service;

import com.example.textbook.auth.UserContext;
import com.example.textbook.common.BizException;
import com.example.textbook.entity.OrderBatch;
import com.example.textbook.entity.OrderItem;
import com.example.textbook.entity.StudentTextbook;
import com.example.textbook.mapper.OrderBatchMapper;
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
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 单条发放，独立成一个 Bean 是为了让批量发放时每条走自己的事务：
 * 某一条失败只回滚它自己扣的库存和流水，不影响其他已发放的记录。
 */
@Service
@RequiredArgsConstructor
public class DeliverService {

    private static final String REF_TYPE = "ORDER_ITEM";

    private final OrderBatchMapper batchMapper;
    private final OrderItemMapper itemMapper;
    private final StudentTextbookMapper studentTextbookMapper;
    private final OrderReferenceMapper referenceMapper;
    private final OrderTextbookStockMapper stockMapper;
    private final OrderInventoryRecordMapper recordMapper;

    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void deliverOne(Long studentTextbookId) {
        StudentTextbook record = studentTextbookMapper.selectById(studentTextbookId);
        if (record == null) {
            throw new BizException(404, "选书记录不存在");
        }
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
        OrderBatch batch = batchMapper.selectById(item.getBatchId());
        if (batch == null) {
            throw new BizException(404, "征订批次不存在");
        }
        if (batch.getStatus() == null || batch.getStatus() < OrderBatchService.BATCH_OPEN
                || batch.getStatus() > OrderBatchService.BATCH_CLOSED) {
            throw new BizException(400, "当前批次状态不允许发放");
        }

        SelectionCandidateVO selection = referenceMapper.selectById(item.getSelectionId());
        if (selection == null) {
            throw new BizException(404, "选用申请不存在");
        }
        Long textbookId = selection.getTextbookId();
        boolean oldBook = record.getBookType() != null && record.getBookType() == 2;
        Long operatorId = UserContext.getUserId();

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
        } else {
            stockMapper.releaseNewLock(textbookId, 1);
        }
        TextbookStockVO after = stockMapper.selectById(textbookId);
        int afterStock = oldBook ? safe(after.getUsedStock()) : safe(after.getNewStock());
        recordMapper.insert(textbookId,
                oldBook ? OrderInventoryRecordMapper.CHANGE_USED_ISSUE
                        : OrderInventoryRecordMapper.CHANGE_NEW_ISSUE,
                -1, afterStock + 1, afterStock, REF_TYPE, item.getId(), operatorId,
                "征订批次 " + batch.getBatchNo() + (oldBook ? " 旧书发放出库" : " 新书发放出库"));

        if (studentTextbookMapper.deliver(record.getId(), LocalDateTime.now()) == 0) {
            throw new BizException(400, "发放失败，记录状态已变化，请刷新后重试");
        }

        // 明细下没有未缴费记录、且已缴费的全部领完，才推进为已发放；
        // 还有未缴费时不推进，避免未缴费学生之后缴费却发现明细已结束
        List<StudentTextbookVO> records = studentTextbookMapper.selectVoByOrderItemId(item.getId());
        long unpaid = records.stream()
                .filter(vo -> vo.getPayStatus() == null || vo.getPayStatus() != 1).count();
        long paid = records.stream()
                .filter(vo -> vo.getPayStatus() != null && vo.getPayStatus() == 1).count();
        long received = records.stream()
                .filter(vo -> vo.getReceiveStatus() != null && vo.getReceiveStatus() == 1).count();
        if (unpaid == 0 && paid > 0 && paid == received) {
            itemMapper.updateStatusForward(item.getId(), OrderBatchService.ITEM_ISSUED);
        }
    }

    private int safe(Integer value) {
        return value == null ? 0 : value;
    }
}
