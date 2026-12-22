package com.example.textbook;

import com.example.textbook.auth.JwtUtil;
import com.example.textbook.auth.LoginUser;
import com.example.textbook.auth.UserContext;
import com.example.textbook.common.BizException;
import com.example.textbook.service.InventoryService;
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

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

// 只连接显式指定端口的本机测试库，不读取开发库地址。执行方法见 docs/D模块说明.md。
@SpringBootTest(properties = "spring.datasource.url=jdbc:mysql://127.0.0.1:${INVENTORY_TEST_PORT}/textbook_d_test?serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true")
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "INVENTORY_TEST_PORT", matches = "[0-9]+")
@Transactional
class InventoryIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired InventoryService inventory;
    @Autowired JwtUtil jwt;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;
    String admin, student, other;
    long studentId, book, second;
    String isbn;
    static final String BOOKS = "/api/admin/textbooks";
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
        student = jwt.createToken(studentId, "STUDENT");
        other = jwt.createToken(addStudent(), "STUDENT");
        isbn = UUID.randomUUID().toString().substring(0, 15);
        db.update("""
                INSERT INTO textbook(isbn,title,publisher,price,status,new_stock,new_locked_stock)
                VALUES(?,'甲','实训',49.99,1,8,3),(?,'乙','实训',42,0,0,0)
                """, isbn, isbn + "X");
        book = number("SELECT id FROM textbook WHERE isbn=?", isbn);
        second = number("SELECT id FROM textbook WHERE isbn=?", isbn + "X");
    }

    private JsonNode call(String token, MockHttpServletRequestBuilder request, Object body, int code) throws Exception {
        if (body != null) request.contentType("application/json").content(json.writeValueAsBytes(body));
        var response = mvc.perform(request.header("Authorization", "Bearer " + token)).andReturn().getResponse();
        String raw = response.getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        // A 的登录拦截器返回 HTTP 403，业务异常由统一结构中的 code 表示。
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

    private Map<String, Object> form() {
        return Map.of("studentId", studentId, "items", List.of(
                Map.of("textbookId", book, "quantity", 3),
                Map.of("textbookId", second, "quantity", 1)));
    }

    private Map<String, Object> check(JsonNode items, int accepted) {
        return Map.of("items", List.of(
                Map.of("itemId", items.get(0).get("id"), "accepted", accepted, "wrongEdition", 1, "pirated", 0, "damaged", 0),
                Map.of("itemId", items.get(1).get("id"), "accepted", 0, "wrongEdition", 0, "pirated", 0, "damaged", 1)));
    }

    @Test
    void catalogueHonorsPermissionsAndNeverOverwritesReservations() throws Exception {
        JsonNode page = ok(admin, get(BOOKS).param("keyword", isbn).param("status", "1"), null);
        assertEquals(1, page.get("total").asInt());
        assertEquals(5, page.at("/list/0/newAvailable").asInt());
        call(student, get(BOOKS), null, 403);
        var edit = Map.of("isbn", isbn, "title", "新版", "publisher", "出版社", "price", 80, "newStock", 0);
        ok(admin, put(BOOKS + "/" + book), edit);
        assertEquals(8, number("SELECT new_stock FROM textbook WHERE id=?", book));
        assertEquals(3, number("SELECT new_locked_stock FROM textbook WHERE id=?", book));
        call(admin, post(BOOKS), edit, 400);
    }

    @Test
    void mixedInspectionBooksOnlyAcceptedCopiesAndPaysOnce() throws Exception {
        long id = ok(student, post(MINE), form()).asLong();
        JsonNode order = ok(admin, get(ADMIN + "/" + id), null);
        assertEquals(96, order.get("estimatedAmount").asDouble());
        JsonNode rows = order.get("items");
        ok(admin, post(ADMIN + "/" + id + "/check"), check(rows, 2));
        assertEquals(2, number("SELECT used_stock FROM textbook WHERE id=?", book));
        assertEquals(0, number("SELECT used_stock FROM textbook WHERE id=?", second));
        assertEquals(1, number("SELECT COUNT(*) FROM inventory_record WHERE textbook_id=? AND change_type=8", book));
        assertEquals(3, number("SELECT COUNT(*) FROM used_book_recycle WHERE student_id=?", studentId));
        ok(admin, post(ADMIN + "/" + id + "/pay"), Map.of("method", "CASH"));
        var paid = ok(student, get(MINE + "/" + id), null);
        assertEquals(2, paid.get("status").asInt());
        assertEquals(50, paid.get("actualAmount").asDouble());
        assertEquals(50, ok(student, get(MINE + "/stats"), null).get("paidAmount").asDouble());
        var totals = ok(admin, get("/api/admin/inventory/records/stats").param("textbookId", "" + book), null);
        assertEquals(2, totals.get("usedIn").asInt());
        call(admin, post(ADMIN + "/" + id + "/pay"), Map.of("method","CASH"), 400);
    }

    @Test
    void blocksDuplicateEvenWhenAdminRegistersForStudent() throws Exception {
        long id = ok(student, post(MINE), form()).asLong();
        String no = ok(student, get(MINE + "/" + id), null).get("orderNo").asText();
        assertTrue(call(admin, post(ADMIN), form(), 400).get("msg").asText().contains(no));
    }

    @Test
    void editingOwnOrderAndWithdrawingReleasesBooks() throws Exception {
        long id = ok(admin, post(ADMIN), form()).asLong();
        ok(student, put(MINE + "/" + id), form());
        ok(student, put(MINE + "/" + id + "/withdraw"), null);
        assertNotEquals(id, ok(student, post(MINE), form()).asLong());
        assertEquals(4, ok(student, get(MINE + "/" + id), null).get("status").asInt());
    }

    @Test
    void cannotReadSomeoneElsesOrder() throws Exception {
        long id = ok(admin, post(ADMIN), form()).asLong();
        call(other, get(MINE + "/" + id), null, 404);
    }

    private record Receipt(long batch, long item) {}

    private Receipt prepareReceipt() {
        db.update("""
            INSERT INTO textbook_selection(course_id,textbook_id,teacher_id,class_id,semester,status)
            VALUES(?,?,1,1,'2026-2027-1',1)
            """, book, book);
        long selection = number("SELECT id FROM textbook_selection WHERE textbook_id=?", book);
        db.update("""
            INSERT INTO order_batch(batch_no,batch_name,semester,deadline,status,creator_id)
            VALUES(?,'测试','2026-2027-1',NOW(),1,1)
            """,isbn);
        long batch = number("SELECT id FROM order_batch WHERE batch_no=?", isbn);
        db.update("""
            INSERT INTO order_item(batch_id,selection_id,quantity,use_stock_qty,use_old_qty,unit_price,status)
            VALUES(?,?,8,3,2,42,1)
            """, batch, selection);
        long item = number("SELECT id FROM order_item WHERE batch_id=?", batch);
        return new Receipt(batch, item);
    }

    @Test
    void finishedBatchMustNotReceiveEvenWhenItemStillConfirmed() {
        var receipt = prepareReceipt();
        db.update("UPDATE order_batch SET status=3 WHERE id=?", receipt.batch());
        UserContext.set(new LoginUser(number("SELECT MIN(id) FROM sys_user WHERE role='ADMIN'"), "ADMIN"));
        try {
            assertThrows(BizException.class, () -> inventory.confirmArrival(receipt.batch(), receipt.item()));
            assertEquals(8, number("SELECT new_stock FROM textbook WHERE id=?", book));
            assertEquals(1, number("SELECT status FROM order_item WHERE id=?", receipt.item()));
        } finally {
            UserContext.clear();
        }
    }

    @Test
    void alreadyCoveredDemandConfirmsWithoutStockOrFlow() {
        var receipt = prepareReceipt();
        db.update("UPDATE order_item SET quantity=5 WHERE id=?", receipt.item());
        UserContext.set(new LoginUser(number("SELECT MIN(id) FROM sys_user WHERE role='ADMIN'"), "ADMIN"));
        try {
            inventory.confirmArrival(receipt.batch(), receipt.item());
            assertEquals(8, number("SELECT new_stock FROM textbook WHERE id=?", book));
            assertEquals(2, number("SELECT status FROM order_item WHERE id=?", receipt.item()));
            assertEquals(0, number("SELECT COUNT(*) FROM inventory_record WHERE textbook_id=?", book));
        } finally {
            UserContext.clear();
        }
    }

    @Test
    void purchaseUsesGeneratedQuantityAndRejectsSecondReceipt() {
        var receipt = prepareReceipt();
        long batch = receipt.batch();
        long item = receipt.item();
        UserContext.set(new LoginUser(number("SELECT MIN(id) FROM sys_user WHERE role='ADMIN'"), "ADMIN"));
        try {
            inventory.confirmArrival(batch, item);
            assertEquals(11, number("SELECT new_stock FROM textbook WHERE id=?", book));
            assertEquals(3, number("SELECT new_locked_stock FROM textbook WHERE id=?", book));
            assertEquals(2, number("SELECT status FROM order_item WHERE id=?", item));
            assertThrows(BizException.class, () -> inventory.confirmArrival(batch,item));
            assertEquals(1, number("SELECT COUNT(*) FROM inventory_record WHERE ref_id=? AND ref_type='ORDER_ITEM' AND change_type=1",item));
        } finally {
            UserContext.clear();
        }
    }

    @Test
    void ledgerExcludesLocksAndIncludesBothBookTypes() throws Exception {
        for (int type = 1; type <= 12; type++) {
            int qty = List.of(2,3,5,9,12).contains(type) ? -1 : 1;
            db.update("""
                    INSERT INTO inventory_record(textbook_id,change_type,quantity,before_stock,after_stock,operator_id)
                    VALUES (?,?,?,5,?,?)
                    """, book, type, qty, type == 6 || type == 10 ? 4 : 5 + qty, studentId);
        }
        String path = "/api/admin/inventory/records";
        var stats = ok(admin, get(path + "/stats").param("textbookId", "" + book), null);
        assertEquals(2, stats.get("newIn").asLong());
        assertEquals(3, stats.get("newOut").asLong());
        assertEquals(1, stats.get("usedIn").asLong());
        assertEquals(2, stats.get("usedOut").asLong());
        assertEquals(12, ok(admin, get(path).param("textbookId", "" + book).param("size","1"), null).get("total").asLong());
    }

    @Test
    void adminCannotChangeStudentSubmittedQuantities() throws Exception {
        long id = ok(student, post(MINE), form()).asLong();
        call(admin, put(ADMIN + "/" + id), form(), 403);
    }

    @Test
    void fractionalQuantityIsRejectedInsteadOfTruncated() throws Exception {
        var line = Map.of("textbookId", book, "quantity", 1.9);
        call(student, post(MINE), Map.of("items", List.of(line)), 400);
    }

    @Test
    void allRejectedDoesNotGeneratePaymentOrStock() throws Exception {
        long id = ok(student, post(MINE), form()).asLong();
        var rows = ok(admin, get(ADMIN + "/" + id), null).get("items");
        var rejected = List.of(
                Map.of("itemId", rows.get(0).get("id"), "accepted", 0, "wrongEdition", 2, "pirated", 1, "damaged", 0),
                Map.of("itemId", rows.get(1).get("id"), "accepted", 0, "wrongEdition", 0, "pirated", 0, "damaged", 1));
        ok(admin, post(ADMIN + "/" + id + "/check"), Map.of("items", rejected));
        assertEquals(3, number("SELECT status FROM recycle_order WHERE id=?", id));
        assertEquals(0, number("SELECT COUNT(*) FROM inventory_record WHERE textbook_id IN (?,?)", book, second));
        call(admin, post(ADMIN + "/" + id + "/pay"), Map.of("method","CASH"), 400);
    }

    @Test
    void staleInspectionCannotAcceptAnEditedOrder() throws Exception {
        long id = ok(student, post(MINE), form()).asLong();
        var before = ok(admin, get(ADMIN + "/" + id), null).get("items");
        ok(student, put(MINE + "/" + id), form());
        call(admin, post(ADMIN + "/" + id + "/check"), check(before, 2), 400);
        assertEquals(0, number("SELECT status FROM recycle_order WHERE id=?",id));
    }

    @Test
    void mismatchedQuantitiesCannotMoveStock() throws Exception {
        long id = ok(student, post(MINE), form()).asLong();
        var rows = ok(admin, get(ADMIN + "/" + id), null).get("items");
        call(admin, post(ADMIN + "/" + id + "/check"), check(rows, 1), 400);
        assertEquals(0, number("SELECT used_stock FROM textbook WHERE id=?", book));
        assertEquals(0, number("SELECT status FROM recycle_order WHERE id=?", id));
    }
}
