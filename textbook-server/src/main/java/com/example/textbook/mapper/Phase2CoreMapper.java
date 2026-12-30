package com.example.textbook.mapper;

import com.example.textbook.entity.*;
import org.apache.ibatis.annotations.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 第二阶段核心交易 SQL。所有库存写入都带条件，业务单据写入与教材汇总字段在同一事务。
 */
public interface Phase2CoreMapper {

    // ------------------------------------------------------------------ 名单快照

    @Select("SELECT course_id AS courseId, initialized_by AS initializedBy, initialized_at AS initializedAt, source_count AS sourceCount FROM course_roster_snapshot WHERE course_id=#{courseId}")
    Map<String, Object> selectRosterSnapshot(@Param("courseId") Long courseId);

    @Insert("INSERT IGNORE INTO course_roster_snapshot(course_id,initialized_by,source_count) VALUES(#{courseId},#{userId},0)")
    int insertRosterSnapshot(@Param("courseId") Long courseId, @Param("userId") Long userId);

    @Insert("""
            INSERT IGNORE INTO course_roster
                (course_id, student_id, student_no, student_name, class_id, class_no, class_name,
                 source, status, reason, created_by)
            SELECT #{courseId}, u.id, u.username, u.real_name, cl.id, cl.class_no, cl.class_name,
                   'ENROLLED', 1, '首次生成应确认名单快照', #{userId}
            FROM sys_user u LEFT JOIN sys_class cl ON cl.id = u.class_id
            WHERE u.role='STUDENT' AND u.status=1 AND u.class_id=#{classId}
            """)
    int insertRosterFromClass(@Param("courseId") Long courseId, @Param("classId") Long classId,
                              @Param("userId") Long userId);

    @Update("UPDATE course_roster_snapshot SET source_count=(SELECT COUNT(*) FROM course_roster WHERE course_id=#{courseId} AND status=1) WHERE course_id=#{courseId}")
    int refreshRosterSnapshotCount(@Param("courseId") Long courseId);

    @Select("SELECT COUNT(*) FROM course_roster WHERE course_id=#{courseId} AND status=1")
    long countActiveRoster(@Param("courseId") Long courseId);

    @Select("""
            SELECT oi.id, oi.batch_id FROM order_item oi
            JOIN order_batch b ON b.id=oi.batch_id
            JOIN textbook_selection s ON s.id=oi.selection_id
            WHERE s.course_id=#{courseId} AND b.flow_mode=1 AND b.status=1
            ORDER BY oi.batch_id, oi.id
            """)
    List<OrderItem> selectOpenCourseItems(@Param("courseId") Long courseId);

    @Select("SELECT COUNT(*) FROM course_roster WHERE course_id=#{courseId} AND student_id=#{studentId} AND status=1")
    long countRosterActiveStudent(@Param("courseId") Long courseId, @Param("studentId") Long studentId);

    @Select("SELECT student_id FROM course_roster WHERE course_id=#{courseId} AND status=1 ORDER BY id")
    List<Long> selectActiveRosterStudentIds(@Param("courseId") Long courseId);

    @Select("""
            SELECT COUNT(DISTINCT r.student_id) FROM course_roster r
            WHERE r.course_id=#{courseId} AND r.status=1
              AND (EXISTS(SELECT 1 FROM student_textbook st WHERE st.order_item_id=#{itemId} AND st.student_id=r.student_id)
                OR EXISTS(SELECT 1 FROM student_self_supply ss WHERE ss.order_item_id=#{itemId} AND ss.student_id=r.student_id))
            """)
    long countRosterResponded(@Param("courseId") Long courseId, @Param("itemId") Long itemId);

    @Select("SELECT COALESCE(MIN(id),1) FROM sys_user WHERE role='ADMIN'")
    Long selectAdminId();

    // ------------------------------------------------------------------ 通知

    @Insert("""
            INSERT INTO notification(user_id,title,content,biz_type,biz_id,target_path)
            VALUES(#{userId},#{title},#{content},#{bizType},#{bizId},#{targetPath})
            """)
    int insertNotification(@Param("userId") Long userId, @Param("title") String title,
                           @Param("content") String content, @Param("bizType") String bizType,
                           @Param("bizId") Long bizId, @Param("targetPath") String targetPath);

    // ------------------------------------------------------------------ 明细与结算读取

    String ITEM_DETAIL = """
            SELECT oi.id AS orderItemId, oi.batch_id AS batchId, oi.selection_id AS selectionId,
                   oi.quantity AS forecastQty, oi.unit_price AS unitPrice, oi.status AS itemStatus,
                   s.textbook_id AS textbookId, s.course_id AS courseId, s.class_id AS classId,
                   s.teacher_id AS teacherId, s.semester AS semester, s.latest_use_date AS latestUseDate,
                   s.student_count AS selectionEstimate, s.submit_time AS selectionSubmitTime,
                   t.isbn AS isbn, t.title AS title, t.edition AS edition, t.price AS listPrice,
                   c.course_name AS courseName, c.course_code AS courseCode,
                   cl.class_name AS className, cl.class_no AS classNo, u.real_name AS teacherName
            FROM order_item oi
            JOIN textbook_selection s ON s.id=oi.selection_id
            JOIN textbook t ON t.id=s.textbook_id
            JOIN course c ON c.id=s.course_id
            JOIN sys_class cl ON cl.id=s.class_id
            JOIN sys_user u ON u.id=s.teacher_id
            """;

    @Select(ITEM_DETAIL + " WHERE oi.batch_id=#{batchId} ORDER BY (s.latest_use_date IS NULL), s.latest_use_date, oi.id")
    List<Map<String, Object>> selectItemDetails(@Param("batchId") Long batchId);

    @Select(ITEM_DETAIL + " WHERE oi.id=#{itemId}")
    Map<String, Object> selectItemDetail(@Param("itemId") Long itemId);

    @Select("SELECT COUNT(*) FROM student_textbook WHERE order_item_id=#{itemId} AND pay_status=1 AND book_type=#{bookType}")
    long countPaidRecords(@Param("itemId") Long itemId, @Param("bookType") int bookType);

    @Select("SELECT COUNT(*) FROM student_textbook WHERE order_item_id=#{itemId} AND pay_status=0")
    long countUnpaidRecords(@Param("itemId") Long itemId);

    @Select("SELECT COUNT(*) FROM student_textbook WHERE order_item_id=#{itemId}")
    long countAllRecords(@Param("itemId") Long itemId);

    @Select("SELECT COALESCE(SUM(pay_amount),0) FROM student_textbook WHERE order_item_id=#{itemId} AND pay_status=1")
    BigDecimal sumPaidAmount(@Param("itemId") Long itemId);

    @Select("SELECT COUNT(*) FROM student_self_supply WHERE order_item_id=#{itemId}")
    long countSelfSupply(@Param("itemId") Long itemId);

