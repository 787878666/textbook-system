package com.example.textbook;

import com.example.textbook.auth.LoginUser;
import com.example.textbook.auth.UserContext;
import com.example.textbook.common.BizException;
import com.example.textbook.dto.OrderBatchDTO;
import com.example.textbook.dto.Phase2ProcurementRequests;
import com.example.textbook.dto.StudentOrderDTO;
import com.example.textbook.entity.SupplementOrder;
import com.example.textbook.service.*;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

class Phase2AcceptanceTest extends Phase2TestSupport {
    // ------------------------------------------------------------------ 40 人主场景

    @Test
    void fortyStudentScenarioFreezesPaidSharesSplitsReceiptsAndSettlesExactly() throws Exception {
        String semester = "2026-2027-1";
        long teacher = user(null, "TEACHER", "主场景教师");
        long classId = clazz("四十人班-", 40);
        List<Long> students = new ArrayList<>();
        for (int i = 0; i < 40; i++) students.add(user(classId, "STUDENT", "学生" + i + "-"));
        long bookId = book("第二阶段四十人教材-" + suffix, "42.00", 8, 12);
        long courseId = course(teacher, classId, semester, "主场景课程-");
        long selectionId = selection(courseId, bookId, teacher, classId, semester, 40, LocalDate.now().plusDays(3));
        long batchId = createNewBatch(selectionId, semester, "四十人场景-");
        long itemId = number("SELECT id FROM order_item WHERE batch_id=? AND selection_id=?", batchId, selectionId);
        assertEquals(1, number("SELECT flow_mode FROM order_batch WHERE id=?", batchId));
        batches.publish(batchId);

        assertEquals(40, number("SELECT COUNT(*) FROM course_roster WHERE course_id=? AND status=1", courseId));
        assertEquals(0, number("SELECT new_locked_stock FROM textbook WHERE id=?", bookId), "发布不再按预测锁新书");
        assertEquals(0, number("SELECT used_locked_stock FROM textbook WHERE id=?", bookId), "发布不再按预测锁旧书");

        // 32 新 + 4 旧 + 2 自备 + 1 未付 + 1 未响应。预测给新书的名额只有 28，但 32 人仍可选新。
        for (int i = 0; i < 32; i++) buy(students.get(i), itemId, 1, "42.00");
        for (int i = 32; i < 36; i++) buy(students.get(i), itemId, 2, "21.00");
        for (int i = 36; i < 38; i++) {
            long sid = students.get(i);
            asStudent(sid, () -> purchase.markSelf(itemId, "已有旧书"));
        }
        asStudent(students.get(38), () -> orders.choose(choice(itemId, 1)));
        Map<String, Object> overview = asStudent(students.get(36), () -> purchase.overview(semester));
        assertTrue(json.valueToTree(overview).toString().contains("\"choiceState\":\"SELF\""));

        assertEquals(32, number("SELECT COUNT(*) FROM student_textbook WHERE order_item_id=? AND pay_status=1 AND book_type=1", itemId));
        assertEquals(4, number("SELECT COUNT(*) FROM student_textbook WHERE order_item_id=? AND pay_status=1 AND book_type=2", itemId));
        assertEquals(4, number("SELECT used_locked_stock FROM textbook WHERE id=?", bookId), "已付旧书保持正式预占且不重复加锁");
        assertEquals(0, number("SELECT new_locked_stock FROM textbook WHERE id=?", bookId), "付款后截止前新书仍不按预测锁");
        assertEquals(4, number("SELECT COUNT(*) FROM stock_reservation WHERE order_item_id=? AND status='OFFICIAL' AND book_type=2", itemId));

        Map<String, Object> beforeCols = line(itemId);
        int generatedPurchase = ((Number) beforeCols.get("purchase_qty")).intValue();
        int generatedOld = ((Number) beforeCols.get("use_old_qty")).intValue();
        int generatedStock = ((Number) beforeCols.get("use_stock_qty")).intValue();

        batches.close(batchId);
        assertEquals(2, number("SELECT status FROM order_batch WHERE id=?", batchId));
        var settlement = db.queryForMap("SELECT * FROM demand_settlement WHERE order_item_id=?", itemId);
        assertEquals(40, ((Number) settlement.get("forecast_qty")).intValue());
        assertEquals(40, ((Number) settlement.get("roster_qty")).intValue());
        assertEquals(32, ((Number) settlement.get("paid_new_qty")).intValue());
        assertEquals(4, ((Number) settlement.get("paid_old_qty")).intValue());
        assertEquals(2, ((Number) settlement.get("self_qty")).intValue());
        assertEquals(1, ((Number) settlement.get("unpaid_qty")).intValue());
        assertEquals(1, ((Number) settlement.get("unresponsive_qty")).intValue());
        assertEquals(8, ((Number) settlement.get("stock_new_alloc")).intValue());
        assertEquals(4, ((Number) settlement.get("stock_old_alloc")).intValue());
        assertEquals(24, ((Number) settlement.get("purchase_new_qty")).intValue());
        assertEquals(0, new BigDecimal("1428.00").compareTo((BigDecimal) settlement.get("paid_amount")));
        long settlementId = ((Number) settlement.get("id")).longValue();

        Map<String, Object> afterCols = line(itemId);
        assertEquals(generatedPurchase, ((Number) afterCols.get("purchase_qty")).intValue(), "不得直接改写生成列 purchase_qty");
        assertEquals(generatedOld, ((Number) afterCols.get("use_old_qty")).intValue());
        assertEquals(generatedStock, ((Number) afterCols.get("use_stock_qty")).intValue());
        assertEquals(0, number("SELECT COUNT(*) FROM student_textbook WHERE order_item_id=? AND pay_status=0", itemId), "未付记录截止后释放并删除");
        assertEquals(8, number("SELECT new_stock FROM textbook WHERE id=?", bookId));
        assertEquals(8, number("SELECT new_locked_stock FROM textbook WHERE id=?", bookId));
        assertEquals(12, number("SELECT used_stock FROM textbook WHERE id=?", bookId));
        assertEquals(4, number("SELECT used_locked_stock FROM textbook WHERE id=?", bookId));
        assertEquals(0, number("SELECT new_stock-new_locked_stock FROM textbook WHERE id=?", bookId), "8 本现货已按已付新书份额全部锁定");
        assertEquals(8, number("SELECT used_stock-used_locked_stock FROM textbook WHERE id=?", bookId), "余下 8 本旧书可用");

        Map<String, Object> summary = procurement.summary();
        JsonNode demands = json.valueToTree(summary.get("pendingDemands"));
        JsonNode mine = null;
        for (JsonNode d : demands) if (d.path("settlementId").asLong() == settlementId) mine = d;
        assertNotNull(mine, "待采购需求应包含该结算");
        assertEquals(24, mine.path("pendingQty").asInt());

        LocalDate delivery = LocalDate.now().plusDays(3);
        Map<String, Object> created = procurement.createOrder(orderReq("测试供应商",
                orderItem("SETTLEMENT", settlementId, 24, delivery, "25.50")));
        long poId = ((Number) created.get("id")).longValue();
        Map<String, Object> detail = procurement.orderDetail(poId);
        assertEquals(24, ((Number) detail.get("totalQuantity")).intValue());
        assertEquals(1, ((List<?>) detail.get("lines")).size());
        assertEquals(0, new BigDecimal("612.00").compareTo((BigDecimal) detail.get("totalCost")));
        @SuppressWarnings("unchecked") Map<String, Object> poLine = ((List<Map<String, Object>>) detail.get("lines")).get(0);
        long lineId = ((Number) poLine.get("id")).longValue();
        assertEquals(24, ((Number) poLine.get("quantity")).intValue());
        assertEquals(1, ((List<?>) poLine.get("sources")).size());

        // 首次实到 17，含错版 2：只入库合格 15，欠 9，拒收不入库也不冲减欠交。
        String req1 = unique("REQ-");
        Map<String, Object> r1 = procurement.receive(poId, receipt(req1, lineId, 15, 0, 2, 0));
        assertEquals(false, r1.get("duplicate"));
        assertEquals(15, ((Number) r1.get("inventoryAdded")).intValue());
        assertEquals(23, number("SELECT new_stock FROM textbook WHERE id=?", bookId));
        assertEquals(23, number("SELECT new_locked_stock FROM textbook WHERE id=?", bookId));
        var pl = db.queryForMap("SELECT * FROM purchase_order_line WHERE id=?", lineId);
        assertEquals(15, ((Number) pl.get("qualified_qty")).intValue());
        assertEquals(2, ((Number) pl.get("wrong_edition_qty")).intValue());
        assertEquals(9, ((Number) pl.get("quantity")).intValue() - ((Number) pl.get("qualified_qty")).intValue());
        assertEquals(1, number("SELECT COUNT(*) FROM inventory_record WHERE biz_key LIKE CONCAT('RECEIPT_LINE:',?) AND change_type=1", number("SELECT id FROM receipt_line WHERE purchase_order_line_id=?", lineId)));
        assertEquals(15, number("SELECT COALESCE(SUM(quantity),0) FROM inventory_record WHERE change_type=1 AND ref_type='RECEIPT_LINE' AND ref_id=(SELECT id FROM receipt_line WHERE purchase_order_line_id=? ORDER BY id LIMIT 1)", lineId));

        // 同一提交号重试沿用原收货单，不增加库存、流水或来源分配。
        Map<String, Object> retry = procurement.receive(poId, receipt(req1, lineId, 15, 0, 2, 0));
        assertEquals(true, retry.get("duplicate"));
        assertEquals(23, number("SELECT new_stock FROM textbook WHERE id=?", bookId));
        assertEquals(23, number("SELECT new_locked_stock FROM textbook WHERE id=?", bookId));
        assertEquals(1, number("SELECT COUNT(*) FROM receipt_order WHERE purchase_order_id=?", poId));
        assertEquals(15, number("SELECT qualified_qty FROM purchase_order_line WHERE id=?", lineId));

        // 再报 10 本合格会超过剩余可收 9，整笔拒绝，状态、库存、流水不变。
        assertThrows(BizException.class, () -> procurement.receive(poId, receipt(unique("OVER-"), lineId, 10, 0, 0, 0)));
        assertEquals(23, number("SELECT new_stock FROM textbook WHERE id=?", bookId));
        assertEquals(15, number("SELECT qualified_qty FROM purchase_order_line WHERE id=?", lineId));
        assertEquals(1, number("SELECT COUNT(*) FROM receipt_order WHERE purchase_order_id=?", poId));

        // 先发 23 本新书与 4 本旧书。
        List<Long> newRecords = db.queryForList("SELECT id FROM student_textbook WHERE order_item_id=? AND pay_status=1 AND book_type=1 ORDER BY id", Long.class, itemId);
        assertEquals(32, newRecords.size());
        for (int i = 0; i < 23; i++) batches.deliver(newRecords.get(i));
        assertEquals(0, number("SELECT new_stock FROM textbook WHERE id=?", bookId));
        assertEquals(0, number("SELECT new_locked_stock FROM textbook WHERE id=?", bookId));
        assertEquals(23, number("SELECT COUNT(*) FROM student_textbook WHERE order_item_id=? AND receive_status=1 AND book_type=1", itemId));
        List<Long> oldRecords = db.queryForList("SELECT id FROM student_textbook WHERE order_item_id=? AND pay_status=1 AND book_type=2 ORDER BY id", Long.class, itemId);
        for (Long id : oldRecords) batches.deliver(id);
        assertEquals(8, number("SELECT used_stock FROM textbook WHERE id=?", bookId));
        assertEquals(0, number("SELECT used_locked_stock FROM textbook WHERE id=?", bookId));
        assertEquals(4, number("SELECT COUNT(*) FROM student_textbook WHERE order_item_id=? AND receive_status=1 AND book_type=2", itemId));
        assertEquals(8, number("SELECT used_stock FROM textbook WHERE id=?", bookId), "已发 4 旧，余 8 旧");

        BizException unfinished = assertThrows(BizException.class, () -> batches.finish(batchId));
        assertTrue(unfinished.getMessage().contains("未领") || unfinished.getMessage().contains("欠交") || unfinished.getMessage().contains("采购"), unfinished.getMessage());
        assertEquals(2, number("SELECT status FROM order_batch WHERE id=?", batchId));

        // 补到合格 9 本，不重复入账；再发余下 9 人。
        procurement.receive(poId, receipt(unique("REQ-"), lineId, 9, 0, 0, 0));
        assertEquals(9, number("SELECT new_stock FROM textbook WHERE id=?", bookId));
        assertEquals(9, number("SELECT new_locked_stock FROM textbook WHERE id=?", bookId));
        assertEquals(24, number("SELECT qualified_qty FROM purchase_order_line WHERE id=?", lineId));
        assertEquals("RECEIVED", db.queryForObject("SELECT status FROM purchase_order_line WHERE id=?", String.class, lineId));
        assertEquals(24, number("SELECT COALESCE(SUM(quantity),0) FROM inventory_record WHERE change_type=1 AND ref_type='RECEIPT_LINE' AND ref_id IN (SELECT id FROM receipt_line WHERE purchase_order_line_id=?)", lineId));
        assertEquals(2, number("SELECT COUNT(*) FROM receipt_order WHERE purchase_order_id=?", poId));
        List<Long> remaining = db.queryForList("SELECT id FROM student_textbook WHERE order_item_id=? AND pay_status=1 AND book_type=1 AND receive_status=0 ORDER BY id", Long.class, itemId);
        assertEquals(9, remaining.size());
        for (Long id : remaining) batches.deliver(id);

        assertEquals(0, number("SELECT new_stock FROM textbook WHERE id=?", bookId));
        assertEquals(0, number("SELECT new_locked_stock FROM textbook WHERE id=?", bookId));
        assertEquals(8, number("SELECT used_stock FROM textbook WHERE id=?", bookId));
        assertEquals(0, number("SELECT used_locked_stock FROM textbook WHERE id=?", bookId));
        assertEquals(0, number("SELECT COUNT(*) FROM stock_reservation WHERE batch_id=? AND status IN ('HELD','OFFICIAL') AND quantity>0", batchId));
        assertEquals(32, number("SELECT COUNT(*) FROM student_textbook WHERE order_item_id=? AND book_type=1 AND receive_status=1", itemId));
        assertEquals(4, number("SELECT COUNT(*) FROM student_textbook WHERE order_item_id=? AND book_type=2 AND receive_status=1", itemId));
        assertEquals(32, number("SELECT COUNT(*) FROM inventory_record WHERE ref_type='ORDER_ITEM' AND ref_id=? AND change_type=2", itemId));
        assertEquals(4, number("SELECT COUNT(*) FROM inventory_record WHERE ref_type='ORDER_ITEM' AND ref_id=? AND change_type=12", itemId));
        assertEquals(0, number("SELECT COUNT(*) FROM inventory_record WHERE ref_type='ORDER_ITEM' AND ref_id=? AND change_type=1", itemId));

        batches.finish(batchId);
        assertEquals(3, number("SELECT status FROM order_batch WHERE id=?", batchId));
        assertEquals(3, number("SELECT status FROM order_item WHERE id=?", itemId));
        Map<String, Object> finalDetail = procurement.orderDetail(poId);
        assertEquals("RECEIVED", finalDetail.get("status"));
        assertEquals(0, ((Number) finalDetail.get("shortageQty")).intValue());

        // 核对更新后的 18 号只读对账：A-F 与第 7 段统一锁定核对均无异常行。
        String script = Files.readString(Path.of("..", "sql", "18_inventory_check.sql"), StandardCharsets.UTF_8);
        String[] statements = script.split(";");
        int checked = 0;
        for (String raw : statements) {
            String sql = raw.strip();
            if (!sql.contains("SELECT")) continue;
            boolean phase2Check = sql.contains("-- A.") || sql.contains("-- B.") || sql.contains("-- C.")
                    || sql.contains("-- D.") || sql.contains("-- E.") || sql.contains("-- F.")
                    || sql.contains("expected_old_locked");
            if (!phase2Check) continue;
            List<Map<String, Object>> rows = db.queryForList(sql.substring(sql.indexOf("SELECT")));
            if (sql.contains("expected_old_locked")) {
                // 旧测试会故意留下“他处已锁但无所属批次”的存量场景以证明旧流程拦截；本场景教材必须无差异。
                assertTrue(rows.stream().noneMatch(row -> ((Number) row.get("id")).longValue() == bookId),
                        () -> "本场景教材对账异常: " + rows);
            } else {
                assertTrue(rows.isEmpty(), () -> "新流程对账发现异常: " + sql + " => " + rows);
            }
            checked++;
        }
        assertTrue(checked >= 7, "应实际执行 A-F 与第7段共 7 组对账查询");
    }

