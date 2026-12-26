package com.example.textbook.service;

import com.example.textbook.auth.UserContext;
import com.example.textbook.common.BizException;
import com.example.textbook.common.PageResult;
import com.example.textbook.dto.RecycleDTO.*;
import com.example.textbook.entity.*;
import com.example.textbook.mapper.RecycleMapper;
import com.example.textbook.mapper.TextbookMapper;
import com.example.textbook.vo.RecycleConflictVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

import static com.example.textbook.entity.RecycleOrder.*;

@Service
@RequiredArgsConstructor
public class RecycleService {
    private final RecycleMapper orders;
    private final TextbookMapper books;
    private final InventoryService inventory;

    // 查询范围由登录身份决定，学生不能通过传入别人的学号扩大范围。
    private Long owner() {
        return switch (UserContext.getRole()) {
            case "ADMIN" -> null;
            case "STUDENT" -> UserContext.getUserId();
            default -> throw new BizException(403, "无权访问回收单");
        };
    }

    public PageResult<RecycleOrder> page(String keyword, Integer status, int page, int size) {
        Long studentId = owner();
        String key = keyword == null ? "" : keyword.trim();
        int limit = Math.max(1, Math.min(size, 100));
        return new PageResult<>(orders.count(studentId, status, key),
                orders.page(studentId, status, key, (Math.max(1, page) - 1L) * limit, limit));
    }

    public RecycleMapper.Stats stats() { return orders.stats(owner()); }

    // 只读定位待验收冲突。学生固定查本人；教务必须明确所选学生，排除原单仅限可编辑的本单。
    @Transactional(readOnly = true)
    public List<RecycleConflictVO> pendingConflicts(Long studentId, List<Long> textbookIds, Long excludeOrderId) {
        Long target = owner();
        boolean admin = target == null;
        if (admin) {
            if (studentId == null) throw new BizException("请选择交书学生");
            target = studentId;
        }
        if (excludeOrderId != null) {
            RecycleOrder excluded = requireVisible(orders.detail(excludeOrderId));
            if (!Objects.equals(excluded.getStudentId(), target)) {
                throw new BizException("原单与所选学生不一致，请重新选择学生");
            }
            if (excluded.getStatus() != PENDING) throw new BizException("该回收单已处理，请刷新列表");
            if (admin && excluded.getCreatorId().equals(excluded.getStudentId())) {
                throw new BizException(403, "学生自主申请仅限本人修改或撤销");
            }
        }
        if (textbookIds == null || textbookIds.isEmpty()) return List.of();
        List<Long> ids = textbookIds.stream().filter(Objects::nonNull).filter(id -> id > 0).distinct().toList();
        if (ids.isEmpty()) return List.of();
        if (ids.size() > 100) throw new BizException("一次最多查询 100 种教材");
        return orders.pendingConflicts(target, ids, excludeOrderId);
    }

    @Transactional(readOnly = true)
    public RecycleOrder detail(Long id) {
        RecycleOrder order = requireVisible(orders.detail(id));
        order.setItems(orders.items(id));
        return order;
    }

    private RecycleOrder requireVisible(RecycleOrder order) {
        Long student = owner();
        if (order == null || (student != null && !student.equals(order.getStudentId()))) {
            throw new BizException(404, "回收单不存在");
        }
        return order;
    }

    private RecycleOrder pending(Long id) {
        RecycleOrder order = requireVisible(orders.lock(id));
        if (order.getStatus() != PENDING) throw new BizException("该回收单已处理，请刷新列表");
        return order;
    }

