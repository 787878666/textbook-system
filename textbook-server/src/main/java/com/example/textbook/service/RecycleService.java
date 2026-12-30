package com.example.textbook.service;

import com.example.textbook.auth.UserContext;
import com.example.textbook.common.BizException;
import com.example.textbook.common.PageResult;
import com.example.textbook.dto.RecycleDTO.*;
import com.example.textbook.entity.*;
import com.example.textbook.mapper.RecycleMapper;
import com.example.textbook.mapper.TextbookMapper;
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
        return create(form, false);
    }

    // 书架服务已锁定用户和实物，在同一事务内回填单号。普通请求不能传入此标记。
    Long createForCopy(Long textbookId) {
        return create(new Apply(null, List.of(new Line(textbookId, BigDecimal.ONE))), true);
    }

    private Long create(Apply form, boolean fromShelf) {
        Long studentId = owner();
        if (studentId == null) studentId = form.studentId();
        if (studentId == null) throw new BizException("请选择交书学生");
        RecycleOrder order = new RecycleOrder();
        order.setStudentId(studentId);
        order.setCreatorId(UserContext.getUserId());
        order.setOrderNo("HS" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"))
                + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT));
        saveLines(order, form.items(), fromShelf);
        return order.getId();
    }

    @Transactional(rollbackFor = Exception.class)
    public RecycleOrder edit(Long id, Apply form) {
        RecycleOrder order = editable(id);
        // 先锁订单再锁学生；明细用当前读，避免重算时读到过期的原报价。
        SysUser student = lockStudent(order.getStudentId());
        if (orders.linkedCopy(id) != null) {
            throw new BizException("书架申请已绑定单册，请撤销后重新选择");
        }
        Map<Long, RecycleItem> existing = new LinkedHashMap<>();
        for (RecycleItem item : orders.lockItems(id)) {
            existing.put(item.getTextbookId(), item);
        }

        Map<Long, Integer> requested = new LinkedHashMap<>();
        for (Line line : form.items()) {
            int quantity = line.quantity().intValueExact();
            if (requested.put(line.textbookId(), quantity) != null) {
                throw new BizException("同一种教材请合并数量后提交");
            }
        }

        // 新增教材按编号顺序锁定并读取当前价格和版次；已有明细完全不查当前书目。
        List<Long> newIds = new ArrayList<>();
        for (Long textbookId : requested.keySet()) {
            if (!existing.containsKey(textbookId)) newIds.add(textbookId);
        }
        newIds.sort(Long::compareTo);
        Map<Long, Textbook> currentBooks = new HashMap<>();
        for (Long textbookId : newIds) {
            requireUntracked(student.getId(), textbookId);
            Textbook book = books.lock(textbookId);
            if (book == null) throw new BizException("教材不存在，请重新选择");
            // newIds 已排除本单所有原明细，命中只能是另一个待验收单。
            String pending = orders.pendingNo(student.getId(), book.getId());
            if (pending != null) {
                throw new BizException("《" + book.getTitle() + "》已有待验收申请 " + pending + "，请修改原申请");
            }
            currentBooks.put(textbookId, book);
        }

        List<RecycleItem> replacements = new ArrayList<>();
        BigDecimal estimate = BigDecimal.ZERO;
        for (Map.Entry<Long, Integer> entry : requested.entrySet()) {
            RecycleItem original = existing.get(entry.getKey());
            RecycleItem item = original == null
                    ? RecycleItem.from(currentBooks.get(entry.getKey()), entry.getValue())
                    : preservedLine(original, entry.getValue());
            estimate = estimate.add(item.getRecyclePrice().multiply(BigDecimal.valueOf(item.getQuantity())));
            replacements.add(item);
        }

        // 全部校验通过后才落库。每次修改都重建明细以作废旧验收单，已有教材沿用原快照，不读取当前书目。
        if (orders.deletePendingItems(id) != existing.size()) {
            throw new BizException("修改申请明细失败，请刷新重试");
        }
        for (RecycleItem item : replacements) {
            if (orders.insertItem(order, item) != 1) throw new BizException("保存申请教材失败，请重试");
        }
        if (orders.updateEstimate(id, estimate) != 1) {
            throw new BizException("回收单状态已变化，请刷新重试");
        }
        return detail(id);
    }

    private RecycleItem preservedLine(RecycleItem original, int quantity) {
        RecycleItem item = new RecycleItem();
        item.setTextbookId(original.getTextbookId());
        item.setIsbn(original.getIsbn());
        item.setTitle(original.getTitle());
        item.setEdition(original.getEdition());
        item.setRecyclePrice(original.getRecyclePrice());
        item.setQuantity(quantity);
        return item;
    }

    SysUser lockStudent(Long studentId) {
        // 学生自助和教务代办锁定同一学生，数据库唯一索引再兜底。
        SysUser student = orders.lockStudent(studentId);
        if (student == null || !"STUDENT".equals(student.getRole()) || student.getStatus() != 1) {
            throw new BizException("请选择有效的学生账号");
        }
        return student;
    }

    private void requireUntracked(Long studentId, Long textbookId) {
        if (orders.hasPersonalCopy(studentId, textbookId)) {
            throw new BizException("此教材已在个人书架登记，请由学生从书架选择具体册次申请回收");
        }
    }

    private void saveLines(RecycleOrder order, List<Line> lines, boolean fromShelf) {
        SysUser student = lockStudent(order.getStudentId());
        Set<Long> seen = new HashSet<>();
        List<RecycleItem> items = new ArrayList<>();
        BigDecimal estimate = BigDecimal.ZERO;
        for (Line line : lines) {
            if (!seen.add(line.textbookId())) throw new BizException("同一种教材请合并数量后提交");
            if (!fromShelf) requireUntracked(student.getId(), line.textbookId());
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
