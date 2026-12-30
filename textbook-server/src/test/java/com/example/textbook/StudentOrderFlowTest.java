package com.example.textbook;

import com.example.textbook.auth.JwtUtil;
import com.example.textbook.auth.LoginUser;
import com.example.textbook.auth.UserContext;
import com.example.textbook.common.BizException;
import com.example.textbook.dto.StudentOrderDTO;
import com.example.textbook.service.StudentTextbookService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@SpringBootTest(properties = "spring.datasource.url=jdbc:mysql://127.0.0.1:${INVENTORY_TEST_PORT}/textbook_d_test?serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true")
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "INVENTORY_TEST_PORT", matches = "[0-9]+")
class StudentOrderFlowTest {

    private static final String ORDERS = "/api/student/orders";
    private static final String PENDING = ORDERS + "/pending-items";
    private static final String SUMMARY = ORDERS + "/pending-summary";

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    @Autowired JwtUtil jwt;
    @Autowired StudentTextbookService service;
    @Autowired PlatformTransactionManager transactionManager;

    private final List<Long> classIds = new ArrayList<>();
    private final List<Long> userIds = new ArrayList<>();
    private final List<Long> courseIds = new ArrayList<>();
    private final List<Long> textbookIds = new ArrayList<>();
    private final List<Long> selectionIds = new ArrayList<>();
    private final List<Long> batchIds = new ArrayList<>();
    private final List<Long> itemIds = new ArrayList<>();

    private final class Scenario {
        long classId;
        long batchId;
        final List<Long> items = new ArrayList<>();
    }

    @AfterEach
    void cleanFixtures() {
        try {
            for (Long itemId : itemIds) {
                db.update("DELETE FROM student_textbook WHERE order_item_id = ?", itemId);
            }
            for (Long userId : userIds) {
                db.update("DELETE FROM student_textbook WHERE student_id = ?", userId);
            }
            for (Long itemId : itemIds) {
                db.update("DELETE FROM order_item WHERE id = ?", itemId);
            }
            for (Long batchId : batchIds) {
                db.update("DELETE FROM order_batch WHERE id = ?", batchId);
            }
            for (Long selectionId : selectionIds) {
                db.update("DELETE FROM textbook_selection WHERE id = ?", selectionId);
            }
            for (Long textbookId : textbookIds) {
                db.update("DELETE FROM textbook WHERE id = ?", textbookId);
            }
            for (Long courseId : courseIds) {
                db.update("DELETE FROM course WHERE id = ?", courseId);
            }
            for (Long userId : userIds) {
                db.update("DELETE FROM sys_user WHERE id = ?", userId);
            }
            for (Long classId : classIds) {
                db.update("DELETE FROM sys_class WHERE id = ?", classId);
            }
        } finally {
            UserContext.clear();
        }
    }

    private long number(String sql, Object... args) {
        Long value = db.queryForObject(sql, Long.class, args);
        return value == null ? 0 : value;
    }

    private long createClass() {
        String token = UUID.randomUUID().toString().replace("-", "").substring(0, 18);
        String no = "C" + token;
        db.update("""
                INSERT INTO sys_class(class_no, class_name, college, major, grade, student_count)
                VALUES (?, ?, ?, ?, ?, ?)
                """, no, "测试班级" + token, "测试学院", "软件工程", 2024, 10);
        long id = number("SELECT id FROM sys_class WHERE class_no = ?", no);
        classIds.add(id);
        return id;
    }

    private long addUser(Long classId, String role, int status) {
        String name = "T" + UUID.randomUUID().toString().replace("-", "").substring(0, 24);
        db.update("""
                INSERT INTO sys_user(username, password, real_name, role, class_id, status)
                VALUES (?, 'x', '测试用户', ?, ?, ?)
                """, name, role, classId, status);
        long id = number("SELECT id FROM sys_user WHERE username = ?", name);
        userIds.add(id);
        return id;
    }

    private Scenario openScenario(LocalDateTime deadline) {
        long classId = createClass();
        String token = UUID.randomUUID().toString().replace("-", "").substring(0, 22);
        long creatorId = number("SELECT MIN(id) FROM sys_user WHERE role = 'ADMIN'");
        assertTrue(creatorId > 0, "test database needs an ADMIN creator");
        db.update("""
                INSERT INTO order_batch(batch_no, batch_name, semester, deadline, status, creator_id)
                VALUES (?, '测试征订', '2026-2027-1', ?, 1, ?)
                """, "B" + token, Timestamp.valueOf(deadline), creatorId);
        long batchId = number("SELECT id FROM order_batch WHERE batch_no = ?", "B" + token);
        batchIds.add(batchId);
        Scenario scenario = new Scenario();
        scenario.classId = classId;
        scenario.batchId = batchId;
        return scenario;
    }

    private long addItem(Scenario scenario, String price, int quantity, int useOldQty, int useStockQty) {
        String token = UUID.randomUUID().toString().replace("-", "").substring(0, 20);
        long creatorId = number("SELECT MIN(id) FROM sys_user WHERE role = 'ADMIN'");

        db.update("""
                INSERT INTO course(course_code, course_name, semester, teacher_id, status)
                VALUES (?, ?, '2026-2027-1', ?, 1)
                """, "CC" + token.substring(0, 12), "测试课程" + token.substring(0, 8), creatorId);
        long courseId = number("SELECT id FROM course WHERE course_code = ?", "CC" + token.substring(0, 12));
        courseIds.add(courseId);

        String isbn = "978" + token.substring(0, 17);
        db.update("""
                INSERT INTO textbook(isbn, title, publisher, price, status)
                VALUES (?, ?, '测试出版社', ?, 1)
                """, isbn, "测试教材" + token.substring(0, 8), new BigDecimal(price));
        long textbookId = number("SELECT id FROM textbook WHERE isbn = ?", isbn);
        textbookIds.add(textbookId);

        db.update("""
                INSERT INTO textbook_selection(course_id, textbook_id, teacher_id, class_id, semester, student_count, status)
                VALUES (?, ?, ?, ?, '2026-2027-1', 0, 1)
                """, courseId, textbookId, creatorId, scenario.classId);
        long selectionId = number("""
                SELECT id FROM textbook_selection
                WHERE course_id = ? AND textbook_id = ? AND class_id = ? AND semester = '2026-2027-1'
                """, courseId, textbookId, scenario.classId);
        selectionIds.add(selectionId);

        db.update("""
                INSERT INTO order_item(batch_id, selection_id, quantity, use_old_qty, use_stock_qty, unit_price, status)
                VALUES (?, ?, ?, ?, ?, ?, 1)
                """, scenario.batchId, selectionId, quantity, useOldQty, useStockQty, new BigDecimal(price));
        long itemId = number("SELECT id FROM order_item WHERE batch_id = ? AND selection_id = ?",
                scenario.batchId, selectionId);
        itemIds.add(itemId);
        scenario.items.add(itemId);
        return itemId;
    }

