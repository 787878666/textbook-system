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

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

// 仅连接显式指定端口的隔离测试库；每个用例使用 UUID 夹具并由测试事务回滚。
@SpringBootTest(properties = "spring.datasource.url=jdbc:mysql://127.0.0.1:${INVENTORY_TEST_PORT}/textbook_d_test?serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true")
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "INVENTORY_TEST_PORT", matches = "[0-9]+")
@Transactional
class RecycleQuoteProtectionTest {
    @Autowired MockMvc mvc;
    @Autowired JwtUtil jwt;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;
    String admin, student, other;
    long studentId, otherId;

    static final String BOOKS = "/api/admin/textbooks";
    static final String MINE = "/api/student/recycles";
    static final String ADMIN = "/api/admin/recycles";

    private long number(String sql, Object... args) {
        return db.queryForObject(sql, Long.class, args);
    }

    private long addStudent() {
        String name = UUID.randomUUID().toString();
        db.update("INSERT INTO sys_user(username,password,real_name,role) VALUES(?,'x','回收测试学生','STUDENT')", name);
        return number("SELECT id FROM sys_user WHERE username=?", name);
    }

    private long addBook(String title, String edition, String price) {
        String isbn = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        db.update("""
                INSERT INTO textbook(isbn,title,edition,publisher,price,status,new_stock,new_locked_stock)
                VALUES(?,?,?,'回收测试',?,1,0,0)
                """, isbn, title, edition, new BigDecimal(price));
        return number("SELECT id FROM textbook WHERE isbn=?", isbn);
    }

    private void changeMaster(long textbookId, String title, String edition, String price) throws Exception {
        String isbn = db.queryForObject("SELECT isbn FROM textbook WHERE id=?", String.class, textbookId);
        ok(admin, put(BOOKS + "/" + textbookId), Map.of(
                "isbn", isbn, "title", title, "publisher", "回收测试",
                "edition", edition, "price", new BigDecimal(price)));
        assertEquals(title, db.queryForObject("SELECT title FROM textbook WHERE id=?", String.class, textbookId));
        assertEquals(edition, db.queryForObject("SELECT edition FROM textbook WHERE id=?", String.class, textbookId));
        assertAmount(price, db.queryForObject("SELECT price FROM textbook WHERE id=?", BigDecimal.class, textbookId));
    }

    @BeforeEach
    void setUp() {
        long adminId = number("SELECT MIN(id) FROM sys_user WHERE role='ADMIN'");
        admin = jwt.createToken(adminId, "ADMIN");
        studentId = addStudent();
        otherId = addStudent();
        student = jwt.createToken(studentId, "STUDENT");
        other = jwt.createToken(otherId, "STUDENT");
    }

