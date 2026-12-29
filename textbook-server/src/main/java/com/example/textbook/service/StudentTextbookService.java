package com.example.textbook.service;

import com.example.textbook.auth.UserContext;
import com.example.textbook.common.BizException;
import com.example.textbook.dto.StudentOrderDTO;
import com.example.textbook.entity.StudentTextbook;
import com.example.textbook.entity.SysUser;
import com.example.textbook.mapper.OrderItemMapper;
import com.example.textbook.mapper.StudentTextbookMapper;
import com.example.textbook.mapper.SysUserMapper;
import com.example.textbook.vo.OrderItemVO;
import com.example.textbook.vo.StudentTextbookVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 学生端：选新书 / 选旧书、改选、取消、缴费。
 * <p>
 * 规则：
 * 1. 只能选择本人所在班级、且批次处于"征订中"并已过截止时间校验的征订明细；
 * 2. 每个学生对每条征订明细只能有一条记录（uk_order_item_student）；
 * 3. 选书总人数不能超过明细需求数量 quantity，选旧书的人数不能超过旧书满足量 use_old_qty，
 *    名额靠 order_item 计数列原子占用，并发抢名额也不会超；
 * 4. 缴费金额：新书按明细单价快照全价，旧书按单价快照的 50%。
 */
@Service
@RequiredArgsConstructor
public class StudentTextbookService {

    public static final int BOOK_NEW = 1;
    public static final int BOOK_OLD = 2;

    /** 旧书售价 = 新书价 * 50% */
    private static final BigDecimal OLD_BOOK_RATE = new BigDecimal("0.5");

    private final StudentTextbookMapper studentTextbookMapper;
    private final OrderItemMapper itemMapper;
    private final SysUserMapper userMapper;

    /** 我的选书 / 缴费 / 领书记录 */
    public List<StudentTextbookVO> myOrders() {
        return studentTextbookMapper.selectVoByStudentId(UserContext.getUserId());
    }

    /** 我所在班级当前可选择的征订明细 */
    public List<OrderItemVO> pendingItems() {
        SysUser student = requireStudent();
        List<OrderItemVO> items = itemMapper.selectOpenItemsByClassId(student.getClassId());
        for (OrderItemVO vo : items) {
            vo.setOldRemain(Math.max(safe(vo.getUseOldQty()) - safe(vo.getOldChosenCount()), 0));
        }
        return items;
    }

    @Transactional(rollbackFor = Exception.class)
    public Long choose(StudentOrderDTO dto) {
        SysUser student = requireStudent();
        OrderItemVO item = requireOpenItem(dto.getOrderItemId(), student);
        if (studentTextbookMapper.selectByItemAndStudent(item.getId(), student.getId()) != null) {
            throw new BizException(400, "您已选过这本教材，可在列表中改选或取消");
        }
        if (dto.getBookType() == null
                || (dto.getBookType() != BOOK_NEW && dto.getBookType() != BOOK_OLD)) {
            throw new BizException(400, "书籍类型只能是新书或旧书");
        }
        boolean oldBook = dto.getBookType() == BOOK_OLD;
        if (itemMapper.tryChoose(item.getId(), oldBook ? 1 : 0) == 0) {
            OrderItemVO now = itemMapper.selectVoById(item.getId());
            if (oldBook && safe(now.getOldChosenCount()) >= safe(now.getUseOldQty())
                    && safe(now.getChosenCount()) < safe(now.getQuantity())) {
                throw new BizException(400, "《" + item.getTextbookTitle()
                        + "》旧书名额已满，请选择新书");
            }
            throw new BizException(400, "《" + item.getTextbookTitle()
                    + "》选书人数已满，请联系教务");
        }

        StudentTextbook record = new StudentTextbook();
        record.setOrderItemId(item.getId());
        record.setStudentId(student.getId());
        record.setBookType(dto.getBookType());
        studentTextbookMapper.insert(record);
        return record.getId();
    }

