package com.example.textbook;

import com.example.textbook.auth.LoginUser;
import com.example.textbook.auth.UserContext;
import com.example.textbook.common.BizException;
import com.example.textbook.dto.Phase2ProcurementRequests;
import com.example.textbook.service.*;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

class Phase2RegressionTest extends Phase2TestSupport {
    @Autowired Phase2PickupService pickup;
    @Autowired Phase2TeacherService teaching;
    private final String sem = "2026-2027-1";
    private record Scene(long teacher, long a, long b, long course, long selection, long book, long batch, long item) {}
    private Scene scene(int stock,int used) { return sceneWith(book("验收"+suffix,"42.00",stock,used),true); }
    private Scene sceneWith(long book, boolean publish) {
        long instructor=user(null,"TEACHER","教师");
        long cls=clazz("实训",2);
        long a=user(cls,"STUDENT","学生甲"), b=user(cls,"STUDENT","学生乙");
        long course=course(instructor,cls,sem,"课");
        long selection=selection(course,book,instructor,cls,sem,2,LocalDate.now().plusDays(2));
        long batch=createNewBatch(selection,sem,"复测");
        long item=number("select id from order_item where batch_id=?",batch);
        if(publish) batches.publish(batch);
        return new Scene(instructor,a,b,course,selection,book,batch,item);
    }
    private long record(long student,long item) {
        return number("select id from student_textbook where student_id=? and order_item_id=?",student,item);
    }

    private void checkChoices(Scene s, int total, int old) {
        var item = batches.items(s.batch).getFirst();
        assertEquals(total, item.getChosenCount());
        assertEquals(old, item.getOldChosenCount());
        assertEquals(total - old, item.getNewChosenCount());
        assertEquals(total, number("SELECT chosen_count FROM order_item WHERE id=?",s.item));
        assertEquals(old, number("SELECT old_chosen_count FROM order_item WHERE id=?",s.item));
        assertEquals(total, number("SELECT COUNT(*) FROM student_textbook WHERE order_item_id=?",s.item));
    }

    @Test
    void disabledBooksAreExcludedAtCreationAndRecheckedAtPublication() {
        var s = sceneWith(book("停用教材", "42.00", 1, 0), false);
        db.update("UPDATE textbook SET status=0 WHERE id=?",s.book);
        assertThrows(BizException.class, () -> batches.publish(s.batch));
        assertEquals(0,number("SELECT status FROM order_batch WHERE id=?",s.batch));
        assertEquals(0,number("SELECT COUNT(*) FROM course_roster_snapshot WHERE course_id=?",s.course));
        batches.deleteDraft(s.batch);
        assertTrue(batches.candidates(sem).stream().noneMatch(c -> c.getId() == s.selection));
        assertThrows(BizException.class, () -> createNewBatch(s.selection,sem,"停用"));
    }

    @Test
    void legacyUnpaidOrderPreventsPrematureCompletionAndQuotaChangesStayAtomic() throws Exception {
        var s = sceneWith(book("旧流程","42.00",1,1),false);
        db.update("UPDATE order_batch SET flow_mode=0 WHERE id=?",s.batch);
        batches.publish(s.batch);
        long id = asStudent(s.a, () -> orders.choose(choice(s.item,1)));
        checkChoices(s,1,0);
        asStudent(s.a, () -> orders.changeBookType(id,2));
        asStudent(s.a, () -> orders.changeBookType(id,2));
        checkChoices(s,1,1);
        asStudent(s.a, () -> orders.changeBookType(id,1));
        checkChoices(s,1,0);
        buy(s.b,s.item,2,"21.00");
        checkChoices(s,2,1);
        batches.deliver(record(s.b,s.item));
        assertNotEquals(3,number("SELECT status FROM order_item WHERE id=?",s.item));
        asStudent(s.a, () -> orders.cancel(id));
        checkChoices(s,1,1);
    }