    private String token(long userId) {
        return jwt.createToken(userId, "STUDENT");
    }

    private StudentOrderDTO dto(long itemId, int bookType) {
        StudentOrderDTO dto = new StudentOrderDTO();
        dto.setOrderItemId(itemId);
        dto.setBookType(bookType);
        return dto;
    }

    private <T> T withUser(long userId, String role, Supplier<T> body) {
        UserContext.set(new LoginUser(userId, role));
        try {
            return body.get();
        } finally {
            UserContext.clear();
        }
    }

    private void asUser(long userId, String role, Runnable body) {
        withUser(userId, role, () -> {
            body.run();
            return null;
        });
    }

    private Long chooseAs(long userId, long itemId, int bookType) {
        return withUser(userId, "STUDENT", () -> service.choose(dto(itemId, bookType)));
    }

    private void changeAs(long userId, long recordId, int bookType) {
        asUser(userId, "STUDENT", () -> service.changeBookType(recordId, bookType));
    }

    private void cancelAs(long userId, long recordId) {
        asUser(userId, "STUDENT", () -> service.cancel(recordId));
    }

    private void payAs(long userId, long recordId) {
        asUser(userId, "STUDENT", () -> service.pay(recordId));
    }

    private BizException assertBiz(String messagePart, Runnable action) {
        BizException error = assertThrows(BizException.class, action::run);
        if (messagePart != null) {
            assertTrue(error.getMessage().contains(messagePart),
                    "expected message containing '" + messagePart + "' but was '" + error.getMessage() + "'");
        }
        return error;
    }

    private JsonNode api(String token, MockHttpServletRequestBuilder request, Object body) throws Exception {
        if (body != null) {
            request.contentType("application/json").content(json.writeValueAsBytes(body));
        }
        MvcResult result = mvc.perform(request.header("Authorization", "Bearer " + token)).andReturn();
        String raw = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertEquals(200, result.getResponse().getStatus(), raw);
        return json.readTree(raw);
    }

    private JsonNode ok(String token, MockHttpServletRequestBuilder request, Object body) throws Exception {
        JsonNode result = api(token, request, body);
        assertEquals(200, result.path("code").asInt(), result.toString());
        return result.path("data");
    }

    private JsonNode byId(JsonNode rows, long id) {
        for (JsonNode row : rows) {
            if (row.path("id").asLong() == id) {
                return row;
            }
        }
        fail("row with id " + id + " not found in " + rows);
        return null;
    }

    private void assertDecimal(String expected, JsonNode node, String label) {
        assertNotNull(node, label + " is missing");
        assertTrue(node.isNumber(), label + " is not numeric: " + node);
        assertEquals(0, new BigDecimal(expected).compareTo(node.decimalValue()),
                label + " expected " + expected + " but was " + node.decimalValue());
    }

    private void assertDbMoney(String expected, long recordId) {
        BigDecimal actual = db.queryForObject(
                "SELECT pay_amount FROM student_textbook WHERE id = ?", BigDecimal.class, recordId);
        assertNotNull(actual);
        assertEquals(0, new BigDecimal(expected).compareTo(actual),
                "stored pay_amount expected " + expected + " but was " + actual);
    }

    @Test
    void stalePaymentConfirmationDoesNotChargeNewBookPrice() throws Exception {
        Scenario s = openScenario(LocalDateTime.now().plusHours(1));
        long item = addItem(s, "42.01", 2, 1, 1);
        long student = addUser(s.classId, "STUDENT", 1);
        long record = chooseAs(student, item, 2);
        changeAs(student, record, 1);
        String uri = ORDERS + "/" + record + "/pay";
        for (var quote : List.of(Map.of("bookType", 1, "amountDue", "21.01"),
                Map.of("bookType", 2, "amountDue", "42.01"), Map.of("bookType", 1))) {
            var reject = api(token(student), post(uri), quote);
            assertEquals(400, reject.path("code").asInt(), reject.toString());
            assertEquals(0, number("SELECT pay_status FROM student_textbook WHERE id=?", record));
        }
        ok(token(student), post(uri), Map.of("bookType", 1, "amountDue", "42.01"));
        assertDbMoney("42.01", record);
    }

    @Test
    void previousClassOrdersAreVisibleButReadOnly() throws Exception {
        Scenario s = openScenario(LocalDateTime.now().plusHours(1));
        long item = addItem(s, "42.01", 2, 1, 1);
        long student = addUser(s.classId, "STUDENT", 1);
        long record = chooseAs(student, item, 1);
        db.update("UPDATE sys_user SET class_id=? WHERE id=?", createClass(), student);
        var history = ok(token(student), get(ORDERS), null);
        assertFalse(byId(history, record).path("actionable").asBoolean(true));
    }

