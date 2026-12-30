package com.example.textbook.service;

import com.example.textbook.auth.UserContext;
import com.example.textbook.common.BizException;
import com.example.textbook.dto.Phase2ProcurementRequests;
import com.example.textbook.entity.*;
import com.example.textbook.mapper.OrderFulfillmentMapper;
import com.example.textbook.mapper.Phase2CoreMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 教务采购与 D 分次签收共用服务：下单只冻结来源，收货只入合格品，取消余量必须留有去向。
 */
@Service
@RequiredArgsConstructor
public class Phase2ProcurementService {

    private final Phase2CoreMapper core;
    private final Phase2ReservationService reservations;
    private final OrderFulfillmentMapper fulfillment;

    private static final Map<String, String> STATUS_NAMES = Map.ofEntries(
            Map.entry("PLACED", "已下单"), Map.entry("PARTIAL", "部分到货"),
            Map.entry("RECEIVED", "已到齐"), Map.entry("CLOSED", "已关闭"),
            Map.entry("ORDERED", "采购中"), Map.entry("READY", "已备齐"),
            Map.entry("TO_PURCHASE", "待采购"), Map.entry("REFUNDED", "已模拟退款"));

    private String trim(String s) {
        if (s == null) return null;
        String v = s.trim();
        return v.isEmpty() ? null : v;
    }

    private int safe(Integer v) {
        return v == null ? 0 : v;
    }

    private Long lng(Object v) {
        return v == null ? null : (v instanceof Number n ? n.longValue() : Long.parseLong(v.toString()));
    }

    private int integer(Object v) {
        return v == null ? 0 : (v instanceof Number n ? n.intValue() : Integer.parseInt(v.toString()));
    }

    private String text(Object v) {
        return v == null ? null : v.toString();
    }

    private long pendingForSettlement(DemandSettlement s) {
        long activeOrdered = core.sumActiveOrderedBySettlement(s.getId());
        return Math.max(safe(s.getPurchaseNewQty()) - safe(s.getCancelledPurchaseQty()) - activeOrdered, 0);
    }

    private boolean supplementPending(SupplementOrder s) {
        return Integer.valueOf(1).equals(s.getPayStatus()) && "TO_PURCHASE".equals(s.getStatus())
                && core.countOpenSourcesBySupplement(s.getId()) == 0;
    }