    @Test
    void rosterCountersFollowWaitlistSelfSupplyAndClosingEvenAboveForecast() throws Exception {
        var s = sceneWith(book("名单","42.00",0,1),false);
        batches.updateItemQuantity(s.batch, s.item, 1);
        batches.publish(s.batch);
        long first = asStudent(s.a, () -> orders.choose(choice(s.item,2)));
        long second = asStudent(s.b, () -> orders.choose(choice(s.item,1)));
        checkChoices(s,2,1);
        assertThrows(BizException.class, () -> asStudent(s.b, () -> orders.changeBookType(second,2)));
        checkChoices(s,2,1);
        var waiting = asStudent(s.b, () -> purchase.joinWaitlist(s.item,second));
        checkChoices(s,1,1);
        asStudent(s.a, () -> orders.changeBookType(first,1));
        checkChoices(s,2,1);
        asStudent(s.b, () -> purchase.cancelWaitlist(((Number) waiting.get("id")).longValue()));
        checkChoices(s,1,0);
        asStudent(s.a, () -> purchase.markSelf(s.item,"自备"));
        checkChoices(s,0,0);
        asStudent(s.b, () -> orders.choose(choice(s.item,2)));
        checkChoices(s,1,1);
        batches.close(s.batch);
        checkChoices(s,0,0);
    }

    @Test
    void teacherPortalTracksSettledOutstandingCopiesInsteadOfForecast() throws Exception {
        var s = scene(0,0);
        String token = jwt.createToken(s.teacher, "TEACHER");
        String url = "/api/teacher/portal/fulfillment";
        buy(s.a,s.item,1,"42.00");
        batches.close(s.batch);
        var item = ok(token,get(url),null).get(0);
        assertEquals(2, item.path("purchaseQty").asInt(-1));
        assertEquals(1, item.path("shortageQty").asInt(-1));
        long id = po(settlement(s.item),"SETTLEMENT",1);
        procurement.receive(id,receipt(unique("R"),poLine(id),1,0,0,0));
        assertEquals(0,ok(token,get(url),null).get(0).path("shortageQty").asInt(-1));
        call(jwt.createToken(s.a,"STUDENT"),get(url),null,403);
        String feedback = "/api/teacher/portal/feedbacks";
        ok(token,post(feedback),Map.of("textbookId",s.book,"feedbackType",1,"content","核对教材目录"));
        assertEquals(1,ok(token,get(feedback),null).path("total").asInt());
    }
    private long supplement(Scene s) throws Exception {
        var courseCase=Map.of("category","MISSED_SELECTION","title","补订","description","错过订书时间","contextType","COURSE","contextId",s.course);
        long cid=ok(jwt.createToken(s.b,"STUDENT"),post("/api/student/cases"),courseCase).path("id").asLong();
        var sup=Map.of("bookType",1,"deadline",LocalDateTime.now().plusDays(1).withNano(0).toString());
        return ok(jwt.createToken(adminId,"ADMIN"),post("/api/admin/cases/"+cid+"/supplement"),sup).path("id").asLong();
    }
    private long po(long source,String type,int qty) {
        return ((Number)procurement.createOrder(orderReq("书店",orderItem(type,source,qty,LocalDate.now().plusDays(1),"20.00"))).get("id")).longValue();
    }
    private long poLine(long id) { return number("select id from purchase_order_line where purchase_order_id=?",id); }
    private long settlement(long item) { return number("select id from demand_settlement where order_item_id=?",item); }
    private long slot(Scene s) {
        return pickup.createSlot(s.batch,"教室",LocalDateTime.now().plusDays(1),LocalDateTime.now().plusDays(2),1);
    }
    private String ready(long student) throws Exception {
        return asStudent(student,()->orders.myOrders().get(0).getFulfillmentStage());
    }

