package com.example.textbook.service;

import com.example.textbook.common.BizException;
import com.example.textbook.entity.StudentTextbook;
import com.example.textbook.mapper.OrderItemMapper;
import com.example.textbook.mapper.StudentTextbookMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 同一事务内变更选书记录和明细计数。调用方已锁定明细，并负责名单、截止时间和实物预占。
 * 名单批次的测算量仅作预测，不用它限制实际选书人数。
 */
@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class OrderChoiceService {
    private final StudentTextbookMapper records;
    private final OrderItemMapper items;

    public void insert(StudentTextbook record, boolean rosterBased) {
        int old = record.getBookType() == StudentTextbookService.BOOK_OLD ? 1 : 0;
        if (items.tryChoose(record.getOrderItemId(), old, rosterBased) != 1) {
            throw new BizException("选书名额已满，请刷新后重试");
        }
        if (records.insert(record) != 1) throw new BizException("选书失败，请重试");
    }

    public void change(StudentTextbook record, int bookType, boolean rosterBased) {
        if (record.getBookType() == bookType) return;
        Long itemId = record.getOrderItemId();
        int updated = bookType == StudentTextbookService.BOOK_OLD
                ? items.tryChangeToOld(itemId, rosterBased)
                : items.releaseOld(itemId, rosterBased);
        if (updated != 1 || records.updateBookType(record.getId(), bookType) != 1) {
            throw new BizException("改选失败，名额或记录状态已变化，请刷新后重试");
        }
    }

    public void deleteUnpaid(StudentTextbook record) {
        int old = record.getBookType() == StudentTextbookService.BOOK_OLD ? 1 : 0;
        if (records.deleteUnpaid(record.getId()) != 1 || items.releaseChoose(record.getOrderItemId(), old) != 1) {
            throw new BizException("选书记录或计数已变化，请刷新后重试");
        }
    }
}