    @Test
    void serverPricesUseHalfUpInPendingMyOrdersAndStoredPayment() throws Exception {
        Scenario scenario = openScenario(LocalDateTime.now().plusHours(1));
        long itemA = addItem(scenario, "42.01", 5, 2, 1);
        long itemB = addItem(scenario, "49.91", 5, 2, 1);
        long s1 = addUser(scenario.classId, "STUDENT", 1);
        long s2 = addUser(scenario.classId, "STUDENT", 1);
        long s3 = addUser(scenario.classId, "STUDENT", 1);
        long s4 = addUser(scenario.classId, "STUDENT", 1);

        JsonNode pending = ok(token(s1), get(PENDING), null);
        JsonNode pendingA = byId(pending, itemA);
        assertDecimal("42.01", pendingA.get("newPrice"), "pending A newPrice");
        assertDecimal("21.01", pendingA.get("oldPrice"), "pending A oldPrice");
        assertEquals(3, pendingA.path("newRemain").asInt(-1));
        assertEquals(2, pendingA.path("oldRemain").asInt(-1));
        JsonNode pendingB = byId(pending, itemB);
        assertDecimal("49.91", pendingB.get("newPrice"), "pending B newPrice");
        assertDecimal("24.96", pendingB.get("oldPrice"), "pending B oldPrice");
        assertEquals(3, pendingB.path("newRemain").asInt(-1));

        JsonNode summary = ok(token(s1), get(SUMMARY), null);
        assertEquals("AVAILABLE", summary.path("state").asText(), summary.toString());
        JsonNode summaryA = byId(summary.path("items"), itemA);
        assertDecimal("42.01", summaryA.get("newPrice"), "summary A newPrice");
        assertDecimal("21.01", summaryA.get("oldPrice"), "summary A oldPrice");
        assertEquals(3, summaryA.path("newRemain").asInt(-1));

        // Tampered price fields in requests must be ignored; payment is computed on the server.
        Map<String, Object> tamperedChoose = Map.of(
                "orderItemId", itemA, "bookType", 2,
                "price", new BigDecimal("0.01"), "unitPrice", new BigDecimal("0.01"),
                "amountDue", new BigDecimal("0.01"), "payAmount", new BigDecimal("0.01"));
        long rec1 = ok(token(s1), post(ORDERS), tamperedChoose).path("id").asLong();
        JsonNode mine1 = byId(ok(token(s1), get(ORDERS), null), rec1);
        assertDecimal("42.01", mine1.get("newPrice"), "myOrders newPrice");
        assertDecimal("21.01", mine1.get("oldPrice"), "myOrders oldPrice");
        assertDecimal("21.01", mine1.get("amountDue"), "myOrders old amountDue");
        assertTrue(mine1.path("actionable").isBoolean(), "actionable must be boolean: " + mine1);
        assertTrue(mine1.path("actionable").asBoolean());
        ok(token(s1), post(ORDERS + "/" + rec1 + "/pay"),
                Map.of("amount", 0.01, "payAmount", 0.01, "price", 0.01));
        assertDbMoney("21.01", rec1);

        long rec2 = chooseAs(s2, itemA, 1);
        payAs(s2, rec2);
        assertDbMoney("42.01", rec2);

        long rec3 = chooseAs(s3, itemB, 2);
        payAs(s3, rec3);
        assertDbMoney("24.96", rec3);

        long rec4 = chooseAs(s4, itemB, 1);
        payAs(s4, rec4);
        assertDbMoney("49.91", rec4);

        JsonNode paidMine = byId(ok(token(s1), get(ORDERS), null), rec1);
        assertFalse(paidMine.path("actionable").asBoolean(true));
        assertDecimal("21.01", paidMine.get("payAmount"), "myOrders payAmount");

        JsonNode newMine = byId(ok(token(s2), get(ORDERS), null), rec2);
        assertDecimal("42.01", newMine.get("newPrice"), "new myOrders newPrice");
        assertDecimal("21.01", newMine.get("oldPrice"), "new myOrders oldPrice");
        assertDecimal("42.01", newMine.get("amountDue"), "new myOrders amountDue");
        assertFalse(newMine.path("actionable").asBoolean(true));

        JsonNode oldMine = byId(ok(token(s3), get(ORDERS), null), rec3);
        assertDecimal("24.96", oldMine.get("amountDue"), "49.91 old myOrders amountDue");
        JsonNode newestMine = byId(ok(token(s4), get(ORDERS), null), rec4);
        assertDecimal("49.91", newestMine.get("amountDue"), "49.91 new myOrders amountDue");

        JsonNode after = ok(token(s4), get(PENDING), null);
        JsonNode afterA = byId(after, itemA);
        assertEquals(2, afterA.path("newRemain").asInt(-1));
        assertEquals(1, afterA.path("oldRemain").asInt(-1));
        JsonNode afterB = byId(after, itemB);
        assertEquals(2, afterB.path("newRemain").asInt(-1));
        assertEquals(1, afterB.path("oldRemain").asInt(-1));
    }

    @Test
    void pendingSummaryReportsAvailableThenAllChosenAndUnboundClassError() throws Exception {
        Scenario scenario = openScenario(LocalDateTime.now().plusHours(1));
        long first = addItem(scenario, "40.00", 5, 2, 1);
        long second = addItem(scenario, "50.00", 5, 2, 1);
        long student = addUser(scenario.classId, "STUDENT", 1);

        JsonNode available = ok(token(student), get(SUMMARY), null);
        assertEquals("AVAILABLE", available.path("state").asText(), available.toString());
        assertEquals(2, available.path("items").size());
        assertFalse(available.path("message").asText("").isBlank());

        chooseAs(student, first, 1);
        JsonNode partly = ok(token(student), get(SUMMARY), null);
        assertEquals("AVAILABLE", partly.path("state").asText(), partly.toString());
        assertEquals(2, partly.path("items").size());

        chooseAs(student, second, 2);
        JsonNode all = ok(token(student), get(SUMMARY), null);
        assertEquals("ALL_CHOSEN", all.path("state").asText(), all.toString());
        assertEquals(2, all.path("items").size());
        assertFalse(all.path("message").asText("").isBlank());
        assertEquals(2, ok(token(student), get(PENDING), null).size());

        long unbound = addUser(null, "STUDENT", 1);
        JsonNode pendingResult = api(token(unbound), get(PENDING), null);
        assertEquals(400, pendingResult.path("code").asInt(), pendingResult.toString());
        assertTrue(pendingResult.path("msg").asText().contains("未绑定班级"), pendingResult.toString());
        JsonNode summaryResult = api(token(unbound), get(SUMMARY), null);
        assertEquals(400, summaryResult.path("code").asInt(), summaryResult.toString());
        assertTrue(summaryResult.path("msg").asText().contains("未绑定班级"), summaryResult.toString());
    }