    @Test
    void oldBookCanOnlyBeIssuedAfterSettlement() throws Exception {
        var s = scene(0, 1);
        buy(s.a, s.item, 2, "21.00");
        long order = record(s.a, s.item);
        assertThrows(BizException.class, () -> batches.deliver(order));
        assertThrows(BizException.class, () -> batches.deliverBatch(s.batch));
        assertEquals(0, number("select receive_status from student_textbook where id=?", order));
        assertEquals("WAIT_SETTLEMENT", ready(s.a));
        batches.close(s.batch);
        assertEquals("READY_FOR_PICKUP", ready(s.a));
        batches.deliver(order);
        batches.finish(s.batch);
        assertEquals("RECEIVED", ready(s.a));
    }
    @Test
    void separateSupplementMustNotBeTakenByMainBatch() throws Exception {
        var s=scene(0,0);
        buy(s.a,s.item,1,"42.00");
        batches.close(s.batch);
        long sup=supplement(s);
        asStudent(s.b,()->supplements.pay(sup));
        long po=po(sup,"SUPPLEMENT",1);
        procurement.receive(po,receipt(unique("R"),poLine(po),1,0,0,0));
        long original=record(s.a,s.item);
        String action;
        try {batches.deliver(original); action="ISSUED";} catch (BizException expected) {action="BLOCKED";}
        String extra;
        try {supplements.deliver(sup); extra="ISSUED";} catch (BizException ex) {extra="BLOCKED";}
        assertEquals("BLOCKED/ISSUED",action+"/"+extra);
    }
    @Test
    void anOldBatchArrivalIsNotFreeForANewSettlement() throws Exception {
        long bookId=book("共用教材","42.00",0,0);
        var old=sceneWith(bookId,false);
        db.update("update order_batch set flow_mode=0 where id=?",old.batch);
        batches.publish(old.batch);
        buy(old.a,old.item,1,"42.00");
        buy(old.b,old.item,1,"42.00");
        batches.stockInItem(old.batch,old.item);
        var next=sceneWith(bookId,true);
        buy(next.a,next.item,1,"42.00");
        batches.close(next.batch);
        long alloc=number("select stock_new_alloc from demand_settlement where order_item_id=?",next.item);
        String shipped;
        try {batches.deliverBatch(old.batch);shipped="BOTH";} catch (BizException ex){shipped="BLOCKED";}
        assertEquals("0/BOTH", alloc+"/"+shipped);
    }
    @Test
    void twoPaidOneBookMustNotTellBothStudentsToCollect() throws Exception {
        var s=scene(1,0);
        buy(s.a,s.item,1,"42.00");buy(s.b,s.item,1,"42.00");
        batches.close(s.batch);
        assertEquals("PARTIAL", ready(s.a));
        assertEquals("PARTIAL", ready(s.b));
        batches.deliver(record(s.a, s.item));
        assertEquals("WAIT_ALLOCATION", ready(s.b));
    }
    @Test
    void selfSuppliedStudentCannotTakeTheOnlyPickupSlot() throws Exception {
        var s=scene(1,0);
        buy(s.a,s.item,1,"42.00");
        asStudent(s.b,()->purchase.markSelf(s.item,"已有"));
        batches.close(s.batch);
        long slot=slot(s);
        boolean self;
        try {asStudent(s.b,()->pickup.book(slot));self=true;}catch(BizException ex){self=false;}
        boolean paid;
        try {asStudent(s.a,()->pickup.book(slot));paid=true;}catch(BizException ex){paid=false;}
        assertEquals("false/true",self+"/"+paid);
    }
    @Test
    void teacherCountsMustAgreeWithUnpaidSnapshot() throws Exception {
        var s=scene(0,0);
        asStudent(s.a,()->orders.choose(choice(s.item,1)));
        batches.close(s.batch);
        var demand=db.queryForMap("select unpaid_qty,unresponsive_qty from demand_settlement where order_item_id=?",s.item);
        UserContext.set(new LoginUser(s.teacher,"TEACHER"));
        var stats=teaching.courses().stream().flatMap(c->c.getItems().stream()).filter(i->i.getOrderItemId()!=null&&i.getOrderItemId()==s.item).findFirst().orElseThrow();
        assertEquals(demand.get("unpaid_qty")+"/"+demand.get("unresponsive_qty"),stats.getUnpaidCount()+"/"+stats.getUnresponsiveCount());
    }
    @Test
    void expiredNewSupplementDoesNotStayPendingForever() throws Exception {
        var s=scene(0,0);
        batches.close(s.batch);
        long sup=supplement(s);
        db.update("update supplement_order set expires_at=date_sub(now(),interval 2 hour) where id=?",sup);
        reservations.expireDueNow(LocalDateTime.now());
        assertThrows(BizException.class,()->asStudent(s.b,()->supplements.pay(sup)));
        assertEquals("EXPIRED",db.queryForObject("select status from supplement_order where id=?",String.class,sup));
    }
    @Test
    void publishDraftMustDetectReplacedEdition() throws Exception {
        var s=sceneWith(book("教材","42.00",0,0),false);
        long newBook=book("新版","42.00",1,0);
        long request=ok(jwt.createToken(s.teacher,"TEACHER"), post("/api/teacher/workspace/edition-requests"),
            Map.of("selectionId",s.selection, "newTextbookId",newBook,"reason","课程换版")).path("id").asLong();
        ok(jwt.createToken(adminId,"ADMIN"),post("/api/admin/teaching/edition-requests/"+request+"/review"),
            Map.of("result",1,"comment","同意换版"));
        assertEquals(0,number("select active_version from textbook_selection where id=?",s.selection));
        assertThrows(BizException.class,()->batches.publish(s.batch));
    }
    @Test
    void receiptNumberShouldRejectDifferentContents() throws Exception {
        var s=scene(0,0);
        buy(s.a,s.item,1,"42.00");buy(s.b,s.item,1,"42.00");batches.close(s.batch);
        long po=po(settlement(s.item),"SETTLEMENT",2);long line=poLine(po);
        String key=unique("R");
        procurement.receive(po,receipt(key,line,1,0,0,0));
        assertThrows(BizException.class,()->procurement.receive(po,receipt(key,line,0,0,1,0)));
    }
    @Test
    void legacyStudentWithoutPreviousOrderHasDefaultBooks() throws Exception {
        var s=sceneWith(book("教材","42.00",1,0),false);
        db.update("update order_batch set flow_mode=0 where id=?",s.batch);
        batches.publish(s.batch);
        var implicit=asStudent(s.a,()->purchase.overview(null));
        var explicit=asStudent(s.a,()->purchase.overview(sem));
        assertEquals(1,((List<?>)explicit.get("cards")).size());
        assertEquals(1,((List<?>)implicit.get("cards")).size());
    }