    // ------------------------------------------------------------------ 独立增补、需求单与跨班访问

    @Test
    void supplementUsesIndependentProcurementWithoutTouchingOriginalAndRejectsOutsiders() throws Exception {
        String semester = "2026-2027-1";
        long teacher = user(null, "TEACHER", "增补教师");
        long classA = clazz("增补班-", 3);
        long classB = clazz("外班-", 1);
        long s0 = user(classA, "STUDENT", "增补学生0-");
        long s1 = user(classA, "STUDENT", "增补学生1-");
        long s2 = user(classA, "STUDENT", "漏选学生-");
        long outsider = user(classB, "STUDENT", "外班学生-");
        long bookId = book("独立增补教材-" + suffix, "42.00", 0, 0);
        long courseId = course(teacher, classA, semester, "增补课程-");
        long selectionId = selection(courseId, bookId, teacher, classA, semester, 3, LocalDate.now().plusDays(2));
        long batchId = createNewBatch(selectionId, semester, "增补原批次-");
        long itemId = number("SELECT id FROM order_item WHERE batch_id=? AND selection_id=?", batchId, selectionId);
        batches.publish(batchId);
        // 外班学生不在课程名单，征订中也不能抢选该明细。
        BizException forbidden = asStudent(outsider, () -> assertThrows(BizException.class, () -> orders.choose(choice(itemId, 1))));
        assertTrue(forbidden.getMessage().contains("名单") || forbidden.getMessage().contains("班级"), forbidden.getMessage());
        buy(s0, itemId, 1, "42.00");
        buy(s1, itemId, 1, "42.00");
        batches.close(batchId);
        var settlement = db.queryForMap("SELECT * FROM demand_settlement WHERE order_item_id=?", itemId);
        long settlementId = ((Number) settlement.get("id")).longValue();
        assertEquals(2, ((Number) settlement.get("paid_new_qty")).intValue());

        LocalDate delivery = LocalDate.now().plusDays(3);
        String originalSupplier = "原供应商-" + unique("S");
        long originalPo = ((Number) procurement.createOrder(orderReq(originalSupplier,
                orderItem("SETTLEMENT", settlementId, 2, delivery, "20.00"))).get("id")).longValue();
        Map<String, Object> originalBefore = procurement.orderDetail(originalPo);

        // 外班学生不能抢该批领书预约，也不应在外班购书清单看到该课程。
        asStudent(outsider, () -> {
            Map<String, Object> ov = purchase.overview(semester);
            String text = json.valueToTree(ov).toString();
            assertFalse(text.contains("增补课程-"), "外班不得看到本班课程卡片");
        });
        String outsiderToken = jwt.createToken(outsider, "STUDENT");
        call(outsiderToken, get("/api/student/purchase/pickup").param("batchId", String.valueOf(batchId)), null, 403);

        String studentToken = jwt.createToken(s2, "STUDENT");
        String adminToken = jwt.createToken(adminId, "ADMIN");
        Map<String, Object> caseBody = new LinkedHashMap<>();
        caseBody.put("category", "MISSED_SELECTION");
        caseBody.put("title", "补订漏选的教材");
        caseBody.put("description", "封账后发现自己漏选，请协助补订");
        caseBody.put("contextType", "COURSE");
        caseBody.put("contextId", courseId);
        long caseId = ok(studentToken, post("/api/student/cases"), caseBody).path("id").asLong();
        // 同类同事未结只保留一张。
        JsonNode duplicate = call(studentToken, post("/api/student/cases"), caseBody, 400);
        assertTrue(duplicate.path("msg").asText().contains("已有") || duplicate.path("msg").asText().contains("未办结"));
        assertEquals(1, number("SELECT COUNT(*) FROM service_case WHERE student_id=? AND category='MISSED_SELECTION'", s2));
        // 外班不能查看或操作本班工单详情（使用管理员接口与列表访问均应被拦截为角色/权限错误）。
        call(outsiderToken, get("/api/admin/cases/" + caseId), null, 403);

        String deadline = LocalDateTime.now().plusDays(1).withNano(0).toString();
        Map<String, Object> supBody = new LinkedHashMap<>();
        supBody.put("bookType", 1);
        supBody.put("deadline", deadline);
        supBody.put("remark", "漏选独立增补");
        JsonNode createdSup = ok(adminToken, post("/api/admin/cases/" + caseId + "/supplement"), supBody);
        long supplementId = createdSup.path("id").asLong();
        assertEquals(0, new BigDecimal("42.00").compareTo(createdSup.path("payAmount").decimalValue()));

        assertEquals("RESOLVED", db.queryForObject("SELECT status FROM service_case WHERE id=?", String.class, caseId));
        assertEquals("SUPPLEMENT", db.queryForObject("SELECT outcome FROM service_case WHERE id=?", String.class, caseId));
        assertEquals(1, number("SELECT COUNT(*) FROM service_case_event WHERE case_id=? AND action='SUPPLEMENT_CREATED'", caseId));
        assertEquals(1, number("SELECT COUNT(*) FROM notification WHERE user_id=? AND biz_type='SUPPLEMENT' AND biz_id=?", s2, supplementId));

        // 原采购单、来源、原明细生成列与已付记录均不变。
        Map<String, Object> originalAfter = procurement.orderDetail(originalPo);
        assertEquals(originalBefore.get("totalQuantity"), originalAfter.get("totalQuantity"));
        assertEquals(originalBefore.get("totalCost"), originalAfter.get("totalCost"));
        assertEquals(1, number("SELECT COUNT(*) FROM purchase_order WHERE id=?", originalPo));
        assertEquals(2, number("SELECT quantity FROM purchase_order_line WHERE purchase_order_id=?", originalPo));
        assertEquals(0, number("SELECT qualified_qty FROM purchase_order_line WHERE purchase_order_id=?", originalPo));
        assertEquals(2, number("SELECT COUNT(*) FROM student_textbook WHERE order_item_id=? AND pay_status=1", itemId));

        JsonNode mine = ok(studentToken, get("/api/student/supplements"), null);
        assertEquals(1, mine.size());
        assertEquals(supplementId, mine.get(0).path("id").asLong());
        assertEquals("PENDING_PAYMENT", mine.get(0).path("status").asText());

        JsonNode paid = ok(studentToken, post("/api/student/supplements/" + supplementId + "/pay"), null);
        assertEquals("TO_PURCHASE", paid.path("status").asText());
        assertFalse(paid.path("ready").asBoolean());
        assertEquals(0, number("SELECT new_stock FROM textbook WHERE id=?", bookId));
        assertEquals(1, number("SELECT COUNT(*) FROM purchase_order WHERE supplier=? AND id=?", originalSupplier, originalPo));
        assertEquals(1, number("SELECT COUNT(*) FROM purchase_order WHERE id=?", originalPo));

        JsonNode summary = json.valueToTree(procurement.summary());
        boolean pendingSup = false;
        for (JsonNode d : summary.path("pendingDemands")) {
            if ("SUPPLEMENT".equals(d.path("sourceType").asText()) && d.path("sourceId").asLong() == supplementId) {
                pendingSup = true;
                assertEquals(1, d.path("pendingQty").asInt());
            }
        }
        assertTrue(pendingSup, "增补新书缺货应进入独立待采购需求");

        long supplementPo = ((Number) procurement.createOrder(orderReq("增补供应商",
                orderItem("SUPPLEMENT", supplementId, 1, LocalDate.now().plusDays(4), "18.00"))).get("id")).longValue();
        assertNotEquals(originalPo, supplementPo);
        assertEquals(1, number("SELECT quantity FROM purchase_order_line WHERE purchase_order_id=?", supplementPo));
        assertEquals(1, number("SELECT COUNT(*) FROM purchase_source WHERE purchase_order_line_id=(SELECT id FROM purchase_order_line WHERE purchase_order_id=?) AND supplement_order_id=?", supplementPo, supplementId));
        assertEquals(2, number("SELECT quantity FROM purchase_order_line WHERE purchase_order_id=?", originalPo), "增补另开采购单，不改原单");
        assertEquals(0, number("SELECT qualified_qty FROM purchase_order_line WHERE purchase_order_id=?", originalPo));

        long supLine = number("SELECT id FROM purchase_order_line WHERE purchase_order_id=?", supplementPo);
        procurement.receive(supplementPo, receipt(unique("SUP-"), supLine, 1, 0, 0, 0));
        assertEquals("READY", db.queryForObject("SELECT status FROM supplement_order WHERE id=?", String.class, supplementId));
        assertEquals(1, number("SELECT new_stock FROM textbook WHERE id=?", bookId));
        assertEquals(1, number("SELECT new_locked_stock FROM textbook WHERE id=?", bookId));
        ok(adminToken, post("/api/admin/supplements/" + supplementId + "/deliver"), null);
        assertEquals("COMPLETED", db.queryForObject("SELECT status FROM supplement_order WHERE id=?", String.class, supplementId));
        assertEquals(0, number("SELECT new_stock FROM textbook WHERE id=?", bookId));
        assertEquals(0, number("SELECT new_locked_stock FROM textbook WHERE id=?", bookId));
        assertEquals(1, number("SELECT COUNT(*) FROM inventory_record WHERE biz_key=?", "SUPPLEMENT:" + supplementId));
        assertEquals(0, number("SELECT COUNT(*) FROM stock_reservation WHERE supplement_order_id=? AND status IN ('HELD','OFFICIAL') AND quantity>0", supplementId));

        // 原批次原采购仍未到货，未领与欠交不能被完成；学生确认后工单关闭。
        assertEquals(2, number("SELECT status FROM order_batch WHERE id=?", batchId));
        assertThrows(BizException.class, () -> batches.finish(batchId));
        ok(studentToken, post("/api/student/cases/" + caseId + "/confirm"), null);
        assertEquals("CLOSED", db.queryForObject("SELECT status FROM service_case WHERE id=?", String.class, caseId));
        assertEquals(1, number("SELECT COUNT(*) FROM service_case_event WHERE case_id=? AND action='CONFIRM'", caseId));
    }

