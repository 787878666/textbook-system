package com.example.textbook.service;

import com.example.textbook.auth.UserContext;
import com.example.textbook.common.BizException;
import com.example.textbook.dto.Phase2SupplementRequests;
import com.example.textbook.entity.SupplementOrder;
import com.example.textbook.mapper.Phase2CoreMapper;
import com.example.textbook.mapper.SysUserMapper;
import com.example.textbook.entity.SysUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 独立增补：迟到漏选只新增 supplement_order，不动原 order_item、原付款和已发采购单。
 */
@Service
@RequiredArgsConstructor
public class Phase2SupplementService {

    private final Phase2CoreMapper core;
    private final Phase2ReservationService reservations;
    private final SysUserMapper userMapper;

    private Long lng(Object v) {
        return v == null ? null : (v instanceof Number n ? n.longValue() : Long.parseLong(v.toString()));
    }

    private String text(Object v) {
        return v == null ? null : v.toString();
    }

    private BigDecimal money(BigDecimal v) {
        return v == null ? null : v.setScale(2, RoundingMode.HALF_UP);
    }

    public List<SupplementOrder> mySupplements() {
        return core.selectSupplementsByStudent(UserContext.getUserId());
    }

    public List<SupplementOrder> adminList(String status) {
        return core.selectSupplementsForAdmin(status == null || status.isBlank() ? null : status.trim());
    }

    public record BookOption(Long selectionId, Long courseId, Long orderItemId, Long batchId,
                             Long textbookId, String isbn, String title, String edition,
                             BigDecimal newPrice, BigDecimal oldPrice) {}

    public List<BookOption> options(Long caseId) {
        Map<String, Object> c = core.selectCaseForSupplement(caseId);
        if (c == null) throw new BizException(404, "需求单不存在");
        return optionsFor(c);
    }

    // 明细工单使用原单价和教材。只有课程信息时展示全部有效申报，不按申报时间猜测教材。
    private List<BookOption> optionsFor(Map<String, Object> c) {
        Long itemId = lng(c.get("orderItemId"));
        if (itemId != null) {
            Map<String, Object> item = core.selectItemDetail(itemId);
            if (item == null) throw new BizException(400, "需求关联的征订明细不存在");
            return List.of(option(item, item));
        }
        Long pinned = "SELECTION".equals(c.get("contextType")) ? lng(c.get("contextId")) : null;
        return core.selectCourseSupplementOptions(lng(c.get("courseId"))).stream()
                .filter(row -> pinned == null || pinned.equals(lng(row.get("selectionId"))))
                .map(row -> option(row, core.selectLatestItemBySelection(lng(row.get("selectionId")))))
                .toList();
    }

    private BookOption option(Map<String, Object> book, Map<String, Object> item) {
        BigDecimal price = (BigDecimal) (item == null ? null : item.get("unitPrice"));
        if (price == null) price = (BigDecimal) book.get("listPrice");
        if (price == null || price.signum() <= 0) throw new BizException(400, "请先核对教材价格");
        return new BookOption(lng(book.get("selectionId")), lng(book.get("courseId")),
                item == null ? null : lng(item.get("orderItemId")), item == null ? null : lng(item.get("batchId")),
                lng(book.get("textbookId")), text(book.get("isbn")), text(book.get("title")), text(book.get("edition")),
                money(price), money(price.multiply(new BigDecimal("0.5"))));
    }