    @Test
    void pickupAppointmentCompletesWithLastBookAndBatch() throws Exception {
        var s=scene(1,0);
        buy(s.a,s.item,1,"42.00"); batches.close(s.batch);
        long slot=slot(s);
        long appt=asStudent(s.a,()->pickup.book(slot));
        batches.deliver(record(s.a,s.item));batches.finish(s.batch);
        String state=db.queryForObject("select status from pickup_appointment where id=?",String.class,appt);
        assertNotEquals("BOOKED",state);
    }

    @Test
    void refundDoesNotLeaveAnInstructionToCollectOnDashboard() throws Exception {
        var s=scene(0,0);
        buy(s.a,s.item,1,"42.00"); batches.close(s.batch);
        long po=po(settlement(s.item),"SETTLEMENT",1);
        var c=new Phase2ProcurementRequests.CancelRemaining(); c.setReason("供应商断货"); c.setDisposition("REFUND");
        procurement.cancelRemaining(poLine(po),c);
        procurement.completeRefund(record(s.a,s.item));batches.finish(s.batch);
        assertEquals("REFUNDED",ready(s.a));
        JsonNode home=ok(jwt.createToken(s.a,"STUDENT"),get("/api/home/dashboard"),null);
        assertEquals("paid-to-pickup",home.path("todos").get(2).path("key").asText());
        assertEquals(0,home.path("todos").get(2).path("count").asInt(-1));
    }

    @Test
    void teacherProcurementGapIsIndependentOfSupplement() throws Exception {
        var s=scene(0,0);
        buy(s.a,s.item,1,"42.00"); batches.close(s.batch);
        long extra=supplement(s);
        asStudent(s.b,()->supplements.pay(extra));
        long p=po(extra,"SUPPLEMENT",1);
        procurement.receive(p,receipt(unique("R"),poLine(p),1,0,0,0));
        supplements.deliver(extra);
        UserContext.set(new LoginUser(s.teacher,"TEACHER"));
        var stat=teaching.courses().stream().flatMap(c->c.getItems().stream()).filter(i->i.getOrderItemId()!=null&&i.getOrderItemId()==s.item).findFirst().orElseThrow();
        assertEquals(1,number("select purchase_new_qty from demand_settlement where order_item_id=?",s.item));
        assertEquals("0/1",stat.getArrivedQty()+"/"+stat.getShortageQty());
    }