    @Transactional(rollbackFor = Exception.class)
    public void changeBookType(Long id, Integer bookType) {
        if (bookType == null || (bookType != BOOK_NEW && bookType != BOOK_OLD)) {
            throw new BizException(400, "书籍类型只能是新书或旧书");
        }
        StudentTextbook record = requireOwnRecord(id);
        if (record.getPayStatus() != null && record.getPayStatus() == 1) {
            throw new BizException(400, "已缴费的记录不能改选");
        }
        if (bookType.equals(record.getBookType())) {
            return;
        }
        SysUser student = requireStudent();
        OrderItemVO item = requireOpenItem(record.getOrderItemId(), student);
        boolean toOld = bookType == BOOK_OLD;
        if (toOld && itemMapper.tryChangeToOld(item.getId()) == 0) {
            throw new BizException(400, "《" + item.getTextbookTitle()
                    + "》旧书名额已满，请选择新书");
        }
        if (studentTextbookMapper.updateBookType(id, bookType) == 0) {
            if (toOld) {
                itemMapper.releaseOld(item.getId());
            }
            throw new BizException(400, "改选失败，记录状态已变化，请刷新后重试");
        }
        if (!toOld) {
            itemMapper.releaseOld(item.getId());
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void cancel(Long id) {
        StudentTextbook record = requireOwnRecord(id);
        if (record.getPayStatus() != null && record.getPayStatus() == 1) {
            throw new BizException(400, "已缴费的记录不能取消");
        }
        SysUser student = requireStudent();
        requireOpenItem(record.getOrderItemId(), student);
        if (studentTextbookMapper.deleteUnpaid(id) == 0) {
            throw new BizException(400, "取消失败，记录状态已变化，请刷新后重试");
        }
        boolean oldBook = record.getBookType() != null && record.getBookType() == BOOK_OLD;
        itemMapper.releaseChoose(record.getOrderItemId(), oldBook ? 1 : 0);
    }

    @Transactional(rollbackFor = Exception.class)
    public void pay(Long id) {
        StudentTextbook record = requireOwnRecord(id);
        if (record.getPayStatus() != null && record.getPayStatus() == 1) {
            throw new BizException(400, "该记录已缴费");
        }
        SysUser student = requireStudent();
        OrderItemVO item = requireOpenItem(record.getOrderItemId(), student);

        BigDecimal amount = amountDue(item.getUnitPrice(),
                record.getBookType() != null && record.getBookType() == BOOK_OLD);
        if (studentTextbookMapper.pay(id, amount, LocalDateTime.now()) == 0) {
            throw new BizException(400, "缴费失败，记录状态已变化，请刷新后重试");
        }
    }

    // ------------------------------------------------------------------ 内部方法

    private SysUser requireStudent() {
        SysUser student = userMapper.selectById(UserContext.getUserId());
        if (student == null) {
            throw new BizException(401, "用户不存在或已被删除");
        }
        if (student.getClassId() == null) {
            throw new BizException(400, "当前账号未绑定班级，无法选书，请联系教务");
        }
        return student;
    }

    private StudentTextbook requireOwnRecord(Long id) {
        StudentTextbook record = studentTextbookMapper.selectById(id);
        if (record == null) {
            throw new BizException(404, "选书记录不存在");
        }
        if (!record.getStudentId().equals(UserContext.getUserId())) {
            throw new BizException(403, "只能操作自己的选书记录");
        }
        return record;
    }

    private OrderItemVO requireOpenItem(Long orderItemId, SysUser student) {
        OrderItemVO item = itemMapper.selectVoById(orderItemId);
        if (item == null) {
            throw new BizException(404, "征订明细不存在");
        }
        if (!student.getClassId().equals(item.getClassId())) {
            throw new BizException(403, "只能选择本班级的征订教材");
        }
        if (item.getBatchStatus() == null || item.getBatchStatus() != OrderBatchService.BATCH_OPEN) {
            throw new BizException(400, "该批次当前不在征订中，无法选书或缴费");
        }
        if (item.getDeadline() != null && item.getDeadline().isBefore(LocalDateTime.now())) {
            throw new BizException(400, "已过确认缴费截止时间，请联系教务");
        }
        return item;
    }

    private BigDecimal amountDue(BigDecimal unitPrice, boolean oldBook) {
        if (unitPrice == null) {
            throw new BizException(400, "教材单价缺失，请联系教务");
        }
        return oldBook
                ? unitPrice.multiply(OLD_BOOK_RATE).setScale(2, RoundingMode.HALF_UP)
                : unitPrice.setScale(2, RoundingMode.HALF_UP);
    }

    private int safe(Integer value) {
        return value == null ? 0 : value;
    }
}