    /** 教务受理漏选/缺书时创建独立增补单，并告知学生跟踪。 */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public Map<String, Object> createFromCase(Long caseId, Phase2SupplementRequests.Create req) {
        if (req == null || req.getBookType() == null || (req.getBookType() != 1 && req.getBookType() != 2)) {
            throw new BizException(400, "请选择增补新书或旧书");
        }
        if (req.getDeadline() == null || !req.getDeadline().isAfter(LocalDateTime.now())) {
            throw new BizException(400, "增补确认截止时间必须晚于当前时间");
        }
        if (core.lockSupplementCase(caseId) == null) throw new BizException(404, "需求单不存在");
        Map<String, Object> c = core.selectCaseForSupplement(caseId);
        if (!"MISSED_SELECTION".equals(c.get("category")) && !"MISSING_BOOK".equals(c.get("category"))) {
            throw new BizException(400, "仅漏选或缺书需求可以创建增补单");
        }
        if (req.getRemark() != null && req.getRemark().trim().length() > 255) {
            throw new BizException(400, "增补说明最多 255 字");
        }
        String oldStatus = text(c.get("status"));
        if ("CLOSED".equals(oldStatus)) throw new BizException(400, "已关闭的需求单需学生再次反馈后再处理");
        if (core.countOpenSupplementByCase(caseId) > 0) {
            throw new BizException(400, "该需求单已有进行中的增补单，请先跟踪处理");
        }
        Long studentId = lng(c.get("studentId"));
        List<BookOption> options = optionsFor(c);
        if (options.isEmpty()) throw new BizException(400, "请先为课程指定有效教材，再创建增补单");
        if (options.size() > 1 && req.getSelectionId() == null) {
            throw new BizException(400, "这门课有多本教材，请明确选择增补的教材和版次");
        }
        BookOption selected = options.stream()
                .filter(o -> req.getSelectionId() == null || o.selectionId().equals(req.getSelectionId()))
                .findFirst().orElseThrow(() -> new BizException(400, "教材不属于当前需求，请重新核对"));
        String title = selected.title();
        BigDecimal unitPrice = req.getBookType() == 2 ? selected.oldPrice() : selected.newPrice();
        if (req.getExpectedPrice() != null && unitPrice.compareTo(req.getExpectedPrice()) != 0) {
            throw new BizException(400, "教材价格已变化，请重新打开增补单核对");
        }
        LocalDateTime deadline = req.getDeadline();
        SupplementOrder so = new SupplementOrder();
        so.setSupplementNo("SUP" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSS"))
                + String.format("%02d", ThreadLocalRandom.current().nextInt(100)));
        so.setCaseId(caseId);
        so.setStudentId(studentId);
        so.setSelectionId(selected.selectionId());
        so.setBatchId(selected.batchId());
        so.setOrderItemId(selected.orderItemId());
        so.setTextbookId(selected.textbookId());
        so.setIsbn(selected.isbn());
        so.setTitle(title);
        so.setEdition(selected.edition());
        so.setCourseId(selected.courseId());
        so.setBookType(req.getBookType());
        so.setUnitPrice(unitPrice);
        so.setPayAmount(unitPrice);
        so.setStatus("PENDING_PAYMENT");
        so.setExpiresAt(deadline);
        so.setRemark(req.getRemark() == null ? null : req.getRemark().trim());
        so.setCreatedBy(UserContext.getUserId());
        core.insertSupplement(so);
        if (req.getBookType() == 2) reservations.holdOldForSupplement(so);

        String resolution = "已创建独立增补单 " + so.getSupplementNo() + "，请学生在 "
                + deadline.toString().replace('T', ' ') + " 前确认并模拟缴费；原批次与采购单不变。";
        if (core.resolveCaseBySupplement(caseId, resolution, UserContext.getUserId()) == 1) {
            core.insertSupplementCaseEvent(caseId, UserContext.getUserId(), oldStatus,
                    "已生成增补单 " + so.getSupplementNo() + "，应付 " + unitPrice + " 元，截止 " + deadline);
        }
        core.insertNotification(studentId, "教务已生成独立增补单",
                "《" + title + "》增补单 " + so.getSupplementNo() + " 已生成，请在截止前到购书清单完成模拟缴费；不会修改原采购单。",
                "SUPPLEMENT", so.getId(), "/student/textbooks");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", so.getId());
        out.put("supplementNo", so.getSupplementNo());
        out.put("unitPrice", unitPrice);
        out.put("payAmount", unitPrice);
        out.put("expiresAt", deadline);
        out.put("status", "PENDING_PAYMENT");
        return out;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public Map<String, Object> pay(Long id) {
        Long userId = UserContext.getUserId();
        SysUser user = userMapper.selectById(userId);
        if (user == null || !"STUDENT".equals(user.getRole())) throw new BizException(403, "仅学生本人可支付增补单");
        SupplementOrder so = core.lockSupplement(id);
        if (so == null) throw new BizException(404, "增补单不存在");
        if (!userId.equals(so.getStudentId())) throw new BizException(403, "只能支付本人的增补单");
        if (so.getPayStatus() != null && so.getPayStatus() == 1) throw new BizException(400, "该增补单已缴费");
        if (!"PENDING_PAYMENT".equals(so.getStatus())) throw new BizException(400, "该增补单当前不可缴费");
        LocalDateTime now = LocalDateTime.now();
        if (so.getExpiresAt() == null || !so.getExpiresAt().isAfter(now)) {
            throw new BizException(400, "增补单确认时间已过，请联系教务重新处理");
        }
        if (core.markSupplementPaid(id, now) != 1) throw new BizException(400, "增补单状态已变化，请刷新后重试");
        so.setPayStatus(1);
        so.setPayTime(now);
        so.setStatus("PAID");
        reservations.allocateSupplementAfterPay(so);
        SupplementOrder updated = core.selectSupplement(id);
        boolean ready = "READY".equals(updated.getStatus());
        core.insertNotification(userId, "增补单已确认并模拟缴费",
                ready ? "《" + so.getTitle() + "》已有库存，请按教务通知领取。"
                        : "《" + so.getTitle() + "》已登记为独立增补采购，到货后会通知领取；原订单不变。",
                "SUPPLEMENT", id, "/student/textbooks");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", id);
        out.put("status", updated.getStatus());
        out.put("stockSource", updated.getStockSource());
        out.put("payAmount", updated.getPayAmount());
        out.put("ready", ready);
        return out;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public void cancel(Long id) {
        Long userId = UserContext.getUserId();
        SupplementOrder so = core.lockSupplement(id);
        if (so == null) throw new BizException(404, "增补单不存在");
        if (!userId.equals(so.getStudentId())) throw new BizException(403, "只能操作本人的增补单");
        if (so.getPayStatus() != null && so.getPayStatus() == 1) throw new BizException(400, "已缴费增补单不能直接取消，请提交需求单");
        if (!"PENDING_PAYMENT".equals(so.getStatus())) throw new BizException(400, "增补单当前状态不可取消");
        if (so.getBookType() != null && so.getBookType() == 2) {
            reservations.releaseSupplementHold(id, userId, "学生放弃增补旧书名额");
        }
        core.updateSupplementStatus(id, "CANCELLED", null);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public Map<String, Object> deliver(Long id) {
        Long operatorId = UserContext.getUserId();
        SupplementOrder so = core.lockSupplement(id);
        if (so == null) throw new BizException(404, "增补单不存在");
        if (!Integer.valueOf(1).equals(so.getPayStatus())) throw new BizException(400, "增补单尚未缴费，不能发放");
        if (!"READY".equals(so.getStatus())) throw new BizException(400, "增补单尚未备齐，不能发放");
        reservations.consumeForSupplementDelivery(so, operatorId);
        if (core.markSupplementDelivered(id, operatorId) != 1) throw new BizException(400, "增补单状态已变化，请刷新后重试");
        core.insertNotification(so.getStudentId(), "增补教材已领取",
                "《" + so.getTitle() + "》增补单 " + so.getSupplementNo() + " 已由教务登记领取。",
                "SUPPLEMENT", id, "/student/textbooks");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", true);
        out.put("id", id);
        out.put("status", "COMPLETED");
        return out;
    }
}
