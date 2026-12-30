package com.example.textbook;

import com.example.textbook.auth.JwtUtil;
import com.example.textbook.auth.LoginUser;
import com.example.textbook.auth.UserContext;
import com.example.textbook.dto.OrderBatchDTO;
import com.example.textbook.dto.Phase2ProcurementRequests;
import com.example.textbook.dto.StudentOrderDTO;
import com.example.textbook.service.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 第二阶段真实事务与真实 HTTP 接口验收。所有数据写入隔离的 textbook_d_test。
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:mysql://127.0.0.1:${INVENTORY_TEST_PORT}/textbook_d_test?serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true")
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "INVENTORY_TEST_PORT", matches = "[0-9]+")
abstract class Phase2TestSupport {

    @Autowired JdbcTemplate db;
    @Autowired OrderBatchService batches;
    @Autowired StudentTextbookService orders;
    @Autowired Phase2ProcurementService procurement;
    @Autowired Phase2StudentService purchase;
    @Autowired Phase2SupplementService supplements;
    @Autowired Phase2ReservationService reservations;
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JwtUtil jwt;

    long adminId;
    final String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8);

    @BeforeEach
    void before() {
        adminId = number("SELECT MIN(id) FROM sys_user WHERE role='ADMIN'");
        UserContext.set(new LoginUser(adminId, "ADMIN"));
    }

    @AfterEach
    void after() {
        UserContext.clear();
    }

    long insert(String sql, Object... args) {
        KeyHolder keys = new GeneratedKeyHolder();
        db.update(connection -> {
            PreparedStatement ps = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            for (int i = 0; i < args.length; i++) ps.setObject(i + 1, args[i]);
            return ps;
        }, keys);
        return keys.getKey().longValue();
    }

    long number(String sql, Object... args) {
        Long value = db.queryForObject(sql, Long.class, args);
        return value == null ? 0 : value;
    }

    BigDecimal decimal(String sql, Object... args) {
        return db.queryForObject(sql, BigDecimal.class, args);
    }

    String unique(String prefix) {
        return prefix + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }

    long clazz(String label, int count) {
        String code = unique("CL");
        return insert("INSERT INTO sys_class(class_no,class_name,college,major,grade,student_count) VALUES(?,?, '测试学院','软件工程',2024,?)",
                code, label + code, count);
    }

    long user(Long classId, String role, String label) {
        String username = unique("U");
        return insert("INSERT INTO sys_user(username,password,real_name,role,class_id,status) VALUES(?,'x',?,?,?,1)",
                username, label + username, role, classId);
    }

    long course(long teacherId, long classId, String semester, String label) {
        String code = unique("CO");
        return insert("INSERT INTO course(course_code,course_name,college,credit,semester,teacher_id,class_id,status) VALUES(?,?, '测试学院',3.0,?,?,?,1)",
                code, label + code, semester, teacherId, classId);
    }

    long book(String title, String price, int newStock, int usedStock) {
        String isbn = "9" + UUID.randomUUID().toString().replace("-", "").replaceAll("[^0-9]", "7").substring(0, 12);
        return insert("""
                INSERT INTO textbook(isbn,title,author,publisher,edition,price,new_stock,new_locked_stock,used_stock,used_locked_stock,status)
                VALUES(?,?, '测试作者','测试出版社','第1版',?,?,0,?,0,1)
                """, isbn, title, new BigDecimal(price), newStock, usedStock);
    }

    long selection(long courseId, long bookId, long teacherId, long classId, String semester,
                           int forecast, LocalDate latestUse) {
        return insert("""
                INSERT INTO textbook_selection(course_id,textbook_id,teacher_id,class_id,semester,student_count,reason,status,
                    book_role,accept_old_edition,latest_use_date,active_version)
                VALUES(?,?,?,?,?,?, '测试选用',1,1,1,?,1)
                """, courseId, bookId, teacherId, classId, semester, forecast, java.sql.Date.valueOf(latestUse));
    }

    long createNewBatch(long selectionId, String semester, String label) {
        OrderBatchDTO dto = new OrderBatchDTO();
        dto.setBatchName(label + unique("B"));
        dto.setSemester(semester);
        dto.setDeadline(LocalDateTime.now().plusDays(2));
        dto.setRemark("phase2 acceptance");
        dto.setSelectionIds(List.of(selectionId));
        return batches.create(dto);
    }

    long createNewBatch(List<Long> selectionIds, String semester, String label) {
        OrderBatchDTO dto = new OrderBatchDTO();
        dto.setBatchName(label + unique("B"));
        dto.setSemester(semester);
        dto.setDeadline(LocalDateTime.now().plusDays(2));
        dto.setRemark("phase2 acceptance");
        dto.setSelectionIds(selectionIds);
        return batches.create(dto);
    }

    StudentOrderDTO choice(long itemId, int type) {
        StudentOrderDTO dto = new StudentOrderDTO();
        dto.setOrderItemId(itemId);
        dto.setBookType(type);
        return dto;
    }

    <T> T asStudent(long studentId, Callable<T> body) throws Exception {
        UserContext.clear();
        UserContext.set(new LoginUser(studentId, "STUDENT"));
        try {
            return body.call();
        } finally {
            UserContext.clear();
            UserContext.set(new LoginUser(adminId, "ADMIN"));
        }
    }

    void asStudent(long studentId, Runnable body) throws Exception {
        asStudent(studentId, () -> {
            body.run();
            return null;
        });
    }

    void buy(long studentId, long itemId, int type, String amount) throws Exception {
        asStudent(studentId, () -> {
            long recordId = orders.choose(choice(itemId, type));
            orders.pay(recordId, new StudentOrderDTO.PaymentQuote(type, new BigDecimal(amount)));
        });
    }

    Phase2ProcurementRequests.OrderCreate orderReq(String supplier, Phase2ProcurementRequests.OrderItem... items) {
        Phase2ProcurementRequests.OrderCreate req = new Phase2ProcurementRequests.OrderCreate();
        req.setSupplier(supplier);
        req.setItems(List.of(items));
        return req;
    }

    Phase2ProcurementRequests.OrderItem orderItem(String type, long sourceId, int qty,
                                                          LocalDate date, String price) {
        Phase2ProcurementRequests.OrderItem i = new Phase2ProcurementRequests.OrderItem();
        i.setSourceType(type);
        i.setSourceId(sourceId);
        i.setQuantity(qty);
        i.setDeliveryDate(date);
        i.setUnitPrice(new BigDecimal(price));
        return i;
    }

    Phase2ProcurementRequests.ReceiptCreate receipt(String requestNo, long lineId,
                                                            int qualified, int damaged, int wrong, int other) {
        Phase2ProcurementRequests.ReceiptItem i = new Phase2ProcurementRequests.ReceiptItem();
        i.setLineId(lineId);
        i.setQualifiedQty(qualified);
        i.setDamagedQty(damaged);
        i.setWrongEditionQty(wrong);
        i.setOtherRejectedQty(other);
        Phase2ProcurementRequests.ReceiptCreate req = new Phase2ProcurementRequests.ReceiptCreate();
        req.setRequestNo(requestNo);
        req.setLines(List.of(i));
        return req;
    }

    JsonNode call(String token, MockHttpServletRequestBuilder request, Object body, int expectedCode) throws Exception {
        if (body != null) request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(body));
        if (token != null) request.header("Authorization", "Bearer " + token);
        var response = mvc.perform(request).andReturn().getResponse();
        String raw = response.getContentAsString(StandardCharsets.UTF_8);
        UserContext.clear();
        UserContext.set(new LoginUser(adminId, "ADMIN"));
        JsonNode result = json.readTree(raw);
        assertEquals(expectedCode, result.path("code").asInt(), raw);
        return result;
    }

    JsonNode ok(String token, MockHttpServletRequestBuilder request, Object body) throws Exception {
        return call(token, request, body, 200).path("data");
    }

    Map<String, Object> line(long itemId) {
        return db.queryForMap("SELECT * FROM order_item WHERE id=?", itemId);
    }

}