    // ------------------------------------------------------------------ 跨班来源、并发

    @Test
    void crossClassSourcesFollowUseDateAndNeverShipAnotherItemsReservedCopy() throws Exception {
        String semester = "2026-2027-1";
        long teacher = user(null, "TEACHER", "跨班教师");
        long classA = clazz("来源A-", 1);
        long classB = clazz("来源B-", 1);
        long studentA = user(classA, "STUDENT", "来源学生A-");
        long studentB = user(classB, "STUDENT", "来源学生B-");
        long bookId = book("跨班来源教材-" + suffix, "30.00", 0, 0);
        long courseA = course(teacher, classA, semester, "来源课程A-");
        long courseB = course(teacher, classB, semester, "来源课程B-");
        long selA = selection(courseA, bookId, teacher, classA, semester, 1, LocalDate.now().plusDays(1));
        long selB = selection(courseB, bookId, teacher, classB, semester, 1, LocalDate.now().plusDays(5));
        long batchId = createNewBatch(List.of(selA, selB), semester, "跨班合批-");
        long itemA = number("SELECT id FROM order_item WHERE batch_id=? AND selection_id=?", batchId, selA);
        long itemB = number("SELECT id FROM order_item WHERE batch_id=? AND selection_id=?", batchId, selB);
        batches.publish(batchId);
        buy(studentA, itemA, 1, "30.00");
        buy(studentB, itemB, 1, "30.00");
        batches.close(batchId);
        long settleA = number("SELECT id FROM demand_settlement WHERE order_item_id=?", itemA);
        long settleB = number("SELECT id FROM demand_settlement WHERE order_item_id=?", itemB);

        // 故意把用书日较晚的 B 放前面提交，后端按用书日优先把 A 排到来源第一位。
        long poId = ((Number) procurement.createOrder(orderReq("跨班供应商",
                orderItem("SETTLEMENT", settleB, 1, LocalDate.now().plusDays(3), "20.00"),
                orderItem("SETTLEMENT", settleA, 1, LocalDate.now().plusDays(3), "20.00"))).get("id")).longValue();
        Map<String, Object> detail = procurement.orderDetail(poId);
        @SuppressWarnings("unchecked") List<Map<String, Object>> lines = (List<Map<String, Object>>) detail.get("lines");
        assertEquals(1, lines.size(), "同 ISBN/版次/交期应合成一条采购行");
        assertEquals(2, ((Number) lines.get(0).get("quantity")).intValue());
        @SuppressWarnings("unchecked") List<Map<String, Object>> sources = (List<Map<String, Object>>) lines.get(0).get("sources");
        assertEquals(2, sources.size());
        assertEquals(batchId, ((Number) sources.get(0).get("batchId")).longValue());
        assertEquals(settleA, ((Number) sources.get(0).get("sourceId")).longValue(), "优先用书日的 A 班来源先分配合格到货");
        assertEquals(settleB, ((Number) sources.get(1).get("sourceId")).longValue());
        long lineId = ((Number) lines.get(0).get("id")).longValue();

        procurement.receive(poId, receipt(unique("CROSS-"), lineId, 1, 0, 0, 0));
        assertEquals(1, number("SELECT new_stock FROM textbook WHERE id=?", bookId));
        assertEquals(1, number("SELECT new_locked_stock FROM textbook WHERE id=?", bookId));
        assertEquals(1, number("SELECT received_qty FROM purchase_source WHERE settlement_id=?", settleA));
        assertEquals(0, number("SELECT received_qty FROM purchase_source WHERE settlement_id=?", settleB));
        assertEquals(1, number("SELECT COUNT(*) FROM stock_reservation WHERE order_item_id=? AND status='OFFICIAL' AND quantity=1", itemA));
        assertEquals(0, number("SELECT COUNT(*) FROM stock_reservation WHERE order_item_id=? AND status='OFFICIAL'", itemB));

        long recB = number("SELECT id FROM student_textbook WHERE order_item_id=? AND student_id=?", itemB, studentB);
        BizException blocked = assertThrows(BizException.class, () -> batches.deliver(recB));
        assertTrue(blocked.getMessage().contains("配给") || blocked.getMessage().contains("预占") || blocked.getMessage().contains("不足"));
        assertEquals(1, number("SELECT new_stock FROM textbook WHERE id=?", bookId), "乙班不能消耗甲班来源的在库教材");
        assertEquals(1, number("SELECT new_locked_stock FROM textbook WHERE id=?", bookId));
        assertEquals(0, number("SELECT receive_status FROM student_textbook WHERE id=?", recB));

        long recA = number("SELECT id FROM student_textbook WHERE order_item_id=? AND student_id=?", itemA, studentA);
        batches.deliver(recA);
        assertEquals(0, number("SELECT new_stock FROM textbook WHERE id=?", bookId));
        assertEquals(0, number("SELECT new_locked_stock FROM textbook WHERE id=?", bookId));
        assertEquals(1, number("SELECT receive_status FROM student_textbook WHERE id=?", recA));

        procurement.receive(poId, receipt(unique("CROSS-"), lineId, 1, 0, 0, 0));
        assertEquals(1, number("SELECT new_stock FROM textbook WHERE id=?", bookId));
        assertEquals(1, number("SELECT new_locked_stock FROM textbook WHERE id=?", bookId));
        assertEquals(1, number("SELECT received_qty FROM purchase_source WHERE settlement_id=?", settleB));
        batches.deliver(recB);
        assertEquals(0, number("SELECT new_stock FROM textbook WHERE id=?", bookId));
        assertEquals(0, number("SELECT new_locked_stock FROM textbook WHERE id=?", bookId));
        batches.finish(batchId);
        assertEquals(3, number("SELECT status FROM order_batch WHERE id=?", batchId));
    }