    private JsonNode call(String token, MockHttpServletRequestBuilder request, Object body, int code) throws Exception {
        if (body != null) request.contentType("application/json").content(json.writeValueAsBytes(body));
        var response = mvc.perform(request.header("Authorization", "Bearer " + token)).andReturn().getResponse();
        String raw = new String(response.getContentAsByteArray(), StandardCharsets.UTF_8);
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

    // forStudent 仅用于教务代办创建；学生自助、所有修改均不提交 studentId。
    private Map<String, Object> apply(Long forStudent, Object... rows) {
        List<Map<String, Object>> items = new ArrayList<>();
        for (int i = 0; i < rows.length; i += 2) {
            items.add(Map.of("textbookId", (Long) rows[i], "quantity", (Integer) rows[i + 1]));
        }
        Map<String, Object> body = new HashMap<>();
        body.put("items", items);
        if (forStudent != null) body.put("studentId", forStudent);
        return body;
    }

    private JsonNode item(JsonNode order, long textbookId) {
        JsonNode items = order.get("items");
        assertNotNull(items, "order must contain items: " + order);
        for (JsonNode row : items) {
            if (row.path("textbookId").asLong() == textbookId) return row;
        }
        return null;
    }

    private void assertAmount(String expected, JsonNode actual) {
        assertNotNull(actual);
        assertTrue(actual.isNumber(), "money must be a JSON number: " + actual);
        assertAmount(expected, actual.decimalValue());
    }

    private void assertAmount(String expected, BigDecimal actual) {
        assertNotNull(actual);
        assertEquals(0, new BigDecimal(expected).compareTo(actual),
                "expected " + expected + " but was " + actual);
    }

    @Test
    void editingExistingLineKeepsOriginalSnapshotAndEstimate() throws Exception {
        long book = addBook("回收旧版甲", "第1版", "40.00");
        long id = ok(student, post(MINE), apply(null, book, 1)).asLong();
        JsonNode before = ok(student, get(MINE + "/" + id), null);
        JsonNode original = item(before, book);
        assertNotNull(original);
        long originalItemId = original.get("id").asLong();
        String originalIsbn = original.get("isbn").asText();
        assertAmount("20.00", original.get("recyclePrice"));

        changeMaster(book, "回收新版甲", "第2版", "80.00");
        JsonNode saved = ok(student, put(MINE + "/" + id), apply(null, book, 3));

        JsonNode after = ok(admin, get(ADMIN + "/" + id), null);
        JsonNode preserved = item(after, book);
        assertNotNull(preserved);
        assertEquals(1, after.get("items").size());
        assertAmount("20.00", preserved.get("recyclePrice"));
        assertEquals("回收旧版甲", preserved.get("title").asText());
        assertEquals("第1版", preserved.get("edition").asText());
        assertEquals(originalIsbn, preserved.get("isbn").asText());
        long rebuiltItemId = preserved.get("id").asLong();
        assertNotEquals(originalItemId, rebuiltItemId, "edit rebuilds pending item rows with new IDs");
        assertEquals(3, preserved.get("quantity").asInt());
        assertAmount("60.00", after.get("estimatedAmount"));
        assertAmount("60.00", db.queryForObject("SELECT estimated_amount FROM recycle_order WHERE id=?", BigDecimal.class, id));

        assertNotNull(saved);
        assertFalse(saved.isNull(), "PUT must return the saved order");
        assertAmount("60.00", saved.get("estimatedAmount"));
        JsonNode savedRow = item(saved, book);
        assertNotNull(savedRow);
        assertEquals(rebuiltItemId, savedRow.get("id").asLong());
        assertAmount("20.00", savedRow.get("recyclePrice"));
        assertEquals("回收旧版甲", savedRow.get("title").asText());
        assertEquals("第1版", savedRow.get("edition").asText());
        assertEquals(originalIsbn, savedRow.get("isbn").asText());
        assertEquals(3, savedRow.get("quantity").asInt());
    }

    @Test
    void resubmittingUnchangedFormRebuildsRowsWithoutRepricing() throws Exception {
        long book = addBook("回收重复提交旧版", "第1版", "40.00");
        long id = ok(student, post(MINE), apply(null, book, 2)).asLong();
        JsonNode original = item(ok(student, get(MINE + "/" + id), null), book);
        assertNotNull(original);
        long originalItemId = original.get("id").asLong();
        String originalIsbn = original.get("isbn").asText();
        changeMaster(book, "回收重复提交新版", "第2版", "80.00");

        JsonNode saved = ok(student, put(MINE + "/" + id), apply(null, book, 2));
        assertNotNull(saved);
        assertFalse(saved.isNull(), "PUT must return the saved order");
        assertEquals(1, saved.get("items").size());
        JsonNode rebuilt = item(saved, book);
        assertNotNull(rebuilt);
        assertNotEquals(originalItemId, rebuilt.get("id").asLong());
        assertAmount("20.00", rebuilt.get("recyclePrice"));
        assertEquals("回收重复提交旧版", rebuilt.get("title").asText());
        assertEquals("第1版", rebuilt.get("edition").asText());
        assertEquals(originalIsbn, rebuilt.get("isbn").asText());
        assertEquals(2, rebuilt.get("quantity").asInt());
        assertAmount("40.00", saved.get("estimatedAmount"));
        assertAmount("40.00", db.queryForObject("SELECT estimated_amount FROM recycle_order WHERE id=?", BigDecimal.class, id));
    }

    @Test
    void mixingPreservedLineAndNewLineUsesOriginalAndCurrentPrices() throws Exception {
        long oldBook = addBook("回收旧版混合甲", "第1版", "40.00");
        long newBook = addBook("回收旧版待新增乙", "第1版", "30.00");
        String newIsbn = db.queryForObject("SELECT isbn FROM textbook WHERE id=?", String.class, newBook);
        long id = ok(student, post(MINE), apply(null, oldBook, 1)).asLong();
        JsonNode original = item(ok(student, get(MINE + "/" + id), null), oldBook);
        assertNotNull(original);
        long originalItemId = original.get("id").asLong();

        changeMaster(oldBook, "回收新版混合甲", "第2版", "80.00");
        changeMaster(newBook, "回收新版待新增乙", "第3版", "57.77");
        JsonNode saved = ok(student, put(MINE + "/" + id), apply(null, oldBook, 2, newBook, 3));
        assertNotNull(saved);
        assertFalse(saved.isNull(), "PUT must return the saved order");
        assertEquals(2, saved.get("items").size());

        JsonNode preserved = item(saved, oldBook);
        JsonNode added = item(saved, newBook);
        assertNotNull(preserved);
        assertNotNull(added);
        assertAmount("20.00", preserved.get("recyclePrice"));
        assertEquals("回收旧版混合甲", preserved.get("title").asText());
        assertEquals("第1版", preserved.get("edition").asText());
        assertEquals(original.get("isbn").asText(), preserved.get("isbn").asText());
        assertNotEquals(originalItemId, preserved.get("id").asLong());
        assertEquals(2, preserved.get("quantity").asInt());

        assertTrue(added.get("id").asLong() > 0);
        assertNotEquals(originalItemId, added.get("id").asLong());
        assertAmount("28.89", added.get("recyclePrice"));
        assertEquals("回收新版待新增乙", added.get("title").asText());
        assertEquals("第3版", added.get("edition").asText());
        assertEquals(newIsbn, added.get("isbn").asText());
        assertEquals(3, added.get("quantity").asInt());

        // 28.89 来自 57.77 * 0.5 = 28.885 的服务端 HALF_UP，而不是客户端浮点估算。
        assertAmount("126.67", saved.get("estimatedAmount"));
        JsonNode stored = ok(admin, get(ADMIN + "/" + id), null);
        assertEquals(2, stored.get("items").size());
        assertAmount("126.67", stored.get("estimatedAmount"));
        assertAmount("126.67", db.queryForObject("SELECT estimated_amount FROM recycle_order WHERE id=?", BigDecimal.class, id));
    }

    @Test
    void serverHalfUpBoundaryAppliesOnlyToNewLine() throws Exception {
        long oldBook = addBook("回收边界旧版甲", "第1版", "40.00");
        long newBook = addBook("回收边界乙", "第1版", "40.01");
        long id = ok(student, post(MINE), apply(null, oldBook, 1)).asLong();
        JsonNode original = item(ok(student, get(MINE + "/" + id), null), oldBook);
        assertNotNull(original);
        long originalItemId = original.get("id").asLong();
        assertAmount("20.00", original.get("recyclePrice"));

        changeMaster(oldBook, "回收边界新版甲", "第2版", "99.99");
        JsonNode saved = ok(student, put(MINE + "/" + id), apply(null, oldBook, 1, newBook, 3));
        assertFalse(saved == null || saved.isNull(), "PUT must return the saved order");
        JsonNode preserved = item(saved, oldBook);
        JsonNode added = item(saved, newBook);
        assertNotNull(preserved);
        assertNotNull(added);

        assertAmount("20.00", preserved.get("recyclePrice"));
        assertEquals("回收边界旧版甲", preserved.get("title").asText());
        assertEquals("第1版", preserved.get("edition").asText());
        assertNotEquals(originalItemId, preserved.get("id").asLong());
        assertEquals(1, preserved.get("quantity").asInt());

        // 40.01 * 0.5 = 20.005，应按 HALF_UP 四舍五入为 20.01；3 本合计 60.03。
        assertAmount("20.01", added.get("recyclePrice"));
        assertEquals("回收边界乙", added.get("title").asText());
        assertEquals("第1版", added.get("edition").asText());
        assertEquals(3, added.get("quantity").asInt());

        assertAmount("80.03", saved.get("estimatedAmount"));
        assertAmount("80.03", db.queryForObject("SELECT estimated_amount FROM recycle_order WHERE id=?", BigDecimal.class, id));
    }

    @Test
    void removingLineDeletesItsRowAndRecalculatesFromPreservedPrice() throws Exception {
        long keep = addBook("回收保留丙", "第1版", "40.00");
        long drop = addBook("回收移除丁", "第2版", "60.00");
        long id = ok(student, post(MINE), apply(null, keep, 1, drop, 2)).asLong();
        JsonNode before = ok(student, get(MINE + "/" + id), null);
        JsonNode originalKeep = item(before, keep);
        JsonNode originalDrop = item(before, drop);
        assertNotNull(originalKeep);
        assertNotNull(originalDrop);
        long keepItemId = originalKeep.get("id").asLong();
        long dropItemId = originalDrop.get("id").asLong();

        changeMaster(keep, "回收新版丙", "第3版", "80.00");
        changeMaster(drop, "回收新版丁", "第4版", "100.00");
        JsonNode saved = ok(student, put(MINE + "/" + id), apply(null, keep, 3));
        assertFalse(saved == null || saved.isNull(), "PUT must return the saved order");
        assertEquals(1, saved.get("items").size());
        assertNull(item(saved, drop));
        JsonNode preserved = item(saved, keep);
        assertNotNull(preserved);
        assertAmount("20.00", preserved.get("recyclePrice"));
        assertEquals("回收保留丙", preserved.get("title").asText());
        assertEquals("第1版", preserved.get("edition").asText());
        long rebuiltKeepId = preserved.get("id").asLong();
        assertNotEquals(keepItemId, rebuiltKeepId);
        assertEquals(3, preserved.get("quantity").asInt());
        assertAmount("60.00", saved.get("estimatedAmount"));

        assertEquals(1, number("SELECT COUNT(*) FROM recycle_order_item WHERE order_id=?", id));
        assertEquals(0, number("SELECT COUNT(*) FROM recycle_order_item WHERE id=?", dropItemId));
        assertEquals(0, number("SELECT COUNT(*) FROM recycle_order_item WHERE id=?", keepItemId));
        assertEquals(1, number("SELECT COUNT(*) FROM recycle_order_item WHERE id=? AND order_id=?", rebuiltKeepId, id));
        assertEquals("回收保留丙", db.queryForObject("SELECT title FROM recycle_order_item WHERE id=?", String.class, rebuiltKeepId));
        assertEquals("第1版", db.queryForObject("SELECT edition FROM recycle_order_item WHERE id=?", String.class, rebuiltKeepId));
        assertAmount("20.00", db.queryForObject("SELECT recycle_price FROM recycle_order_item WHERE id=?", BigDecimal.class, rebuiltKeepId));
        assertEquals(3, number("SELECT quantity FROM recycle_order_item WHERE id=?", rebuiltKeepId));
        assertAmount("60.00", db.queryForObject("SELECT estimated_amount FROM recycle_order WHERE id=?", BigDecimal.class, id));
        JsonNode stored = ok(admin, get(ADMIN + "/" + id), null);
        assertEquals(1, stored.get("items").size());
        assertAmount("60.00", stored.get("estimatedAmount"));
    }

    @Test
    void addingLineWhileKeepingOwnPendingLinesDoesNotFalseConflict() throws Exception {
        long first = addBook("回收同单旧版甲", "第1版", "40.00");
        long second = addBook("回收同单新增乙", "第1版", "60.00");
        long id = ok(student, post(MINE), apply(null, first, 1)).asLong();
        JsonNode original = item(ok(student, get(MINE + "/" + id), null), first);
        assertNotNull(original);
        changeMaster(first, "回收同单新版甲", "第2版", "80.00");
        changeMaster(second, "回收同单新版乙", "第2版", "100.00");

        JsonNode saved = ok(student, put(MINE + "/" + id), apply(null, first, 2, second, 1));
        assertFalse(saved == null || saved.isNull(), "PUT must return the saved order");
        assertEquals(2, saved.get("items").size());
        JsonNode preserved = item(saved, first);
        JsonNode added = item(saved, second);
        assertNotNull(preserved);
        assertNotNull(added);
        assertNotEquals(original.get("id").asLong(), preserved.get("id").asLong());
        assertAmount("20.00", preserved.get("recyclePrice"));
        assertEquals("回收同单旧版甲", preserved.get("title").asText());
        assertEquals("第1版", preserved.get("edition").asText());
        assertEquals(2, preserved.get("quantity").asInt());
        assertAmount("50.00", added.get("recyclePrice"));
        assertEquals("回收同单新版乙", added.get("title").asText());
        assertEquals("第2版", added.get("edition").asText());
        assertAmount("90.00", saved.get("estimatedAmount"));
        assertAmount("90.00", db.queryForObject("SELECT estimated_amount FROM recycle_order WHERE id=?", BigDecimal.class, id));
    }

    @Test
    void addingLineAlreadyPendingInAnotherOrderIsRejectedWithoutChanges() throws Exception {
        long first = addBook("回收他单旧版甲", "第1版", "40.00");
        long second = addBook("回收他单乙", "第1版", "60.00");
        long firstOrder = ok(student, post(MINE), apply(null, first, 1)).asLong();
        long secondOrder = ok(student, post(MINE), apply(null, second, 1)).asLong();
        JsonNode firstBefore = ok(student, get(MINE + "/" + firstOrder), null);
        JsonNode secondBefore = ok(student, get(MINE + "/" + secondOrder), null);
        String firstNo = firstBefore.get("orderNo").asText();
        String secondNo = secondBefore.get("orderNo").asText();
        long firstItemId = item(firstBefore, first).get("id").asLong();
        long secondItemId = item(secondBefore, second).get("id").asLong();
        changeMaster(first, "回收他单新版甲", "第2版", "80.00");

        JsonNode firstConflict = call(student, put(MINE + "/" + firstOrder), apply(null, first, 2, second, 1), 400);
        assertTrue(firstConflict.get("msg").asText().contains(secondNo), firstConflict.toString());
        JsonNode secondConflict = call(student, put(MINE + "/" + secondOrder), apply(null, second, 2, first, 1), 400);
        assertTrue(secondConflict.get("msg").asText().contains(firstNo), secondConflict.toString());

        JsonNode firstAfter = ok(admin, get(ADMIN + "/" + firstOrder), null);
        assertEquals(1, firstAfter.get("items").size());
        JsonNode stillFirst = item(firstAfter, first);
        assertNotNull(stillFirst);
        assertEquals(firstItemId, stillFirst.get("id").asLong());
        assertEquals(1, stillFirst.get("quantity").asInt());
        assertAmount("20.00", stillFirst.get("recyclePrice"));
        assertEquals("回收他单旧版甲", stillFirst.get("title").asText());
        assertEquals("第1版", stillFirst.get("edition").asText());
        assertAmount("20.00", firstAfter.get("estimatedAmount"));

        JsonNode secondAfter = ok(admin, get(ADMIN + "/" + secondOrder), null);
        assertEquals(1, secondAfter.get("items").size());
        JsonNode stillSecond = item(secondAfter, second);
        assertNotNull(stillSecond);
        assertEquals(secondItemId, stillSecond.get("id").asLong());
        assertEquals(1, stillSecond.get("quantity").asInt());
        assertAmount("30.00", stillSecond.get("recyclePrice"));
        assertAmount("30.00", secondAfter.get("estimatedAmount"));
    }

    @Test
    void adminEditVariantReturnsSavedOrderWithPreservedAndCurrentLines() throws Exception {
        long oldBook = addBook("回收教务旧版", "第1版", "40.00");
        long newBook = addBook("回收教务新增旧价", "第1版", "60.00");
        long id = ok(admin, post(ADMIN), apply(studentId, oldBook, 1)).asLong();
        JsonNode original = item(ok(admin, get(ADMIN + "/" + id), null), oldBook);
        assertNotNull(original);
        long originalItemId = original.get("id").asLong();
        changeMaster(oldBook, "回收教务新版", "第2版", "80.00");
        changeMaster(newBook, "回收教务新增改版", "第2版", "100.00");

        JsonNode saved = ok(admin, put(ADMIN + "/" + id), apply(null, oldBook, 2, newBook, 1));
        JsonNode stored = ok(admin, get(ADMIN + "/" + id), null);
        assertEquals(2, stored.get("items").size());
        JsonNode kept = item(stored, oldBook);
        JsonNode added = item(stored, newBook);
        assertNotNull(kept);
        assertNotNull(added);
        assertAmount("20.00", kept.get("recyclePrice"));
        assertEquals("回收教务旧版", kept.get("title").asText());
        assertEquals("第1版", kept.get("edition").asText());
        assertNotEquals(originalItemId, kept.get("id").asLong());
        assertTrue(added.get("id").asLong() > 0);
        assertEquals(2, kept.get("quantity").asInt());
        assertAmount("50.00", added.get("recyclePrice"));
        assertEquals("回收教务新增改版", added.get("title").asText());
        assertEquals("第2版", added.get("edition").asText());
        assertEquals(1, added.get("quantity").asInt());
        assertAmount("90.00", stored.get("estimatedAmount"));

        assertFalse(saved == null || saved.isNull(), "admin PUT must return the saved order");
        assertAmount("90.00", saved.get("estimatedAmount"));
        JsonNode savedKept = item(saved, oldBook);
        JsonNode savedAdded = item(saved, newBook);
        assertNotNull(savedKept);
        assertNotNull(savedAdded);
        assertEquals(kept.get("id").asLong(), savedKept.get("id").asLong());
        assertAmount("20.00", savedKept.get("recyclePrice"));
        assertAmount("50.00", savedAdded.get("recyclePrice"));
    }

    @Test
    void editAuthorizationIsUnchangedAndDeniedEditsLeaveOrderUntouched() throws Exception {
        long book = addBook("回收权限旧版", "第1版", "40.00");
        long id = ok(student, post(MINE), apply(null, book, 1)).asLong();
        JsonNode before = ok(student, get(MINE + "/" + id), null);
        JsonNode original = item(before, book);
        assertNotNull(original);
        long originalItemId = original.get("id").asLong();
        changeMaster(book, "回收权限新版", "第2版", "80.00");

        call(other, put(MINE + "/" + id), apply(null, book, 2), 404);
        call(admin, put(ADMIN + "/" + id), apply(null, book, 2), 403);
        call(student, put(ADMIN + "/" + id), apply(null, book, 2), 403);

        JsonNode after = ok(student, get(MINE + "/" + id), null);
        assertEquals(1, after.get("items").size());
        JsonNode preserved = item(after, book);
        assertNotNull(preserved);
        assertEquals(originalItemId, preserved.get("id").asLong());
        assertEquals(1, preserved.get("quantity").asInt());
        assertAmount("20.00", preserved.get("recyclePrice"));
        assertEquals("回收权限旧版", preserved.get("title").asText());
        assertEquals("第1版", preserved.get("edition").asText());
        assertAmount("20.00", after.get("estimatedAmount"));
        assertEquals(1, number("SELECT COUNT(*) FROM recycle_order_item WHERE order_id=?", id));
    }
}