    @Transactional(rollbackFor = Exception.class)
    public Long create(Apply form) {
        Long studentId = owner();
        if (studentId == null) studentId = form.studentId();
        if (studentId == null) throw new BizException("请选择交书学生");
        RecycleOrder order = new RecycleOrder();
        order.setStudentId(studentId);
        order.setCreatorId(UserContext.getUserId());
        order.setOrderNo("HS" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"))
                + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT));
        saveLines(order, form.items());
        return order.getId();
    }

    @Transactional(rollbackFor = Exception.class)
    public void edit(Long id, Apply form) {
        RecycleOrder order = editable(id);
        // 只替换待验收明细。若新表单校验失败，事务会恢复原明细。
        orders.deletePendingItems(id);
        saveLines(order, form.items());
    }

    private void saveLines(RecycleOrder order, List<Line> lines) {
        // 学生自助和教务代办锁定同一学生，数据库唯一索引再兜底。
        SysUser student = orders.lockStudent(order.getStudentId());
        if (student == null || !"STUDENT".equals(student.getRole()) || student.getStatus() != 1) {
            throw new BizException("请选择有效的学生账号");
        }
        Set<Long> seen = new HashSet<>();
        List<RecycleItem> items = new ArrayList<>();
        BigDecimal estimate = BigDecimal.ZERO;
        for (Line line : lines) {
            if (!seen.add(line.textbookId())) throw new BizException("同一种教材请合并数量后提交");
            Textbook book = books.find(line.textbookId());
            if (book == null) throw new BizException("教材不存在，请重新选择");
            String existing = orders.pendingNo(student.getId(), book.getId());
            if (existing != null) {
                throw new BizException("《" + book.getTitle() + "》已有待验收申请 " + existing + "，请修改原申请");
            }
            RecycleItem item = RecycleItem.from(book, line.quantity().intValueExact());
            estimate = estimate.add(item.getRecyclePrice().multiply(BigDecimal.valueOf(item.getQuantity())));
            items.add(item);
        }
        if (order.getId() == null) {
            order.setEstimatedAmount(estimate);
            orders.insert(order);
        } else {
            orders.updateEstimate(order.getId(), estimate);
        }
        for (RecycleItem item : items) orders.insertItem(order, item);
    }

    private RecycleOrder editable(Long id) {
        RecycleOrder order = pending(id);
        if (owner() == null && order.getCreatorId().equals(order.getStudentId())) {
            throw new BizException(403, "学生自主申请仅限本人修改或撤销");
        }
        return order;
    }

    @Transactional(rollbackFor = Exception.class)
    public void withdraw(Long id) {
        editable(id);
        if (orders.withdraw(id) != 1) throw new BizException("撤销失败，请刷新重试");
        orders.release(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public void inspect(Long id, Inspection inspection) {
        RecycleOrder order = pending(id);
        List<RecycleItem> items = orders.items(id);
        Map<Long, Counts> counts = new HashMap<>();
        for (Counts row : inspection.items()) {
            if (counts.put(row.itemId(), row) != null) throw new BizException("验收明细重复");
        }
        if (items.isEmpty() || items.size() != counts.size()) throw new BizException("请核对所有教材明细");
        // 不同单据同时验收，按教材编号顺序锁库存，避免反向等待。
        items.sort(Comparator.comparing(RecycleItem::getTextbookId));
        BigDecimal amount = BigDecimal.ZERO;
        for (RecycleItem item : items) {
            Counts row = counts.get(item.getId());
            if (row == null) throw new BizException("申请已修改，请重新打开验收单");
            if (row.total() != item.getQuantity()) {
                throw new BizException("《" + item.getTitle() + "》验收数量不符，请先核对或修改申请");
            }
            if (row.accepted().signum() > 0) {
                Long resultId = record(order, item, 1, row.accepted().intValueExact());
                inventory.receiveUsed(item.getTextbookId(), row.accepted().intValueExact(), resultId, order.getOrderNo());
                amount = amount.add(item.getRecyclePrice().multiply(row.accepted()));
            }
            if (row.wrongEdition().signum() > 0) record(order, item, 2, row.wrongEdition().intValueExact());
            if (row.pirated().signum() > 0) record(order, item, 3, row.pirated().intValueExact());
            if (row.damaged().signum() > 0) record(order, item, 4, row.damaged().intValueExact());
        }
        int next = amount.signum() > 0 ? AWAITING_PAYMENT : REJECTED;
        if (orders.finish(id, next, amount, UserContext.getUserId()) != 1) {
            throw new BizException("验收状态已变化，请刷新重试");
        }
        orders.release(id);
    }

    private Long record(RecycleOrder order, RecycleItem item, int result, int quantity) {
        RecycleResult row = new RecycleResult();
        row.setRecycleItemId(item.getId());
        row.setStudentId(order.getStudentId());
        row.setTextbookId(item.getTextbookId());
        row.setRecyclePrice(item.getRecyclePrice());
        row.setQuantity(quantity);
        row.setCheckResult(result);
        row.setHandlerId(UserContext.getUserId());
        if (orders.recordResult(row) != 1 || row.getId() == null) throw new BizException("保存验收结果失败");
        return row.getId();
    }

    public void pay(Long id, String method) {
        if (orders.pay(id, method, UserContext.getUserId()) != 1) {
            throw new BizException("仅待付款回收单可确认一次付款，请刷新列表");
        }
    }
}