    @Test
    void pendingSummaryCoversNoBooksClosedAndExpiredHistory() throws Exception {
        long emptyClass = createClass();
        long emptyStudent = addUser(emptyClass, "STUDENT", 1);
        JsonNode none = ok(token(emptyStudent), get(SUMMARY), null);
        assertEquals("NO_BOOKS", none.path("state").asText(), none.toString());
        assertEquals(0, none.path("items").size());
        assertFalse(none.path("message").asText("").isBlank());
        assertEquals(0, ok(token(emptyStudent), get(PENDING), null).size());

        Scenario closed = openScenario(LocalDateTime.now().plusHours(1));
        addItem(closed, "31.00", 5, 2, 1);
        long closedStudent = addUser(closed.classId, "STUDENT", 1);
        db.update("UPDATE order_batch SET status = 2 WHERE id = ?", closed.batchId);
        JsonNode closedSummary = ok(token(closedStudent), get(SUMMARY), null);
        assertEquals("READ_ONLY_EXPIRED", closedSummary.path("state").asText(), closedSummary.toString());
        assertEquals(0, closedSummary.path("items").size());
        assertEquals(0, ok(token(closedStudent), get(PENDING), null).size());

        Scenario expired = openScenario(LocalDateTime.now().plusHours(1));
        long expiredItem = addItem(expired, "32.00", 5, 2, 1);
        long expiredStudent = addUser(expired.classId, "STUDENT", 1);
        long historical = chooseAs(expiredStudent, expiredItem, 1);
        db.update("UPDATE order_batch SET deadline = ? WHERE id = ?",
                Timestamp.valueOf(LocalDateTime.now().minusSeconds(2)), expired.batchId);
        JsonNode expiredSummary = ok(token(expiredStudent), get(SUMMARY), null);
        assertEquals("READ_ONLY_EXPIRED", expiredSummary.path("state").asText(), expiredSummary.toString());
        assertEquals(0, expiredSummary.path("items").size());
        assertEquals(0, ok(token(expiredStudent), get(PENDING), null).size());
        JsonNode history = byId(ok(token(expiredStudent), get(ORDERS), null), historical);
        assertFalse(history.path("actionable").asBoolean(true), history.toString());
    }

    @Test
    void deadlineRejectsEveryMutatorAndKeepsHistoryReadOnly() throws Exception {
        Scenario scenario = openScenario(LocalDateTime.now().plusHours(1));
        long firstItem = addItem(scenario, "42.01", 5, 2, 1);
        long secondItem = addItem(scenario, "49.91", 5, 2, 1);
        long owner = addUser(scenario.classId, "STUDENT", 1);
        long other = addUser(scenario.classId, "STUDENT", 1);
        long recordId = chooseAs(owner, firstItem, service.BOOK_NEW);

        db.update("UPDATE order_batch SET deadline = ? WHERE id = ?",
                Timestamp.valueOf(LocalDateTime.now().minusSeconds(2)), scenario.batchId);

        assertBiz("截止", () -> chooseAs(other, secondItem, service.BOOK_OLD));
        assertBiz("截止", () -> changeAs(owner, recordId, service.BOOK_NEW));
        assertBiz("截止", () -> changeAs(owner, recordId, service.BOOK_OLD));
        assertBiz("截止", () -> cancelAs(owner, recordId));
        assertBiz("截止", () -> payAs(owner, recordId));

        assertEquals(1, number("SELECT COUNT(*) FROM student_textbook WHERE id = ?", recordId));
        assertEquals(service.BOOK_NEW, number("SELECT book_type FROM student_textbook WHERE id = ?", recordId));
        assertEquals(0, number("SELECT pay_status FROM student_textbook WHERE id = ?", recordId));
        assertEquals(0, number("SELECT COUNT(*) FROM student_textbook WHERE student_id = ?", other));
        assertEquals(0, ok(token(other), get(PENDING), null).size());

        JsonNode summary = ok(token(owner), get(SUMMARY), null);
        assertEquals("READ_ONLY_EXPIRED", summary.path("state").asText(), summary.toString());
        assertEquals(0, summary.path("items").size());
        JsonNode history = byId(ok(token(owner), get(ORDERS), null), recordId);
        assertTrue(history.path("actionable").isBoolean(), history.toString());
        assertFalse(history.path("actionable").asBoolean());
        assertDecimal("42.01", history.get("amountDue"), "expired history amountDue");
        assertDecimal("42.01", history.get("newPrice"), "expired history newPrice");
        assertDecimal("21.01", history.get("oldPrice"), "expired history oldPrice");
    }

    @Test
    void closedBatchRejectsEveryMutatorBeforeDeadlineAndIsReadOnly() throws Exception {
        Scenario scenario = openScenario(LocalDateTime.now().plusHours(1));
        long firstItem = addItem(scenario, "42.01", 5, 2, 1);
        long secondItem = addItem(scenario, "49.91", 5, 2, 1);
        long owner = addUser(scenario.classId, "STUDENT", 1);
        long other = addUser(scenario.classId, "STUDENT", 1);
        long recordId = chooseAs(owner, firstItem, service.BOOK_NEW);
        db.update("UPDATE order_batch SET status = 2 WHERE id = ?", scenario.batchId);

        assertBiz(null, () -> chooseAs(other, secondItem, service.BOOK_OLD));
        assertBiz(null, () -> changeAs(owner, recordId, service.BOOK_OLD));
        assertBiz(null, () -> cancelAs(owner, recordId));
        assertBiz(null, () -> payAs(owner, recordId));

        assertEquals(1, number("SELECT COUNT(*) FROM student_textbook WHERE id = ?", recordId));
        assertEquals(service.BOOK_NEW, number("SELECT book_type FROM student_textbook WHERE id = ?", recordId));
        assertEquals(0, number("SELECT pay_status FROM student_textbook WHERE id = ?", recordId));
        assertEquals(0, number("SELECT COUNT(*) FROM student_textbook WHERE student_id = ?", other));
        assertEquals(0, ok(token(other), get(PENDING), null).size());
        assertEquals("READ_ONLY_EXPIRED", ok(token(owner), get(SUMMARY), null).path("state").asText());
    }

