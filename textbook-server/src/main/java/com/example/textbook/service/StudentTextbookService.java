package com.example.textbook.service;

import com.example.textbook.auth.UserContext;
import com.example.textbook.common.BizException;
import com.example.textbook.dto.StudentOrderDTO;
import com.example.textbook.entity.OrderItem;
import com.example.textbook.entity.StudentTextbook;
import com.example.textbook.entity.SysUser;
import com.example.textbook.mapper.OrderFulfillmentMapper;
import com.example.textbook.mapper.OrderItemMapper;
import com.example.textbook.mapper.Phase2CoreMapper;
import com.example.textbook.mapper.StudentTextbookMapper;
import com.example.textbook.mapper.SysUserMapper;
import com.example.textbook.vo.OrderItemVO;
import com.example.textbook.vo.StudentPendingVO;
import com.example.textbook.vo.StudentTextbookVO;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 学生端：选新书 / 选旧书、改选、取消、缴费。
 * <p>
 * 规则：
 * 1. 只有启用且已绑定班级的学生可写；批次须为征订中且截止时间严格晚于服务器当前时间；
 * 2. 同一明细的写操作先锁 order_item，再锁 student_textbook，并在 READ_COMMITTED 下重新读取名额；
 * 3. 总人数不超过 quantity，旧书不超过 use_old_qty，新书不超过 use_stock_qty + purchase_qty；
 * 4. 金额只按服务端单价快照计算：新书全价，旧书 50%，均 HALF_UP 保留两位。
 */
@Service
@RequiredArgsConstructor
public class StudentTextbookService {

    public static final int BOOK_NEW = 1;
    public static final int BOOK_OLD = 2;

    private static final String ROLE_STUDENT = "STUDENT";
    private static final BigDecimal OLD_BOOK_RATE = new BigDecimal("0.5");

    private final StudentTextbookMapper studentTextbookMapper;
    private final OrderItemMapper itemMapper;
    private final SysUserMapper userMapper;
    private final OrderFulfillmentMapper fulfillmentMapper;
    private final Phase2CoreMapper phase2Core;
    private final Phase2ReservationService reservations;

    /** 我的选书 / 缴费 / 领书记录（历史在截止或关闭后仍可只读查询）。 */
    public List<StudentTextbookVO> myOrders() {
        SysUser student = requireReadableStudent();
        LocalDateTime now = LocalDateTime.now();
        List<StudentTextbookVO> orders = studentTextbookMapper.selectVoByStudentId(student.getId());
        for (StudentTextbookVO vo : orders) {
            enrichStudentOrder(vo, student, now);
        }
        return orders;
    }

    /** 我所在班级当前可选择的征订明细（由摘要接口提供同一份已补全列表）。 */
    public List<OrderItemVO> pendingItems() {
        return pendingSummary().getItems();
    }