    @Test
    void laterRecycledCopiesMustReconcileWithThePaidOldOrder() throws Exception {
        var s=scene(0,0);
        assertEquals(0,number("select use_old_qty from order_item where id=?",s.item));
        var inv=applicationInventory;
        inv.receiveUsed(s.book,1,999999999L,"审查样例");
        buy(s.a,s.item,2,"21.00");batches.close(s.batch);
        batches.deliver(record(s.a,s.item));batches.finish(s.batch);
        String script=Files.readString(Path.of("..","sql","18_inventory_check.sql"));
        String sql=script.substring(script.indexOf("-- 6."),script.indexOf("-- A.")).strip();
        var flagged=db.queryForList(sql).stream().filter(r->((Number)r.get("id")).longValue()==s.item).count();
        assertEquals(0,flagged);
    }
    @Autowired InventoryService applicationInventory;

    @Test
    void rosterRemovalMustNotLeaveActionableButUnpayableOrder() throws Exception {
        var s=scene(1,0);
        long id=asStudent(s.a,()->orders.choose(choice(s.item,1)));
        var body=Map.of("studentId",s.a,"action","REMOVE","reason","退选");
        ok(jwt.createToken(adminId,"ADMIN"),post("/api/admin/course-offerings/"+s.course+"/roster/actions"),body);
        assertThrows(BizException.class,()->asStudent(s.a,()->orders.pay(id)));
        var mine=asStudent(s.a,()->orders.myOrders());
        assertTrue(mine.isEmpty()||!Boolean.TRUE.equals(mine.get(0).getActionable()),"payment refused but actionable=true");
    }

    @Test
    void lateBookRequestMustNotSilentlyOrderTheWrongTitle() throws Exception {
        var s=scene(0,0); batches.close(s.batch);
        long alt=book("另一种教材","69.00",0,0);
        long cls=number("select class_id from course where id=?",s.course);
        long secondSel=selection(s.course,alt,s.teacher,cls,sem,2,LocalDate.now().plusDays(2));
        long second=createNewBatch(secondSel,sem,"另一教材");
        batches.publish(second);batches.close(second);
        var courseCase=Map.of("category","MISSING_BOOK","title","缺书/找不到教材：验收"+suffix,"description","缺少第一批书","contextType","COURSE","contextId",s.course);
        long cid=ok(jwt.createToken(s.b,"STUDENT"),post("/api/student/cases"),courseCase).path("id").asLong();
        var sup=Map.of("bookType",1,"deadline",LocalDateTime.now().plusDays(1).withNano(0).toString());
        String admin=jwt.createToken(adminId,"ADMIN");
        String url="/api/admin/cases/"+cid+"/supplement";
        call(admin,post(url),sup,400);
        assertEquals(0,number("select count(*) from supplement_order where case_id=?",cid));
        JsonNode choices=ok(admin,get(url+"/options"),null);
        assertEquals(2,choices.size());
        Map<String,Object> confirmed=new LinkedHashMap<>(sup);
        confirmed.put("selectionId",s.selection);
        JsonNode result=ok(admin,post(url),confirmed);
        assertEquals(0,result.path("payAmount").decimalValue().compareTo(new BigDecimal("42.00")));
        long selected=number("select textbook_id from supplement_order where id=?",result.path("id").asLong());
        assertEquals(s.book,selected,"supplement payment="+result.path("payAmount"));
    }

    @Test
    void smokeRefundOrReorderMustNotDoubleBookTheSameSource() throws Exception {
        var s=scene(0,0);
        buy(s.a,s.item,1,"42.00"); batches.close(s.batch);
        long id=settlement(s.item);
        long p=po(id,"SETTLEMENT",1);
        assertThrows(BizException.class,()->po(id,"SETTLEMENT",1));
        var c=new Phase2ProcurementRequests.CancelRemaining();c.setReason("更换供应商");c.setDisposition("REORDER");
        procurement.cancelRemaining(poLine(p),c);
        long p2=po(id,"SETTLEMENT",1);
        procurement.receive(p2,receipt(unique("R"),poLine(p2),1,0,0,0));
        batches.deliver(record(s.a,s.item));batches.finish(s.batch);
        assertEquals(0,number("select new_stock from textbook where id=?",s.book));
        assertEquals(3,number("select status from order_batch where id=?",s.batch));
    }