    @Test
    void shortOldHoldExpiresPromotesWaitlistWithoutChargingOrSwitchingBookType() throws Exception {
        String semester = "2026-2027-1";
        long teacher = user(null, "TEACHER", "候补教师");
        long classId = clazz("候补班-", 2);
        long s0 = user(classId, "STUDENT", "候补学生0-");
        long s1 = user(classId, "STUDENT", "候补学生1-");
        long bookId = book("短时占用候补教材-" + suffix, "42.00", 0, 1);
        long courseId = course(teacher, classId, semester, "候补课程-");
        long selectionId = selection(courseId, bookId, teacher, classId, semester, 2, LocalDate.now().plusDays(2));
        long batchId = createNewBatch(selectionId, semester, "候补批次-");
        long itemId = number("SELECT id FROM order_item WHERE batch_id=? AND selection_id=?", batchId, selectionId);
        batches.publish(batchId);

        long s0Record;
        UserContext.clear(); UserContext.set(new LoginUser(s0, "STUDENT"));
        try {
            s0Record = orders.choose(choice(itemId, 2));
            assertEquals(2, number("SELECT book_type FROM student_textbook WHERE id=?", s0Record));
            assertEquals(0, number("SELECT pay_status FROM student_textbook WHERE id=?", s0Record));
            assertEquals(1, number("SELECT used_locked_stock FROM textbook WHERE id=?", bookId));
            assertEquals(1, number("SELECT COUNT(*) FROM stock_reservation WHERE student_textbook_id=? AND status='HELD' AND expires_at IS NOT NULL", s0Record));
        } finally {
            UserContext.clear(); UserContext.set(new LoginUser(adminId, "ADMIN"));
        }
        // 第二人无法抢到最后一本旧书，只能候补；候补期间不生成缴费记录、不占库存、不自动改新书。
        asStudent(s1, () -> {
            BizException full = assertThrows(BizException.class, () -> orders.choose(choice(itemId, 2)));
            assertTrue(full.getMessage().contains("名额已满"), full.getMessage());
        });
        Map<String, Object> waiting = asStudent(s1, () -> purchase.joinWaitlist(itemId));
        assertEquals("WAITING", waiting.get("status"));
        assertEquals(0, number("SELECT COUNT(*) FROM student_textbook WHERE order_item_id=? AND student_id=?", itemId, s1));
        assertEquals(1, number("SELECT COUNT(*) FROM old_waitlist WHERE order_item_id=? AND student_id=? AND status='WAITING'", itemId, s1));
        assertEquals(1, number("SELECT used_locked_stock FROM textbook WHERE id=?", bookId));

        // 模拟短时占用到期：释放 s0，自动把同一个旧书名额报给队首 s1，只生成待付款记录。
        db.update("UPDATE stock_reservation SET expires_at=DATE_SUB(NOW(), INTERVAL 1 MINUTE) WHERE student_textbook_id=?", s0Record);
        int expired = reservations.expireDueNow(LocalDateTime.now());
        assertTrue(expired >= 1);
        assertEquals(0, number("SELECT COUNT(*) FROM student_textbook WHERE id=?", s0Record));
        assertEquals("RELEASED", db.queryForObject("SELECT status FROM stock_reservation WHERE student_textbook_id=?", String.class, s0Record));
        assertEquals("OFFERED", db.queryForObject("SELECT status FROM old_waitlist WHERE order_item_id=? AND student_id=?", String.class, itemId, s1));
        long s1Record = number("SELECT id FROM student_textbook WHERE order_item_id=? AND student_id=?", itemId, s1);
        assertTrue(s1Record > 0);
        assertEquals(2, number("SELECT book_type FROM student_textbook WHERE id=?", s1Record), "候补递补仍是旧书，不得自动改新书");
        assertEquals(0, number("SELECT pay_status FROM student_textbook WHERE id=?", s1Record), "候补递补不得自动扣费");
        assertEquals(0, new BigDecimal("0.00").compareTo(decimal("SELECT pay_amount FROM student_textbook WHERE id=?", s1Record)));
        assertEquals(1, number("SELECT used_locked_stock FROM textbook WHERE id=?", bookId));
        assertEquals(1, number("SELECT used_stock FROM textbook WHERE id=?", bookId));
        assertEquals(1, number("SELECT COUNT(*) FROM stock_reservation WHERE student_textbook_id=? AND status='HELD'", s1Record));
        assertEquals(1, number("SELECT COUNT(*) FROM notification WHERE user_id=? AND biz_type='WAITLIST' AND biz_id=(SELECT id FROM old_waitlist WHERE order_item_id=? AND student_id=?)", s1, itemId, s1));

        // 候补人必须自己确认支付：旧书只转正式预占，不重复加锁，金额为服务端半价 21.00。
        asStudent(s1, () -> orders.pay(s1Record, new StudentOrderDTO.PaymentQuote(2, new BigDecimal("21.00"))));
        assertEquals(1, number("SELECT pay_status FROM student_textbook WHERE id=?", s1Record));
        assertEquals(0, new BigDecimal("21.00").compareTo(decimal("SELECT pay_amount FROM student_textbook WHERE id=?", s1Record)));
        assertEquals(1, number("SELECT used_locked_stock FROM textbook WHERE id=?", bookId), "支付转正式不得再锁一遍");
        assertEquals(1, number("SELECT COUNT(*) FROM stock_reservation WHERE student_textbook_id=? AND status='OFFICIAL' AND quantity=1", s1Record));
        assertEquals(0, number("SELECT COUNT(*) FROM stock_reservation WHERE student_textbook_id=? AND status='HELD'", s1Record));

        // 过期释放写入库存流水 11，候补递补重新占用写入 10，账实与教材锁定一致。
        assertTrue(number("SELECT COUNT(*) FROM inventory_record WHERE textbook_id=? AND change_type=11 AND quantity=1", bookId) >= 1);
        assertTrue(number("SELECT COUNT(*) FROM inventory_record WHERE textbook_id=? AND change_type=10 AND quantity=1", bookId) >= 2);
        assertEquals(number("SELECT used_locked_stock FROM textbook WHERE id=?", bookId),
                number("SELECT COALESCE(SUM(quantity),0) FROM stock_reservation WHERE textbook_id=? AND status IN ('HELD','OFFICIAL')", bookId));
    }

