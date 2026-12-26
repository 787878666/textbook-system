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
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

// 与 InventoryIntegrationTest 共用 INVENTORY_TEST_PORT 开关和独立测试库，不读取开发库或真实凭据。
@SpringBootTest(properties = "spring.datasource.url=jdbc:mysql://127.0.0.1:${INVENTORY_TEST_PORT}/textbook_d_test?serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true")
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "INVENTORY_TEST_PORT", matches = "[0-9]+")
@Transactional
class RecycleLookupTest {
    @Autowired MockMvc mvc;
    @Autowired JwtUtil jwt;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;
    String admin, student, other, isbn, secondIsbn;
    long studentId, otherId, book, second;
    static final String MINE = "/api/student/recycles";
    static final String ADMIN = "/api/admin/recycles";

    private long number(String sql, Object... args) {
        return db.queryForObject(sql, Long.class, args);
    }

    private long addStudent() {
        String name = UUID.randomUUID().toString();
        db.update("INSERT INTO sys_user(username,password,real_name,role) VALUES(?,'x','测试学生','STUDENT')", name);
        return number("SELECT id FROM sys_user WHERE username=?", name);
    }

    @BeforeEach
    void setup() {
        admin = jwt.createToken(number("SELECT MIN(id) FROM sys_user WHERE role='ADMIN'"), "ADMIN");
        studentId = addStudent();
        otherId = addStudent();
        student = jwt.createToken(studentId, "STUDENT");
        other = jwt.createToken(otherId, "STUDENT");
        isbn = UUID.randomUUID().toString().substring(0, 15);
        secondIsbn = isbn + "X";
        db.update("""
                INSERT INTO textbook(isbn,title,edition,publisher,price,status,new_stock,new_locked_stock)
                VALUES(?,'甲','第1版','实训',49.99,1,8,3),(?,'乙','第2版','实训',42,0,0,0)
                """, isbn, secondIsbn);
        book = number("SELECT id FROM textbook WHERE isbn=?", isbn);
        second = number("SELECT id FROM textbook WHERE isbn=?", secondIsbn);
    }

    private JsonNode call(String token, MockHttpServletRequestBuilder request, Object body, int code) throws Exception {
        if (body != null) request.contentType("application/json").content(json.writeValueAsBytes(body));
        var response = mvc.perform(request.header("Authorization", "Bearer " + token)).andReturn().getResponse();
        String raw = response.getContentAsString(StandardCharsets.UTF_8);
        if (response.getStatus() != 200) {
            assertEquals(403, code);
            assertEquals(403, response.getStatus(), raw);
        }
        JsonNode result = json.readTree(raw);
        assertEquals(code, result.path("code").asInt(), raw);
        return result;
    }

    private JsonNode ok(String token, MockHttpServletRequestBuilder request, Object body) throws Exception {
        return call(token, request, body, 200).path("data");
    }

    private Map<String, Object> line(long textbookId, int quantity) {
        return Map.of("textbookId", textbookId, "quantity", quantity);
    }

    private Map<String, Object> form(List<Map<String, Object>> items) {
        return Map.of("items", items);
    }

    private Map<String, Object> forStudent(long target, List<Map<String, Object>> items) {
        return Map.of("studentId", target, "items", items);
    }

    private long create(String token, String url, Map<String, Object> body) throws Exception {
        return ok(token, post(url), body).asLong();
    }

    private MockHttpServletRequestBuilder lookup(String url, Long studentId, Long excludeOrderId, long... textbookIds) {
        var request = get(url + "/conflicts");
        if (studentId != null) request.param("studentId", studentId.toString());
        if (excludeOrderId != null) request.param("excludeOrderId", excludeOrderId.toString());
        if (textbookIds.length > 0) {
            StringJoiner ids = new StringJoiner(",");
            for (long id : textbookIds) ids.add(String.valueOf(id));
            request.param("textbookIds", ids.toString());
        }
        return request;
    }

    private JsonNode conflictFor(JsonNode data, long textbookId) {
        for (JsonNode row : data) {
            if (row.path("textbookId").asLong() == textbookId) return row;
        }
        return fail("未返回教材 " + textbookId + " 的冲突：" + data);
    }

    @Test
    void studentGetsStructuredConflictsAndSubmitIsStillBlocked() throws Exception {
        long orderId = create(student, MINE, form(List.of(line(book, 2), line(second, 1))));
        String orderNo = ok(student, get(MINE + "/" + orderId), null).get("orderNo").asText();

        JsonNode data = ok(student, lookup(MINE, null, null, book, second), null);

        assertEquals(2, data.size());
        JsonNode first = conflictFor(data, book);
        assertEquals(orderId, first.path("orderId").asLong());
        assertEquals(orderNo, first.path("orderNo").asText());
        assertEquals("甲", first.path("title").asText());
        assertEquals(isbn, first.path("isbn").asText());
        assertEquals("第1版", first.path("edition").asText());
        assertEquals(2, first.path("quantity").asInt());
        JsonNode secondBook = conflictFor(data, second);
        assertEquals(orderId, secondBook.path("orderId").asLong());
        assertEquals("乙", secondBook.path("title").asText());
        assertEquals(1, secondBook.path("quantity").asInt());

        call(student, post(MINE), form(List.of(line(book, 1))), 400);
        assertEquals(1, number("SELECT COUNT(*) FROM recycle_order WHERE student_id=?", studentId));
    }

