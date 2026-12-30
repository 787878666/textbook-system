package com.example.textbook;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.*;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

class MarketFlowTest extends Phase2TestSupport {
    static final String API = "/api/student/market";
    static final String ADMIN = "/api/admin/market/reports";
    long sellerId, bookId;
    String seller, buyer, other, admin, isbn;

    @BeforeEach
    void accounts() {
        long cls = clazz("书市", 3);
        sellerId = user(cls, "STUDENT", "卖家");
        seller = jwt.createToken(sellerId, "STUDENT");
        buyer = jwt.createToken(user(cls, "STUDENT", "买家"), "STUDENT");
        other = jwt.createToken(user(cls, "STUDENT", "同学"), "STUDENT");
        admin = jwt.createToken(adminId, "ADMIN");
        bookId = book("教材" + suffix, "39.99", 3, 5);
        isbn = db.queryForObject("SELECT isbn FROM textbook WHERE id=?", String.class, bookId);
    }

    long copy() throws Exception {
        return ok(seller, post(API + "/copies"), Map.of("isbn", isbn, "course", "算法")).asLong();
    }

    Map<String,Object> offer(long id) {
        return Map.of("copyId", id, "price", "12.50", "quality", "八成新", "notes", "少量划线，无缺页",
                "campus", "主校区", "area", "图书馆", "slot", "下午", "meeting", "南门 15:30");
    }

    long publish(long id) throws Exception {
        return ok(seller, post(API + "/listings"), offer(id)).asLong();
    }

    String reserve(long id) { return API + "/listings/" + id + "/reserve"; }
    String trade(long id) { return API + "/trades/" + id; }

    @Test
    void shelfOnlyImportsMyReceivedCopiesOnceIncludingSupplements() throws Exception {
        long cls = number("SELECT class_id FROM sys_user WHERE id=?", sellerId);
        long teacher = user(null, "TEACHER", "教师");
        String term = "2030-2031-1";
        long course = course(teacher,cls,term,"算法");
        long selection = selection(course,bookId,teacher,cls,term,3,java.time.LocalDate.now().plusDays(30));
        long batch = createNewBatch(selection,term,"书市");
        long item = number("SELECT id FROM order_item WHERE batch_id=?", batch);
        long row = insert("INSERT INTO student_textbook(order_item_id,student_id,book_type,pay_status) VALUES(?,?,1,1)", item, sellerId);
        db.update("UPDATE order_item SET chosen_count=1 WHERE id=?", item);
        assertEquals(0, ok(seller, post(API + "/shelf"), null).size());
        db.update("UPDATE student_textbook SET receive_status=1 WHERE id=?", row);
        db.update("""
                INSERT INTO supplement_order(supplement_no,student_id,selection_id,textbook_id,isbn,title,course_id,
                    book_type,unit_price,pay_amount,pay_status,status,expires_at,created_by)
                SELECT ?,?,id,?,?,?,course_id,1,20,20,1,'COMPLETED',NOW(),? FROM textbook_selection LIMIT 1
                """, unique("SX"),sellerId,bookId,isbn,"补订书",adminId);
        for (int i=0; i<2; i++) {
            var shelf = ok(seller, post(API + "/shelf"), null);
            assertEquals(2, shelf.size());
            assertTrue(shelf.toString().contains("补订书"));
        }
        assertEquals(0, ok(other, post(API + "/shelf"), null).size());
    }

    @Test
    void manualCopyDoesNotCreateSchoolBookAndCannotInjectPrivateDetails() throws Exception {
        long count = number("SELECT COUNT(*) FROM textbook");
        long id = ok(seller, post(API + "/copies"), Map.of("isbn","978-7-123-45678-9", "title","自购","edition","第2版")).asLong();
        assertEquals(count, number("SELECT COUNT(*) FROM textbook"));
        call(seller, post(API + "/copies/" + id + "/recycle"), null, 400);
        for (Map<String,String> fields : List.of(Map.of("price","1.111"), Map.of("area","宿舍楼 301"),
                Map.of("notes","13800138000"), Map.of("photo","https://example.com/external"))) {
            var form = new HashMap<>(offer(id));
            form.putAll(fields);
            call(seller,post(API + "/listings"),form,400);
        }
        publish(id);
    }