    @Test
    void unboundStudentCannotChooseQueryPendingOrCancelExistingRecord() throws Exception {
        Scenario scenario = openScenario(LocalDateTime.now().plusHours(1));
        long firstItem = addItem(scenario, "42.01", 5, 2, 1);
        long secondItem = addItem(scenario, "49.91", 5, 2, 1);
        long boundStudent = addUser(scenario.classId, "STUDENT", 1);
        long recordId = chooseAs(boundStudent, firstItem, service.BOOK_NEW);
        long unboundNew = addUser(null, "STUDENT", 1);

        assertBiz("未绑定班级", () -> chooseAs(unboundNew, secondItem, service.BOOK_NEW));
        JsonNode pendingResult = api(token(unboundNew), get(PENDING), null);
        assertEquals(400, pendingResult.path("code").asInt(), pendingResult.toString());
        assertTrue(pendingResult.path("msg").asText().contains("未绑定班级"), pendingResult.toString());
        JsonNode summaryResult = api(token(unboundNew), get(SUMMARY), null);
        assertEquals(400, summaryResult.path("code").asInt(), summaryResult.toString());
        assertTrue(summaryResult.path("msg").asText().contains("未绑定班级"), summaryResult.toString());

        db.update("UPDATE sys_user SET class_id = NULL WHERE id = ?", boundStudent);
        JsonNode history = byId(ok(token(boundStudent), get(ORDERS), null), recordId);
        assertEquals(recordId, history.path("id").asLong());

        assertBiz("未绑定班级", () -> changeAs(boundStudent, recordId, service.BOOK_OLD));
        assertBiz("未绑定班级", () -> cancelAs(boundStudent, recordId));
        assertBiz("未绑定班级", () -> payAs(boundStudent, recordId));

        assertEquals(1, number("SELECT COUNT(*) FROM student_textbook WHERE id = ?", recordId));
        assertEquals(service.BOOK_NEW, number("SELECT book_type FROM student_textbook WHERE id = ?", recordId));
        assertEquals(0, number("SELECT pay_status FROM student_textbook WHERE id = ?", recordId));
    }

    @Test
    void disabledStudentCannotChooseChangeCancelOrPay() throws Exception {
        Scenario scenario = openScenario(LocalDateTime.now().plusHours(1));
        long firstItem = addItem(scenario, "42.01", 5, 2, 1);
        long secondItem = addItem(scenario, "49.91", 5, 2, 1);
        long student = addUser(scenario.classId, "STUDENT", 1);
        long recordId = chooseAs(student, firstItem, service.BOOK_NEW);
        db.update("UPDATE sys_user SET status = 0 WHERE id = ?", student);

        assertBiz("禁用", () -> chooseAs(student, secondItem, service.BOOK_NEW));
        assertBiz("禁用", () -> changeAs(student, recordId, service.BOOK_OLD));
        assertBiz("禁用", () -> cancelAs(student, recordId));
        assertBiz("禁用", () -> payAs(student, recordId));

        assertEquals(1, number("SELECT COUNT(*) FROM student_textbook WHERE id = ?", recordId));
        assertEquals(service.BOOK_NEW, number("SELECT book_type FROM student_textbook WHERE id = ?", recordId));
        assertEquals(0, number("SELECT pay_status FROM student_textbook WHERE id = ?", recordId));
        assertEquals(0, number("SELECT COUNT(*) FROM student_textbook WHERE order_item_id = ?", secondItem));
    }

    @Test
    void nonStudentRoleCannotQueryOrMutateEvenWithACurrentStudentClaimToken() throws Exception {
        Scenario scenario = openScenario(LocalDateTime.now().plusHours(1));
        long firstItem = addItem(scenario, "42.01", 5, 2, 1);
        long secondItem = addItem(scenario, "49.91", 5, 2, 1);
        long staff = addUser(scenario.classId, "TEACHER", 1);
        String staffToken = token(staff);

        assertBiz("学生", () -> chooseAs(staff, firstItem, service.BOOK_NEW));
        assertBiz("学生", () -> asUser(staff, "STUDENT", () -> service.pendingItems()));
        JsonNode httpResult = api(staffToken, post(ORDERS), Map.of("orderItemId", firstItem, "bookType", 1));
        assertNotEquals(200, httpResult.path("code").asInt(), httpResult.toString());
        assertEquals(0, number("SELECT COUNT(*) FROM student_textbook WHERE student_id = ?", staff));

        long student = addUser(scenario.classId, "STUDENT", 1);
        long recordId = chooseAs(student, firstItem, service.BOOK_NEW);
        db.update("UPDATE sys_user SET role = 'TEACHER' WHERE id = ?", student);
        assertBiz("学生", () -> changeAs(student, recordId, service.BOOK_OLD));
        assertBiz("学生", () -> cancelAs(student, recordId));
        assertBiz("学生", () -> payAs(student, recordId));
        assertEquals(1, number("SELECT COUNT(*) FROM student_textbook WHERE id = ?", recordId));
        assertEquals(service.BOOK_NEW, number("SELECT book_type FROM student_textbook WHERE id = ?", recordId));
        assertEquals(0, number("SELECT pay_status FROM student_textbook WHERE id = ?", recordId));
        assertEquals(0, number("SELECT COUNT(*) FROM student_textbook WHERE student_id = ? AND order_item_id = ?",
                student, secondItem));
    }

