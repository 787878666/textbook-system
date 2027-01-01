package com.example.textbook;

import com.example.textbook.auth.JwtUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

// 只连接显式指定端口的本机测试库，不读取开发库地址。执行方法见 docs/D模块说明.md。
@SpringBootTest(properties = "spring.datasource.url=jdbc:mysql://127.0.0.1:${INVENTORY_TEST_PORT}/textbook_d_test?serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true")
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "INVENTORY_TEST_PORT", matches = "[0-9]+")
@Transactional
class InventoryReportTest {
    @Autowired MockMvc mvc;
    @Autowired JwtUtil jwt;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;
    String admin;
    long adminId, studentId;
    static final String LEDGER = "/api/admin/inventory/records";
    static final String REPORT = LEDGER + "/used-report";

    private long number(String sql, Object... args) {
        return db.queryForObject(sql, Long.class, args);
    }

    @BeforeEach
    void setup() {
        adminId = number("SELECT MIN(id) FROM sys_user WHERE role='ADMIN'");
        admin = jwt.createToken(adminId, "ADMIN");
        String username = "report_" + unique();
        db.update("INSERT INTO sys_user(username,password,real_name,role) VALUES(?,'x','测试学生','STUDENT')", username);
        studentId = number("SELECT id FROM sys_user WHERE username=?", username);
    }