    @Test
    void concurrentReceiptsAndLastOldChoiceNeverOverReceiveOrDoubleLock() throws Exception {
        String semester = "2026-2027-1";
        long teacher = user(null, "TEACHER", "并发教师");
        long classId = clazz("并发班-", 3);
        long s0 = user(classId, "STUDENT", "并发学生0-");
        long s1 = user(classId, "STUDENT", "并发学生1-");
        long s2 = user(classId, "STUDENT", "并发学生2-");
        long bookId = book("并发防重教材-" + suffix, "20.00", 0, 1);
        long courseId = course(teacher, classId, semester, "并发课程-");
        long selectionId = selection(courseId, bookId, teacher, classId, semester, 3, LocalDate.now().plusDays(2));
        long batchId = createNewBatch(selectionId, semester, "并发批次-");
        long itemId = number("SELECT id FROM order_item WHERE batch_id=? AND selection_id=?", batchId, selectionId);
        batches.publish(batchId);

        // 两名学生同时抢最后一本旧书：仅一位成功，另一人收到名额已满的业务拒绝。
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        try {
            List<Future<Long>> futures = new ArrayList<>();
            for (long sid : List.of(s0, s1)) {
                futures.add(pool.submit(() -> {
                    UserContext.set(new LoginUser(sid, "STUDENT"));
                    ready.countDown();
                    go.await(10, TimeUnit.SECONDS);
                    try {
                        return orders.choose(choice(itemId, 2));
                    } catch (BizException e) {
                        return -1L;
                    } finally {
                        UserContext.clear();
                    }
                }));
            }
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            go.countDown();
            int winners = 0;
            for (Future<Long> f : futures) if (f.get(20, TimeUnit.SECONDS) > 0) winners++;
            assertEquals(1, winners, "最后一本旧书只能有一个短时占用者");
        } finally {
            pool.shutdownNow();
            UserContext.clear();
            UserContext.set(new LoginUser(adminId, "ADMIN"));
        }
        assertEquals(1, number("SELECT used_locked_stock FROM textbook WHERE id=?", bookId));
        assertEquals(1, number("SELECT COUNT(*) FROM stock_reservation WHERE order_item_id=? AND status='HELD' AND quantity=1", itemId));
        assertEquals(1, number("SELECT COUNT(*) FROM student_textbook WHERE order_item_id=?", itemId));

        // 清理该旧书占用，改为验证新书采购并发：两名学生已付新书，缺 2 本。
        long winnerStudent = number("SELECT student_id FROM student_textbook WHERE order_item_id=?", itemId);
        long winnerRecord = number("SELECT id FROM student_textbook WHERE order_item_id=?", itemId);
        asStudent(winnerStudent, () -> orders.cancel(winnerRecord));
        assertEquals(0, number("SELECT used_locked_stock FROM textbook WHERE id=?", bookId));
        assertEquals(0, number("SELECT COUNT(*) FROM student_textbook WHERE order_item_id=?", itemId));
        buy(s0, itemId, 1, "20.00");
        buy(s1, itemId, 1, "20.00");
        batches.close(batchId);
        long settlementId = number("SELECT id FROM demand_settlement WHERE order_item_id=?", itemId);
        long poId = ((Number) procurement.createOrder(orderReq("并发供应商",
                orderItem("SETTLEMENT", settlementId, 2, LocalDate.now().plusDays(2), "15.00"))).get("id")).longValue();
        long lineId = number("SELECT id FROM purchase_order_line WHERE purchase_order_id=?", poId);

        ExecutorService receiptPool = Executors.newFixedThreadPool(2);
        CountDownLatch rReady = new CountDownLatch(2);
        CountDownLatch rGo = new CountDownLatch(1);
        try {
            List<Future<Boolean>> fs = new ArrayList<>();
            for (String token : List.of(unique("CC-"), unique("CC-"))) {
                fs.add(receiptPool.submit(() -> {
                    UserContext.set(new LoginUser(adminId, "ADMIN"));
                    rReady.countDown();
                    rGo.await(10, TimeUnit.SECONDS);
                    try {
                        procurement.receive(poId, receipt(token, lineId, 2, 0, 0, 0));
                        return true;
                    } catch (BizException e) {
                        return false;
                    } finally {
                        UserContext.clear();
                    }
                }));
            }
            assertTrue(rReady.await(10, TimeUnit.SECONDS));
            rGo.countDown();
            int accepted = 0;
            for (Future<Boolean> f : fs) if (f.get(30, TimeUnit.SECONDS)) accepted++;
            assertEquals(1, accepted, "并发超收只能有一张收货单成功");
        } finally {
            receiptPool.shutdownNow();
            UserContext.clear();
            UserContext.set(new LoginUser(adminId, "ADMIN"));
        }
        assertEquals(1, number("SELECT COUNT(*) FROM receipt_order WHERE purchase_order_id=?", poId));
        assertEquals(1, number("SELECT COUNT(*) FROM receipt_line WHERE purchase_order_line_id=?", lineId));
        assertEquals(2, number("SELECT qualified_qty FROM purchase_order_line WHERE id=?", lineId));
        assertEquals(2, number("SELECT new_stock FROM textbook WHERE id=?", bookId));
        assertEquals(2, number("SELECT new_locked_stock FROM textbook WHERE id=?", bookId));
        assertEquals(2, number("SELECT COALESCE(SUM(quantity),0) FROM inventory_record WHERE change_type=1 AND ref_type='RECEIPT_LINE' AND ref_id=(SELECT id FROM receipt_line WHERE purchase_order_line_id=?)", lineId));
    }
}