    @Select("SELECT COUNT(*) FROM student_textbook WHERE order_item_id=#{itemId} AND book_type=2 AND pay_status=1 AND receive_status=1")
    long countOldDelivered(@Param("itemId") Long itemId);

    @Select("SELECT COALESCE(SUM(quantity),0) FROM stock_reservation WHERE order_item_id=#{itemId} AND supplement_order_id IS NULL AND book_type=#{bookType} AND status='OFFICIAL' AND quantity>0")
    long countOfficialReservations(@Param("itemId") Long itemId, @Param("bookType") int bookType);

    @Select("SELECT COUNT(*) FROM stock_reservation WHERE student_textbook_id=#{recordId} AND supplement_order_id IS NULL AND status='OFFICIAL' AND book_type=2 AND quantity>0")
    int hasOwnOldBook(@Param("recordId") Long recordId);

    @Select("SELECT COALESCE(SUM(quantity),0) FROM stock_reservation WHERE order_item_id=#{itemId} AND supplement_order_id IS NULL AND book_type=#{bookType} AND status IN ('HELD','OFFICIAL')")
    long sumActiveReservations(@Param("itemId") Long itemId, @Param("bookType") int bookType);

    @Insert("""
            INSERT INTO demand_settlement
                (batch_id,order_item_id,selection_id,textbook_id,isbn,title,edition,course_id,class_id,
                 class_name,teacher_id,latest_use_date,forecast_qty,roster_qty,deadline_at,paid_new_qty,
                 paid_old_qty,paid_amount,unpaid_qty,unresponsive_qty,self_qty,stock_new_alloc,
                 stock_old_alloc,old_shortage_qty,purchase_new_qty,status)
            VALUES (#{batchId},#{orderItemId},#{selectionId},#{textbookId},#{isbn},#{title},#{edition},
                    #{courseId},#{classId},#{className},#{teacherId},#{latestUseDate},#{forecastQty},
                    #{rosterQty},#{deadlineAt},#{paidNewQty},#{paidOldQty},#{paidAmount},#{unpaidQty},
                    #{unresponsiveQty},#{selfQty},#{stockNewAlloc},#{stockOldAlloc},#{oldShortageQty},
                    #{purchaseNewQty},#{status})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertSettlement(DemandSettlement settlement);

    @Select("SELECT * FROM demand_settlement WHERE order_item_id=#{orderItemId}")
    DemandSettlement selectSettlementByItem(@Param("orderItemId") Long orderItemId);

    @Select("SELECT * FROM demand_settlement WHERE id=#{id}")
    DemandSettlement lockSettlement(@Param("id") Long id);

    @Select("SELECT * FROM demand_settlement WHERE id=#{id} FOR UPDATE")
    DemandSettlement lockSettlementForUpdate(@Param("id") Long id);

    @Select("SELECT * FROM demand_settlement WHERE batch_id=#{batchId} ORDER BY id")
    List<DemandSettlement> selectSettlementsByBatch(@Param("batchId") Long batchId);

    @Select("SELECT * FROM demand_settlement ORDER BY id")
    List<DemandSettlement> selectAllSettlements();

    @Update("UPDATE demand_settlement SET cancelled_purchase_qty=cancelled_purchase_qty+#{qty} WHERE id=#{id} AND purchase_new_qty-cancelled_purchase_qty>=#{qty}")
    int incrementSettlementCancelled(@Param("id") Long id, @Param("qty") int qty);

    // ------------------------------------------------------------------ 预占

    @Insert("""
            INSERT INTO stock_reservation
                (batch_id,order_item_id,supplement_order_id,student_textbook_id,textbook_id,
                 book_type,quantity,source_type,status,expires_at,purchase_line_id)
            VALUES (#{batchId},#{orderItemId},#{supplementOrderId},#{recordId},#{textbookId},
                    #{bookType},#{quantity},#{sourceType},#{status},#{expiresAt},#{purchaseLineId})
            """)
    int insertReservation(@Param("batchId") Long batchId, @Param("orderItemId") Long orderItemId,
                          @Param("supplementOrderId") Long supplementOrderId, @Param("recordId") Long recordId,
                          @Param("textbookId") Long textbookId, @Param("bookType") int bookType,
                          @Param("quantity") int quantity, @Param("sourceType") String sourceType,
                          @Param("status") String status, @Param("expiresAt") LocalDateTime expiresAt,
                          @Param("purchaseLineId") Long purchaseLineId);

    String RES_COLS = "id, batch_id AS batchId, order_item_id AS orderItemId, supplement_order_id AS supplementOrderId, student_textbook_id AS studentTextbookId, textbook_id AS textbookId, book_type AS bookType, quantity, status, source_type AS sourceType, expires_at AS expiresAt, purchase_line_id AS purchaseLineId, created_at AS createdAt ";

    @Select("SELECT " + RES_COLS + "FROM stock_reservation WHERE student_textbook_id=#{recordId} AND status='HELD' AND quantity>0 ORDER BY id FOR UPDATE")
    List<Map<String, Object>> lockHeldReservationsForRecord(@Param("recordId") Long recordId);

    @Select("SELECT " + RES_COLS + "FROM stock_reservation WHERE supplement_order_id=#{supplementId} AND status='HELD' AND quantity>0 ORDER BY id FOR UPDATE")
    List<Map<String, Object>> lockHeldReservationsForSupplement(@Param("supplementId") Long supplementId);

    @Select("SELECT " + RES_COLS + "FROM stock_reservation WHERE id=#{id} FOR UPDATE")
    Map<String, Object> lockReservation(@Param("id") Long id);

    // 补订单可追溯至原明细，但其配给只允许由增补发放入口消费。旧书需核对学生订单本人。
    @Select("SELECT " + RES_COLS + """
            FROM stock_reservation
            WHERE order_item_id=#{itemId} AND supplement_order_id IS NULL AND book_type=#{bookType}
              AND status='OFFICIAL' AND quantity>0
              AND (student_textbook_id=#{recordId} OR (book_type=1 AND student_textbook_id IS NULL))
            ORDER BY CASE source_type WHEN 'STOCK' THEN 0 ELSE 1 END, id LIMIT 1 FOR UPDATE
            """)
    Map<String, Object> lockOfficialReservation(@Param("itemId") Long itemId, @Param("bookType") int bookType,
                                                @Param("recordId") Long recordId);

    @Select("SELECT " + RES_COLS + "FROM stock_reservation WHERE supplement_order_id=#{supplementId} AND book_type=#{bookType} AND status='OFFICIAL' AND quantity>0 ORDER BY CASE source_type WHEN 'STOCK' THEN 0 ELSE 1 END, id LIMIT 1 FOR UPDATE")
    Map<String, Object> lockOfficialReservationForSupplement(@Param("supplementId") Long supplementId,
                                                                @Param("bookType") int bookType);

    @Update("UPDATE stock_reservation SET status='OFFICIAL', expires_at=NULL WHERE id=#{id} AND status='HELD'")
    int markReservationOfficial(@Param("id") Long id);

    @Update("UPDATE stock_reservation SET status='RELEASED', quantity=0 WHERE id=#{id} AND status='HELD'")
    int releaseReservation(@Param("id") Long id);

    @Update("UPDATE stock_reservation SET status=#{status}, quantity=0 WHERE id=#{id} AND status=#{fromStatus}")
    int closeReservation(@Param("id") Long id, @Param("fromStatus") String fromStatus, @Param("status") String status);

    @Update("UPDATE stock_reservation SET status=IF(quantity=#{qty},'CONSUMED',status), quantity=quantity-#{qty} WHERE id=#{id} AND status='OFFICIAL' AND quantity>=#{qty}")
    int consumeReservation(@Param("id") Long id, @Param("qty") int qty);

    @Select("SELECT " + RES_COLS + "FROM stock_reservation WHERE batch_id=#{batchId} AND supplement_order_id IS NULL AND status='HELD' AND quantity>0 ORDER BY id FOR UPDATE")
    List<Map<String, Object>> lockHeldReservationsByBatch(@Param("batchId") Long batchId);

    @Select("SELECT " + RES_COLS + "FROM stock_reservation WHERE status='HELD' AND quantity>0 AND expires_at IS NOT NULL AND expires_at<=#{now} ORDER BY id LIMIT 200")
    List<Map<String, Object>> selectExpiredHolds(@Param("now") LocalDateTime now);

    @Update("UPDATE stock_reservation SET quantity=quantity+#{qty} WHERE id=#{id} AND status='OFFICIAL' AND quantity>=0")
    int addReservationQuantity(@Param("id") Long id, @Param("qty") int qty);

    @Select("SELECT COALESCE(SUM(quantity),0) FROM stock_reservation WHERE batch_id=#{batchId} AND supplement_order_id IS NULL AND status IN ('HELD','OFFICIAL') AND quantity>0")
    long countActiveReservationsByBatch(@Param("batchId") Long batchId);

    @Update("UPDATE textbook SET new_stock=new_stock-#{qty}, new_locked_stock=new_locked_stock-#{qty} WHERE id=#{id} AND new_stock>=#{qty} AND new_locked_stock>=#{qty}")
    int consumeNewStockAndLock(@Param("id") Long id, @Param("qty") int qty);

    @Update("UPDATE textbook SET used_stock=used_stock-#{qty}, used_locked_stock=used_locked_stock-#{qty} WHERE id=#{id} AND used_stock>=#{qty} AND used_locked_stock>=#{qty}")
    int consumeUsedStockAndLock(@Param("id") Long id, @Param("qty") int qty);

    @Insert("""
            INSERT INTO inventory_record
                (textbook_id,change_type,quantity,before_stock,after_stock,ref_type,ref_id,operator_id,remark,biz_key)
            VALUES(#{textbookId},#{changeType},#{quantity},#{beforeStock},#{afterStock},#{refType},#{refId},
                   #{operatorId},#{remark},#{bizKey})
            """)
    int insertInventoryWithBiz(@Param("textbookId") Long textbookId, @Param("changeType") int changeType,
                               @Param("quantity") int quantity, @Param("beforeStock") int beforeStock,
                               @Param("afterStock") int afterStock, @Param("refType") String refType,
                               @Param("refId") Long refId, @Param("operatorId") Long operatorId,
                               @Param("remark") String remark, @Param("bizKey") String bizKey);

    // ------------------------------------------------------------------ 候补

    String WAIT_COLS = "id, order_item_id AS orderItemId, student_id AS studentId, status, offered_record_id AS offeredRecordId, created_at AS createdAt, updated_at AS updatedAt ";

    @Select("SELECT " + WAIT_COLS + "FROM old_waitlist WHERE order_item_id=#{itemId} AND student_id=#{studentId}")
    Map<String, Object> selectWaitlist(@Param("itemId") Long itemId, @Param("studentId") Long studentId);

    @Select("SELECT " + WAIT_COLS + "FROM old_waitlist WHERE offered_record_id=#{recordId} ORDER BY id DESC LIMIT 1")
    Map<String, Object> selectWaitlistByRecord(@Param("recordId") Long recordId);

    @Select("SELECT " + WAIT_COLS + "FROM old_waitlist WHERE id=#{id}")
    Map<String, Object> selectWaitlistById(@Param("id") Long id);

    @Select("SELECT " + WAIT_COLS + "FROM old_waitlist WHERE id=#{id} FOR UPDATE")
    Map<String, Object> lockWaitlist(@Param("id") Long id);

    @Select("SELECT " + WAIT_COLS + "FROM old_waitlist WHERE order_item_id=#{itemId} AND status='WAITING' ORDER BY created_at,id LIMIT 1 FOR UPDATE")
    Map<String, Object> lockFirstWaiting(@Param("itemId") Long itemId);

    @Insert("INSERT IGNORE INTO old_waitlist(order_item_id,student_id,status) VALUES(#{itemId},#{studentId},'WAITING')")
    int insertWaitlist(@Param("itemId") Long itemId, @Param("studentId") Long studentId);

    @Update("""
            UPDATE old_waitlist SET status=#{status}, offered_record_id=#{recordId}, updated_at=NOW()
            WHERE id=#{id} AND status=#{fromStatus}
            """)
    int updateWaitlist(@Param("id") Long id, @Param("fromStatus") String fromStatus,
                       @Param("status") String status, @Param("recordId") Long recordId);

    @Update("UPDATE old_waitlist SET status='WAITING', offered_record_id=NULL, updated_at=NOW() WHERE id=#{id} AND status IN ('CANCELLED','EXPIRED')")
    int reactivateWaitlist(@Param("id") Long id);

    @Update("UPDATE old_waitlist w JOIN order_item oi ON oi.id=w.order_item_id SET w.status='CANCELLED', w.updated_at=NOW() WHERE oi.batch_id=#{batchId} AND w.status IN ('WAITING','OFFERED')")
    int cancelWaitlistForBatch(@Param("batchId") Long batchId);

    // ------------------------------------------------------------------ 结算收尾

    @Update("""
            DELETE st FROM student_textbook st JOIN order_item oi ON oi.id=st.order_item_id
            WHERE oi.batch_id=#{batchId} AND st.pay_status=0 AND st.receive_status=0
            """)
    int deleteUnpaidRecordsByBatch(@Param("batchId") Long batchId);

    // 截止事务已锁整批明细，成批移除未付记录后，按保留的订单核对两个计数。
    @Update("""
            UPDATE order_item oi
            SET chosen_count=(SELECT COUNT(*) FROM student_textbook st WHERE st.order_item_id=oi.id),
                old_chosen_count=(SELECT COUNT(*) FROM student_textbook st WHERE st.order_item_id=oi.id AND st.book_type=2)
            WHERE oi.batch_id=#{batchId}
            """)
    int recountChoices(@Param("batchId") Long batchId);

    @Update("UPDATE order_item SET status=3 WHERE id=#{itemId}")
    int markItemIssued(@Param("itemId") Long itemId);

    @Update("""
            UPDATE order_item oi SET oi.status=3 WHERE oi.id=#{itemId}
              AND NOT EXISTS(SELECT 1 FROM student_textbook st WHERE st.order_item_id=oi.id
                 AND st.pay_status=1 AND st.receive_status=0 AND COALESCE(st.after_sale_status,0)<>2)
            """)
    int markItemIssuedIfDone(@Param("itemId") Long itemId);

    @Update("UPDATE order_item SET status=1 WHERE id=#{itemId} AND status=0")
    int confirmItem(@Param("itemId") Long itemId);

    @Update("UPDATE order_item oi JOIN order_batch b ON b.id=oi.batch_id SET oi.status=3 WHERE oi.batch_id=#{batchId}")
    int markBatchItemsIssued(@Param("batchId") Long batchId);

    @Select("SELECT COUNT(*) FROM service_case WHERE batch_id=#{batchId} AND status IN ('SUBMITTED','ACCEPTED','NEED_INFO','RESOLVED')")
    long countBlockingCases(@Param("batchId") Long batchId);

    @Select("""
            SELECT COUNT(*) FROM student_textbook st JOIN order_item oi ON oi.id=st.order_item_id
            WHERE oi.batch_id=#{batchId} AND st.pay_status=1 AND st.receive_status=0
              AND COALESCE(st.after_sale_status,0)<>2
            """)
    long countPaidUnreceivedByBatch(@Param("batchId") Long batchId);

    @Select("""
            SELECT COUNT(*) FROM student_textbook st JOIN order_item oi ON oi.id=st.order_item_id
            WHERE oi.batch_id=#{batchId} AND st.after_sale_status=1
            """)
    long countPendingRefundByBatch(@Param("batchId") Long batchId);

    // ------------------------------------------------------------------ 采购

    @Insert("""
            INSERT INTO purchase_order(order_no,supplier,status,creator_id,remark)
            VALUES(#{orderNo},#{supplier},#{status},#{creatorId},#{remark})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertPurchaseOrder(PurchaseOrder order);

    @Insert("""
            INSERT INTO purchase_order_line
                (purchase_order_id,textbook_id,isbn,title,edition,delivery_date,unit_price,quantity)
            VALUES(#{purchaseOrderId},#{textbookId},#{isbn},#{title},#{edition},#{deliveryDate},#{unitPrice},#{quantity})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertPurchaseLine(PurchaseOrderLine line);

    @Insert("""
            INSERT INTO purchase_source
                (purchase_order_line_id,source_code,settlement_id,supplement_order_id,batch_id,order_item_id,quantity)
            VALUES(#{purchaseOrderLineId},#{sourceCode},#{settlementId},#{supplementOrderId},#{batchId},#{orderItemId},#{quantity})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertPurchaseSource(PurchaseSource source);

    @Select("""
            <script>
            SELECT po.id,po.order_no AS orderNo,po.supplier,po.status,po.remark,po.created_at AS createdAt,
                   COALESCE((SELECT SUM(l.quantity) FROM purchase_order_line l WHERE l.purchase_order_id=po.id),0) AS totalQuantity,
                   COALESCE((SELECT SUM(l.quantity*l.unit_price) FROM purchase_order_line l WHERE l.purchase_order_id=po.id),0) AS totalCost,
                   (SELECT COUNT(*) FROM purchase_order_line l WHERE l.purchase_order_id=po.id) AS lineCount,
                   COALESCE((SELECT SUM(GREATEST(l.quantity-l.qualified_qty-l.cancelled_qty,0)) FROM purchase_order_line l WHERE l.purchase_order_id=po.id),0) AS shortageQty
            FROM purchase_order po WHERE 1=1
            <if test="status != null and status != ''"> AND po.status=#{status}</if>
            <if test="keyword != null and keyword != ''"> AND (po.order_no LIKE CONCAT('%',#{keyword},'%') OR po.supplier LIKE CONCAT('%',#{keyword},'%'))</if>
            ORDER BY po.id DESC
            </script>
            """)
    List<Map<String, Object>> selectPurchaseOrders(@Param("status") String status, @Param("keyword") String keyword);

    @Select("SELECT * FROM purchase_order WHERE id=#{id}")
    PurchaseOrder selectPurchaseOrder(@Param("id") Long id);

    @Select("SELECT * FROM purchase_order WHERE id=#{id} FOR UPDATE")
    PurchaseOrder lockPurchaseOrder(@Param("id") Long id);

    @Update("UPDATE purchase_order SET status=#{status},updated_at=NOW() WHERE id=#{id}")
    int updatePurchaseOrderStatus(@Param("id") Long id, @Param("status") String status);

    @Select("SELECT * FROM purchase_order_line WHERE purchase_order_id=#{orderId} ORDER BY id")
    List<PurchaseOrderLine> selectPurchaseLines(@Param("orderId") Long orderId);

    @Select("SELECT * FROM purchase_order_line WHERE purchase_order_id=#{orderId} ORDER BY id FOR UPDATE")
    List<PurchaseOrderLine> lockPurchaseLines(@Param("orderId") Long orderId);

    @Select("SELECT * FROM purchase_order_line WHERE id=#{id} FOR UPDATE")
    PurchaseOrderLine lockPurchaseLine(@Param("id") Long id);

    @Select("SELECT * FROM purchase_order_line WHERE id=#{id}")
    PurchaseOrderLine selectPurchaseLine(@Param("id") Long id);

    @Update("""
            UPDATE purchase_order_line SET qualified_qty=#{qualifiedQty},damaged_qty=#{damagedQty},
                wrong_edition_qty=#{wrongEditionQty},other_rejected_qty=#{otherRejectedQty},status=#{status}
            WHERE id=#{id}
            """)
    int updateLineReceipts(@Param("id") Long id, @Param("qualifiedQty") int qualifiedQty,
                           @Param("damagedQty") int damagedQty, @Param("wrongEditionQty") int wrongEditionQty,
                           @Param("otherRejectedQty") int otherRejectedQty, @Param("status") String status);

    @Update("UPDATE purchase_order_line SET cancelled_qty=#{cancelledQty},status=#{status} WHERE id=#{id}")
    int updateLineCancelled(@Param("id") Long id, @Param("cancelledQty") int cancelledQty,
                            @Param("status") String status);

    @Select("SELECT * FROM purchase_source WHERE purchase_order_line_id=#{lineId} ORDER BY id FOR UPDATE")
    List<PurchaseSource> lockPurchaseSources(@Param("lineId") Long lineId);

    @Select("""
            SELECT ps.id,ps.purchase_order_line_id AS lineId,ps.source_code AS sourceCode,
                   ps.settlement_id AS settlementId,ps.supplement_order_id AS supplementOrderId,
                   ps.batch_id AS batchId,ps.order_item_id AS orderItemId,ps.quantity,
                   ps.received_qty AS receivedQty,ps.cancelled_qty AS cancelledQty,
                   ds.class_name AS className,ds.title AS itemTitle,ds.isbn,ds.edition,
                   so.supplement_no AS supplementNo,so.title AS supplementTitle,
                   c.course_name AS courseName
            FROM purchase_source ps
            JOIN purchase_order_line pol ON pol.id=ps.purchase_order_line_id
            LEFT JOIN demand_settlement ds ON ds.id=ps.settlement_id
            LEFT JOIN supplement_order so ON so.id=ps.supplement_order_id
            LEFT JOIN course c ON c.id=COALESCE(ds.course_id,so.course_id)
            WHERE pol.purchase_order_id=#{orderId}
            ORDER BY pol.id,ps.id
            """)
    List<Map<String, Object>> selectPurchaseSourcesByOrder(@Param("orderId") Long orderId);

    @Update("UPDATE purchase_source SET received_qty=received_qty+#{qty},updated_at=NOW() WHERE id=#{id} AND received_qty+cancelled_qty+#{qty}<=quantity")
    int addSourceReceived(@Param("id") Long id, @Param("qty") int qty);

    @Update("UPDATE purchase_source SET cancelled_qty=cancelled_qty+#{qty},updated_at=NOW() WHERE id=#{id} AND received_qty+cancelled_qty+#{qty}<=quantity")
    int addSourceCancelled(@Param("id") Long id, @Param("qty") int qty);

    @Select("SELECT COALESCE(SUM(quantity-cancelled_qty),0) FROM purchase_source WHERE settlement_id=#{settlementId} AND cancelled_qty<quantity")
    long sumActiveOrderedBySettlement(@Param("settlementId") Long settlementId);

    @Select("SELECT COALESCE(SUM(received_qty),0) FROM purchase_source WHERE settlement_id=#{settlementId}")
    long sumReceivedBySettlement(@Param("settlementId") Long settlementId);

    @Select("""
            SELECT ps.* FROM purchase_source ps JOIN purchase_order_line pol ON pol.id=ps.purchase_order_line_id
            WHERE ps.batch_id=#{batchId} AND ps.supplement_order_id IS NULL AND ps.quantity-ps.cancelled_qty-ps.received_qty>0
            ORDER BY ps.id
            """)
    List<PurchaseSource> selectUnreceivedSourcesByBatch(@Param("batchId") Long batchId);

    @Select("SELECT COALESCE(SUM(received_qty),0) FROM purchase_source WHERE supplement_order_id=#{supplementId}")
    long sumReceivedBySupplement(@Param("supplementId") Long supplementId);

    @Select("SELECT COUNT(*) FROM purchase_source WHERE supplement_order_id=#{supplementId} AND received_qty+cancelled_qty<quantity")
    long countOpenSourcesBySupplement(@Param("supplementId") Long supplementId);

    @Insert("""
            INSERT INTO receipt_order(receipt_no,purchase_order_id,request_no,submitted_by,remark)
            VALUES(#{receiptNo},#{purchaseOrderId},#{requestNo},#{submittedBy},#{remark})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertReceiptOrder(ReceiptOrder receipt);

    @Insert("""
            INSERT INTO receipt_line
                (receipt_order_id,purchase_order_line_id,actual_qty,qualified_qty,damaged_qty,
                 wrong_edition_qty,other_rejected_qty,remark)
            VALUES(#{receiptOrderId},#{purchaseOrderLineId},#{actualQty},#{qualifiedQty},#{damagedQty},
                   #{wrongEditionQty},#{otherRejectedQty},#{remark})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertReceiptLine(ReceiptLine line);

    @Select("SELECT * FROM receipt_order WHERE request_no=#{requestNo}")
    ReceiptOrder selectReceiptByRequestNo(@Param("requestNo") String requestNo);

    @Select("SELECT * FROM receipt_line WHERE receipt_order_id=#{id} ORDER BY id")
    List<ReceiptLine> selectReceiptLines(@Param("id") Long id);

    @Select("SELECT * FROM receipt_order WHERE id=#{id}")
    ReceiptOrder selectReceiptById(@Param("id") Long id);

    @Select("SELECT * FROM receipt_order WHERE purchase_order_id=#{orderId} ORDER BY id DESC")
    List<ReceiptOrder> selectReceiptOrders(@Param("orderId") Long orderId);

    String RECEIPT_LINE_COLS = """
            SELECT rl.id, rl.receipt_order_id AS receiptOrderId, rl.purchase_order_line_id AS lineId,
                   rl.actual_qty AS actualQty, rl.qualified_qty AS qualifiedQty, rl.damaged_qty AS damagedQty,
                   rl.wrong_edition_qty AS wrongEditionQty, rl.other_rejected_qty AS otherRejectedQty,
                   rl.remark AS lineRemark, rl.created_at AS createdAt, ro.receipt_no AS receiptNo,
                   ro.created_at AS postedAt, ro.remark AS receiptRemark, ro.purchase_order_id AS purchaseOrderId
            """;

    @Select(RECEIPT_LINE_COLS + " FROM receipt_line rl JOIN receipt_order ro ON ro.id=rl.receipt_order_id WHERE ro.purchase_order_id=#{orderId} ORDER BY ro.id DESC,rl.id")
    List<Map<String, Object>> selectReceiptLinesByOrder(@Param("orderId") Long orderId);

    @Select(RECEIPT_LINE_COLS + " FROM receipt_line rl JOIN receipt_order ro ON ro.id=rl.receipt_order_id WHERE rl.purchase_order_line_id=#{lineId} ORDER BY ro.id DESC,rl.id")
    List<Map<String, Object>> selectReceiptLinesByPurchaseLine(@Param("lineId") Long lineId);

    @Select("SELECT COALESCE(SUM(quantity-cancelled_qty),0) FROM purchase_source WHERE supplement_order_id=#{supplementId} AND cancelled_qty<quantity")
    long sumActiveOrderedBySupplement(@Param("supplementId") Long supplementId);

    @Select("SELECT COUNT(*) FROM student_textbook WHERE order_item_id=#{itemId} AND book_type=1 AND pay_status=1 AND receive_status=0 AND after_sale_status=0")
    long countActivePaidUnreceivedNew(@Param("itemId") Long itemId);

    @Select("SELECT COALESCE(SUM(quantity),0) FROM inventory_record WHERE biz_key LIKE CONCAT('RECEIPT_LINE:',#{receiptLineId}) AND change_type=1")
    long countReceiptInventory(@Param("receiptLineId") Long receiptLineId);

    // ------------------------------------------------------------------ 增补单

    @Insert("""
            INSERT INTO supplement_order
                (supplement_no,case_id,student_id,selection_id,batch_id,order_item_id,textbook_id,isbn,title,
                 edition,course_id,book_type,unit_price,pay_amount,status,expires_at,remark,created_by)
            VALUES(#{supplementNo},#{caseId},#{studentId},#{selectionId},#{batchId},#{orderItemId},#{textbookId},
                   #{isbn},#{title},#{edition},#{courseId},#{bookType},#{unitPrice},#{payAmount},'PENDING_PAYMENT',
                   #{expiresAt},#{remark},#{createdBy})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertSupplement(SupplementOrder order);

    String SUPPLEMENT_SELECT = """
            SELECT so.*, c.course_name AS courseName, u.real_name AS studentName, u.username AS studentUsername
            FROM supplement_order so JOIN course c ON c.id=so.course_id JOIN sys_user u ON u.id=so.student_id
            """;

    @Select(SUPPLEMENT_SELECT + " WHERE so.id=#{id}")
    SupplementOrder selectSupplement(@Param("id") Long id);

    @Select("SELECT * FROM supplement_order WHERE id=#{id} FOR UPDATE")
    SupplementOrder lockSupplement(@Param("id") Long id);

    @Select(SUPPLEMENT_SELECT + " WHERE so.student_id=#{studentId} ORDER BY so.id DESC")
    List<SupplementOrder> selectSupplementsByStudent(@Param("studentId") Long studentId);

    @Select("<script>" + SUPPLEMENT_SELECT + " WHERE 1=1 <if test='status != null and status != \"\"'> AND so.status=#{status}</if> ORDER BY so.id DESC</script>")
    List<SupplementOrder> selectSupplementsForAdmin(@Param("status") String status);

    @Update("UPDATE supplement_order SET pay_status=1,pay_time=#{time},status='PAID' WHERE id=#{id} AND pay_status=0 AND status='PENDING_PAYMENT' AND expires_at>#{time}")
    int markSupplementPaid(@Param("id") Long id, @Param("time") LocalDateTime time);

    @Select("""
            SELECT id FROM supplement_order
            WHERE status='PENDING_PAYMENT' AND pay_status=0 AND book_type=1 AND expires_at<=#{now}
            ORDER BY id LIMIT 200 FOR UPDATE
            """)
    List<Long> lockExpiredNewSupplements(@Param("now") LocalDateTime now);

    @Update("""
            UPDATE supplement_order SET status='EXPIRED'
            WHERE id=#{id} AND status='PENDING_PAYMENT' AND pay_status=0 AND book_type=1 AND expires_at<=#{now}
            """)
    int expireNewSupplement(@Param("id") Long id, @Param("now") LocalDateTime now);

    @Update("UPDATE supplement_order SET status=#{status},stock_source=#{stockSource},updated_at=NOW() WHERE id=#{id}")
    int updateSupplementStatus(@Param("id") Long id, @Param("status") String status, @Param("stockSource") String stockSource);

    @Update("UPDATE supplement_order SET status='COMPLETED',deliver_by=#{userId},deliver_time=NOW() WHERE id=#{id} AND status='READY'")
    int markSupplementDelivered(@Param("id") Long id, @Param("userId") Long userId);

    @Select("""
            SELECT sc.id,sc.student_id AS studentId,sc.course_id AS courseId,sc.batch_id AS batchId,
                   sc.order_item_id AS orderItemId,sc.category,sc.status,sc.context_type AS contextType,
                   sc.context_id AS contextId,sc.title,sc.description
            FROM service_case sc WHERE sc.id=#{caseId}
            """)
    Map<String, Object> selectCaseForSupplement(@Param("caseId") Long caseId);

    @Select("SELECT id FROM service_case WHERE id=#{caseId} FOR UPDATE")
    Long lockSupplementCase(@Param("caseId") Long caseId);

    @Update("""
            UPDATE service_case SET status='RESOLVED',outcome='SUPPLEMENT',resolution=#{resolution},
                assignee_id=#{actorId},closed_at=NOW(),updated_at=NOW()
            WHERE id=#{caseId} AND status IN ('SUBMITTED','ACCEPTED','NEED_INFO','REJECTED','RESOLVED')
            """)
    int resolveCaseBySupplement(@Param("caseId") Long caseId, @Param("resolution") String resolution,
                                @Param("actorId") Long actorId);

    @Insert("""
            INSERT INTO service_case_event(case_id,actor_id,actor_role,action,from_status,to_status,note,visible_to_student)
            VALUES(#{caseId},#{actorId},'ADMIN','SUPPLEMENT_CREATED',#{fromStatus},'RESOLVED',#{note},1)
            """)
    int insertSupplementCaseEvent(@Param("caseId") Long caseId, @Param("actorId") Long actorId,
                                  @Param("fromStatus") String fromStatus, @Param("note") String note);

    @Select("SELECT status FROM service_case WHERE id=#{caseId}")
    String selectCaseStatus(@Param("caseId") Long caseId);

    @Select("SELECT COUNT(*) FROM supplement_order WHERE case_id=#{caseId} AND status IN ('PENDING_PAYMENT','PAID','TO_PURCHASE','ORDERED','READY')")
    long countOpenSupplementByCase(@Param("caseId") Long caseId);

    @Select("""
            SELECT s.id AS selectionId,s.course_id AS courseId,s.textbook_id AS textbookId,s.class_id AS classId,
                   s.semester,s.teacher_id AS teacherId,t.isbn,t.title,t.edition,t.price AS listPrice
            FROM textbook_selection s JOIN textbook t ON t.id=s.textbook_id
            WHERE s.course_id=#{courseId} AND s.status=1 AND s.active_version=1
            ORDER BY s.id
            """)
    List<Map<String, Object>> selectCourseSupplementOptions(@Param("courseId") Long courseId);

    @Select("""
            SELECT oi.id AS orderItemId,oi.batch_id AS batchId,oi.selection_id AS selectionId,oi.unit_price AS unitPrice
            FROM order_item oi JOIN order_batch b ON b.id=oi.batch_id
            WHERE oi.selection_id=#{selectionId} AND b.status IN (1,2,3) ORDER BY b.id DESC LIMIT 1
            """)
    Map<String, Object> selectLatestItemBySelection(@Param("selectionId") Long selectionId);

    // ------------------------------------------------------------------ 退款/售后

    @Select("""
            SELECT id FROM student_textbook
            WHERE order_item_id=#{itemId} AND book_type=1 AND pay_status=1 AND receive_status=0
              AND after_sale_status=0 ORDER BY id DESC LIMIT #{limit}
            """)
    List<Long> selectRefundCandidates(@Param("itemId") Long itemId, @Param("limit") int limit);

    @Update("""
            UPDATE student_textbook SET after_sale_status=1,refund_amount=pay_amount,refund_remark=#{reason}
            WHERE id=#{id} AND after_sale_status=0 AND pay_status=1 AND receive_status=0
            """)
    int markRefundPending(@Param("id") Long id, @Param("reason") String reason);

    @Update("""
            UPDATE student_textbook SET after_sale_status=2,refund_time=NOW(),
                   refund_remark=CONCAT(COALESCE(refund_remark,''),'；已完成模拟退款')
            WHERE id=#{id} AND after_sale_status=1
            """)
    int completeRefund(@Param("id") Long id);

    @Select("SELECT st.id,st.student_id AS studentId,st.pay_amount AS payAmount,st.after_sale_status AS afterSaleStatus,st.refund_remark AS refundRemark,oi.batch_id AS batchId FROM student_textbook st JOIN order_item oi ON oi.id=st.order_item_id WHERE st.id=#{id}")
    Map<String, Object> selectRecordBrief(@Param("id") Long id);

    @Select("""
            SELECT st.id AS recordId,st.student_id AS studentId,u.real_name AS studentName,u.username AS studentNo,
                   st.book_type AS bookType,st.pay_amount AS payAmount,st.refund_amount AS refundAmount,
                   st.after_sale_status AS afterSaleStatus,st.refund_remark AS refundRemark,
                   oi.id AS orderItemId,oi.batch_id AS batchId,b.batch_no AS batchNo,t.title AS textbookTitle
            FROM student_textbook st JOIN sys_user u ON u.id=st.student_id
            JOIN order_item oi ON oi.id=st.order_item_id JOIN textbook_selection s ON s.id=oi.selection_id
            JOIN textbook t ON t.id=s.textbook_id JOIN order_batch b ON b.id=oi.batch_id
            WHERE st.after_sale_status=1 ORDER BY st.id
            """)
    List<Map<String, Object>> selectPendingRefundViews();

    // ------------------------------------------------------------------ 领书预约

    @Insert("""
            INSERT INTO pickup_slot(batch_id,location,start_time,end_time,capacity,created_by)
            VALUES(#{batchId},#{location},#{startTime},#{endTime},#{capacity},#{createdBy})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertPickupSlot(PickupSlot slot);

    @Select("SELECT * FROM pickup_slot WHERE id=#{id}")
    PickupSlot selectPickupSlot(@Param("id") Long id);

    @Select("SELECT * FROM pickup_slot WHERE id=#{id} FOR UPDATE")
    PickupSlot lockPickupSlot(@Param("id") Long id);

    @Select("""
            SELECT ps.id,ps.batch_id AS batchId,ps.location,ps.start_time AS startTime,ps.end_time AS endTime,
                   ps.capacity,ps.active,ps.created_at AS createdAt,
                   (SELECT COUNT(*) FROM pickup_appointment pa WHERE pa.slot_id=ps.id AND pa.status='BOOKED') AS bookedCount
            FROM pickup_slot ps WHERE ps.batch_id=#{batchId} AND ps.active=1 ORDER BY ps.start_time,ps.id
            """)
    List<Map<String, Object>> selectPickupSlots(@Param("batchId") Long batchId);

    @Select("""
            SELECT COUNT(*) FROM order_item oi JOIN textbook_selection s ON s.id=oi.selection_id
            WHERE oi.batch_id=#{batchId}
              AND (EXISTS(SELECT 1 FROM course_roster r WHERE r.course_id=s.course_id AND r.student_id=#{studentId} AND r.status=1)
                OR EXISTS(SELECT 1 FROM student_textbook st WHERE st.order_item_id=oi.id AND st.student_id=#{studentId})
                OR EXISTS(SELECT 1 FROM student_self_supply ss WHERE ss.order_item_id=oi.id AND ss.student_id=#{studentId}))
            """)
    long countStudentInBatch(@Param("studentId") Long studentId, @Param("batchId") Long batchId);

    @Select("""
            SELECT COUNT(*) FROM student_textbook st
            JOIN order_item i ON i.id=st.order_item_id
            JOIN order_batch b ON b.id=i.batch_id
            WHERE b.id=#{batchId} AND b.flow_mode=1 AND b.status IN (1,2)
              AND st.student_id=#{studentId} AND st.pay_status=1 AND st.receive_status=0
              AND st.after_sale_status=0
            """)
    int countPickupOrders(@Param("studentId") Long studentId, @Param("batchId") Long batchId);

    @Update("""
            UPDATE pickup_appointment SET status=#{status},
                cancelled_at=IF(#{status}='CANCELLED',NOW(),NULL)
            WHERE batch_id=#{batchId} AND student_id=#{studentId} AND status='BOOKED'
              AND NOT EXISTS (SELECT 1 FROM student_textbook st JOIN order_item i ON i.id=st.order_item_id
                  WHERE i.batch_id=#{batchId} AND st.student_id=#{studentId}
                    AND st.pay_status=1 AND st.receive_status=0 AND st.after_sale_status=0)
            """)
    int closePickupIfSettled(@Param("studentId") Long studentId, @Param("batchId") Long batchId,
                             @Param("status") String status);

    @Select("SELECT COUNT(*) FROM pickup_appointment WHERE slot_id=#{slotId} AND status='BOOKED'")
    long countSlotBooked(@Param("slotId") Long slotId);

    @Select("""
            SELECT pa.id,pa.slot_id AS slotId,pa.batch_id AS batchId,pa.student_id AS studentId,pa.status,
                   u.real_name AS studentName,u.username AS studentNo,pa.created_at AS createdAt
            FROM pickup_appointment pa JOIN sys_user u ON u.id=pa.student_id
            WHERE pa.slot_id=#{slotId} AND pa.status='BOOKED' ORDER BY pa.id
            """)
    List<Map<String, Object>> selectSlotBookings(@Param("slotId") Long slotId);

    @Select("SELECT id,slot_id AS slotId,batch_id AS batchId,student_id AS studentId,status,created_at AS createdAt,cancelled_at AS cancelledAt FROM pickup_appointment WHERE batch_id=#{batchId} AND student_id=#{studentId}")
    Map<String, Object> selectAppointment(@Param("batchId") Long batchId, @Param("studentId") Long studentId);

    @Select("SELECT id,slot_id AS slotId,batch_id AS batchId,student_id AS studentId,status,created_at AS createdAt,cancelled_at AS cancelledAt FROM pickup_appointment WHERE id=#{id} FOR UPDATE")
    Map<String, Object> lockAppointment(@Param("id") Long id);

    @Insert("INSERT INTO pickup_appointment(slot_id,batch_id,student_id,status) VALUES(#{slotId},#{batchId},#{studentId},'BOOKED')")
    int insertAppointment(@Param("slotId") Long slotId, @Param("batchId") Long batchId, @Param("studentId") Long studentId);

    @Update("UPDATE pickup_appointment SET slot_id=#{slotId},status='BOOKED',cancelled_at=NULL,updated_at=NOW() WHERE id=#{id} AND status='CANCELLED'")
    int rebookAppointment(@Param("id") Long id, @Param("slotId") Long slotId);

    @Update("UPDATE pickup_appointment SET status='CANCELLED',cancelled_at=NOW(),updated_at=NOW() WHERE id=#{id} AND status='BOOKED'")
    int cancelAppointment(@Param("id") Long id);

    @Update("UPDATE pickup_slot SET active=0 WHERE id=#{id}")
    int deactivatePickupSlot(@Param("id") Long id);

    // ------------------------------------------------------------------ 学生购书卡片

    @Select("""
            SELECT b.semester FROM order_batch b
            JOIN order_item i ON i.batch_id=b.id
            JOIN textbook_selection s ON s.id=i.selection_id
            WHERE b.status IN (1,2,3) AND (
              (b.flow_mode=0 AND s.class_id=(SELECT class_id FROM sys_user WHERE id=#{studentId}))
              OR (b.flow_mode=1 AND EXISTS(SELECT 1 FROM course_roster r
                   WHERE r.course_id=s.course_id AND r.student_id=#{studentId} AND r.status=1))
              OR EXISTS(SELECT 1 FROM student_textbook st WHERE st.order_item_id=i.id AND st.student_id=#{studentId})
              OR EXISTS(SELECT 1 FROM student_self_supply ss WHERE ss.order_item_id=i.id AND ss.student_id=#{studentId})
            )
            ORDER BY (b.status=1 AND b.deadline>NOW()) DESC, b.semester DESC, b.id DESC LIMIT 1
            """)
    String selectDefaultSemester(@Param("studentId") Long studentId);

    @Select("""
            <script>
            SELECT oi.id AS orderItemId,oi.selection_id AS selectionId,oi.unit_price AS unitPrice,
                   oi.quantity AS forecastQty,oi.use_old_qty AS useOldQty,oi.use_stock_qty AS useStockQty,
                   oi.purchase_qty AS purchaseQty,
                   b.id AS batchId,b.batch_no AS batchNo,b.batch_name AS batchName,b.status AS batchStatus,
                   b.deadline,b.flow_mode AS flowMode,b.semester,
                   c.id AS courseId,c.course_code AS courseCode,c.course_name AS courseName,
                   u.real_name AS teacherName,
                   t.id AS textbookId,t.title,t.author,t.publisher,t.isbn,t.edition,t.price AS listPrice,
                   t.new_stock AS newStock,t.new_locked_stock AS newLockedStock,
                   t.used_stock AS usedStock,t.used_locked_stock AS usedLockedStock,
                   s.book_role AS bookRole,s.accept_old_edition AS acceptOldEdition,s.latest_use_date AS latestUseDate,
                   s.class_id AS classId,
                   (SELECT COUNT(*) FROM student_textbook x WHERE x.order_item_id=oi.id) AS chosenCount,
                   (SELECT COUNT(*) FROM student_textbook x WHERE x.order_item_id=oi.id AND x.book_type=1) AS newChosenCount,
                   (SELECT COUNT(*) FROM student_textbook x WHERE x.order_item_id=oi.id AND x.book_type=2) AS oldChosenCount
            FROM order_item oi
            JOIN order_batch b ON b.id=oi.batch_id
            JOIN textbook_selection s ON s.id=oi.selection_id
            JOIN course c ON c.id=s.course_id
            JOIN textbook t ON t.id=s.textbook_id
            JOIN sys_user u ON u.id=s.teacher_id
            WHERE b.semester=#{semester} AND b.status IN (1,2,3)
              AND (
                (b.flow_mode=1 AND (
                    EXISTS(SELECT 1 FROM course_roster r WHERE r.course_id=s.course_id AND r.student_id=#{studentId} AND r.status=1)
                    OR EXISTS(SELECT 1 FROM student_textbook st WHERE st.order_item_id=oi.id AND st.student_id=#{studentId})
                    OR EXISTS(SELECT 1 FROM student_self_supply ss WHERE ss.order_item_id=oi.id AND ss.student_id=#{studentId})
                    OR EXISTS(SELECT 1 FROM old_waitlist w WHERE w.order_item_id=oi.id AND w.student_id=#{studentId} AND w.status IN ('WAITING','OFFERED'))
                ))
                OR (b.flow_mode=0 AND (
                    s.class_id=(SELECT class_id FROM sys_user WHERE id=#{studentId})
                    OR EXISTS(SELECT 1 FROM student_textbook st WHERE st.order_item_id=oi.id AND st.student_id=#{studentId})
                ))
              )
            ORDER BY b.flow_mode DESC,b.deadline,b.id,oi.id
            </script>
            """)
    List<Map<String, Object>> selectPurchaseCards(@Param("studentId") Long studentId, @Param("semester") String semester);

    @Select("SELECT * FROM student_textbook WHERE order_item_id=#{itemId} AND student_id=#{studentId} ORDER BY id DESC LIMIT 1")
    StudentTextbook selectStudentRecord(@Param("itemId") Long itemId, @Param("studentId") Long studentId);

    @Select("SELECT * FROM student_self_supply WHERE order_item_id=#{itemId} AND student_id=#{studentId}")
    Map<String, Object> selectSelfSupply(@Param("itemId") Long itemId, @Param("studentId") Long studentId);

    @Delete("DELETE FROM student_self_supply WHERE order_item_id=#{itemId} AND student_id=#{studentId}")
    int deleteSelfSupply(@Param("itemId") Long itemId, @Param("studentId") Long studentId);

    @Insert("""
            INSERT INTO student_self_supply(order_item_id,student_id,note) VALUES(#{itemId},#{studentId},#{note})
            ON DUPLICATE KEY UPDATE note=VALUES(note),updated_at=NOW()
            """)
    int upsertSelfSupply(@Param("itemId") Long itemId, @Param("studentId") Long studentId, @Param("note") String note);

    @Select("SELECT COUNT(*) FROM student_textbook WHERE order_item_id=#{itemId} AND student_id=#{studentId} AND pay_status=1")
    long countPaidOwnRecord(@Param("itemId") Long itemId, @Param("studentId") Long studentId);

    @Select("SELECT COUNT(*) FROM stock_reservation WHERE student_textbook_id=#{recordId} AND status='HELD' AND quantity>0")
    long countHeldForRecord(@Param("recordId") Long recordId);

    @Select("""
            SELECT sr.expires_at AS expiresAt FROM stock_reservation sr
            WHERE sr.student_textbook_id=#{recordId} AND sr.status='HELD' AND sr.quantity>0
            ORDER BY sr.id LIMIT 1
            """)
    LocalDateTime selectHoldExpiry(@Param("recordId") Long recordId);

    @Select("SELECT COUNT(*) FROM textbook_selection WHERE id=#{selectionId} AND active_version=1 AND status=1")
    long countActiveSelection(@Param("selectionId") Long selectionId);
}