    public Map<String, Object> summary() {
        List<Map<String, Object>> demands = new ArrayList<>();
        for (DemandSettlement s : core.selectAllSettlements()) {
            long pending = pendingForSettlement(s);
            if (pending <= 0) continue;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("latestUseDate", s.getLatestUseDate());
            m.put("key", "SETTLEMENT:" + s.getId());
            m.put("sourceType", "SETTLEMENT");
            m.put("sourceId", s.getId());
            m.put("settlementId", s.getId());
            m.put("batchId", s.getBatchId());
            m.put("courseName", "");
            m.put("className", s.getClassName());
            m.put("itemTitle", s.getTitle());
            m.put("textbookId", s.getTextbookId());
            m.put("isbn", s.getIsbn());
            m.put("edition", s.getEdition());
            m.put("latestUseDate", s.getLatestUseDate());
            m.put("pendingQty", pending);
            demands.add(m);
        }
        for (SupplementOrder s : core.selectSupplementsForAdmin(null)) {
            if (!supplementPending(s)) continue;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("key", "SUPPLEMENT:" + s.getId());
            m.put("sourceType", "SUPPLEMENT");
            m.put("sourceId", s.getId());
            m.put("supplementOrderId", s.getId());
            m.put("batchId", s.getBatchId());
            m.put("courseName", s.getCourseName());
            m.put("className", "独立增补");
            m.put("itemTitle", s.getTitle());
            m.put("textbookId", s.getTextbookId());
            m.put("isbn", s.getIsbn());
            m.put("edition", s.getEdition());
            m.put("latestUseDate", null);
            m.put("pendingQty", 1);
            demands.add(m);
        }
        List<Map<String, Object>> orders = core.selectPurchaseOrders(null, null);
        Map<String, Object> out = new LinkedHashMap<>();
        demands.sort(Comparator.comparing((Map<String, Object> m) -> (LocalDate) m.get("latestUseDate"),
                Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(m -> String.valueOf(m.get("key"))));
        out.put("pendingDemands", demands);
        out.put("orderCount", orders.size());
        out.put("placedCount", orders.stream().filter(o -> "PLACED".equals(o.get("status")) || "PARTIAL".equals(o.get("status"))).count());
        out.put("openLineCount", orders.stream().filter(o -> ((Number) o.getOrDefault("shortageQty", 0)).longValue() > 0).count());
        out.put("shortageLineCount", orders.stream().filter(o -> ((Number) o.getOrDefault("shortageQty", 0)).longValue() > 0).count());
        out.put("pendingRefundCount", core.selectPendingRefundViews().size());
        return out;
    }

    public List<Map<String, Object>> pendingRefunds() {
        return core.selectPendingRefundViews();
    }

    public List<Map<String, Object>> orders(String status, String keyword) {
        List<Map<String, Object>> list = core.selectPurchaseOrders(trim(status), trim(keyword));
        for (Map<String, Object> row : list) {
            Object st = row.get("status");
            row.put("statusName", STATUS_NAMES.getOrDefault(String.valueOf(st), String.valueOf(st)));
        }
        return list;
    }

    private static class Group {
        Long textbookId;
        String isbn;
        String title;
        String edition;
        LocalDate deliveryDate;
        BigDecimal unitPrice;
        int quantity;
        LinkedHashMap<String, SourcePart> parts = new LinkedHashMap<>();
    }

    private static class SourcePart {
        String sourceType;
        Long sourceId;
        int quantity;
        Long batchId;
        Long orderItemId;
        LocalDate useDate;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public Map<String, Object> createOrder(Phase2ProcurementRequests.OrderCreate req) {
        if (req == null || trim(req.getSupplier()) == null) throw new BizException(400, "请填写供应商");
        if (req.getItems() == null || req.getItems().isEmpty()) throw new BizException(400, "请选择需要采购的需求来源");
        Map<String, Integer> requested = new LinkedHashMap<>();
        for (Phase2ProcurementRequests.OrderItem item : req.getItems()) {
            if (item == null || trim(item.getSourceType()) == null || item.getSourceId() == null) {
                throw new BizException(400, "采购来源不完整");
            }
            String type = item.getSourceType().trim().toUpperCase();
            if (!"SETTLEMENT".equals(type) && !"SUPPLEMENT".equals(type)) {
                throw new BizException(400, "不支持的采购来源类型");
            }
            if (item.getQuantity() == null || item.getQuantity() <= 0) throw new BizException(400, "采购数量必须为正整数");
            if (item.getDeliveryDate() == null) throw new BizException(400, "请填写每条需求的交期");
            if (item.getDeliveryDate().isBefore(LocalDate.now())) throw new BizException(400, "交期不能早于今天");
            if (item.getUnitPrice() == null || item.getUnitPrice().compareTo(BigDecimal.ZERO) < 0) {
                throw new BizException(400, "采购单价不能为负");
            }
            String key = type + ":" + item.getSourceId();
            requested.merge(key, item.getQuantity(), Integer::sum);
        }

        // 按来源类型与 ID 固定顺序加锁，防止并发下单重复占用同一需求。
        Map<String, Object> resolved = new HashMap<>();
        List<String> keys = new ArrayList<>(requested.keySet());
        keys.sort(Comparator.comparing((String k) -> k.startsWith("SETTLEMENT") ? 0 : 1)
                .thenComparing(k -> Long.parseLong(k.substring(k.indexOf(':') + 1))));
        for (String key : keys) {
            boolean settlementSource = key.startsWith("SETTLEMENT:");
            Long id = Long.parseLong(key.substring(key.indexOf(':') + 1));
            int want = requested.get(key);
            if (settlementSource) {
                DemandSettlement s = core.lockSettlementForUpdate(id);
                if (s == null) throw new BizException(404, "结算需求不存在");
                long pending = pendingForSettlement(s);
                if (want > pending) throw new BizException(400, "《" + s.getTitle() + "》待采购仅剩 " + pending + " 本，不能超量下单");
                resolved.put(key, s);
            } else {
                SupplementOrder s = core.lockSupplement(id);
                if (s == null) throw new BizException(404, "增补单不存在");
                if (!supplementPending(s)) throw new BizException(400, "该增补单当前没有可采购需求");
                if (want > 1) throw new BizException(400, "独立增补单每张只能采购 1 本");
                resolved.put(key, s);
            }
        }

        Map<String, Group> groups = new LinkedHashMap<>();
        for (Phase2ProcurementRequests.OrderItem item : req.getItems()) {
            String type = item.getSourceType().trim().toUpperCase();
            String sourceKey = type + ":" + item.getSourceId();
            Group group = new Group();
            if ("SETTLEMENT".equals(type)) {
                DemandSettlement s = (DemandSettlement) resolved.get(sourceKey);
                group.textbookId = s.getTextbookId();
                group.isbn = s.getIsbn();
                group.title = s.getTitle();
                group.edition = s.getEdition();
            } else {
                SupplementOrder s = (SupplementOrder) resolved.get(sourceKey);
                group.textbookId = s.getTextbookId();
                group.isbn = s.getIsbn();
                group.title = s.getTitle();
                group.edition = s.getEdition();
            }
            group.deliveryDate = item.getDeliveryDate();
            group.unitPrice = item.getUnitPrice().setScale(2, RoundingMode.HALF_UP);
            String gkey = group.textbookId + "|" + group.deliveryDate;
            Group existing = groups.get(gkey);
            if (existing == null) {
                existing = group;
                groups.put(gkey, existing);
            } else if (existing.unitPrice.compareTo(group.unitPrice) != 0) {
                throw new BizException(400, "同一教材且同一交期的采购行必须使用同一采购单价");
            }
            SourcePart part = existing.parts.computeIfAbsent(type + ":" + item.getSourceId(), k -> {
                SourcePart p = new SourcePart();
                p.sourceType = type;
                p.sourceId = item.getSourceId();
                DemandSettlement ds = "SETTLEMENT".equals(type) ? (DemandSettlement) resolved.get(sourceKey) : null;
                SupplementOrder so = "SUPPLEMENT".equals(type) ? (SupplementOrder) resolved.get(sourceKey) : null;
                p.batchId = ds != null ? ds.getBatchId() : so.getBatchId();
                p.orderItemId = ds != null ? ds.getOrderItemId() : so.getOrderItemId();
                p.useDate = ds != null ? ds.getLatestUseDate() : null;
                return p;
            });
            // group 自身来源字段无需再读，写来源使用源实体。
            part.quantity += item.getQuantity();
            existing.quantity += item.getQuantity();
        }

        PurchaseOrder po = new PurchaseOrder();
        po.setOrderNo(generateNo("PO"));
        po.setSupplier(trim(req.getSupplier()));
        po.setStatus("PLACED");
        po.setCreatorId(UserContext.getUserId());
        po.setRemark(trim(req.getRemark()));
        core.insertPurchaseOrder(po);

        for (Group group : groups.values()) {
            PurchaseOrderLine line = new PurchaseOrderLine();
            line.setPurchaseOrderId(po.getId());
            line.setTextbookId(group.textbookId);
            line.setIsbn(group.isbn);
            line.setTitle(group.title);
            line.setEdition(group.edition);
            line.setDeliveryDate(group.deliveryDate);
            line.setUnitPrice(group.unitPrice);
            line.setQuantity(group.quantity);
            core.insertPurchaseLine(line);
            List<SourcePart> orderedParts = new ArrayList<>(group.parts.values());
            orderedParts.sort(Comparator.comparing((SourcePart p) -> p.useDate, Comparator.nullsLast(Comparator.naturalOrder()))
                    .thenComparing(p -> p.sourceType).thenComparing(p -> p.sourceId));
            for (SourcePart part : orderedParts) {
                PurchaseSource source = new PurchaseSource();
                source.setPurchaseOrderLineId(line.getId());
                source.setSourceCode(("SETTLEMENT".equals(part.sourceType) ? "S" : "P") + part.sourceId);
                if ("SETTLEMENT".equals(part.sourceType)) {
                    source.setSettlementId(part.sourceId);
                    source.setBatchId(part.batchId);
                    source.setOrderItemId(part.orderItemId);
                } else {
                    source.setSupplementOrderId(part.sourceId);
                    source.setBatchId(part.batchId);
                    source.setOrderItemId(part.orderItemId);
                    core.updateSupplementStatus(part.sourceId, "ORDERED", null);
                }
                source.setQuantity(part.quantity);
                core.insertPurchaseSource(source);
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", po.getId());
        out.put("orderNo", po.getOrderNo());
        return out;
    }

    public Map<String, Object> orderDetail(Long id) {
        PurchaseOrder po = core.selectPurchaseOrder(id);
        if (po == null) throw new BizException(404, "采购单不存在");
        List<PurchaseOrderLine> lines = core.selectPurchaseLines(id);
        List<Map<String, Object>> sourceRows = core.selectPurchaseSourcesByOrder(id);
        Map<Long, List<Map<String, Object>>> sourcesByLine = new LinkedHashMap<>();
        for (Map<String, Object> row : sourceRows) {
            Long lineId = lng(row.get("lineId"));
            Map<String, Object> source = new LinkedHashMap<>();
            Long settlementId = lng(row.get("settlementId"));
            Long supplementId = lng(row.get("supplementOrderId"));
            boolean settlement = settlementId != null;
            source.put("id", lng(row.get("id")));
            source.put("sourceType", settlement ? "SETTLEMENT" : "SUPPLEMENT");
            source.put("sourceId", settlement ? settlementId : supplementId);
            source.put("sourceCode", text(row.get("sourceCode")));
            source.put("batchId", lng(row.get("batchId")));
            source.put("className", settlement ? row.get("className") : "独立增补");
            source.put("courseName", row.get("courseName"));
            source.put("sourceLabel", settlement
                    ? text(row.get("className")) + " · " + text(row.get("itemTitle"))
                    : "独立增补 " + text(row.get("supplementNo")) + " · " + text(row.get("supplementTitle")));
            source.put("quantity", integer(row.get("quantity")));
            source.put("receivedQty", integer(row.get("receivedQty")));
            source.put("cancelledQty", integer(row.get("cancelledQty")));
            sourcesByLine.computeIfAbsent(lineId, k -> new ArrayList<>()).add(source);
        }
        List<Map<String, Object>> receiptLineRows = core.selectReceiptLinesByOrder(id);
        Map<Long, List<Map<String, Object>>> receiptLinesByLine = new LinkedHashMap<>();
        Map<Long, List<Map<String, Object>>> linesByReceipt = new LinkedHashMap<>();
        for (Map<String, Object> row : receiptLineRows) {
            Long lineId = lng(row.get("lineId"));
            Long receiptOrderId = lng(row.get("receiptOrderId"));
            Map<String, Object> rl = new LinkedHashMap<>();
            rl.put("receiptOrderId", receiptOrderId);
            rl.put("receiptNo", row.get("receiptNo"));
            rl.put("actualQty", integer(row.get("actualQty")));
            rl.put("qualifiedQty", integer(row.get("qualifiedQty")));
            rl.put("damagedQty", integer(row.get("damagedQty")));
            rl.put("wrongEditionQty", integer(row.get("wrongEditionQty")));
            rl.put("otherRejectedQty", integer(row.get("otherRejectedQty")));
            rl.put("remark", row.get("lineRemark"));
            rl.put("createdAt", row.get("createdAt"));
            receiptLinesByLine.computeIfAbsent(lineId, k -> new ArrayList<>()).add(rl);
            linesByReceipt.computeIfAbsent(receiptOrderId, k -> new ArrayList<>()).add(rl);
        }
        int totalQuantity = 0;
        int totalQualified = 0;
        int totalShortage = 0;
        BigDecimal totalCost = BigDecimal.ZERO;
        List<Map<String, Object>> lineViews = new ArrayList<>();
        for (PurchaseOrderLine line : lines) {
            int shortage = Math.max(line.getQuantity() - safe(line.getQualifiedQty()) - safe(line.getCancelledQty()), 0);
            BigDecimal lineCost = line.getUnitPrice().multiply(BigDecimal.valueOf(line.getQuantity())).setScale(2, RoundingMode.HALF_UP);
            totalQuantity += line.getQuantity();
            totalQualified += safe(line.getQualifiedQty());
            totalShortage += shortage;
            totalCost = totalCost.add(lineCost);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", line.getId());
            m.put("textbookId", line.getTextbookId());
            m.put("title", line.getTitle());
            m.put("isbn", line.getIsbn());
            m.put("edition", line.getEdition());
            m.put("deliveryDate", line.getDeliveryDate());
            m.put("unitPrice", line.getUnitPrice());
            m.put("quantity", line.getQuantity());
            m.put("qualifiedQty", safe(line.getQualifiedQty()));
            m.put("damagedQty", safe(line.getDamagedQty()));
            m.put("wrongEditionQty", safe(line.getWrongEditionQty()));
            m.put("otherRejectedQty", safe(line.getOtherRejectedQty()));
            m.put("cancelledQty", safe(line.getCancelledQty()));
            m.put("shortageQty", shortage);
            m.put("status", line.getStatus());
            m.put("statusName", STATUS_NAMES.getOrDefault(line.getStatus(), line.getStatus()));
            m.put("lineCost", lineCost);
            m.put("sources", sourcesByLine.getOrDefault(line.getId(), List.of()));
            m.put("receipts", receiptLinesByLine.getOrDefault(line.getId(), List.of()));
            lineViews.add(m);
        }
        List<Map<String, Object>> receipts = new ArrayList<>();
        for (ReceiptOrder ro : core.selectReceiptOrders(id)) {
            List<Map<String, Object>> rows = linesByReceipt.getOrDefault(ro.getId(), List.of());
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("id", ro.getId());
            r.put("receiptNo", ro.getReceiptNo());
            r.put("requestNo", ro.getRequestNo());
            r.put("remark", ro.getRemark());
            r.put("createdAt", ro.getCreatedAt());
            r.put("actualQty", rows.stream().mapToInt(x -> integer(x.get("actualQty"))).sum());
            r.put("qualifiedQty", rows.stream().mapToInt(x -> integer(x.get("qualifiedQty"))).sum());
            r.put("damagedQty", rows.stream().mapToInt(x -> integer(x.get("damagedQty"))).sum());
            r.put("wrongEditionQty", rows.stream().mapToInt(x -> integer(x.get("wrongEditionQty"))).sum());
            r.put("otherRejectedQty", rows.stream().mapToInt(x -> integer(x.get("otherRejectedQty"))).sum());
            r.put("lines", rows);
            receipts.add(r);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", po.getId());
        out.put("orderNo", po.getOrderNo());
        out.put("supplier", po.getSupplier());
        out.put("status", po.getStatus());
        out.put("statusName", STATUS_NAMES.getOrDefault(po.getStatus(), po.getStatus()));
        out.put("remark", po.getRemark());
        out.put("createdAt", po.getCreatedAt());
        out.put("totalQuantity", totalQuantity);
        out.put("totalQualified", totalQualified);
        out.put("shortageQty", totalShortage);
        out.put("totalCost", totalCost.setScale(2, RoundingMode.HALF_UP));
        out.put("lines", lineViews);
        out.put("receipts", receipts);
        return out;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public Map<String, Object> receive(Long orderId, Phase2ProcurementRequests.ReceiptCreate req) {
        if (req == null || trim(req.getRequestNo()) == null) throw new BizException(400, "收货提交缺少 requestNo，请刷新后重试");
        if (req.getLines() == null || req.getLines().isEmpty()) throw new BizException(400, "请至少填写一行本次实到数量");
        String requestNo = trim(req.getRequestNo());
        PurchaseOrder po = core.lockPurchaseOrder(orderId);
        if (po == null) throw new BizException(404, "采购单不存在");
        ReceiptOrder existing = core.selectReceiptByRequestNo(requestNo);
        if (existing != null) {
            if (!orderId.equals(existing.getPurchaseOrderId())) {
                throw new BizException(400, "该提交号已用于其他采购单，请重新打开收货窗口");
            }
            return replayReceipt(orderId, existing, req);
        }
        Map<Long, PurchaseOrderLine> lineMap = new HashMap<>();
        for (PurchaseOrderLine line : core.lockPurchaseLines(orderId)) lineMap.put(line.getId(), line);

        Set<Long> seen = new HashSet<>();
        List<Phase2ProcurementRequests.ReceiptItem> normalized = new ArrayList<>();
        for (Phase2ProcurementRequests.ReceiptItem input : req.getLines()) {
            if (input == null || input.getLineId() == null) throw new BizException(400, "收货明细缺少采购行");
            if (!seen.add(input.getLineId())) throw new BizException(400, "同一采购行不能在一次收货中重复填写");
            PurchaseOrderLine line = lineMap.get(input.getLineId());
            if (line == null) throw new BizException(400, "采购行不属于当前采购单");
            int q = safe(input.getQualifiedQty());
            int d = safe(input.getDamagedQty());
            int w = safe(input.getWrongEditionQty());
            int o = safe(input.getOtherRejectedQty());
            if (q < 0 || d < 0 || w < 0 || o < 0) throw new BizException(400, "收货数量不能为负整数");
            if (q + d + w + o <= 0) continue;
            int remaining = line.getQuantity() - safe(line.getQualifiedQty()) - safe(line.getCancelledQty());
            if (remaining <= 0) throw new BizException(400, "《" + line.getTitle() + "》已无剩余可收数量");
            if (q > remaining) {
                throw new BizException(400, "《" + line.getTitle() + "》本次合格 " + q + " 本超过剩余可收 " + remaining + " 本，请核对");
            }
            normalized.add(input);
        }
        if (normalized.isEmpty()) throw new BizException(400, "本次实到数量合计为 0，无需登记收货");

        ReceiptOrder receipt = new ReceiptOrder();
        receipt.setReceiptNo(generateNo("RC"));
        receipt.setPurchaseOrderId(orderId);
        receipt.setRequestNo(requestNo);
        receipt.setSubmittedBy(UserContext.getUserId());
        receipt.setRemark(trim(req.getRemark()));
        try {
            core.insertReceiptOrder(receipt);
        } catch (DuplicateKeyException e) {
            ReceiptOrder raced = core.selectReceiptByRequestNo(requestNo);
            if (raced != null && orderId.equals(raced.getPurchaseOrderId())) return replayReceipt(orderId, raced, req);
            throw new BizException(400, "收货提交号冲突，请关闭后重试");
        }

        int inventoryAdded = 0;
        for (Phase2ProcurementRequests.ReceiptItem input : normalized) {
            PurchaseOrderLine line = lineMap.get(input.getLineId());
            int q = safe(input.getQualifiedQty());
            int d = safe(input.getDamagedQty());
            int w = safe(input.getWrongEditionQty());
            int o = safe(input.getOtherRejectedQty());
            ReceiptLine rl = new ReceiptLine();
            rl.setReceiptOrderId(receipt.getId());
            rl.setPurchaseOrderLineId(line.getId());
            rl.setActualQty(q + d + w + o);
            rl.setQualifiedQty(q);
            rl.setDamagedQty(d);
            rl.setWrongEditionQty(w);
            rl.setOtherRejectedQty(o);
            rl.setRemark(trim(input.getRemark()));
            core.insertReceiptLine(rl);

            int newQualified = safe(line.getQualifiedQty()) + q;
            int newDamaged = safe(line.getDamagedQty()) + d;
            int newWrong = safe(line.getWrongEditionQty()) + w;
            int newOther = safe(line.getOtherRejectedQty()) + o;
            int remainingAfter = line.getQuantity() - newQualified - safe(line.getCancelledQty());
            String lineStatus = remainingAfter <= 0 ? "RECEIVED"
                    : (newQualified > 0 || newDamaged + newWrong + newOther > 0 ? "PARTIAL" : "PLACED");
            if (core.updateLineReceipts(line.getId(), newQualified, newDamaged, newWrong, newOther, lineStatus) != 1) {
                throw new BizException(400, "采购行状态已变化，请重试");
            }
            if (q > 0) {
                reservations.receiveQualifiedPurchaseLine(line, q, rl.getId(), UserContext.getUserId());
                inventoryAdded += q;
            }
        }
        refreshOrderStatus(orderId);
        Map<String, Object> result = receiptResult(orderId, receipt, false);
        result.put("inventoryAdded", inventoryAdded);
        return result;
    }

    // 行顺序与空白备注不影响重试。相同提交号不能掩盖数量或拒收原因的变化。
    private record Counts(int qualified, int damaged, int wrongEdition, int other, String remark) {}

    private Map<String, Object> replayReceipt(Long orderId, ReceiptOrder saved,
                                              Phase2ProcurementRequests.ReceiptCreate request) {
        Map<Long, Counts> original = new HashMap<>();
        for (ReceiptLine line : core.selectReceiptLines(saved.getId())) {
            original.put(line.getPurchaseOrderLineId(), new Counts(safe(line.getQualifiedQty()),
                    safe(line.getDamagedQty()), safe(line.getWrongEditionQty()),
                    safe(line.getOtherRejectedQty()), trim(line.getRemark())));
        }
        Map<Long, Counts> submitted = new HashMap<>();
        Set<Long> seen = new HashSet<>();
        for (var line : request.getLines()) {
            if (line == null || line.getLineId() == null || !seen.add(line.getLineId())) {
                throw new BizException(400, "收货行缺失或重复，请核对原收货单");
            }
            Counts counts = new Counts(safe(line.getQualifiedQty()), safe(line.getDamagedQty()),
                    safe(line.getWrongEditionQty()), safe(line.getOtherRejectedQty()), trim(line.getRemark()));
            if (counts.qualified() == 0 && counts.damaged() == 0 && counts.wrongEdition() == 0 && counts.other() == 0) continue;
            submitted.put(line.getLineId(), counts);
        }
        if (!Objects.equals(trim(saved.getRemark()), trim(request.getRemark())) || !original.equals(submitted)) {
            throw new BizException(400, "该提交号已登记不同内容，请先核对收货单 " + saved.getReceiptNo() + "，再重新打开收货窗口");
        }
        return receiptResult(orderId, saved, true);
    }

    private Map<String, Object> receiptResult(Long orderId, ReceiptOrder receipt, boolean duplicate) {
        List<Map<String, Object>> rows = core.selectReceiptLinesByOrder(orderId).stream()
                .filter(r -> Objects.equals(lng(r.get("receiptOrderId")), receipt.getId())).toList();
        List<Map<String, Object>> lines = new ArrayList<>();
        int added = 0;
        for (Map<String, Object> r : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("lineId", lng(r.get("lineId")));
            m.put("actualQty", integer(r.get("actualQty")));
            m.put("qualifiedQty", integer(r.get("qualifiedQty")));
            m.put("damagedQty", integer(r.get("damagedQty")));
            m.put("wrongEditionQty", integer(r.get("wrongEditionQty")));
            m.put("otherRejectedQty", integer(r.get("otherRejectedQty")));
            m.put("remark", r.get("lineRemark"));
            lines.add(m);
            added += integer(r.get("qualifiedQty"));
        }
        PurchaseOrder po = core.selectPurchaseOrder(orderId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("duplicate", duplicate);
        out.put("receiptId", receipt.getId());
        out.put("receiptNo", receipt.getReceiptNo());
        out.put("requestNo", receipt.getRequestNo());
        out.put("inventoryAdded", added);
        out.put("orderStatus", po == null ? null : po.getStatus());
        out.put("lines", lines);
        return out;
    }

    private void refreshOrderStatus(Long orderId) {
        List<PurchaseOrderLine> lines = core.selectPurchaseLines(orderId);
        boolean allTerminal = lines.stream().allMatch(l -> "RECEIVED".equals(l.getStatus()) || "CLOSED".equals(l.getStatus()));
        boolean anyActivity = lines.stream().anyMatch(l -> safe(l.getQualifiedQty()) + safe(l.getDamagedQty())
                + safe(l.getWrongEditionQty()) + safe(l.getOtherRejectedQty()) + safe(l.getCancelledQty()) > 0);
        boolean anyCancelled = lines.stream().anyMatch(l -> safe(l.getCancelledQty()) > 0);
        String status;
        if (allTerminal) status = anyCancelled ? "CLOSED" : "RECEIVED";
        else status = anyActivity ? "PARTIAL" : "PLACED";
        core.updatePurchaseOrderStatus(orderId, status);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public Map<String, Object> cancelRemaining(Long lineId, Phase2ProcurementRequests.CancelRemaining req) {
        if (req == null || trim(req.getReason()) == null) throw new BizException(400, "取消采购余量必须填写原因");
        String disposition = req.getDisposition() == null ? "REORDER" : req.getDisposition().trim().toUpperCase();
        if (!"REORDER".equals(disposition) && !"REFUND".equals(disposition)) {
            throw new BizException(400, "处置方式只能是重新采购或模拟退款");
        }
        PurchaseOrderLine seed = core.selectPurchaseLine(lineId);
        if (seed == null) throw new BizException(404, "采购行不存在");
        PurchaseOrder po = core.lockPurchaseOrder(seed.getPurchaseOrderId());
        if (po == null) throw new BizException(404, "采购单不存在");
        PurchaseOrderLine line = core.lockPurchaseLine(lineId);
        int remaining = line.getQuantity() - safe(line.getQualifiedQty()) - safe(line.getCancelledQty());
        if (remaining <= 0) throw new BizException(400, "该采购行没有可取消的欠交余量");
        int newCancelled = safe(line.getCancelledQty()) + remaining;
        if (core.updateLineCancelled(lineId, newCancelled, "CLOSED") != 1) {
            throw new BizException(400, "采购行状态已变化，请重试");
        }
        int left = remaining;
        List<PurchaseSource> sources = core.lockPurchaseSources(lineId);
        for (PurchaseSource source : sources) {
            if (left <= 0) break;
            int open = source.getQuantity() - safe(source.getReceivedQty()) - safe(source.getCancelledQty());
            int take = Math.min(open, left);
            if (take <= 0) continue;
            if (core.addSourceCancelled(source.getId(), take) != 1) {
                throw new BizException(400, "采购来源余量已变化，请重试");
            }
            if (source.getSettlementId() != null) {
                DemandSettlement s = core.lockSettlementForUpdate(source.getSettlementId());
                if (s == null) throw new BizException(404, "结算来源不存在");
                if ("REFUND".equals(disposition)) {
                    if (core.incrementSettlementCancelled(s.getId(), take) != 1) {
                        throw new BizException(400, "结算需求余量不足，不能取消");
                    }
                    long reserved = core.sumActiveReservations(s.getOrderItemId(), 1);
                    long activeUnreceived = core.countActivePaidUnreceivedNew(s.getOrderItemId());
                    long uncovered = activeUnreceived - reserved;
                    if (uncovered < take) {
                        throw new BizException(400, "可办理模拟退款的已付未领人数不足，请改为重新采购");
                    }
                    List<Long> candidates = core.selectRefundCandidates(s.getOrderItemId(), take);
                    if (candidates.size() < take) throw new BizException(400, "未找到足够的待退款记录，请核对");
                    for (Long recordId : candidates) {
                        if (core.markRefundPending(recordId, "采购余量取消：" + trim(req.getReason())) != 1) {
                            throw new BizException(400, "退款记录状态已变化，已回滚");
                        }
                        Map<String, Object> brief = core.selectRecordBrief(recordId);
                        Long studentId = lng(brief.get("studentId"));
                        core.closePickupIfSettled(studentId, lng(brief.get("batchId")), "CANCELLED");
                        core.insertNotification(studentId, "教材缺货，模拟退款已受理",
                                "《" + s.getTitle() + "》采购余量取消，您的订单已进入模拟退款处理中，无需再次付款。",
                                "REFUND", recordId, "/student/textbooks");
                    }
                }
            } else if (source.getSupplementOrderId() != null) {
                SupplementOrder sup = core.lockSupplement(source.getSupplementOrderId());
                if (sup == null) throw new BizException(404, "增补来源不存在");
                if ("REFUND".equals(disposition)) {
                    core.updateSupplementStatus(sup.getId(), "REFUNDED", null);
                    core.insertNotification(sup.getStudentId(), "增补教材缺货，已模拟退款",
                            "您的增补单《" + sup.getTitle() + "》采购余量已取消并完成模拟退款，不会自动改书或加价。",
                            "SUPPLEMENT", sup.getId(), "/student/textbooks");
                } else {
                    core.updateSupplementStatus(sup.getId(), "TO_PURCHASE", null);
                    core.insertNotification(sup.getStudentId(), "增补教材正在重新采购",
                            "您的增补单《" + sup.getTitle() + "》供应商余量取消，教务将重新采购，不会变更已付金额。",
                            "SUPPLEMENT", sup.getId(), "/student/textbooks");
                }
            }
            left -= take;
        }
        if (left != 0) throw new BizException(400, "采购来源分配不足以取消全部余量，已回滚");
        refreshOrderStatus(line.getPurchaseOrderId());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", true);
        out.put("cancelledQty", remaining);
        out.put("disposition", disposition);
        out.put("order", orderDetail(line.getPurchaseOrderId()));
        return out;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public Map<String, Object> completeRefund(Long recordId) {
        StudentTextbook record = fulfillment.lockRecord(recordId);
        if (record == null) throw new BizException(404, "选书记录不存在");
        if (!Integer.valueOf(1).equals(record.getAfterSaleStatus())) {
            throw new BizException(400, "该记录当前不在待模拟退款状态");
        }
        if (core.completeRefund(recordId) != 1) {
            throw new BizException(400, "模拟退款状态已变化，请刷新后重试");
        }
        Long studentId = record.getStudentId();
        core.insertNotification(studentId, "模拟退款已完成",
                "您的教材订单已完成模拟退款，金额以服务端记录为准；如仍有购书需求可重新提交需求单。",
                "REFUND", recordId, "/student/textbooks");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", true);
        out.put("recordId", recordId);
        out.put("afterSaleStatus", 2);
        return out;
    }

    private String generateNo(String prefix) {
        String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSS"));
        return prefix + stamp + String.format("%02d", ThreadLocalRandom.current().nextInt(100));
    }
}