    @Test
    void oldQuantityFormCannotBypassPublicListing() throws Exception {
        var form = Map.of("items", List.of(Map.of("textbookId", bookId, "quantity", 1)));
        long pending = ok(seller,post("/api/student/recycles"), form).asLong();
        long id = copy();
        call(seller,post(API + "/listings"),offer(id),400);
        ok(seller,put("/api/student/recycles/" + pending + "/withdraw"),null);
        publish(id);
        call(seller,post("/api/student/recycles"),form,400);
    }

    @Test
    void publicationAndRecyclingCannotBothClaimOneCopy() throws Exception {
        long id = copy();
        CyclicBarrier start = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var listing = pool.submit(() -> {
                start.await(10, TimeUnit.SECONDS);
                return mvc.perform(post(API + "/listings").header("Authorization", "Bearer " + seller)
                        .contentType("application/json").content(json.writeValueAsBytes(offer(id)))).andReturn();
            });
            start.await(10, TimeUnit.SECONDS);
            var recycle = mvc.perform(post(API + "/copies/" + id + "/recycle")
                    .header("Authorization", "Bearer " + seller)).andReturn();
            var codes = new ArrayList<Integer>();
            for (var result : List.of(listing.get(), recycle)) {
                codes.add(json.readTree(result.getResponse().getContentAsByteArray()).path("code").asInt());
            }
            Collections.sort(codes);
            assertEquals(List.of(200,400), codes);
            assertEquals(1, number("SELECT COUNT(*) FROM market_listing WHERE active_copy=?", id)
                    + number("SELECT COUNT(*) FROM recycle_order WHERE student_id=?", sellerId));
        }
    }

    @Test
    void photoOnlyReturnedInVisibleDetailAndOriginalMetadataRemoved() throws Exception {
        var bytes = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(8,8,java.awt.image.BufferedImage.TYPE_INT_RGB), "jpeg", bytes);
        bytes.write("private-location".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        String prefix = "data:image/jpeg;base64,";
        var form = new HashMap<>(offer(copy()));
        form.put("photo", prefix + Base64.getEncoder().encodeToString(bytes.toByteArray()));
        long id = ok(seller,post(API + "/listings"),form).asLong();
        JsonNode detail = ok(buyer,get(API + "/listings/" + id),null);
        assertFalse(ok(buyer,get(API + "/listings"),null).toString().contains(prefix));
        String photo = detail.path("photo").asText();
        assertTrue(photo.startsWith(prefix));
        assertTrue(Base64.getDecoder().decode(photo.substring(prefix.length())).length < bytes.size());
        ok(seller,post(API + "/listings/" + id + "/remove"),null);
        call(buyer,get(API + "/listings/" + id),null,404);
    }

    @Test
    void oneConcurrentReservationThenOtherBuyerCanReserveAfterCancel() throws Exception {
        long id = publish(copy());
        CyclicBarrier start = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var results = new ArrayList<Future<JsonNode>>();
            for (String token : List.of(buyer, other)) {
                results.add(pool.submit(() -> {
                    start.await(5, TimeUnit.SECONDS);
                    return json.readTree(mvc.perform(post(reserve(id)).header("Authorization", "Bearer " + token))
                            .andReturn().getResponse().getContentAsByteArray());
                }));
            }
            JsonNode a = results.get(0).get(), b = results.get(1).get();
            boolean first = a.path("code").asInt() == 200;
            assertEquals(200, (first ? a : b).path("code").asInt());
            assertEquals(400, (first ? b : a).path("code").asInt());
            long order = (first ? a : b).path("data").asLong();
            assertEquals(1, number("SELECT COUNT(*) FROM market_trade WHERE listing_id=?", id));
            ok(first ? buyer : other, post(trade(order) + "/cancel"), null);
            assertNotEquals(order, ok(first ? other : buyer, post(reserve(id)), null).asLong());
            call(seller, post(trade(order) + "/deliver"), null, 400);
        }
    }

    List<?> school() {
        return List.of(db.queryForList("SELECT new_stock,used_stock,new_locked_stock,used_locked_stock FROM textbook WHERE id=?", bookId),
                number("SELECT COUNT(*) FROM inventory_record"), number("SELECT COUNT(*) FROM stock_reservation"),
                number("SELECT COUNT(*) FROM recycle_order"), number("SELECT COUNT(*) FROM used_book_recycle"),
                decimal("SELECT COALESCE(SUM(pay_amount),0) FROM student_textbook"));
    }

    @Test
    void handoffIsOrderedPrivateAndIdempotentWithoutSchoolWrites() throws Exception {
        var before = school();
        long copy = copy(), listing = publish(copy);
        JsonNode visible = ok(buyer, get(API + "/listings"), null);
        assertTrue(visible.toString().contains(isbn));
        for (String field : List.of("studentId", "sellerId", "username", "phone", "meeting", "南门"))
            assertFalse(visible.toString().contains(field));
        call(seller, post(reserve(listing)), null, 400);
        call(admin, post(reserve(listing)), null, 403);
        long id = ok(buyer, post(reserve(listing)), null).asLong();
        call(other, get(trade(id)), null, 404);
        call(other, post(trade(id) + "/cancel"), null, 404);
        call(buyer, post(trade(id) + "/receive"), null, 400);
        call(buyer, post(trade(id) + "/deliver"), null, 403);
        call(seller, post(API + "/listings/" + listing + "/remove"), null, 400);
        for (int i = 0; i < 2; i++) ok(seller, post(trade(id) + "/deliver"), null);
        call(seller, post(trade(id) + "/cancel"), null, 400);
        for (int i = 0; i < 2; i++) ok(buyer, post(trade(id) + "/receive"), null);
        for (String token : List.of(seller, buyer)) {
            var order = ok(token, get(trade(id)), null);
            assertEquals("SOLD", order.path("status").asText());
            assertEquals("南门 15:30", order.path("meeting").asText());
            assertEquals(12.50, order.path("price").asDouble());
            assertEquals(id, order.path("id").asLong());
        }
        assertEquals(1, number("SELECT COUNT(*) FROM market_trade WHERE listing_id=? AND status='SOLD'", listing));
        call(seller, post(API + "/listings"), offer(copy), 400);
        assertEquals(before, school());
    }

    @Test
    void expirationCannotBeDeliveredOrCancelNewReservation() throws Exception {
        long listing = publish(copy());
        long id = ok(buyer, post(reserve(listing)), null).asLong();
        assertTrue(number("SELECT TIMESTAMPDIFF(MINUTE,NOW(),expires_at) FROM market_trade WHERE id=?", id) >= 1439);
        db.update("UPDATE market_trade SET expires_at=NOW() WHERE id=?", id);
        call(seller, post(trade(id) + "/deliver"), null, 400);
        ok(other, post(reserve(listing)), null);
        assertEquals("EXPIRED", ok(buyer, get(trade(id)), null).path("status").asText());
        call(buyer, post(trade(id) + "/cancel"), null, 400);
        call(buyer, post(reserve(listing)), null, 400);
    }

    @Test
    void copiesOfSameEditionCanTakeDifferentPaths() throws Exception {
        long a = copy(), b = copy();
        String recycle = API + "/copies/" + a + "/recycle";
        call(other, post(recycle), null, 404);
        call(other, post(API + "/listings"), offer(a), 404);
        long order = ok(seller, post(recycle), null).asLong();
        call(seller, post(API + "/listings"), offer(a), 400);
        publish(b);
        call(seller, post(API + "/copies/" + b + "/recycle"), null, 400);
        call(seller, put("/api/student/recycles/" + order), Map.of("items", List.of(Map.of("textbookId", bookId, "quantity", 2))), 400);
        ok(seller, put("/api/student/recycles/" + order + "/withdraw"), null);
        long listing = publish(a);
        call(seller, post(recycle), null, 400);
        ok(seller, post(API + "/listings/" + listing + "/remove"), null);
        for (int accepted : List.of(0, 1)) {
            long application = ok(seller, post(recycle), null).asLong();
            long item = number("SELECT id FROM recycle_order_item WHERE order_id=?", application);
            ok(admin, post("/api/admin/recycles/" + application + "/check"), Map.of("items", List.of(
                    Map.of("itemId", item, "accepted", accepted, "damaged", 1-accepted, "wrongEdition", 0, "pirated", 0))));
        }
        call(seller, post(API + "/listings"), offer(a), 400);
        assertEquals(6, number("SELECT used_stock FROM textbook WHERE id=?", bookId));
    }

    @Test
    void reservedDisputePausesTimeoutAndOnlyOneDecisionCanApply() throws Exception {
        long listing = publish(copy());
        long id = ok(buyer, post(reserve(listing)), null).asLong();
        long dispute = ok(seller, post(trade(id) + "/dispute"), Map.of("reason", "约定有误")).asLong();
        db.update("UPDATE market_trade SET expires_at=NOW()-INTERVAL 1 HOUR WHERE id=?", id);
        db.update("UPDATE market_report SET created_at=NOW()-INTERVAL 2 HOUR WHERE id=?", dispute);
        call(other, post(reserve(listing)), null, 400);
        call(seller, post(trade(id) + "/deliver"), null, 400);
        assertEquals("RESERVED", ok(buyer,get(trade(id)),null).path("status").asText());
        assertFalse(ok(other,get(API + "/reports"),null).toString().contains("约定有误"));
        var resolve = Map.of("decision","RESUME","result","已核对","price","0.01");
        call(seller, post(ADMIN + "/" + dispute), resolve, 403);
        ok(admin, post(ADMIN + "/" + dispute), resolve);
        call(admin, post(ADMIN + "/" + dispute), Map.of("decision","REMOVE","result","重复处理"), 400);
        assertTrue(number("SELECT TIMESTAMPDIFF(MINUTE,NOW(),expires_at) FROM market_trade WHERE id=?",id) >= 59);
        assertEquals(12.50,ok(buyer,get(trade(id)),null).path("price").asDouble());
        ok(seller,post(trade(id) + "/deliver"),null);
        ok(buyer,post(trade(id) + "/receive"),null);
    }

    @Test
    void reportFreezesListingAndDisputeRequiresResolution() throws Exception {
        long copy = copy(), listing = publish(copy);
        long report = ok(other, post(API + "/listings/" + listing + "/report"), Map.of("reason","书图不符")).asLong();
        call(buyer, post(reserve(listing)), null, 400);
        call(seller, post(API + "/listings/" + listing + "/remove"), null, 400);
        call(buyer, get(ADMIN), null, 403);
        ok(admin, post(ADMIN + "/" + report), Map.of("decision","RESUME","result","核实无误"));
        long id = ok(buyer, post(reserve(listing)), null).asLong();
        ok(seller, post(trade(id) + "/deliver"), null);
        long dispute = ok(buyer, post(trade(id) + "/dispute"), Map.of("reason","缺页")).asLong();
        call(buyer, post(trade(id) + "/receive"), null, 400);
        call(seller, post(API + "/listings"), offer(copy), 400);
        ok(admin, post(ADMIN + "/" + dispute), Map.of("decision","REMOVE","result","已退书"));
        for (String token : List.of(seller, buyer))
            assertTrue(ok(token, get(API + "/reports"), null).toString().contains("已退书"));
        publish(copy);
    }
}
