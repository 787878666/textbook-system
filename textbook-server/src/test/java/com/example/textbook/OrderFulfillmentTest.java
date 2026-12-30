package com.example.textbook;

import com.example.textbook.auth.LoginUser;
import com.example.textbook.auth.UserContext;
import com.example.textbook.common.BizException;
import com.example.textbook.service.InventoryService;
import com.example.textbook.service.OrderBatchService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;

import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 履约环节使用真实提交的事务。数据均写入隔离的 textbook_d_test，并以随机编号区分。
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:mysql://127.0.0.1:${INVENTORY_TEST_PORT}/textbook_d_test?serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true")
@EnabledIfEnvironmentVariable(named = "INVENTORY_TEST_PORT", matches = "[0-9]+")
class OrderFulfillmentTest {
    @Autowired JdbcTemplate db;
    @Autowired OrderBatchService batches;
    @Autowired InventoryService inventory;
    @Autowired org.springframework.transaction.PlatformTransactionManager transactions;

    long adminId;
    final String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 10);

    record Fixture(long batchId, long itemId, long bookId) {}

    private long insert(String sql, Object... args) {
        KeyHolder keys = new GeneratedKeyHolder();
        db.update(connection -> {
            PreparedStatement ps = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            for (int i = 0; i < args.length; i++) ps.setObject(i + 1, args[i]);
            return ps;
        }, keys);
        return keys.getKey().longValue();
    }

    private long count(String sql, Object... args) {
        Long value = db.queryForObject(sql, Long.class, args);
        return value == null ? 0 : value;
    }

    private long student() {
        String username = "flow_" + UUID.randomUUID().toString().replace("-", "").substring(0, 14);
        return insert("INSERT INTO sys_user(username,password,real_name,role,status) VALUES(?,'x','测试学生','STUDENT',1)", username);
    }

    private long book(String label, int newStock, int newLocked, int usedStock, int usedLocked) {
        String isbn = "F" + UUID.randomUUID().toString().replace("-", "").substring(0, 13);
        return insert("""
                INSERT INTO textbook(isbn,title,publisher,price,status,new_stock,new_locked_stock,used_stock,used_locked_stock)
                VALUES(?,?, '测试出版社',42.00,1,?,?,?,?)
                """, isbn, "履约教材-" + label, newStock, newLocked, usedStock, usedLocked);
    }

    private long batch(String label) {
        String code = "B" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        return insert("""
                INSERT INTO order_batch(batch_no,batch_name,semester,deadline,status,creator_id)
                VALUES(?,?, '2026-2027-1',DATE_ADD(NOW(),INTERVAL 1 DAY),1,?)
                """, code + label, "履约测试批次-" + label, adminId);
    }

    private long item(long batchId, long bookId, int quantity, int useOld, int useStock) {
        String code = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        long classId = insert("INSERT INTO sys_class(class_no,class_name,college,major,grade,student_count) VALUES(?,?, '测试学院','软件技术',2024,40)",
                "CL" + code, "测试班级-" + code);
        long courseId = insert("INSERT INTO course(course_code,course_name,teacher_id,class_id,semester,status) VALUES(?,?,?,?, '2026-2027-1',1)",
                "CO" + code, "履约测试课程-" + code, adminId, classId);
        long selectionId = insert("""
                INSERT INTO textbook_selection(course_id,textbook_id,teacher_id,class_id,semester,student_count,status)
                VALUES(?,?,?,?, '2026-2027-1',1,1)
                """, courseId, bookId, adminId, classId);
        return insert("""
                INSERT INTO order_item(batch_id,selection_id,quantity,use_old_qty,use_stock_qty,unit_price,status)
                VALUES(?,?,?,?,?,42.00,1)
                """, batchId, selectionId, quantity, useOld, useStock);
    }

    private Fixture fixture(String label, int quantity, int useOld, int useStock,
                            int newStock, int newLocked, int usedStock, int usedLocked) {
        long bookId = book(label, newStock, newLocked, usedStock, usedLocked);
        long batchId = batch(label);
        long itemId = item(batchId, bookId, quantity, useOld, useStock);
        return new Fixture(batchId, itemId, bookId);
    }

    private long paid(long itemId, long studentId, int type) {
        long id = insert("""
                INSERT INTO student_textbook(order_item_id,student_id,book_type,pay_status,pay_amount,pay_time,receive_status)
                VALUES(?,?,?,1,42.00,NOW(),0)
                """, itemId, studentId, type);
        db.update("UPDATE order_item SET chosen_count=chosen_count+1,old_chosen_count=old_chosen_count+? WHERE id=?",
                type == 2 ? 1 : 0, itemId);
        return id;
    }

    @BeforeEach
    void setUp() {
        adminId = count("SELECT MIN(id) FROM sys_user WHERE role='ADMIN'");
        UserContext.set(new LoginUser(adminId, "ADMIN"));
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    private long draftFor(long batchId, long bookId) {
        long id = item(batchId, bookId, 3, 0, 0);
        db.update("UPDATE order_batch SET status=0 WHERE id=?", batchId);
        db.update("UPDATE order_item SET status=0 WHERE id=?", id);
        return id;
    }

    @Test
    void draftEditsWaitForPublishAndCannotRewritePublishedDemand() throws Exception {
        long batchId = batch("draft");
        long itemId = draftFor(batchId, book("draft", 0, 0, 0, 0));
        var tx = new org.springframework.transaction.support.TransactionTemplate(transactions);
        CountDownLatch started = new CountDownLatch(1);
        try (var executor = Executors.newSingleThreadExecutor()) {
            Future<?> edit = tx.execute(status -> {
                db.update("UPDATE order_batch SET status=1 WHERE id=?", batchId);
                Future<?> operation = executor.submit(() -> {
                    started.countDown();
                    batches.updateItemQuantity(batchId, itemId, 2);
                });
                assertDoesNotThrow(() -> { assertTrue(started.await(5, TimeUnit.SECONDS)); });
                assertThrows(java.util.concurrent.TimeoutException.class, () -> operation.get(500, TimeUnit.MILLISECONDS));
                return operation;
            });
            var rejected = assertThrows(java.util.concurrent.ExecutionException.class, () -> edit.get(5, TimeUnit.SECONDS));
            assertInstanceOf(BizException.class, rejected.getCause());
            assertEquals(3, count("SELECT quantity FROM order_item WHERE id=?", itemId));
        }
    }

    @Test
    void reconciliationCountsOnlyUnconsumedReservationsOnActiveBatches() throws Exception {
        Fixture f = fixture("ledger", 5, 2, 3, 3, 3, 2, 2);
        String script = java.nio.file.Files.readString(java.nio.file.Path.of("..", "sql", "18_inventory_check.sql"));
        String check = script.substring(script.indexOf("-- 7.")).trim();
        assertFalse(hasMismatch(check, f.bookId()), "新建预占尚未发放");
        batches.deliver(paid(f.itemId(), student(), 1));
        batches.deliver(paid(f.itemId(), student(), 2));
        assertFalse(hasMismatch(check, f.bookId()), "新书还锁 2 本，旧书还锁 1 本");
        db.update("UPDATE textbook SET new_locked_stock=1 WHERE id=?", f.bookId());
        assertTrue(hasMismatch(check, f.bookId()), "少锁一本必须报警");
        db.update("UPDATE textbook SET new_locked_stock=2 WHERE id=?", f.bookId());
        batches.close(f.batchId());
        batches.finish(f.batchId());
        long draft = batch("pending");
        draftFor(draft, f.bookId());
        batches.recalculate(draft);
        assertFalse(hasMismatch(check, f.bookId()), "结案与草稿都不能占用库存");
    }

    private boolean hasMismatch(String query, long bookId) {
        return db.queryForList(query).stream().anyMatch(row -> ((Number) row.get("id")).longValue() == bookId);
    }

    @Test
    void aLaterBatchCannotPromiseUnissuedArrivalsUntilTheOwnerFinishes() {
        Fixture a = fixture("owner", 3, 0, 1, 1, 1, 0, 0);
        long learner = paid(a.itemId(), student(), 1);
        inventory.confirmArrival(a.batchId(), a.itemId());
        batches.deliver(learner);
        long secondBatch = batch("next");
        long second = draftFor(secondBatch, a.bookId());
        batches.recalculate(secondBatch);
        assertEquals(0, count("SELECT use_stock_qty FROM order_item WHERE id=?", second));
        batches.publish(secondBatch);
        assertEquals(0, count("SELECT new_locked_stock FROM textbook WHERE id=?", a.bookId()));
        batches.deliver(paid(a.itemId(), student(), 1));
        batches.close(a.batchId());
        batches.finish(a.batchId());
        long thirdBatch = batch("after");
        long third = draftFor(thirdBatch, a.bookId());
        batches.publish(thirdBatch);
        assertEquals(1, count("SELECT use_stock_qty FROM order_item WHERE id=?", third));
        assertEquals(1, count("SELECT new_locked_stock FROM textbook WHERE id=?", a.bookId()));
    }

    @Test
    void legacyArrivalCannotSpendStockAlreadyReservedElsewhere() {
        Fixture a = fixture("legacy", 1, 0, 0, 0, 0, 0, 0);
        inventory.confirmArrival(a.batchId(), a.itemId());
        long order = paid(a.itemId(), student(), 1);
        db.update("UPDATE textbook SET new_locked_stock=1 WHERE id=?", a.bookId());
        assertThrows(BizException.class, () -> batches.deliver(order));
        assertEquals(1, count("SELECT new_stock FROM textbook WHERE id=?", a.bookId()));
        assertEquals(0, count("SELECT receive_status FROM student_textbook WHERE id=?", order));
        assertEquals(0, count("SELECT COUNT(*) FROM inventory_record WHERE textbook_id=? AND change_type=2", a.bookId()));
    }

    @Test
    void earlyDeliveryKeepsArrivalOpenThenUsesPurchasedCopiesWithoutExtraLock() {
        Fixture f = fixture("early", 3, 0, 1, 1, 1, 0, 0);
        long first = paid(f.itemId(), student(), 1);
        long second = paid(f.itemId(), student(), 1);

        batches.deliver(first);
        assertEquals(1, count("SELECT status FROM order_item WHERE id=?", f.itemId()));
        assertEquals(0, count("SELECT new_stock FROM textbook WHERE id=?", f.bookId()));
        assertEquals(0, count("SELECT new_locked_stock FROM textbook WHERE id=?", f.bookId()));

        BizException beforeArrival = assertThrows(BizException.class, () -> batches.deliver(second));
        assertTrue(beforeArrival.getMessage().contains("新书"), beforeArrival.getMessage());
        assertEquals(0, count("SELECT receive_status FROM student_textbook WHERE id=?", second));
        assertEquals(0, count("SELECT new_stock FROM textbook WHERE id=?", f.bookId()));

        inventory.confirmArrival(f.batchId(), f.itemId());
        assertEquals(2, count("SELECT new_stock FROM textbook WHERE id=?", f.bookId()));
        assertEquals(0, count("SELECT new_locked_stock FROM textbook WHERE id=?", f.bookId()));
        assertEquals(2, count("SELECT status FROM order_item WHERE id=?", f.itemId()));
        assertEquals(1, count("SELECT COUNT(*) FROM inventory_record WHERE ref_type='ORDER_ITEM' AND ref_id=? AND change_type=1", f.itemId()));
        assertEquals(2, count("SELECT SUM(quantity) FROM inventory_record WHERE ref_type='ORDER_ITEM' AND ref_id=? AND change_type=1", f.itemId()));

        batches.deliver(second);
        assertEquals(1, count("SELECT new_stock FROM textbook WHERE id=?", f.bookId()));
        assertEquals(0, count("SELECT new_locked_stock FROM textbook WHERE id=?", f.bookId()));
        assertEquals(3, count("SELECT status FROM order_item WHERE id=?", f.itemId()));
        assertEquals(2, count("SELECT COUNT(*) FROM inventory_record WHERE ref_type='ORDER_ITEM' AND ref_id=? AND change_type=2", f.itemId()));
        assertEquals(0, count("SELECT COUNT(*) FROM inventory_record WHERE ref_type='ORDER_ITEM' AND ref_id=? AND change_type=7", f.itemId()));

        assertThrows(BizException.class, () -> inventory.confirmArrival(f.batchId(), f.itemId()));
        assertThrows(BizException.class, () -> batches.deliver(first));
        assertEquals(1, count("SELECT new_stock FROM textbook WHERE id=?", f.bookId()));
        assertEquals(1, count("SELECT COUNT(*) FROM inventory_record WHERE ref_type='ORDER_ITEM' AND ref_id=? AND change_type=1", f.itemId()));
        assertEquals(2, count("SELECT COUNT(*) FROM inventory_record WHERE ref_type='ORDER_ITEM' AND ref_id=? AND change_type=2", f.itemId()));
    }

    @Test
    void anotherBatchCannotConsumeOrReleaseThisItemsNewBookReservation() {
        long sharedBook = book("shared-new", 1, 1, 0, 0);
        long batchA = batch("A");
        long itemA = item(batchA, sharedBook, 1, 0, 1);
        long batchB = batch("B");
        long itemB = item(batchB, sharedBook, 1, 0, 0);
        long recordA = paid(itemA, student(), 1);
        long recordB = paid(itemB, student(), 1);

        BizException rejected = assertThrows(BizException.class, () -> batches.deliver(recordB));
        assertTrue(rejected.getMessage().contains("新书"), rejected.getMessage());
        assertEquals(0, count("SELECT receive_status FROM student_textbook WHERE id=?", recordB));
        assertEquals(1, count("SELECT new_stock FROM textbook WHERE id=?", sharedBook));
        assertEquals(1, count("SELECT new_locked_stock FROM textbook WHERE id=?", sharedBook));
        assertEquals(0, count("SELECT COUNT(*) FROM inventory_record WHERE ref_type='ORDER_ITEM' AND ref_id=?", itemB));

        batches.deliver(recordA);
        assertEquals(1, count("SELECT receive_status FROM student_textbook WHERE id=?", recordA));
        assertEquals(0, count("SELECT new_stock FROM textbook WHERE id=?", sharedBook));
        assertEquals(0, count("SELECT new_locked_stock FROM textbook WHERE id=?", sharedBook));
        assertEquals(1, count("SELECT COUNT(*) FROM inventory_record WHERE ref_type='ORDER_ITEM' AND ref_id=? AND change_type=2", itemA));
    }

    @Test
    void anotherItemCannotConsumeTheLastReservedUsedBook() {
        long sharedBook = book("shared-old", 0, 0, 1, 1);
        long batchA = batch("OA");
        long itemA = item(batchA, sharedBook, 1, 1, 0);
        long batchB = batch("OB");
        long itemB = item(batchB, sharedBook, 1, 0, 0);
        long recordA = paid(itemA, student(), 2);
        long recordB = paid(itemB, student(), 2);

        BizException rejected = assertThrows(BizException.class, () -> batches.deliver(recordB));
        assertTrue(rejected.getMessage().contains("旧书"), rejected.getMessage());
        assertEquals(0, count("SELECT receive_status FROM student_textbook WHERE id=?", recordB));
        assertEquals(1, count("SELECT used_stock FROM textbook WHERE id=?", sharedBook));
        assertEquals(1, count("SELECT used_locked_stock FROM textbook WHERE id=?", sharedBook));
        assertEquals(0, count("SELECT COUNT(*) FROM inventory_record WHERE ref_type='ORDER_ITEM' AND ref_id=?", itemB));

        batches.deliver(recordA);
        assertEquals(1, count("SELECT receive_status FROM student_textbook WHERE id=?", recordA));
        assertEquals(0, count("SELECT used_stock FROM textbook WHERE id=?", sharedBook));
        assertEquals(0, count("SELECT used_locked_stock FROM textbook WHERE id=?", sharedBook));
    }

    @Test
    void finishRejectsUnarrivedPurchaseWithoutChangingState() {
        Fixture f = fixture("finish-wait", 1, 0, 0, 0, 0, 0, 0);
        db.update("UPDATE order_batch SET status=2 WHERE id=?", f.batchId());

        BizException blocked = assertThrows(BizException.class, () -> batches.finish(f.batchId()));
        assertTrue(blocked.getMessage().contains("到货") || blocked.getMessage().contains("采购"), blocked.getMessage());
        assertEquals(2, count("SELECT status FROM order_batch WHERE id=?", f.batchId()));
        assertEquals(1, count("SELECT status FROM order_item WHERE id=?", f.itemId()));
        assertEquals(0, count("SELECT new_stock FROM textbook WHERE id=?", f.bookId()));
        assertEquals(0, count("SELECT new_locked_stock FROM textbook WHERE id=?", f.bookId()));
        assertEquals(0, count("SELECT COUNT(*) FROM inventory_record WHERE ref_type='ORDER_ITEM' AND ref_id=?", f.itemId()));
    }

    @Test
    void zeroPurchaseDoesNotRequireInboundFlowAndFinishReleasesOnlyRemainingReservations() {
        long newBook = book("zero-new", 3, 3, 0, 0);
        long usedBook = book("zero-used", 0, 0, 1, 1);
        long batchId = batch("zero");
        long newItem = item(batchId, newBook, 3, 0, 3);
        long usedItem = item(batchId, usedBook, 1, 1, 0);
        long newRecord = paid(newItem, student(), 1);
        long usedRecord = paid(usedItem, student(), 2);

        batches.deliver(newRecord);
        batches.deliver(usedRecord);
        assertEquals(2, count("SELECT new_stock FROM textbook WHERE id=?", newBook));
        assertEquals(2, count("SELECT new_locked_stock FROM textbook WHERE id=?", newBook));
        assertEquals(0, count("SELECT used_stock FROM textbook WHERE id=?", usedBook));
        assertEquals(0, count("SELECT used_locked_stock FROM textbook WHERE id=?", usedBook));

        db.update("UPDATE order_batch SET status=2 WHERE id=?", batchId);
        batches.finish(batchId);
        assertEquals(3, count("SELECT status FROM order_batch WHERE id=?", batchId));
        assertEquals(3, count("SELECT status FROM order_item WHERE id=?", newItem));
        assertEquals(3, count("SELECT status FROM order_item WHERE id=?", usedItem));
        assertEquals(0, count("SELECT new_locked_stock FROM textbook WHERE id=?", newBook));
        assertEquals(2, count("SELECT new_stock FROM textbook WHERE id=?", newBook));
        assertEquals(1, count("SELECT COUNT(*) FROM inventory_record WHERE ref_type='ORDER_ITEM' AND ref_id=? AND change_type=7 AND quantity=2", newItem));
        assertEquals(0, count("SELECT COUNT(*) FROM inventory_record WHERE ref_type='ORDER_ITEM' AND ref_id=? AND change_type=7", usedItem));
        assertEquals(0, count("SELECT COUNT(*) FROM inventory_record WHERE ref_type='ORDER_ITEM' AND ref_id=? AND change_type=1", newItem));
        assertEquals(0, count("SELECT COUNT(*) FROM inventory_record WHERE ref_type='ORDER_ITEM' AND ref_id=? AND change_type=1", usedItem));
        assertThrows(BizException.class, () -> batches.finish(batchId));
    }

    @Test
    void batchBusinessFailureRollsBackEarlierStockDeductionAndFlow() {
        long batchId = batch("rollback");
        long goodBook = book("rollback-good", 1, 1, 0, 0);
        long badBook = book("rollback-bad", 0, 0, 0, 0);
        long goodItem = item(batchId, goodBook, 1, 0, 1);
        long badItem = item(batchId, badBook, 1, 0, 0);
        long goodRecord = paid(goodItem, student(), 1);
        long badRecord = paid(badItem, student(), 1);

        BizException failed = assertThrows(BizException.class, () -> batches.deliverBatch(batchId));
        assertTrue(failed.getMessage().contains("已全部回滚"), failed.getMessage());
        assertTrue(failed.getMessage().contains("成功 0"), failed.getMessage());
        assertEquals(0, count("SELECT receive_status FROM student_textbook WHERE id=?", goodRecord));
        assertEquals(0, count("SELECT receive_status FROM student_textbook WHERE id=?", badRecord));
        assertEquals(1, count("SELECT new_stock FROM textbook WHERE id=?", goodBook));
        assertEquals(1, count("SELECT new_locked_stock FROM textbook WHERE id=?", goodBook));
        assertEquals(0, count("SELECT new_stock FROM textbook WHERE id=?", badBook));
        assertEquals(0, count("SELECT COUNT(*) FROM inventory_record WHERE ref_type='ORDER_ITEM' AND ref_id IN (?,?)", goodItem, badItem));
    }

    @Test
    void databaseFailureAfterStockDeductionRollsBackWholeBatchAndReportsZeroSuccess() {
        Fixture f = fixture("trigger", 1, 0, 1, 1, 1, 0, 0);
        long record = paid(f.itemId(), student(), 1);
        String trigger = "trg_flow_fail_" + suffix;
        db.execute("CREATE TRIGGER " + trigger + " BEFORE UPDATE ON student_textbook FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='injected delivery failure'");
        try {
            BizException failed = assertThrows(BizException.class, () -> batches.deliverBatch(f.batchId()));
            assertTrue(failed.getMessage().contains("已全部回滚"), failed.getMessage());
            assertTrue(failed.getMessage().contains("成功 0"), failed.getMessage());
            assertEquals(0, count("SELECT receive_status FROM student_textbook WHERE id=?", record));
            assertEquals(1, count("SELECT new_stock FROM textbook WHERE id=?", f.bookId()));
            assertEquals(1, count("SELECT new_locked_stock FROM textbook WHERE id=?", f.bookId()));
            assertEquals(0, count("SELECT COUNT(*) FROM inventory_record WHERE ref_type='ORDER_ITEM' AND ref_id=?", f.itemId()));
        } finally {
            db.execute("DROP TRIGGER IF EXISTS " + trigger);
        }
    }

    @Test
    void concurrentDuplicateArrivalPostsStockAndFlowOnce() throws Exception {
        Fixture f = fixture("arrival-race", 5, 0, 0, 0, 0, 0, 0);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        try {
            Future<Boolean> a = pool.submit(() -> raceArrival(f, ready, go));
            Future<Boolean> b = pool.submit(() -> raceArrival(f, ready, go));
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            go.countDown();
            int successes = (a.get(20, TimeUnit.SECONDS) ? 1 : 0) + (b.get(20, TimeUnit.SECONDS) ? 1 : 0);
            assertEquals(1, successes);
        } finally {
            pool.shutdownNow();
            UserContext.clear();
        }
        assertEquals(5, count("SELECT new_stock FROM textbook WHERE id=?", f.bookId()));
        assertEquals(0, count("SELECT new_locked_stock FROM textbook WHERE id=?", f.bookId()));
        assertEquals(1, count("SELECT COUNT(*) FROM inventory_record WHERE ref_type='ORDER_ITEM' AND ref_id=? AND change_type=1", f.itemId()));
        assertEquals(5, count("SELECT SUM(quantity) FROM inventory_record WHERE ref_type='ORDER_ITEM' AND ref_id=? AND change_type=1", f.itemId()));
        assertEquals(2, count("SELECT status FROM order_item WHERE id=?", f.itemId()));
    }

    private boolean raceArrival(Fixture f, CountDownLatch ready, CountDownLatch go) throws Exception {
        UserContext.set(new LoginUser(adminId, "ADMIN"));
        ready.countDown();
        go.await(10, TimeUnit.SECONDS);
        try {
            inventory.confirmArrival(f.batchId(), f.itemId());
            return true;
        } catch (BizException expected) {
            return false;
        }
    }
}