    /** 当前可选明细及页面状态：AVAILABLE / ALL_CHOSEN / NO_BOOKS / READ_ONLY_EXPIRED。 */
    public StudentPendingVO pendingSummary() {
        SysUser student = requireOrderingStudent();
        LocalDateTime now = LocalDateTime.now();
        List<OrderItemVO> items = itemMapper.selectActiveItemsByClassId(student.getClassId(), now);
        for (OrderItemVO item : items) {
            enrichItem(item);
        }

        StudentPendingVO summary = new StudentPendingVO();
        summary.setItems(items);
        if (!items.isEmpty()) {
            Set<Long> chosenIds = new HashSet<>(
                    studentTextbookMapper.selectOrderItemIdsByStudent(student.getId()));
            boolean allChosen = items.stream().allMatch(item -> chosenIds.contains(item.getId()));
            if (allChosen) {
                summary.setState(StudentPendingVO.ALL_CHOSEN);
                summary.setMessage("本班当前可选教材均已选择，可查看或修改我的选书");
            } else {
                summary.setState(StudentPendingVO.AVAILABLE);
                summary.setMessage("请选择需要的教材");
            }
        } else if (itemMapper.countHistoricalItemsByClassId(student.getClassId(), now) > 0) {
            summary.setState(StudentPendingVO.READ_ONLY_EXPIRED);
            summary.setMessage("征订已截止或已关闭，仅可查看历史选书记录");
        } else {
            summary.setState(StudentPendingVO.NO_BOOKS);
            summary.setMessage("当前没有可选择的教材");
        }
        return summary;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public Long choose(StudentOrderDTO dto) {
        if (dto == null || dto.getOrderItemId() == null) {
            throw new BizException(400, "请选择征订明细");
        }
        validateBookType(dto.getBookType());
        SysUser student = requireOrderingStudent();
        OrderItemVO item = lockAndRequireOpenItem(dto.getOrderItemId());
        if (studentTextbookMapper.selectByItemAndStudent(item.getId(), student.getId()) != null) {
            throw new BizException(400, "您已选过这本教材，可在列表中改选或取消");
        }
        boolean phase2 = phase2(item);
        if (phase2) {
            if (phase2Core.selectSelfSupply(item.getId(), student.getId()) != null) {
                throw new BizException(400, "您已登记自备这本教材，如需选购请先撤回自备");
            }
        } else {
            validateQuota(item, null, dto.getBookType());
        }

        StudentTextbook record = new StudentTextbook();
        record.setOrderItemId(item.getId());
        record.setStudentId(student.getId());
        record.setBookType(dto.getBookType());
        try {
            studentTextbookMapper.insert(record);
        } catch (DuplicateKeyException e) {
            throw new BizException(400, "您已选过这本教材，可在列表中改选或取消");
        }
        if (phase2) {
            java.util.Map<String, Object> waiting = phase2Core.selectWaitlist(item.getId(), student.getId());
            if (waiting != null && "WAITING".equals(waiting.get("status"))) {
                phase2Core.updateWaitlist(((Number) waiting.get("id")).longValue(), "WAITING", "CANCELLED", null);
            }
            if (dto.getBookType() == BOOK_OLD) {
                reservations.holdOldForRecord(item.getBatchId(), item.getId(), record.getId(),
                        item.getTextbookId(), item.getDeadline());
            }
        }
        return record.getId();
    }

    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public void changeBookType(Long id, Integer bookType) {
        validateBookType(bookType);
        SysUser student = requireOrderingStudent();
        StudentTextbook snapshot = requireOwnRecordSnapshot(id, student);
        OrderItemVO item = lockAndRequireOpenItem(snapshot.getOrderItemId());
        StudentTextbook record = lockOwnRecord(id, student);
        if (safe(record.getPayStatus()) == 1) {
            throw new BizException(400, "已缴费的记录不能改选");
        }
        if (safe(record.getReceiveStatus()) == 1) {
            throw new BizException(400, "已领取的记录不能改选");
        }
        if (bookType.equals(record.getBookType())) {
            return;
        }
        if (phase2(item)) {
            int oldType = record.getBookType() == null ? 0 : record.getBookType();
            if (oldType == BOOK_OLD && bookType == BOOK_NEW) {
                reservations.releaseForRecord(id, "CANCELLED");
            } else if (oldType == BOOK_NEW && bookType == BOOK_OLD) {
                reservations.holdOldForRecord(item.getBatchId(), item.getId(), id,
                        item.getTextbookId(), item.getDeadline());
            }
            if (studentTextbookMapper.updateBookType(id, bookType) == 0) {
                throw new BizException(400, "改选失败，记录状态已变化，请刷新后重试");
            }
            return;
        }
        validateQuota(item, record.getBookType(), bookType);

        if (studentTextbookMapper.updateBookType(id, bookType) == 0) {
            throw new BizException(400, "改选失败，记录状态已变化，请刷新后重试");
        }
    }

    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public void cancel(Long id) {
        SysUser student = requireOrderingStudent();
        StudentTextbook snapshot = requireOwnRecordSnapshot(id, student);
        OrderItemVO item = lockAndRequireOpenItem(snapshot.getOrderItemId());
        StudentTextbook record = lockOwnRecord(id, student);
        if (safe(record.getPayStatus()) == 1) {
            throw new BizException(400, "已缴费的记录不能取消");
        }
        if (safe(record.getReceiveStatus()) == 1) {
            throw new BizException(400, "已领取的记录不能取消");
        }
        if (phase2(item)) {
            reservations.releaseForRecord(id, "CANCELLED");
        }
        if (studentTextbookMapper.deleteUnpaid(id) == 0) {
            throw new BizException(400, "取消失败，记录状态已变化，请刷新后重试");
        }
    }

    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public void pay(Long id) {
        pay(id, null);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public void pay(Long id, StudentOrderDTO.PaymentQuote quote) {
        SysUser student = requireOrderingStudent();
        StudentTextbook snapshot = requireOwnRecordSnapshot(id, student);
        OrderItemVO item = lockAndRequireOpenItem(snapshot.getOrderItemId());
        StudentTextbook record = lockOwnRecord(id, student);
        if (safe(record.getPayStatus()) == 1) {
            throw new BizException(400, "该记录已缴费");
        }
        if (safe(record.getReceiveStatus()) == 1) {
            throw new BizException(400, "该记录已领取，无法缴费");
        }

        boolean oldBook = record.getBookType() != null && record.getBookType() == BOOK_OLD;
        BigDecimal amount = amountDue(item.getUnitPrice(), oldBook);
        if (quote != null && !quote.matches(record.getBookType(), amount)) {
            throw new BizException(400, "选书类型或金额已变化，请刷新后重新确认缴费");
        }
        if (phase2(item) && oldBook) {
            reservations.confirmOldHoldOnPay(id);
        }
        if (studentTextbookMapper.pay(id, amount, LocalDateTime.now()) == 0) {
            throw new BizException(400, "缴费失败，记录状态已变化，请刷新后重试");
        }
    }

    // ------------------------------------------------------------------ 身份与状态

    private SysUser requireOrderingStudent() {
        SysUser student = requireCurrentUser();
        if (!ROLE_STUDENT.equals(student.getRole())) {
            throw new BizException(403, "仅学生账号可进行选书、改选、取消或缴费");
        }
        if (student.getStatus() == null || student.getStatus() != 1) {
            throw new BizException(403, "账号已被禁用");
        }
        if (student.getClassId() == null) {
            throw new BizException(400, "当前账号未绑定班级，无法选书，请联系教务");
        }
        return student;
    }

    private SysUser requireReadableStudent() {
        SysUser student = requireCurrentUser();
        if (!ROLE_STUDENT.equals(student.getRole())) {
            throw new BizException(403, "仅学生账号可查看选书记录");
        }
        return student;
    }

    private SysUser requireCurrentUser() {
        SysUser user = userMapper.selectById(UserContext.getUserId());
        if (user == null) {
            throw new BizException(401, "用户不存在或已被删除");
        }
        return user;
    }

    private StudentTextbook requireOwnRecordSnapshot(Long id, SysUser student) {
        StudentTextbook record = id == null ? null : studentTextbookMapper.selectById(id);
        if (record == null) {
            throw new BizException(404, "选书记录不存在");
        }
        if (!record.getStudentId().equals(student.getId())) {
            throw new BizException(403, "只能操作自己的选书记录");
        }
        return record;
    }

    private StudentTextbook lockOwnRecord(Long id, SysUser student) {
        StudentTextbook record = studentTextbookMapper.selectByIdForUpdate(id);
        if (record == null) {
            throw new BizException(404, "选书记录不存在");
        }
        if (!record.getStudentId().equals(student.getId())) {
            throw new BizException(403, "只能操作自己的选书记录");
        }
        return record;
    }

    /**
     * 锁 order_item 后重新读取当前用户与明细：READ_COMMITTED 下不沿用等待前的快照。
     */
    private OrderItemVO lockAndRequireOpenItem(Long orderItemId) {
        OrderItem seed = orderItemId == null ? null : itemMapper.selectById(orderItemId);
        if (seed == null) {
            throw new BizException(404, "征订明细不存在");
        }
        // 与到货、发放、完成采用同一 批次 → 明细 → 记录 顺序，截止提交后排队者必须重新读到 closed。
        fulfillmentMapper.lockBatchShared(seed.getBatchId());
        OrderItem locked = itemMapper.selectByIdForUpdate(orderItemId);
        if (locked == null) {
            throw new BizException(404, "征订明细不存在");
        }
        SysUser student = requireOrderingStudent();
        OrderItemVO item = itemMapper.selectVoById(orderItemId);
        if (item == null) {
            throw new BizException(404, "征订明细不存在");
        }
        if (phase2(item)) {
            if (item.getCourseId() == null
                    || phase2Core.countRosterActiveStudent(item.getCourseId(), student.getId()) == 0) {
                throw new BizException(403, "只能选择本人应确认名单内的课程教材");
            }
        } else if (!student.getClassId().equals(item.getClassId())) {
            throw new BizException(403, "只能选择本班级的征订教材");
        }
        if (item.getBatchStatus() == null || item.getBatchStatus() != OrderBatchService.BATCH_OPEN) {
            throw new BizException(400, "该批次当前不在征订中，无法选书或缴费");
        }
        if (item.getDeadline() == null || !item.getDeadline().isAfter(LocalDateTime.now())) {
            throw new BizException(400, "已过确认缴费截止时间，请联系教务");
        }
        return item;
    }

    private void validateBookType(Integer bookType) {
        if (bookType == null || (bookType != BOOK_NEW && bookType != BOOK_OLD)) {
            throw new BizException(400, "书籍类型只能是新书或旧书");
        }
    }

    // ------------------------------------------------------------------ 名额与金额

    /**
     * 按当前锁内统计校验名额；existingBookType 非空表示改选，记录原先占用的名额先归还再计算目标类型。
     */
    private void validateQuota(OrderItemVO item, Integer existingBookType, int targetBookType) {
        boolean existing = existingBookType != null;
        int oldBase = Math.max(safe(item.getOldChosenCount())
                - (existing && existingBookType == BOOK_OLD ? 1 : 0), 0);
        int newBase = Math.max(safe(item.getNewChosenCount())
                - (existing && existingBookType != BOOK_OLD ? 1 : 0), 0);
        int projectedOld = oldBase + (targetBookType == BOOK_OLD ? 1 : 0);
        int projectedNew = newBase + (targetBookType == BOOK_NEW ? 1 : 0);
        int projectedTotal = projectedOld + projectedNew;

        int quantity = safe(item.getQuantity());
        int oldQuota = safe(item.getUseOldQty());
        int newQuota = safe(item.getUseStockQty()) + safe(item.getPurchaseQty());
        String title = item.getTextbookTitle() == null ? "该教材" : "《" + item.getTextbookTitle() + "》";

        if (projectedTotal > quantity) {
            throw new BizException(400, title + "选书总名额已满，无法继续选择");
        }
        if (projectedOld > oldQuota) {
            throw new BizException(400, title + "旧书名额已满，请选择新书");
        }
        if (projectedNew > newQuota) {
            throw new BizException(400, title + "新书名额已满，请选择旧书");
        }
    }

    private void enrichItem(OrderItemVO vo) {
        vo.setNewPrice(newPrice(vo.getUnitPrice()));
        vo.setOldPrice(oldPrice(vo.getUnitPrice()));
        vo.setOldRemain(Math.max(safe(vo.getUseOldQty()) - safe(vo.getOldChosenCount()), 0));
        int newQuota = safe(vo.getUseStockQty()) + safe(vo.getPurchaseQty());
        vo.setNewRemain(Math.max(newQuota - safe(vo.getNewChosenCount()), 0));
    }

    private void enrichStudentOrder(StudentTextbookVO vo, SysUser student, LocalDateTime now) {
        vo.setNewPrice(newPrice(vo.getUnitPrice()));
        vo.setOldPrice(oldPrice(vo.getUnitPrice()));
        if (vo.getUnitPrice() != null) {
            boolean oldBook = vo.getBookType() != null && vo.getBookType() == BOOK_OLD;
            vo.setAmountDue(amountDue(vo.getUnitPrice(), oldBook));
        } else {
            vo.setAmountDue(null);
        }
        boolean actionable = safe(student.getStatus()) == 1
                && student.getClassId() != null
                && (phase2(vo) ? phase2Core.countRosterActiveStudent(vo.getCourseId(), student.getId()) > 0
                                : student.getClassId().equals(vo.getClassId()))
                && safe(vo.getPayStatus()) == 0
                && safe(vo.getReceiveStatus()) == 0
                && safe(vo.getAfterSaleStatus()) == 0
                && vo.getBatchStatus() != null
                && vo.getBatchStatus() == OrderBatchService.BATCH_OPEN
                && vo.getDeadline() != null
                && vo.getDeadline().isAfter(now);
        vo.setActionable(actionable);
        enrichPhase2Stage(vo);
    }

    private boolean phase2(OrderItemVO item) {
        return item != null && item.getFlowMode() != null && item.getFlowMode() == 1;
    }

    private boolean phase2(StudentTextbookVO vo) {
        return vo != null && vo.getFlowMode() != null && vo.getFlowMode() == 1;
    }

    private void enrichPhase2Stage(StudentTextbookVO vo) {
        if (!phase2(vo)) {
            if (safe(vo.getReceiveStatus()) == 1) {
                vo.setFulfillmentStage("RECEIVED");
                vo.setFulfillmentText("已领取");
            } else if (safe(vo.getPayStatus()) == 1) {
                vo.setFulfillmentStage("PAID_WAIT");
                vo.setFulfillmentText("已付款，等待发放");
            } else {
                vo.setFulfillmentStage("UNPAID");
                vo.setFulfillmentText("待付款");
            }
            return;
        }
        int afterSale = safe(vo.getAfterSaleStatus());
        if (afterSale == 2) {
            vo.setFulfillmentStage("REFUNDED");
            vo.setFulfillmentText("已模拟退款");
        } else if (afterSale == 1) {
            vo.setFulfillmentStage("REFUND_PENDING");
            vo.setFulfillmentText("模拟退款处理中");
        } else if (safe(vo.getReceiveStatus()) == 1) {
            vo.setFulfillmentStage("RECEIVED");
            vo.setFulfillmentText("已领取");
        } else if (safe(vo.getPayStatus()) == 0) {
            java.util.Map<String, Object> waiting = phase2Core.selectWaitlistByRecord(vo.getId());
            if (waiting != null && "OFFERED".equals(waiting.get("status"))) {
                LocalDateTime expiry = phase2Core.selectHoldExpiry(vo.getId());
                vo.setFulfillmentStage("WAIT_PAYMENT");
                vo.setFulfillmentText(expiry == null ? "候补名额待付款"
                        : "候补名额已保留至 " + expiry.toString().replace('T', ' ') + "，请及时付款");
            } else {
                vo.setFulfillmentStage("WAIT_PAYMENT");
                vo.setFulfillmentText("待确认付款");
            }
        } else {
            String stage = safe(vo.getBatchStatus()) == OrderBatchService.BATCH_OPEN ? "WAIT_SETTLEMENT"
                    : reservations.pickupStage(vo.getOrderItemId(), vo.getId(), safe(vo.getBookType()));
            vo.setFulfillmentStage(stage);
            vo.setFulfillmentText(switch (stage) {
                case "WAIT_SETTLEMENT" -> "已付款，等待征订截止结算";
                case "READY_FOR_PICKUP" -> "已备书，可按预约领取";
                case "PARTIAL" -> "部分到货，请等教务确认可领名单";
                default -> "已付款，等待备书";
            });
        }
    }

    private BigDecimal newPrice(BigDecimal unitPrice) {
        return unitPrice == null ? null : unitPrice.setScale(2, RoundingMode.HALF_UP);
    }

    private BigDecimal oldPrice(BigDecimal unitPrice) {
        return unitPrice == null
                ? null
                : unitPrice.multiply(OLD_BOOK_RATE).setScale(2, RoundingMode.HALF_UP);
    }

    private BigDecimal amountDue(BigDecimal unitPrice, boolean oldBook) {
        if (unitPrice == null) {
            throw new BizException(400, "教材单价缺失，请联系教务");
        }
        return oldBook ? oldPrice(unitPrice) : newPrice(unitPrice);
    }

    private int safe(Integer value) {
        return value == null ? 0 : value;
    }
}