    private String unique() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    }

    private long addTextbook(String title, String isbn, int usedStock, int usedLockedStock) {
        db.update("""
                INSERT INTO textbook(isbn,title,publisher,price,status,used_stock,used_locked_stock)
                VALUES(?,?,'实训出版社',50.00,1,?,?)
                """, isbn, title, usedStock, usedLockedStock);
        return number("SELECT id FROM textbook WHERE isbn=?", isbn);
    }

    private void addFlow(long bookId, int type, int quantity, String refType, Long refId, String createTime) {
        db.update("""
                INSERT INTO inventory_record(textbook_id,change_type,quantity,before_stock,after_stock,
                                             ref_type,ref_id,operator_id,create_time)
                VALUES(?,?,?,500,?,?,?,?,?)
                """, bookId, type, quantity, 500 + quantity, refType, refId, adminId, createTime);
    }

    private JsonNode perform(MockHttpServletRequestBuilder request) throws Exception {
        var response = mvc.perform(request.header("Authorization", "Bearer " + admin)).andReturn().getResponse();
        String raw = response.getContentAsString(StandardCharsets.UTF_8);
        assertEquals(200, response.getStatus(), raw);
        return json.readTree(raw);
    }

    private JsonNode ok(MockHttpServletRequestBuilder request) throws Exception {
        JsonNode result = perform(request);
        assertEquals(200, result.path("code").asInt(), result.toString());
        return result.path("data");
    }

    private JsonNode findRow(JsonNode page, Predicate<JsonNode> match) {
        for (JsonNode row : page.path("list")) {
            if (match.test(row)) return row;
        }
        throw new AssertionError("未找到预期流水：" + page);
    }

    @Test
    void usedReportCountsPositiveCopiesAcrossAllPagesAndIgnoresFlowType() throws Exception {
        String code = unique();
        long book = addTextbook("旧书汇总-" + code, "T" + code, 20, 6);
        long other = addTextbook("其他教材-" + unique(), "O" + unique(), 9, 2);
        String day = "2026-03-10 10:00:00";
        for (int i = 0; i < 12; i++) addFlow(book, 8, 1, null, null, day);
        for (int i = 0; i < 2; i++) addFlow(book, 12, -2, null, null, day);
        for (int i = 0; i < 3; i++) addFlow(book, 9, -3, null, null, day);
        addFlow(book, 1, 50, null, null, day);
        addFlow(book, 2, -7, null, null, day);
        addFlow(book, 10, 8, null, null, day);
        addFlow(book, 11, 8, null, null, day);
        addFlow(other, 8, 99, null, null, day);
        addFlow(other, 12, -99, null, null, day);
        addFlow(other, 9, -99, null, null, day);

        JsonNode report = ok(get(REPORT)
                .param("textbookId", "" + book)
                .param("startDate", "2026-03-10")
                .param("endDate", "2026-03-10")
                .param("changeType", "1")
                .param("page", "1")
                .param("size", "1"));
        assertEquals(12, report.path("recycled").asLong());
        assertEquals(4, report.path("issued").asLong());
        assertEquals(9, report.path("scrapped").asLong());
        assertEquals(14, report.path("usedAvailable").asLong());

        JsonNode issueTypeOnly = ok(get(REPORT)
                .param("textbookId", "" + book)
                .param("startDate", "2026-03-10")
                .param("endDate", "2026-03-10")
                .param("changeType", "12"));
        assertEquals(report, issueTypeOnly);

        JsonNode stats = ok(get(LEDGER + "/stats").param("textbookId", "" + book));
        assertEquals(12, stats.path("usedIn").asLong());
        assertEquals(13, stats.path("usedOut").asLong());
    }

    @Test
    void usedReportShowsZerosAndStockWithoutAnyFlows() throws Exception {
        String code = unique();
        long stocked = addTextbook("无流水有库存-" + code, "S" + code, 5, 2);
        long empty = addTextbook("无流水无库存-" + code, "Z" + code, 0, 0);

        JsonNode withStock = ok(get(REPORT)
                .param("textbookId", "" + stocked)
                .param("startDate", "2026-04-01")
                .param("endDate", "2026-04-01"));
        for (String field : new String[]{"recycled", "issued", "scrapped"}) {
            assertTrue(withStock.has(field), field);
            assertEquals(0, withStock.path(field).asLong(), field);
        }
        assertTrue(withStock.has("usedAvailable"));
        assertEquals(3, withStock.path("usedAvailable").asLong());

        JsonNode zero = ok(get(REPORT).param("textbookId", "" + empty));
        for (String field : new String[]{"recycled", "issued", "scrapped", "usedAvailable"}) {
            assertTrue(zero.has(field), field);
            assertEquals(0, zero.path(field).asLong(), field);
        }
    }

    @Test
    void usedReportHonorsInclusiveDatesAndBookFiltersWithoutRepeatingStock() throws Exception {
        String code = unique();
        String titlePrefix = "旧书报告-" + code;
        String isbnA = "A" + unique();
        String isbnB = "B" + unique();
        long bookA = addTextbook(titlePrefix + "-甲", isbnA, 10, 2);
        long bookB = addTextbook(titlePrefix + "-乙", isbnB, 6, 1);

        addFlow(bookA, 8, 100, null, null, "2026-03-09 23:59:59");
        addFlow(bookA, 8, 2, null, null, "2026-03-10 00:00:00");
        addFlow(bookA, 8, 3, null, null, "2026-03-11 23:59:59");
        addFlow(bookA, 8, 200, null, null, "2026-03-12 00:00:00");
        addFlow(bookA, 12, -50, null, null, "2026-03-09 23:59:59");
        addFlow(bookA, 12, -1, null, null, "2026-03-10 00:00:00");
        addFlow(bookA, 12, -2, null, null, "2026-03-11 23:59:59");
        addFlow(bookA, 12, -60, null, null, "2026-03-12 00:00:00");
        addFlow(bookA, 9, -40, null, null, "2026-03-09 23:59:59");
        addFlow(bookA, 9, -4, null, null, "2026-03-11 23:59:59");
        addFlow(bookA, 9, -400, null, null, "2026-03-12 00:00:00");
        addFlow(bookB, 8, 30, null, null, "2026-03-09 23:59:59");
        addFlow(bookB, 8, 7, null, null, "2026-03-10 12:00:00");
        addFlow(bookB, 8, 40, null, null, "2026-03-12 00:00:00");
        addFlow(bookB, 12, -1, null, null, "2026-03-11 23:59:59");
        addFlow(bookB, 9, -2, null, null, "2026-03-11 08:00:00");

        JsonNode both = ok(get(REPORT)
                .param("keyword", titlePrefix)
                .param("startDate", "2026-03-10")
                .param("endDate", "2026-03-11")
                .param("changeType", "9"));
        assertEquals(12, both.path("recycled").asLong());
        assertEquals(4, both.path("issued").asLong());
        assertEquals(6, both.path("scrapped").asLong());
        assertEquals(13, both.path("usedAvailable").asLong());

        JsonNode byIsbn = ok(get(REPORT)
                .param("keyword", isbnB)
                .param("startDate", "2026-03-10")
                .param("endDate", "2026-03-11"));
        assertEquals(7, byIsbn.path("recycled").asLong());
        assertEquals(1, byIsbn.path("issued").asLong());
        assertEquals(2, byIsbn.path("scrapped").asLong());
        assertEquals(5, byIsbn.path("usedAvailable").asLong());

        JsonNode byId = ok(get(REPORT)
                .param("textbookId", "" + bookA)
                .param("startDate", "2026-03-10")
                .param("endDate", "2026-03-11"));
        assertEquals(5, byId.path("recycled").asLong());
        assertEquals(3, byId.path("issued").asLong());
        assertEquals(4, byId.path("scrapped").asLong());
        assertEquals(8, byId.path("usedAvailable").asLong());

        JsonNode outside = ok(get(REPORT)
                .param("keyword", titlePrefix)
                .param("startDate", "2026-03-13")
                .param("endDate", "2026-03-14"));
        assertEquals(0, outside.path("recycled").asLong());
        assertEquals(0, outside.path("issued").asLong());
        assertEquals(0, outside.path("scrapped").asLong());
        assertEquals(13, outside.path("usedAvailable").asLong());
    }

    @Test
    void ledgerExposesBatchAndItemDetailsAndSafelyDegradesForMissingHistory() throws Exception {
        String code = unique();
        String title = "流水关联教材-" + code;
        String isbn = "L" + code;
        long book = addTextbook(title, isbn, 10, 0);

        String classNo = "CL" + code;
        String className = "软件2401-" + code;
        db.update("""
                INSERT INTO sys_class(class_no,class_name,college,major,grade,student_count)
                VALUES(?,?,'信息学院','软件技术',2024,40)
                """, classNo, className);
        long classId = number("SELECT id FROM sys_class WHERE class_no=?", classNo);

        String courseCode = "CO" + code;
        String courseName = "数据库应用-" + code;
        db.update("""
                INSERT INTO course(course_code,course_name,semester,teacher_id,status)
                VALUES(?,?,'2026-2027-1',?,1)
                """, courseCode, courseName, adminId);
        long courseId = number("SELECT id FROM course WHERE course_code=?", courseCode);

        String semester = "2026-2027-1";
        db.update("""
                INSERT INTO textbook_selection(course_id,textbook_id,teacher_id,class_id,semester,status)
                VALUES(?,?,?,?,?,1)
                """, courseId, book, adminId, classId, semester);
        long selectionId = number("SELECT id FROM textbook_selection WHERE course_id=? AND class_id=? AND semester=?",
                courseId, classId, semester);

        String batchNo = "XD" + code;
        String batchName = "征订批次-" + code;
        db.update("""
                INSERT INTO order_batch(batch_no,batch_name,semester,deadline,status,creator_id)
                VALUES(?,?,?,NOW(),3,?)
                """, batchNo, batchName, semester, adminId);
        long batchId = number("SELECT id FROM order_batch WHERE batch_no=?", batchNo);
        db.update("""
                INSERT INTO order_item(batch_id,selection_id,quantity,use_old_qty,use_stock_qty,unit_price,status)
                VALUES(?,?,12,2,3,42,3)
                """, batchId, selectionId);
        long itemId = number("SELECT id FROM order_item WHERE batch_id=? AND selection_id=?", batchId, selectionId);
        assertEquals(7, number("SELECT purchase_qty FROM order_item WHERE id=?", itemId));
        addFlow(book, 1, 7, "ORDER_ITEM", itemId, "2026-05-01 09:00:00");
        addFlow(book, 12, -1, "ORDER_ITEM", itemId, "2026-05-01 09:30:00");

        String orderNo = "RC" + code;
        db.update("""
                INSERT INTO recycle_order(order_no,student_id,creator_id,status,estimated_amount,actual_amount,
                                          handler_id,check_time,create_time)
                VALUES(?,?,?,2,25.00,25.00,?,NOW(),'2026-05-01 08:00:00')
                """, orderNo, studentId, studentId, adminId);
        long recycleOrderId = number("SELECT id FROM recycle_order WHERE order_no=?", orderNo);
        db.update("""
                INSERT INTO recycle_order_item(order_id,textbook_id,isbn,title,edition,quantity,recycle_price,pending_student_id)
                VALUES(?,?,?,?,?,1,25.00,NULL)
                """, recycleOrderId, book, isbn, title, "第1版");
        long recycleItemId = number("SELECT id FROM recycle_order_item WHERE order_id=? AND textbook_id=?",
                recycleOrderId, book);
        db.update("""
                INSERT INTO used_book_recycle(recycle_item_id,student_id,textbook_id,quantity,recycle_price,
                                              check_result,handler_id,check_time,create_time)
                VALUES(?,?,?,1,25.00,1,?,NOW(),'2026-05-01 08:30:00')
                """, recycleItemId, studentId, book, adminId);
        long resultId = number("SELECT id FROM used_book_recycle WHERE recycle_item_id=? AND check_result=1", recycleItemId);
        addFlow(book, 8, 1, "RECYCLE", resultId, "2026-05-01 10:00:00");

        long missingBatchId = 900_000_000_000_001L;
        db.update("""
                INSERT INTO order_item(batch_id,selection_id,quantity,use_old_qty,use_stock_qty,unit_price,status)
                VALUES(?,?,4,1,1,42,0)
                """, missingBatchId, selectionId);
        long orphanItemId = number("SELECT id FROM order_item WHERE batch_id=? AND selection_id=?",
                missingBatchId, selectionId);
        addFlow(book, 2, -2, "ORDER_ITEM", orphanItemId, "2026-05-01 11:00:00");

        long missingItemRef = 900_000_000_000_002L;
        assertEquals(0, number("SELECT COUNT(*) FROM order_batch WHERE id=?", missingBatchId));
        assertEquals(0, number("SELECT COUNT(*) FROM order_item WHERE id=?", missingItemRef));
        addFlow(book, 12, -1, "ORDER_ITEM", missingItemRef, "2026-05-01 11:30:00");
        addFlow(book, 9, -1, null, null, "2026-05-01 12:00:00");

        JsonNode page = ok(get(LEDGER).param("textbookId", "" + book).param("size", "50"));
        assertEquals(6, page.path("total").asInt());

        JsonNode purchased = findRow(page, row -> "ORDER_ITEM".equals(row.path("refType").asText())
                && row.path("refId").asLong() == itemId && row.path("changeType").asInt() == 1);
        JsonNode issued = findRow(page, row -> "ORDER_ITEM".equals(row.path("refType").asText())
                && row.path("refId").asLong() == itemId && row.path("changeType").asInt() == 12);
        for (JsonNode row : new JsonNode[]{purchased, issued}) {
            assertEquals(batchId, row.path("batchId").asLong());
            assertEquals(batchNo, row.path("batchNo").asText());
            assertEquals(batchName, row.path("batchName").asText());
            assertEquals(semester, row.path("semester").asText());
            assertEquals(3, row.path("batchStatus").asInt());
            assertEquals("已完成", row.path("batchStatusName").asText());
            assertEquals(itemId, row.path("orderItemId").asLong());
            assertEquals(classId, row.path("classId").asLong());
            assertEquals(classNo, row.path("classNo").asText());
            assertEquals(className, row.path("className").asText());
            assertEquals(courseName, row.path("courseName").asText());
            assertEquals(book, row.path("itemTextbookId").asLong());
            assertEquals(title, row.path("itemTextbookTitle").asText());
            assertEquals(isbn, row.path("itemIsbn").asText());
            assertEquals(12, row.path("itemQuantity").asInt());
            assertEquals(2, row.path("useOldQty").asInt());
            assertEquals(3, row.path("useStockQty").asInt());
            assertEquals(7, row.path("purchaseQty").asInt());
            assertEquals(3, row.path("itemStatus").asInt());
            assertEquals("已发放", row.path("itemStatusName").asText());
        }
        assertEquals(7, purchased.path("quantity").asInt());
        assertEquals(-1, issued.path("quantity").asInt());

        JsonNode recycle = findRow(page, row -> "RECYCLE".equals(row.path("refType").asText())
                && row.path("refId").asLong() == resultId);
        assertEquals(recycleOrderId, recycle.path("recycleOrderId").asLong());
        assertEquals(orderNo, recycle.path("orderNo").asText());
        assertTrue(recycle.path("batchId").isNull());
        assertTrue(recycle.path("orderItemId").isNull());

        JsonNode missingItem = findRow(page, row -> "ORDER_ITEM".equals(row.path("refType").asText())
                && row.path("refId").asLong() == missingItemRef);
        assertTrue(missingItem.path("batchId").isNull());
        assertTrue(missingItem.path("batchNo").isNull());
        assertTrue(missingItem.path("orderItemId").isNull());
        assertTrue(missingItem.path("itemStatus").isNull());
        assertTrue(missingItem.path("itemStatusName").isNull());

        JsonNode missingBatch = findRow(page, row -> "ORDER_ITEM".equals(row.path("refType").asText())
                && row.path("refId").asLong() == orphanItemId);
        assertTrue(missingBatch.path("batchId").isNull());
        assertTrue(missingBatch.path("batchNo").isNull());
        assertTrue(missingBatch.path("batchStatus").isNull());
        assertTrue(missingBatch.path("batchStatusName").isNull());
        assertEquals(orphanItemId, missingBatch.path("orderItemId").asLong());
        assertEquals(4, missingBatch.path("itemQuantity").asInt());
        assertEquals(2, missingBatch.path("purchaseQty").asInt());
        assertEquals("待确认", missingBatch.path("itemStatusName").asText());

        JsonNode noRef = findRow(page, row -> row.path("refType").isNull() && row.path("changeType").asInt() == 9);
        assertTrue(noRef.path("refId").isNull());
        assertTrue(noRef.path("batchId").isNull());
        assertTrue(noRef.path("recycleOrderId").isNull());

        JsonNode oldRecycleDetail = ok(get("/api/admin/recycles/" + recycleOrderId));
        assertEquals(orderNo, oldRecycleDetail.path("orderNo").asText());
        assertEquals(1, oldRecycleDetail.path("items").size());
        assertEquals(1, oldRecycleDetail.at("/items/0/accepted").asInt());
    }

    @Test
    void usedReportRejectsReversedDateRange() throws Exception {
        JsonNode result = perform(get(REPORT)
                .param("startDate", "2026-03-12")
                .param("endDate", "2026-03-11"));
        assertEquals(400, result.path("code").asInt(), result.toString());
        assertEquals("开始日期不能晚于结束日期", result.path("msg").asText());
    }
}