    @Test
    void newSupplyQuotaIncludesGeneratedPurchaseAndTotalCannotExceedQuantity() throws Exception {
        Scenario scenario = openScenario(LocalDateTime.now().plusHours(1));
        long itemId = addItem(scenario, "30.00", 3, 1, 1);
        assertEquals(1, number("SELECT purchase_qty FROM order_item WHERE id = ?", itemId));
        long s1 = addUser(scenario.classId, "STUDENT", 1);
        long s2 = addUser(scenario.classId, "STUDENT", 1);
        long s3 = addUser(scenario.classId, "STUDENT", 1);
        long s4 = addUser(scenario.classId, "STUDENT", 1);
        long s5 = addUser(scenario.classId, "STUDENT", 1);

        chooseAs(s1, itemId, service.BOOK_OLD);
        chooseAs(s2, itemId, service.BOOK_NEW);
        chooseAs(s3, itemId, service.BOOK_NEW);
        assertEquals(3, number("SELECT COUNT(*) FROM student_textbook WHERE order_item_id = ?", itemId));
        assertEquals(2, number("SELECT COUNT(*) FROM student_textbook WHERE order_item_id = ? AND book_type = 1", itemId));
        assertEquals(1, number("SELECT COUNT(*) FROM student_textbook WHERE order_item_id = ? AND book_type = 2", itemId));

        assertBiz("名额已满", () -> chooseAs(s4, itemId, service.BOOK_NEW));
        assertBiz("名额已满", () -> chooseAs(s5, itemId, service.BOOK_OLD));
        assertEquals(3, number("SELECT COUNT(*) FROM student_textbook WHERE order_item_id = ?", itemId));
        assertEquals(0, number("SELECT COUNT(*) FROM student_textbook WHERE student_id IN (?, ?)", s4, s5));

        JsonNode pending = byId(ok(token(s4), get(PENDING), null), itemId);
        assertEquals(0, pending.path("newRemain").asInt(-1));
        assertEquals(0, pending.path("oldRemain").asInt(-1));
        assertEquals(2, pending.path("newChosenCount").asInt());
        assertEquals(1, pending.path("oldChosenCount").asInt());
    }

    @Test
    void switchingBookTypesHonorsQuotasAndReleasesOnlyTheSlotActuallyHeld() {
        Scenario scenario = openScenario(LocalDateTime.now().plusHours(1));
        long itemId = addItem(scenario, "45.00", 2, 1, 1);
        long s1 = addUser(scenario.classId, "STUDENT", 1);
        long s2 = addUser(scenario.classId, "STUDENT", 1);
        long s3 = addUser(scenario.classId, "STUDENT", 1);
        long rec1 = chooseAs(s1, itemId, service.BOOK_NEW);
        long rec2 = chooseAs(s2, itemId, service.BOOK_OLD);

        assertBiz("名额已满", () -> changeAs(s1, rec1, service.BOOK_OLD));
        assertEquals(service.BOOK_NEW, number("SELECT book_type FROM student_textbook WHERE id = ?", rec1));
        assertBiz("名额已满", () -> changeAs(s2, rec2, service.BOOK_NEW));
        assertEquals(service.BOOK_OLD, number("SELECT book_type FROM student_textbook WHERE id = ?", rec2));

        cancelAs(s2, rec2);
        assertEquals(0, number("SELECT COUNT(*) FROM student_textbook WHERE id = ?", rec2));
        changeAs(s1, rec1, service.BOOK_OLD);
        assertEquals(service.BOOK_OLD, number("SELECT book_type FROM student_textbook WHERE id = ?", rec1));

        long rec3 = chooseAs(s3, itemId, service.BOOK_NEW);
        assertBiz("名额已满", () -> changeAs(s1, rec1, service.BOOK_NEW));
        assertEquals(service.BOOK_OLD, number("SELECT book_type FROM student_textbook WHERE id = ?", rec1));

        cancelAs(s3, rec3);
        changeAs(s1, rec1, service.BOOK_NEW);
        assertEquals(service.BOOK_NEW, number("SELECT book_type FROM student_textbook WHERE id = ?", rec1));
        long rec2Again = chooseAs(s2, itemId, service.BOOK_OLD);
        assertTrue(rec2Again > 0);
        assertEquals(2, number("SELECT COUNT(*) FROM student_textbook WHERE order_item_id = ?", itemId));
        assertEquals(1, number("SELECT COUNT(*) FROM student_textbook WHERE order_item_id = ? AND book_type = 1", itemId));
        assertEquals(1, number("SELECT COUNT(*) FROM student_textbook WHERE order_item_id = ? AND book_type = 2", itemId));
    }

    private record Outcome<T>(boolean success, T value, Throwable error) {
    }

    private <T> Future<Outcome<T>> race(ExecutorService executor, CountDownLatch ready, long userId, Callable<T> body) {
        return executor.submit(() -> {
            ready.countDown();
            UserContext.set(new LoginUser(userId, "STUDENT"));
            try {
                return new Outcome<>(true, body.call(), null);
            } catch (Throwable error) {
                return new Outcome<>(false, null, error);
            } finally {
                UserContext.clear();
            }
        });
    }

    private <T> Outcome<T> await(Future<Outcome<T>> future) throws Exception {
        return future.get(30, TimeUnit.SECONDS);
    }

