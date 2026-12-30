package com.example.textbook;

import com.example.textbook.auth.LoginUser;
import com.example.textbook.auth.UserContext;
import com.example.textbook.common.BizException;
import com.example.textbook.service.OrderBatchService;
import com.example.textbook.service.StudentTextbookService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/** 行政截止先取得批次行锁时，正在排队的缴费必须在截止提交后看到关闭状态。 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:mysql://127.0.0.1:${INVENTORY_TEST_PORT}/textbook_d_test?serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true")
@EnabledIfEnvironmentVariable(named = "INVENTORY_TEST_PORT", matches = "[0-9]+")
class ClosePaymentRaceTest {
    @Autowired JdbcTemplate db;
    @Autowired OrderBatchService batches;
    @Autowired StudentTextbookService studentOrders;

    @AfterEach
    void clearContext() {
        UserContext.clear();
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

    @Test
    void closeHoldingBatchLockWinsAgainstConcurrentPayment() throws Exception {
        String code = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        long adminId = db.queryForObject("SELECT MIN(id) FROM sys_user WHERE role='ADMIN'", Long.class);
        long classId = insert("INSERT INTO sys_class(class_no,class_name,college,major,grade,student_count) VALUES(?,?, '测试学院','软件技术',2024,1)",
                "CP" + code, "截止竞争班-" + code);
        long studentId = insert("INSERT INTO sys_user(username,password,real_name,role,class_id,status) VALUES(?,'x','测试学生','STUDENT',?,1)",
                "close_race_" + code, classId);
        long bookId = insert("""
                INSERT INTO textbook(isbn,title,publisher,price,status,new_stock,new_locked_stock)
                VALUES(?, '截止竞争教材','测试出版社',42.01,1,1,1)
                """, "R" + code);
        long courseId = insert("INSERT INTO course(course_code,course_name,teacher_id,class_id,semester,status) VALUES(?,?,?,?, '2026-2027-1',1)",
                "RC" + code, "截止竞争课程-" + code, adminId, classId);
        long selectionId = insert("""
                INSERT INTO textbook_selection(course_id,textbook_id,teacher_id,class_id,semester,student_count,status)
                VALUES(?,?,?,?, '2026-2027-1',1,1)
                """, courseId, bookId, adminId, classId);
        long batchId = insert("""
                INSERT INTO order_batch(batch_no,batch_name,semester,deadline,status,creator_id)
                VALUES(?,?, '2026-2027-1',DATE_ADD(NOW(),INTERVAL 1 DAY),1,?)
                """, "RB" + code, "截止竞争批次-" + code, adminId);
        long itemId = insert("""
                INSERT INTO order_item(batch_id,selection_id,quantity,use_old_qty,use_stock_qty,unit_price,status,chosen_count)
                VALUES(?,?,1,0,1,42.01,1,1)
                """, batchId, selectionId);
        long recordId = insert("""
                INSERT INTO student_textbook(order_item_id,student_id,book_type,pay_status,pay_amount,receive_status)
                VALUES(?,?,1,0,0,0)
                """, itemId, studentId);

        String trigger = "trg_close_delay_" + code;
        db.execute("CREATE TRIGGER " + trigger + " BEFORE UPDATE ON order_batch FOR EACH ROW SET @close_delay = SLEEP(1.5)");
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch closeStarted = new CountDownLatch(1);
        try {
            Future<Boolean> closing = pool.submit(() -> {
                UserContext.set(new LoginUser(adminId, "ADMIN"));
                closeStarted.countDown();
                try {
                    batches.close(batchId);
                    return true;
                } finally {
                    UserContext.clear();
                }
            });
            assertTrue(closeStarted.await(5, TimeUnit.SECONDS));
            // 截止更新已在触发器内持有批次排他锁；此时发起缴费，后者应等待并在关闭提交后失败。
            Thread.sleep(500);
            Future<Boolean> paying = pool.submit(() -> {
                UserContext.set(new LoginUser(studentId, "STUDENT"));
                try {
                    studentOrders.pay(recordId);
                    return true;
                } catch (BizException expected) {
                    return false;
                } finally {
                    UserContext.clear();
                }
            });
            assertTrue(closing.get(15, TimeUnit.SECONDS), "行政截止应正常提交");
            assertFalse(paying.get(15, TimeUnit.SECONDS), "批次已先关闭，排队中的缴费不能写入");
        } finally {
            pool.shutdownNow();
            db.execute("DROP TRIGGER IF EXISTS " + trigger);
        }
        assertEquals(2, db.queryForObject("SELECT status FROM order_batch WHERE id=?", Integer.class, batchId));
        assertEquals(0, db.queryForObject("SELECT pay_status FROM student_textbook WHERE id=?", Integer.class, recordId));
        assertEquals(1, db.queryForObject("SELECT new_locked_stock FROM textbook WHERE id=?", Integer.class, bookId));
    }
}