    @Test
    void multipleBooksReturnOnlyTheDuplicateItem() throws Exception {
        long ownOrder = create(student, MINE, form(List.of(line(book, 2))));
        create(other, MINE, form(List.of(line(second, 1))));

        JsonNode data = ok(student, lookup(MINE, null, null, book, second), null);

        assertEquals(1, data.size());
        assertEquals(ownOrder, conflictFor(data, book).path("orderId").asLong());
    }

    @Test
    void multiplePendingOrdersCanAllBeLocated() throws Exception {
        long firstOrder = create(student, MINE, form(List.of(line(book, 1))));
        long secondOrder = create(student, MINE, form(List.of(line(second, 3))));

        JsonNode data = ok(student, lookup(MINE, null, null, book, second), null);

        assertEquals(2, data.size());
        assertEquals(firstOrder, conflictFor(data, book).path("orderId").asLong());
        assertEquals(secondOrder, conflictFor(data, second).path("orderId").asLong());
        assertEquals(3, conflictFor(data, second).path("quantity").asInt());
        assertNotEquals(firstOrder, secondOrder);
    }

    @Test
    void editingExcludesOnlyItselfForStudentAndAdmin() throws Exception {
        long adminOrder = create(admin, ADMIN, forStudent(studentId, List.of(line(book, 2))));
        long selfOrder = create(student, MINE, form(List.of(line(second, 1))));

        assertEquals(0, ok(student, lookup(MINE, null, adminOrder, book), null).size());
        JsonNode studentAdded = ok(student, lookup(MINE, null, adminOrder, book, second), null);
        assertEquals(1, studentAdded.size());
        assertEquals(selfOrder, conflictFor(studentAdded, second).path("orderId").asLong());

        assertEquals(0, ok(admin, lookup(ADMIN, studentId, adminOrder, book), null).size());
        JsonNode adminAdded = ok(admin, lookup(ADMIN, studentId, adminOrder, book, second), null);
        assertEquals(1, adminAdded.size());
        assertEquals(selfOrder, conflictFor(adminAdded, second).path("orderId").asLong());
    }

    @Test
    void studentScopeCannotBeWidenedOrBypassedByExclusion() throws Exception {
        long victimOrder = create(student, MINE, form(List.of(line(book, 1))));

        assertEquals(0, ok(other, lookup(MINE, studentId, null, book), null).size());
        call(other, lookup(MINE, null, victimOrder, book), null, 404);
        call(student, lookup(ADMIN, studentId, null, book), null, 403);
        call(admin, lookup(MINE, studentId, null, book), null, 403);
    }

    @Test
    void adminLookupUsesSelectedStudentAndRejectsForeignExclusion() throws Exception {
        long firstOrder = create(student, MINE, form(List.of(line(book, 1))));
        long otherOrder = create(other, MINE, form(List.of(line(second, 1))));

        call(admin, lookup(ADMIN, null, null, book), null, 400);
        assertEquals(0, ok(admin, lookup(ADMIN, otherId, null, book), null).size());
        assertEquals(firstOrder, conflictFor(ok(admin, lookup(ADMIN, studentId, null, book), null), book)
                .path("orderId").asLong());
        JsonNode selected = ok(admin, lookup(ADMIN, otherId, null, book, second), null);
        assertEquals(1, selected.size());
        assertEquals(otherOrder, conflictFor(selected, second).path("orderId").asLong());

        call(admin, lookup(ADMIN, studentId, otherOrder, book, second), null, 400);
        call(admin, lookup(ADMIN, studentId, firstOrder, book), null, 403);
    }

    @Test
    void statsCountCompletedOrdersAndKeepAmounts() throws Exception {
        Object[][] rows = { { 0, 10, 0 }, { 1, 20, 12.5 }, { 2, 30, 20.5 } };
        for (Object[] row : rows) {
            db.update("""
                    INSERT INTO recycle_order(order_no,student_id,creator_id,status,estimated_amount,actual_amount)
                    VALUES(?,?,?,?,?,?)
                    """, UUID.randomUUID().toString().substring(0, 20), studentId, studentId,
                    row[0], row[1], row[2]);
        }

        JsonNode stats = ok(student, get(MINE + "/stats"), null);

        assertEquals(3, stats.path("total").asInt());
        assertEquals(1, stats.path("pending").asInt());
        assertEquals(1, stats.path("awaiting").asInt());
        assertEquals(1, stats.path("completed").asInt());
        assertEquals(12.5, stats.path("awaitingAmount").asDouble(), 0.001);
        assertEquals(20.5, stats.path("paidAmount").asDouble(), 0.001);
    }

    @Test
    void withdrawnOrderNoLongerAppearsInPendingLookup() throws Exception {
        long orderId = create(student, MINE, form(List.of(line(book, 1))));

        assertEquals(1, ok(student, lookup(MINE, null, null, book), null).size());
        ok(student, put(MINE + "/" + orderId + "/withdraw"), null);
        assertEquals(0, ok(student, lookup(MINE, null, null, book), null).size());
    }
}