    private void assertBusinessOutcome(Outcome<?> outcome, String messagePart) {
        assertFalse(outcome.success(), "expected business rejection but operation succeeded");
        assertInstanceOf(BizException.class, outcome.error(),
                "expected BizException but was " + outcome.error());
        if (messagePart != null) {
            assertTrue(outcome.error().getMessage().contains(messagePart),
                    "expected message containing '" + messagePart + "' but was '"
                            + outcome.error().getMessage() + "'");
        }
    }

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Exception;
    }

    private void withRowLocks(long itemId, Long recordId, ThrowingRunnable whileLocked) throws Exception {
        ExecutorService locker = Executors.newSingleThreadExecutor();
        CountDownLatch held = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Future<?> lockFuture = locker.submit(() -> {
            TransactionTemplate tx = new TransactionTemplate(transactionManager);
            tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            tx.execute(status -> {
                List<Long> item = db.queryForList(
                        "SELECT id FROM order_item WHERE id = ? FOR UPDATE", Long.class, itemId);
                assertEquals(1, item.size(), "locker could not find order item");
                if (recordId != null) {
                    List<Long> record = db.queryForList(
                            "SELECT id FROM student_textbook WHERE id = ? FOR UPDATE", Long.class, recordId);
                    assertEquals(1, record.size(), "locker could not find student record");
                }
                held.countDown();
                try {
                    if (!release.await(30, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("test failed to release row locks");
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("test lock interrupted", e);
                }
                return null;
            });
        });
        try {
            assertTrue(held.await(10, TimeUnit.SECONDS), "test locker did not acquire row locks");
            whileLocked.run();
        } finally {
            release.countDown();
            lockFuture.get(30, TimeUnit.SECONDS);
            locker.shutdownNow();
        }
    }

    @Test
    void twoStudentsRacingForLastOldCopyHaveOneWinnerAndLoserMakesNoChange() throws Exception {
        Scenario scenario = openScenario(LocalDateTime.now().plusHours(1));
        long itemId = addItem(scenario, "33.33", 2, 1, 0);
        long s1 = addUser(scenario.classId, "STUDENT", 1);
        long s2 = addUser(scenario.classId, "STUDENT", 1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch ready = new CountDownLatch(2);
            final Future<Outcome<Long>>[] holders = new Future[2];
            boolean[] completedDuringHold = {false};
            withRowLocks(itemId, null, () -> {
                holders[0] = race(executor, ready, s1, () -> service.choose(dto(itemId, service.BOOK_OLD)));
                holders[1] = race(executor, ready, s2, () -> service.choose(dto(itemId, service.BOOK_OLD)));
                assertTrue(ready.await(10, TimeUnit.SECONDS));
                Thread.sleep(350);
                completedDuringHold[0] = holders[0].isDone() || holders[1].isDone();
            });
            Outcome<Long> first = await(holders[0]);
            Outcome<Long> second = await(holders[1]);
            int successes = (first.success() ? 1 : 0) + (second.success() ? 1 : 0);
            assertEquals(1, successes, "exactly one last-old-copy choose must succeed: " + first + " / " + second);
            Outcome<Long> loser = first.success() ? second : first;
            assertBusinessOutcome(loser, "名额已满");
            long winnerId = first.success() ? s1 : s2;
            long loserId = first.success() ? s2 : s1;

            assertEquals(1, number("SELECT COUNT(*) FROM student_textbook WHERE order_item_id = ?", itemId));
            assertEquals(1, number("SELECT COUNT(*) FROM student_textbook WHERE order_item_id = ? AND student_id = ?",
                    itemId, winnerId));
            assertEquals(0, number("SELECT COUNT(*) FROM student_textbook WHERE order_item_id = ? AND student_id = ?",
                    itemId, loserId));
            assertEquals(1, number("SELECT COUNT(*) FROM student_textbook WHERE order_item_id = ? AND book_type = 2", itemId));
            JsonNode pending = byId(ok(token(loserId), get(PENDING), null), itemId);
            assertEquals(0, pending.path("oldRemain").asInt(-1));
            assertEquals(1, pending.path("oldChosenCount").asInt());
            assertEquals(1, pending.path("newRemain").asInt(-1));
            assertFalse(completedDuringHold[0], "mutators must wait on the per-item row lock");
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void concurrentDuplicateChooseProducesOneRecordAndOneBusinessRejection() throws Exception {
        Scenario scenario = openScenario(LocalDateTime.now().plusHours(1));
        long itemId = addItem(scenario, "55.55", 5, 2, 1);
        long student = addUser(scenario.classId, "STUDENT", 1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch ready = new CountDownLatch(2);
            final Future<Outcome<Long>>[] holders = new Future[2];
            boolean[] completedDuringHold = {false};
            withRowLocks(itemId, null, () -> {
                holders[0] = race(executor, ready, student, () -> service.choose(dto(itemId, service.BOOK_NEW)));
                holders[1] = race(executor, ready, student, () -> service.choose(dto(itemId, service.BOOK_NEW)));
                assertTrue(ready.await(10, TimeUnit.SECONDS));
                Thread.sleep(350);
                completedDuringHold[0] = holders[0].isDone() || holders[1].isDone();
            });
            Outcome<Long> first = await(holders[0]);
            Outcome<Long> second = await(holders[1]);
            int successes = (first.success() ? 1 : 0) + (second.success() ? 1 : 0);
            assertEquals(1, successes, "only one duplicate choose may succeed: " + first + " / " + second);
            Outcome<Long> loser = first.success() ? second : first;
            assertBusinessOutcome(loser, "已选过");
            assertEquals(1, number("SELECT COUNT(*) FROM student_textbook WHERE order_item_id = ? AND student_id = ?",
                    itemId, student));
            assertFalse(completedDuringHold[0], "mutators must wait on the per-item row lock");
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void changeAndPayRaceEndsWithBookTypeAndServerPriceConsistent() throws Exception {
        Scenario scenario = openScenario(LocalDateTime.now().plusHours(1));
        long itemId = addItem(scenario, "49.91", 5, 2, 1);
        long student = addUser(scenario.classId, "STUDENT", 1);
        long recordId = chooseAs(student, itemId, service.BOOK_NEW);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch ready = new CountDownLatch(2);
            final Future<Outcome<Boolean>>[] holders = new Future[2];
            boolean[] completedDuringHold = {false};
            withRowLocks(itemId, recordId, () -> {
                holders[0] = race(executor, ready, student, () -> {
                    service.changeBookType(recordId, service.BOOK_OLD);
                    return true;
                });
                Thread.sleep(150);
                holders[1] = race(executor, ready, student, () -> {
                    service.pay(recordId);
                    return true;
                });
                assertTrue(ready.await(10, TimeUnit.SECONDS));
                Thread.sleep(350);
                completedDuringHold[0] = holders[0].isDone() || holders[1].isDone();
            });
            Outcome<Boolean> change = await(holders[0]);
            Outcome<Boolean> pay = await(holders[1]);
            assertTrue(pay.success(), "pay must complete in either serial order: " + pay);

            long bookType = number("SELECT book_type FROM student_textbook WHERE id = ?", recordId);
            long payStatus = number("SELECT pay_status FROM student_textbook WHERE id = ?", recordId);
            BigDecimal amount = db.queryForObject(
                    "SELECT pay_amount FROM student_textbook WHERE id = ?", BigDecimal.class, recordId);
            assertEquals(1, payStatus);
            assertNotNull(amount);
            if (bookType == service.BOOK_NEW) {
                assertBusinessOutcome(change, null);
                assertEquals(0, new BigDecimal("49.91").compareTo(amount),
                        "paid new book must store 49.91 but was " + amount);
            } else if (bookType == service.BOOK_OLD) {
                assertTrue(change.success(), "old paid record requires change to have succeeded first: " + change);
                assertEquals(0, new BigDecimal("24.96").compareTo(amount),
                        "paid old book must store HALF_UP 24.96 but was " + amount);
            } else {
                fail("unexpected book type " + bookType);
            }
            assertFalse(completedDuringHold[0], "change and pay must wait on the per-item row lock");
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void cancelAndPayRaceLeavesExactlyOneTerminalOutcome() throws Exception {
        Scenario scenario = openScenario(LocalDateTime.now().plusHours(1));
        long itemId = addItem(scenario, "49.91", 5, 2, 1);
        long student = addUser(scenario.classId, "STUDENT", 1);
        long recordId = chooseAs(student, itemId, service.BOOK_NEW);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch ready = new CountDownLatch(2);
            final Future<Outcome<Boolean>>[] holders = new Future[2];
            boolean[] completedDuringHold = {false};
            withRowLocks(itemId, recordId, () -> {
                holders[0] = race(executor, ready, student, () -> {
                    service.cancel(recordId);
                    return true;
                });
                Thread.sleep(150);
                holders[1] = race(executor, ready, student, () -> {
                    service.pay(recordId);
                    return true;
                });
                assertTrue(ready.await(10, TimeUnit.SECONDS));
                Thread.sleep(350);
                completedDuringHold[0] = holders[0].isDone() || holders[1].isDone();
            });
            Outcome<Boolean> cancel = await(holders[0]);
            Outcome<Boolean> pay = await(holders[1]);
            assertEquals(1, (cancel.success() ? 1 : 0) + (pay.success() ? 1 : 0),
                    "exactly one of cancel/pay may succeed: " + cancel + " / " + pay);
            long rows = number("SELECT COUNT(*) FROM student_textbook WHERE id = ?", recordId);
            if (cancel.success()) {
                assertBusinessOutcome(pay, null);
                assertEquals(0, rows);
            } else {
                assertBusinessOutcome(cancel, null);
                assertEquals(1, rows);
                assertEquals(1, number("SELECT pay_status FROM student_textbook WHERE id = ?", recordId));
                assertDbMoney("49.91", recordId);
            }
            assertFalse(completedDuringHold[0], "cancel and pay must wait on the per-item row lock");
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void retriesOfPayAndCancelAreRejectedWithoutDoubleSideEffects() {
        Scenario scenario = openScenario(LocalDateTime.now().plusHours(1));
        long itemId = addItem(scenario, "49.91", 5, 2, 1);
        long first = addUser(scenario.classId, "STUDENT", 1);
        long second = addUser(scenario.classId, "STUDENT", 1);
        long rec = chooseAs(first, itemId, service.BOOK_OLD);
        payAs(first, rec);
        assertDbMoney("24.96", rec);
        LocalDateTime paidAt = db.queryForObject(
                "SELECT pay_time FROM student_textbook WHERE id = ?", LocalDateTime.class, rec);

        assertBiz("已缴费", () -> payAs(first, rec));
        assertDbMoney("24.96", rec);
        assertEquals(paidAt, db.queryForObject(
                "SELECT pay_time FROM student_textbook WHERE id = ?", LocalDateTime.class, rec));
        assertEquals(1, number("SELECT COUNT(*) FROM student_textbook WHERE id = ?", rec));
        assertBiz("不能改选", () -> changeAs(first, rec, service.BOOK_NEW));
        assertBiz("不能取消", () -> cancelAs(first, rec));
        assertEquals(service.BOOK_OLD, number("SELECT book_type FROM student_textbook WHERE id = ?", rec));
        assertEquals(1, number("SELECT pay_status FROM student_textbook WHERE id = ?", rec));

        long cancelled = chooseAs(second, itemId, service.BOOK_NEW);
        cancelAs(second, cancelled);
        assertEquals(0, number("SELECT COUNT(*) FROM student_textbook WHERE id = ?", cancelled));
        assertBiz(null, () -> cancelAs(second, cancelled));
        assertBiz(null, () -> payAs(second, cancelled));
        assertEquals(0, number("SELECT COUNT(*) FROM student_textbook WHERE id = ?", cancelled));
        assertEquals(0, number("SELECT COUNT(*) FROM student_textbook WHERE order_item_id = ? AND student_id = ?",
                itemId, second));
    }

    @Test
    void changeBeforePayChargesServerPriceForTheNewBookType() throws Exception {
        Scenario scenario = openScenario(LocalDateTime.now().plusHours(1));
        long itemId = addItem(scenario, "49.91", 5, 2, 1);
        long student = addUser(scenario.classId, "STUDENT", 1);
        long rec = chooseAs(student, itemId, service.BOOK_NEW);
        changeAs(student, rec, service.BOOK_OLD);
        assertEquals(service.BOOK_OLD, number("SELECT book_type FROM student_textbook WHERE id = ?", rec));
        assertEquals(0, number("SELECT pay_status FROM student_textbook WHERE id = ?", rec));
        payAs(student, rec);
        assertDbMoney("24.96", rec);
        JsonNode history = byId(ok(token(student), get(ORDERS), null), rec);
        assertDecimal("24.96", history.get("amountDue"), "changed then paid amountDue");
        assertDecimal("49.91", history.get("newPrice"), "changed then paid newPrice");
        assertDecimal("24.96", history.get("oldPrice"), "changed then paid oldPrice");
    }
}
