package com.example.textbook;

import com.example.textbook.auth.JwtUtil;
import com.example.textbook.auth.LoginUser;
import com.example.textbook.auth.UserContext;
import com.example.textbook.common.BizException;
import com.example.textbook.dto.OrderBatchDTO;
import com.example.textbook.dto.StudentOrderDTO;
import com.example.textbook.service.OrderBatchService;
import com.example.textbook.service.StudentTextbookService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/**
 * A/B 与 D 交付的接口验收：开课导入、快照与转班、教师权限/无金额、催办答复、换版保留已付、领书预约。
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:mysql://127.0.0.1:${INVENTORY_TEST_PORT}/textbook_d_test?serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true")
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "INVENTORY_TEST_PORT", matches = "[0-9]+")
class Phase2CampusAcceptanceTest {

    @Autowired JdbcTemplate db;
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JwtUtil jwt;
    @Autowired OrderBatchService batches;
    @Autowired StudentTextbookService orders;
    long adminId;
    String adminToken;
    final String tag = UUID.randomUUID().toString().replace("-", "").substring(0, 8);

    @BeforeEach
    void setUp() {
        adminId = number("SELECT MIN(id) FROM sys_user WHERE role='ADMIN'");
        adminToken = jwt.createToken(adminId, "ADMIN");
        asAdmin();
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    private void asAdmin() {
        UserContext.clear();
        UserContext.set(new LoginUser(adminId, "ADMIN"));
    }

    private long insert(String sql, Object... args) {
        KeyHolder keys = new GeneratedKeyHolder();
        db.update(connection -> {
            PreparedStatement ps = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            for (int i = 0; i < args.length; i++) ps.setObject(i + 1, args[i]);
            return ps;
        }, keys);
        return keys.getKey().longValue();
    }

    private long number(String sql, Object... args) {
        Long n = db.queryForObject(sql, Long.class, args);
        return n == null ? 0 : n;
    }

    private String uid(String prefix) {
        return prefix + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }

    private String username(long id) {
        return db.queryForObject("SELECT username FROM sys_user WHERE id=?", String.class, id);
    }

    private long clazz(String label, int count) {
        String no = uid("CL");
        return insert("INSERT INTO sys_class(class_no,class_name,college,major,grade,student_count) VALUES(?,?, '测试学院','软件工程',2024,?)",
                no, label + no, count);
    }

    private long user(Long classId, String role, String label) {
        String username = uid("U");
        return insert("INSERT INTO sys_user(username,password,real_name,role,class_id,status) VALUES(?,'x',?,?,?,1)",
                username, label + username, role, classId);
    }

    private long course(long teacherId, long classId, String semester, String label) {
        String code = uid("CO");
        return insert("INSERT INTO course(course_code,course_name,college,credit,semester,teacher_id,class_id,status) VALUES(?,?, '测试学院',3.0,?,?,?,1)",
                code, label + code, semester, teacherId, classId);
    }

    private long book(String title, BigDecimal price, int newStock, int usedStock) {
        String isbn = "8" + UUID.randomUUID().toString().replace("-", "").replaceAll("[^0-9]", "6").substring(0, 12);
        return insert("""
                INSERT INTO textbook(isbn,title,author,publisher,edition,price,new_stock,new_locked_stock,used_stock,used_locked_stock,status)
                VALUES(?,?, '测试作者','测试出版社','第1版',?,?,0,?,0,1)
                """, isbn, title, price, newStock, usedStock);
    }

    private long selection(long courseId, long bookId, long teacherId, long classId, String semester,
                           int forecast, LocalDate latestUse) {
        return insert("""
                INSERT INTO textbook_selection(course_id,textbook_id,teacher_id,class_id,semester,student_count,reason,status,
                    book_role,accept_old_edition,latest_use_date,active_version)
                VALUES(?,?,?,?,?,?, '测试选用',1,1,1,?,1)
                """, courseId, bookId, teacherId, classId, semester, forecast, java.sql.Date.valueOf(latestUse));
    }

    private long newBatch(long selectionId, String semester) {
        OrderBatchDTO dto = new OrderBatchDTO();
        dto.setBatchName("校园验收-" + tag + "-" + uid(""));
        dto.setSemester(semester);
        dto.setDeadline(LocalDateTime.now().plusDays(2));
        dto.setSelectionIds(List.of(selectionId));
        return batches.create(dto);
    }

    private JsonNode call(String token, MockHttpServletRequestBuilder req, Object body, int expected) throws Exception {
        if (body != null) req.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(body));
        if (token != null) req.header("Authorization", "Bearer " + token);
        var response = mvc.perform(req).andReturn().getResponse();
        String raw = response.getContentAsString(StandardCharsets.UTF_8);
        asAdmin();
        JsonNode result = json.readTree(raw);
        assertEquals(expected, result.path("code").asInt(), raw);
        return result.path("data");
    }

    private JsonNode ok(String token, MockHttpServletRequestBuilder req, Object body) throws Exception {
        return call(token, req, body, 200);
    }

    private long buy(long studentId, long itemId, int type, String amount) throws Exception {
        UserContext.clear();
        UserContext.set(new LoginUser(studentId, "STUDENT"));
        try {
            StudentOrderDTO dto = new StudentOrderDTO();
            dto.setOrderItemId(itemId);
            dto.setBookType(type);
            long rid = orders.choose(dto);
            orders.pay(rid, new StudentOrderDTO.PaymentQuote(type, new BigDecimal(amount)));
            return rid;
        } finally {
            asAdmin();
        }
    }

    @Test
    void importPreviewIsReadOnlyAndRosterUsesFirstSnapshotWithTransferHistory() throws Exception {
        String semester = "2027-2028-1";
        long teacher = user(null, "TEACHER", "导入教师-");
        long classA = clazz("导入班-", 1);
        long classB = clazz("接收班-", 0);
        long s1 = user(classA, "STUDENT", "快照学生-");
        long s2 = user(classB, "STUDENT", "例外学生-");
        String code = uid("IMP");
        Map<String, Object> valid = new LinkedHashMap<>();
        valid.put("courseCode", code);
        valid.put("courseName", "导入课程");
        valid.put("teacherUsername", username(teacher));
        valid.put("className", db.queryForObject("SELECT class_no FROM sys_class WHERE id=?", String.class, classA));
        valid.put("semester", semester);
        valid.put("credit", "3.5");
        Map<String, Object> invalid = new LinkedHashMap<>(valid);
        invalid.put("courseCode", code + "X");
        invalid.put("teacherUsername", "NOT_EXIST_" + tag);
        Map<String, Object> form = new LinkedHashMap<>();
        form.put("rows", List.of(valid, invalid));

        JsonNode preview = ok(adminToken, post("/api/admin/course-offerings/import/preview"), form);
        assertEquals(2, preview.path("total").asInt());
        assertEquals(1, preview.path("validCount").asInt());
        assertEquals(1, preview.path("invalidCount").asInt());
        assertFalse(preview.path("rows").get(1).path("errors").isEmpty());
        assertEquals(0, number("SELECT COUNT(*) FROM course WHERE course_code=?", code), "预览不得写库");

        Map<String, Object> confirm = new LinkedHashMap<>();
        confirm.put("rows", List.of(valid));
        JsonNode imported = ok(adminToken, post("/api/admin/course-offerings/import/confirm"), confirm);
        assertEquals(1, imported.path("created").asInt());
        long courseId = imported.path("ids").get(0).asLong();
        assertEquals(1, number("SELECT COUNT(*) FROM course WHERE id=? AND course_code=?", courseId, code));
        assertEquals(1, number("SELECT COUNT(*) FROM course_roster_snapshot WHERE course_id=?", courseId));
        assertEquals(1, number("SELECT COUNT(*) FROM course_roster WHERE course_id=? AND student_id=? AND status=1", courseId, s1));
        assertEquals(1, number("SELECT COUNT(*) FROM course_roster_change WHERE course_id=? AND student_id=? AND action='INITIALIZE'", courseId, s1));

        // 快照后班级新增学生不会自动进入，重复 initialize 也不重建。
        long late = user(classA, "STUDENT", "迟到学生-");
        ok(adminToken, post("/api/admin/course-offerings/" + courseId + "/roster/initialize"), null);
        assertEquals(0, number("SELECT COUNT(*) FROM course_roster WHERE course_id=? AND student_id=?", courseId, late));
        assertEquals(1, number("SELECT COUNT(*) FROM course_roster WHERE course_id=? AND status=1", courseId));

        // 明确补录选修例外并记录原因。
        Map<String, Object> exception = new LinkedHashMap<>();
        exception.put("action", "EXCEPTION");
        exception.put("studentId", s2);
        exception.put("reason", "跨专业选修，教务核准");
        ok(adminToken, post("/api/admin/course-offerings/" + courseId + "/roster/actions"), exception);
        assertEquals(1, number("SELECT COUNT(*) FROM course_roster WHERE course_id=? AND student_id=? AND status=1 AND source='EXCEPTION' AND reason LIKE '%跨专业选修%'", courseId, s2));
        assertEquals(2, number("SELECT COUNT(*) FROM course_roster WHERE course_id=? AND status=1", courseId));
        // 无原因必须被拒绝。
        Map<String, Object> noReason = new LinkedHashMap<>();
        noReason.put("action", "REMOVE");
        noReason.put("studentId", s2);
        call(adminToken, post("/api/admin/course-offerings/" + courseId + "/roster/actions"), noReason, 400);

        // 新建接收课程，转出 s2，原/目标名单与历史均保留原因。
        Map<String, Object> targetBody = new LinkedHashMap<>();
        targetBody.put("courseCode", uid("TGT"));
        targetBody.put("courseName", "接收课程");
        targetBody.put("college", "测试学院");
        targetBody.put("credit", 2.0);
        targetBody.put("semester", semester);
        targetBody.put("teacherId", teacher);
        targetBody.put("classId", classB);
        long targetId = ok(adminToken, post("/api/admin/course-offerings"), targetBody).path("id").asLong();
        Map<String, Object> transfer = new LinkedHashMap<>();
        transfer.put("action", "TRANSFER");
        transfer.put("studentId", s2);
        transfer.put("targetCourseId", targetId);
        transfer.put("reason", "转班补修");
        ok(adminToken, post("/api/admin/course-offerings/" + courseId + "/roster/actions"), transfer);
        assertEquals(0, number("SELECT status FROM course_roster WHERE course_id=? AND student_id=?", courseId, s2));
        assertEquals(1, number("SELECT COUNT(*) FROM course_roster WHERE course_id=? AND student_id=? AND status=1 AND source='TRANSFER' AND reason LIKE '%转班补修%'", targetId, s2));
        assertEquals(1, number("SELECT COUNT(*) FROM course_roster_change WHERE course_id=? AND student_id=? AND action='TRANSFER_OUT'", courseId, s2));
        assertEquals(1, number("SELECT COUNT(*) FROM course_roster_change WHERE course_id=? AND student_id=? AND action='TRANSFER_IN'", targetId, s2));
        assertEquals(2, number("SELECT COUNT(*) FROM notification WHERE user_id=? AND biz_type='ROSTER'", s2), "选修例外与转班各留一条站内通知");

        JsonNode list = ok(adminToken, get("/api/admin/course-offerings").param("semester", semester), null);
        JsonNode mine = null;
        for (JsonNode n : list) if (n.path("id").asLong() == courseId) mine = n;
        assertNotNull(mine);
        assertTrue(mine.path("rosterSnapshotted").asBoolean());
        // 转班不删除学生既有业务数据，历史通知与变更记录仍可查。
        JsonNode changes = ok(adminToken, get("/api/admin/course-offerings/" + courseId + "/roster/changes"), null);
        assertTrue(changes.size() >= 3);
    }

    @Test
    void teacherOnlySeesOwnCoursesNoAmountsAndEditionChangeKeepsPaidOrders() throws Exception {
        String semester = "2026-2027-1";
        long teacherA = user(null, "TEACHER", "工作台教师A-");
        long teacherB = user(null, "TEACHER", "工作台教师B-");
        long classA = clazz("工作台班A-", 2);
        long classB = clazz("工作台班B-", 1);
        long aPaid = user(classA, "STUDENT", "已付学生-");
        long aMiss = user(classA, "STUDENT", "未响应学生-");
        long bStudent = user(classB, "STUDENT", "B班学生-");
        long oldBook = book("换版前教材-" + tag, new BigDecimal("42.00"), 2, 0);
        long newBook = book("换版后教材-" + tag, new BigDecimal("55.00"), 0, 0);
        long courseA = course(teacherA, classA, semester, "工作台课程A-");
        long courseB = course(teacherB, classB, semester, "工作台课程B-");
        long selA = selection(courseA, oldBook, teacherA, classA, semester, 2, LocalDate.now().plusDays(2));
        long selB = selection(courseB, oldBook, teacherB, classB, semester, 1, LocalDate.now().plusDays(2));
        long batchA = newBatch(selA, semester);
        long itemA = number("SELECT id FROM order_item WHERE batch_id=? AND selection_id=?", batchA, selA);
        batches.publish(batchA);
        long paidRecord = buy(aPaid, itemA, 1, "42.00");

        String ta = jwt.createToken(teacherA, "TEACHER");
        String tb = jwt.createToken(teacherB, "TEACHER");
        JsonNode coursesA = ok(ta, get("/api/teacher/workspace/courses"), null);
        String coursesText = coursesA.toString();
        boolean sawA = false;
        for (JsonNode c : coursesA) {
            if (c.path("courseId").asLong() == courseA) sawA = true;
            assertNotEquals(courseB, c.path("courseId").asLong(), "教师不能看到其他教师课程");
        }
        assertTrue(sawA);
        assertFalse(coursesText.contains("paidAmount"));
        assertFalse(coursesText.contains("refundAmount"));
        assertFalse(coursesText.contains("payAmount"));
        JsonNode bView = call(tb, get("/api/teacher/workspace/courses"), null, 200);
        for (JsonNode c : bView) assertNotEquals(courseA, c.path("courseId").asLong());

        JsonNode itemNode = null;
        for (JsonNode c : coursesA) for (JsonNode it : c.path("items")) if (it.path("orderItemId").asLong() == itemA) itemNode = it;
        assertNotNull(itemNode);
        assertEquals(2, itemNode.path("rosterCount").asLong());
        assertEquals(1, itemNode.path("paidCount").asLong());
        assertEquals(1, itemNode.path("unresponsiveCount").asLong());

        // 催办只发本人课程未响应学生；其他教师不可越权。
        Map<String, Object> reminder = new LinkedHashMap<>();
        reminder.put("orderItemId", itemA);
        reminder.put("type", "UNRESPONSIVE");
        reminder.put("message", "请尽快确认教材");
        long recipient = ok(ta, post("/api/teacher/workspace/reminders"), reminder).path("recipientCount").asLong();
        assertEquals(1, recipient);
        assertEquals(1, number("SELECT COUNT(*) FROM notification WHERE user_id=? AND biz_type='REMINDER' AND target_path='/student/textbooks'", aMiss));
        call(tb, post("/api/teacher/workspace/reminders"), reminder, 403);
        // 已付学生隐私金额不在教师 API 中出现（42.00 只在公共教材价或管理接口，不返回个人付款）。
        assertFalse(coursesText.contains("aPaid"));

        String sa = jwt.createToken(aPaid, "STUDENT");
        String saMiss = jwt.createToken(aMiss, "STUDENT");
        JsonNode notePage = ok(saMiss, get("/api/notifications?unreadOnly=true"), null);
        assertTrue(notePage.size() >= 1);
        long firstNote = notePage.get(0).path("id").asLong();
        long beforeUnread = ok(saMiss, get("/api/notifications/unread-count"), null).path("count").asLong();
        ok(saMiss, post("/api/notifications/" + firstNote + "/read"), null);
        assertEquals(beforeUnread - 1, ok(saMiss, get("/api/notifications/unread-count"), null).path("count").asLong());
        assertEquals("STUDENT", ok(saMiss, get("/api/home/dashboard"), null).path("role").asText());
        assertEquals("TEACHER", ok(ta, get("/api/home/dashboard"), null).path("role").asText());
        assertTrue(ok(ta, get("/api/home/dashboard"), null).path("todos").isArray());

        // 学生提交疑似错版问题，任课教师可答复，其他教师不可见/不可答。
        Map<String, Object> qBody = new LinkedHashMap<>();
        qBody.put("category", "WRONG_EDITION");
        qBody.put("title", "疑似收到不同版次");
        qBody.put("description", "请老师核对封面版次");
        qBody.put("contextType", "ORDER_ITEM");
        qBody.put("contextId", itemA);
        long caseId = ok(sa, post("/api/student/cases"), qBody).path("id").asLong();
        JsonNode qsA = ok(ta, get("/api/teacher/workspace/questions"), null);
        assertTrue(qsA.toString().contains("疑似收到不同版次"));
        JsonNode qsB = ok(tb, get("/api/teacher/workspace/questions"), null);
        assertFalse(qsB.toString().contains("疑似收到不同版次"));
        call(tb, post("/api/teacher/workspace/questions/" + caseId + "/reply"), Map.of("note", "越权答复"), 403);
        Map<String, Object> reply = new LinkedHashMap<>();
        reply.put("note", "已核对，指定版本为第1版，请按 ISBN 核对");
        ok(ta, post("/api/teacher/workspace/questions/" + caseId + "/reply"), reply);
        JsonNode cases = ok(sa, get("/api/student/cases"), null);
        assertTrue(cases.toString().contains("指定版本为第1版"));
        assertEquals(1, number("SELECT COUNT(*) FROM notification WHERE user_id=? AND title LIKE '%教师已回复%'", aPaid));

        // 新增教材申请 -> 教务通过 -> 教师发起换版 -> 教务通过。
        String newIsbn = "7" + UUID.randomUUID().toString().replace("-", "").replaceAll("[^0-9]", "5").substring(0, 12);
        Map<String, Object> addBook = new LinkedHashMap<>();
        addBook.put("courseId", courseA);
        addBook.put("title", "新版新增教材-" + tag);
        addBook.put("author", "新作者");
        addBook.put("isbn", newIsbn);
        addBook.put("publisher", "新版出版社");
        addBook.put("edition", "第2版");
        addBook.put("price", new BigDecimal("66.00"));
        addBook.put("reason", "课程大纲更新");
        long bookReqId = ok(ta, post("/api/teacher/workspace/textbook-requests"), addBook).path("id").asLong();
        Map<String, Object> approveBook = new LinkedHashMap<>();
        approveBook.put("result", 1);
        approveBook.put("comment", "同意新增书目");
        long approvedBookId = ok(adminToken, post("/api/admin/teaching/textbook-requests/" + bookReqId + "/review"), approveBook).path("textbookId").asLong();
        assertEquals(1, number("SELECT status FROM teaching_textbook_request WHERE id=?", bookReqId));
        assertEquals(newIsbn, db.queryForObject("SELECT isbn FROM textbook WHERE id=?", String.class, approvedBookId));

        Map<String, Object> editReq = new LinkedHashMap<>();
        editReq.put("selectionId", selA);
        editReq.put("newTextbookId", newBook);
        editReq.put("reason", "更换新版，需保留旧版已付");
        long editionReqId = ok(ta, post("/api/teacher/workspace/edition-requests"), editReq).path("id").asLong();
        Map<String, Object> approveEdition = new LinkedHashMap<>();
        approveEdition.put("result", 1);
        approveEdition.put("comment", "同意换版，旧版已付继续履约");
        JsonNode review = ok(adminToken, post("/api/admin/teaching/edition-requests/" + editionReqId + "/review"), approveEdition);
        long newSelectionId = review.path("newSelectionId").asLong();
        assertEquals(1, number("SELECT status FROM teaching_edition_request WHERE id=?", editionReqId));
        assertEquals(0, number("SELECT active_version FROM textbook_selection WHERE id=?", selA));
        assertEquals(1, number("SELECT active_version FROM textbook_selection WHERE id=?", newSelectionId));
        assertEquals(newBook, number("SELECT textbook_id FROM textbook_selection WHERE id=?", newSelectionId));
        assertEquals(oldBook, number("SELECT textbook_id FROM textbook_selection WHERE id=?", selA), "换版不清除旧版本");
        assertEquals(selA, number("SELECT selection_id FROM order_item WHERE id=?", itemA), "已发批次明细仍指向旧版");
        assertEquals(paidRecord, number("SELECT id FROM student_textbook WHERE order_item_id=? AND pay_status=1", itemA), "已付订单原样保留");
        assertEquals(0, number("SELECT after_sale_status FROM student_textbook WHERE id=?", paidRecord), "已付订单未被退款或改写");
        assertEquals(1, number("SELECT COUNT(*) FROM notification WHERE user_id=? AND biz_type='TEACHING_EDITION'", aPaid));
        assertTrue(ok(adminToken, get("/api/admin/teaching/edition-requests"), null).size() >= 1);

        // 复用新版本到本人下一学期课程，生成待审核草稿并保留来源说明。
        String nextSemester = "2027-2028-1";
        long targetCourse = course(teacherA, classA, nextSemester, "复用目标课程-");
        Map<String, Object> reuse = new LinkedHashMap<>();
        reuse.put("sourceSelectionId", newSelectionId);
        reuse.put("targetCourseId", targetCourse);
        reuse.put("reason", "下学期继续使用");
        long reused = ok(ta, post("/api/teacher/workspace/reuse"), reuse).path("id").asLong();
        assertEquals(0, number("SELECT status FROM textbook_selection WHERE id=?", reused));
        assertEquals(newBook, number("SELECT textbook_id FROM textbook_selection WHERE id=?", reused));
        assertTrue(db.queryForObject("SELECT reason FROM textbook_selection WHERE id=?", String.class, reused).startsWith("复用书单"));
        assertTrue(ok(ta, get("/api/teacher/workspace/reusable"), null).size() >= 1);
    }

    @Test
    void unifiedCaseSupportsNeedInfoRejectFeedbackResolveAndCloseWithIsolation() throws Exception {
        String semester = "2026-2027-1";
        long teacher = user(null, "TEACHER", "工单教师-");
        long classId = clazz("工单班-", 1);
        long student = user(classId, "STUDENT", "工单学生-");
        long other = user(clazz("他班-", 1), "STUDENT", "他班学生-");
        long courseId = course(teacher, classId, semester, "工单课程-");
        String studentToken = jwt.createToken(student, "STUDENT");
        String otherToken = jwt.createToken(other, "STUDENT");
        Map<String, Object> create = new LinkedHashMap<>();
        create.put("category", "MISSING_BOOK");
        create.put("title", "没有收到教材");
        create.put("description", "开课两周仍未领到");
        create.put("contextType", "COURSE");
        create.put("contextId", courseId);
        long caseId = ok(studentToken, post("/api/student/cases"), create).path("id").asLong();
        // 他班不能为该课程创建，也不能查看或操作该学生的工单。
        call(otherToken, post("/api/student/cases"), create, 403);
        assertFalse(ok(studentToken, get("/api/student/cases"), null).isEmpty());
        assertTrue(ok(otherToken, get("/api/student/cases"), null).isEmpty());
        call(otherToken, get("/api/admin/cases/" + caseId), null, 403);
        call(otherToken, post("/api/student/cases/" + caseId + "/confirm"), Map.of(), 404);
        assertFalse(ok(otherToken, get("/api/student/cases"), null).toString().contains("没有收到教材"));

        // 同人同上下文同类别未结只保留一张。
        call(studentToken, post("/api/student/cases"), create, 400);
        assertEquals(1, number("SELECT COUNT(*) FROM service_case WHERE student_id=? AND category='MISSING_BOOK' AND context_ref=?", student, "COURSE:" + courseId));

        ok(adminToken, post("/api/admin/cases/" + caseId + "/accept"), Map.of("note", "已受理，核对发放记录"));
        assertEquals("ACCEPTED", statusOf(caseId));
        ok(adminToken, post("/api/admin/cases/" + caseId + "/need-info"), Map.of("note", "请补充领书编号或选书截图"));
        assertEquals("NEED_INFO", statusOf(caseId));
        ok(studentToken, post("/api/student/cases/" + caseId + "/supplement-info"), Map.of("note", "补充：已付款，选书记录与订单号已截图"));
        assertEquals("ACCEPTED", statusOf(caseId));
        ok(adminToken, post("/api/admin/cases/" + caseId + "/reject"), Map.of("note", "当前发放记录与描述不符，暂不能办理"));
        assertEquals("REJECTED", statusOf(caseId));
        ok(studentToken, post("/api/student/cases/" + caseId + "/feedback"), Map.of("note", "已重新核对，确为漏发，请再次处理"));
        assertEquals("ACCEPTED", statusOf(caseId));
        ok(adminToken, post("/api/admin/cases/" + caseId + "/resolve"), Map.of("note", "确认补发，已登记领取时间"));
        assertEquals("RESOLVED", statusOf(caseId));
        JsonNode detail = ok(adminToken, get("/api/admin/cases/" + caseId), null);
        assertEquals("确认补发，已登记领取时间", detail.path("resolution").asText());
        ok(studentToken, post("/api/student/cases/" + caseId + "/confirm"), Map.of());
        assertEquals("CLOSED", statusOf(caseId));
        JsonNode finalCase = ok(studentToken, get("/api/student/cases"), null).get(0);
        assertEquals(caseId, finalCase.path("id").asLong());
        assertEquals(8, finalCase.path("events").size(), "CREATE/ACCEPT/NEED_INFO/STUDENT_SUPPLEMENT/REJECT/REFEEDBACK/RESOLVE/CONFIRM");
        assertEquals(1, number("SELECT COUNT(*) FROM notification WHERE user_id=? AND biz_type='CASE' AND title LIKE '%已受理%'", student));
        assertEquals(1, number("SELECT COUNT(*) FROM notification WHERE user_id=? AND biz_type='CASE' AND title LIKE '%需要补充%'", student));
        assertEquals(1, number("SELECT COUNT(*) FROM notification WHERE user_id=? AND biz_type='CASE' AND title LIKE '%驳回%'", student));
        // 未结束的必需状态不能被跳过；已关闭工单再次确认应拒绝。
        call(studentToken, post("/api/student/cases/" + caseId + "/confirm"), Map.of(), 400);
        // 收尾状态与操作人均有留痕。
        assertEquals(8, number("SELECT COUNT(*) FROM service_case_event WHERE case_id=?", caseId));
        assertEquals(0, number("SELECT COUNT(*) FROM service_case_event WHERE case_id=? AND actor_id IS NULL", caseId));
    }

    @Test
    void pickupSlotsAreVisibleAndCapacityIsEnforced() throws Exception {
        String semester = "2026-2027-1";
        long teacher = user(null, "TEACHER", "预约教师-");
        long cls = clazz("预约班-", 2);
        long s1 = user(cls, "STUDENT", "预约学生1-");
        long s2 = user(cls, "STUDENT", "预约学生2-");
        long bookId = book("预约教材-" + tag, new BigDecimal("30.00"), 0, 0);
        long courseId = course(teacher, cls, semester, "预约课程-");
        long sel = selection(courseId, bookId, teacher, cls, semester, 2, LocalDate.now().plusDays(2));
        long batchId = newBatch(sel, semester);
        long itemId = number("SELECT id FROM order_item WHERE batch_id=? AND selection_id=?", batchId, sel);
        batches.publish(batchId);
        buy(s1, itemId, 1, "30.00");
        buy(s2, itemId, 1, "30.00");
        batches.close(batchId);
        String t1 = jwt.createToken(s1, "STUDENT");
        String t2 = jwt.createToken(s2, "STUDENT");
        LocalDateTime start = LocalDateTime.now().plusHours(1).withNano(0);
        LocalDateTime end = start.plusHours(1);
        Map<String, Object> slot = new LinkedHashMap<>();
        slot.put("batchId", batchId);
        slot.put("location", "图书馆一楼教材发放点");
        slot.put("startTime", start.toString());
        slot.put("endTime", end.toString());
        slot.put("capacity", 1);
        long slotId = ok(adminToken, post("/api/admin/pickup/slots"), slot).path("id").asLong();
        JsonNode visible = ok(t1, get("/api/student/purchase/pickup").param("batchId", String.valueOf(batchId)), null);
        assertEquals(1, visible.path("slots").size());
        assertEquals("图书馆一楼教材发放点", visible.path("slots").get(0).path("location").asText());
        assertEquals(1, visible.path("slots").get(0).path("remaining").asInt());
        assertEquals(0, visible.path("appointment").size());

        long appointment = ok(t1, post("/api/student/purchase/pickup/appointments"), Map.of("slotId", slotId)).path("id").asLong();
        // 同一学生重复点同一时段幂等，不占第二个名额。
        assertEquals(appointment, ok(t1, post("/api/student/purchase/pickup/appointments"), Map.of("slotId", slotId)).path("id").asLong());
        call(t2, post("/api/student/purchase/pickup/appointments"), Map.of("slotId", slotId), 400);
        assertEquals(1, number("SELECT COUNT(*) FROM pickup_appointment WHERE slot_id=? AND status='BOOKED'", slotId));
        call(t2, delete("/api/student/purchase/pickup/appointments/" + appointment), null, 403);
        call(t2, post("/api/student/purchase/pickup/appointments"), Map.of("slotId", slotId), 400);
        ok(t1, delete("/api/student/purchase/pickup/appointments/" + appointment), null);
        assertEquals(0, number("SELECT COUNT(*) FROM pickup_appointment WHERE slot_id=? AND status='BOOKED'", slotId));
        // 取消后释放名额，另一学生可预约；有有效预约的时段不能停用。
        long secondAppointment = ok(t2, post("/api/student/purchase/pickup/appointments"), Map.of("slotId", slotId)).path("id").asLong();
        assertEquals(1, number("SELECT COUNT(*) FROM pickup_appointment WHERE slot_id=? AND status='BOOKED'", slotId));
        call(adminToken, delete("/api/admin/pickup/slots/" + slotId), null, 400);
        call(t2, delete("/api/student/purchase/pickup/appointments/" + secondAppointment), null, 200);
        ok(adminToken, delete("/api/admin/pickup/slots/" + slotId), null);
        assertEquals(0, number("SELECT active FROM pickup_slot WHERE id=?", slotId));
        // 管理员可查看预约及学生信息，学生接口不泄露他人名单。
        JsonNode adminSlots = ok(adminToken, get("/api/admin/pickup/slots").param("batchId", String.valueOf(batchId)), null);
        assertTrue(adminSlots.isArray());
        assertFalse(ok(t1, get("/api/student/purchase/pickup").param("batchId", String.valueOf(batchId)), null)
                .path("slots").toString().contains("studentName"));
    }

    private String statusOf(long caseId) {
        return db.queryForObject("SELECT status FROM service_case WHERE id=?", String.class, caseId);
    }
}