    @Test
    void removingAnUnpaidStudentReleasesTheOldBookToTheNextStudent() throws Exception {
        var s = scene(0, 1);
        long first = asStudent(s.a, () -> orders.choose(choice(s.item, 2)));
        asStudent(s.b, () -> purchase.joinWaitlist(s.item));
        String roster = "/api/admin/course-offerings/" + s.course + "/roster/actions";
        ok(jwt.createToken(adminId, "ADMIN"), post(roster),
                Map.of("studentId", s.a, "action", "REMOVE", "reason", "学生退选课程"));
        assertEquals(0, number("SELECT COUNT(*) FROM stock_reservation WHERE student_textbook_id=? AND status='HELD'", first));
        assertEquals(1, number("SELECT COUNT(*) FROM student_textbook WHERE student_id=? AND order_item_id=? AND book_type=2 AND pay_status=0", s.b, s.item));
        checkChoices(s,1,1);
        assertEquals(1, number("SELECT used_locked_stock FROM textbook WHERE id=?", s.book));
        long promoted = record(s.b, s.item);
        asStudent(s.b, () -> orders.pay(promoted));
        ok(jwt.createToken(adminId, "ADMIN"), post(roster),
                Map.of("studentId", s.b, "action", "REMOVE", "reason", "已购教材仍需保留"));
        assertEquals(1, number("SELECT pay_status FROM student_textbook WHERE id=?", promoted));
        batches.close(s.batch);
        batches.deliver(promoted);
        batches.finish(s.batch);
    }

    @Test
    void studentCanReportMissingBooksBeforeAReadingListExists() throws Exception {
        long teacher = user(null, "TEACHER", "任课教师");
        long c = clazz("开课班", 1);
        long student = user(c, "STUDENT", "学生");
        long mine = course(teacher, c, sem, "本班");
        long other = course(teacher, clazz("其他班", 1), sem, "外班");
        String token = jwt.createToken(student, "STUDENT");
        JsonNode contexts = ok(token, get("/api/student/cases/courses"), null);
        assertEquals(1, contexts.size());
        assertEquals(mine, contexts.get(0).path("courseId").asLong());
        var body = new HashMap<String,Object>();
        body.put("category", "MISSING_BOOK");
        body.put("title", "未找到教材");
        body.put("description", "课程已开，但没有教材");
        body.put("contextType", "COURSE");
        body.put("contextId", other);
        call(token, post("/api/student/cases"), body, 403);
        body.put("contextId", mine);
        assertTrue(ok(token, post("/api/student/cases"), body).path("id").asLong() > 0);
    }

    @Test
    void missingBookUsesPublishedItemEvenWithoutAPreviousOrder() throws Exception {
        var s = scene(0, 0);
        batches.close(s.batch);
        var outsider = scene(0, 0);
        var form = Map.of("category", "MISSING_BOOK", "title", "缺书", "description", "请求补订",
                "contextType", "ORDER_ITEM", "contextId", s.item);
        String endpoint = "/api/student/cases";
        call(jwt.createToken(outsider.a, "STUDENT"), post(endpoint), form, 403);
        long id = ok(jwt.createToken(s.a, "STUDENT"), post(endpoint), form).path("id").asLong();
        String url = "/api/admin/cases/" + id + "/supplement";
        String token = jwt.createToken(adminId, "ADMIN");
        JsonNode options = ok(token, get(url + "/options"), null);
        assertEquals(1, options.size());
        assertEquals(s.selection, options.get(0).path("selectionId").asLong());
        var request = new HashMap<String, Object>();
        request.put("bookType", 1);
        request.put("deadline", LocalDateTime.now().plusDays(1).withNano(0).toString());
        request.put("selectionId", outsider.selection);
        call(token, post(url), request, 400);
        request.put("selectionId", s.selection);
        request.put("expectedPrice", 69);
        call(token, post(url), request, 400);
        request.put("expectedPrice", 42);
        long sup = ok(token, post(url), request).path("id").asLong();
        assertEquals(s.item, number("SELECT order_item_id FROM supplement_order WHERE id=?", sup));
        call(token, post(url), request, 400);
    }

    @Test
    void aFailedWaitlistSwitchKeepsTheOriginalNewBook() throws Exception {
        var s = scene(0, 1);
        long record = asStudent(s.a, () -> orders.choose(choice(s.item, 1)));
        String endpoint = "/api/student/purchase/items/" + s.item + "/waitlist";
        String token = jwt.createToken(s.a, "STUDENT");
        var swap = Map.of("replaceRecordId", record);
        call(token, post(endpoint), swap, 400);
        assertEquals(record, record(s.a, s.item));
        buy(s.b, s.item, 2, "21.00");
        call(token, post(endpoint), Map.of("replaceRecordId", record(s.b, s.item)), 400);
        assertEquals(record, record(s.a, s.item));
        ok(token, post(endpoint), swap);
        assertEquals(0, number("SELECT COUNT(*) FROM student_textbook WHERE id=?", record));
        assertEquals(1, number("SELECT COUNT(*) FROM old_waitlist WHERE student_id=? AND status='WAITING'", s.a));
    }

    @Test
    void fortyStudentsForecastAndSettledQuantityAreDifferent() throws Exception {
        long teacher=user(null,"TEACHER","教师");
        long cls=clazz("人数",40);
        List<Long> students=new ArrayList<>();
        for (int i=0;i<40;i++) students.add(user(cls,"STUDENT","学生"));
        long course=course(teacher,cls,sem,"教材");
        long book=book("测试书","42.00",8,12);
        long selection=selection(course,book,teacher,cls,sem,40,LocalDate.now().plusDays(2));
        long batch=createNewBatch(selection,sem,"复核");
        long item=number("select id from order_item where batch_id=?",batch);
        batches.publish(batch);
        for (int i=0;i<32;i++) buy(students.get(i),item,1,"42.00");
        for (int i=32;i<36;i++) buy(students.get(i),item,2,"21.00");
        for (int i=36;i<38;i++) asStudent(students.get(i),()->purchase.markSelf(item,"已自备"));
        asStudent(students.get(38),()->orders.choose(choice(item,1)));
        batches.close(batch);
        long gap=number("select purchase_new_qty from demand_settlement where order_item_id=?",item);
        assertEquals(24,gap);
        assertEquals(20,batches.detail(batch).getTotalPurchaseQty(),"这里验证原预测仍为20；界面必须明确区分预测和结算");
        assertEquals(24, json.valueToTree(batches.detail(batch)).path("settledPurchaseQty").asInt(-1));
        assertEquals(24, json.valueToTree(batches.items(batch)).get(0).path("settledPurchaseQty").asInt(-1));
        long p=po(settlement(item),"SETTLEMENT",24);
        long line=poLine(p);
        procurement.receive(p,receipt(unique("R"),line,15,0,2,0));
        assertThrows(BizException.class,()->batches.deliverBatch(batch));
        assertEquals(0,number("select count(*) from student_textbook where order_item_id=? and receive_status=1",item));
        assertEquals(23,number("select new_locked_stock from textbook where id=?",book));
        procurement.receive(p,receipt(unique("R"),line,9,0,0,0));
        assertEquals(36,batches.deliverBatch(batch).get("success"));
        batches.finish(batch);
        assertEquals(8,number("select used_stock from textbook where id=?",book));
    }

    @Test
    void withdrawSelfSupplyRestoresBookChoice() throws Exception {
        var s = scene(1, 0);
        asStudent(s.a, () -> purchase.markSelf(s.item, "自己备书"));
        asStudent(s.a, () -> purchase.removeSelf(s.item));
        assertEquals(0, number("SELECT COUNT(*) FROM student_self_supply WHERE order_item_id=?", s.item));
        buy(s.a, s.item, 1, "42.00");
        assertEquals("WAIT_SETTLEMENT", ready(s.a));
        batches.close(s.batch);
        assertEquals("READY_FOR_PICKUP", ready(s.a));
    }

    @Test
    void assignmentToSelfAndPaidOrdersRemainExclusive() throws Exception {
        var s=scene(1,1);
        asStudent(s.a,()->purchase.markSelf(s.item,"已有"));
        assertThrows(BizException.class,()->asStudent(s.a,()->orders.choose(choice(s.item,2))));
        buy(s.b,s.item,2,"21.00");
        assertThrows(BizException.class,()->asStudent(s.b,()->purchase.markSelf(s.item,"已有")));
        batches.close(s.batch);
        assertEquals(1,number("select self_qty from demand_settlement where order_item_id=?",s.item));
        assertEquals(1,number("select paid_old_qty from demand_settlement where order_item_id=?",s.item));
        batches.deliver(record(s.b,s.item));
        batches.finish(s.batch);
    }
}
