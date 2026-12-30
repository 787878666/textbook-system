package com.example.textbook.mapper;

import com.example.textbook.entity.*;
import org.apache.ibatis.annotations.*;
import java.math.BigDecimal;
import java.util.List;

public interface RecycleMapper {
    String COLUMNS = """
            SELECT o.*, s.username, s.real_name AS student_name, h.real_name AS handler_name,
                   p.real_name AS payer_name, mc.id AS copy_id,
                   (SELECT GROUP_CONCAT(i.title ORDER BY i.id SEPARATOR '、')
                      FROM recycle_order_item i WHERE i.order_id=o.id) AS titles,
                   (SELECT SUM(i.quantity) FROM recycle_order_item i WHERE i.order_id=o.id) AS quantity
            """;
    String FROM = """
            FROM recycle_order o
            JOIN sys_user s ON s.id=o.student_id
            LEFT JOIN sys_user h ON h.id=o.handler_id
            LEFT JOIN sys_user p ON p.id=o.payer_id
            LEFT JOIN market_copy mc ON mc.recycle_order_id=o.id
            """;
    String FILTER = """
            WHERE 1=1
            <if test="studentId != null"> AND o.student_id=#{studentId} </if>
            <if test="status != null"> AND o.status=#{status} </if>
            <if test="keyword != null and keyword != ''">
              AND (o.order_no LIKE CONCAT('%',#{keyword},'%')
                OR s.username LIKE CONCAT('%',#{keyword},'%') OR s.real_name LIKE CONCAT('%',#{keyword},'%')
                OR EXISTS (SELECT 1 FROM recycle_order_item i WHERE i.order_id=o.id
                  AND (i.title LIKE CONCAT('%',#{keyword},'%') OR i.isbn LIKE CONCAT('%',#{keyword},'%'))))
            </if>
            """;

    @Select("<script>SELECT COUNT(*) " + FROM + FILTER + "</script>")
    long count(Long studentId, Integer status, String keyword);

    @Select("<script>" + COLUMNS + FROM + FILTER + " ORDER BY o.id DESC LIMIT #{offset},#{size}</script>")
    List<RecycleOrder> page(Long studentId, Integer status, String keyword, long offset, int size);

    record Stats(long total, long pending, long awaiting, BigDecimal awaitingAmount, BigDecimal paidAmount) {}

    @Select("""
        <script>
        SELECT COUNT(*),COALESCE(SUM(status=0),0),COALESCE(SUM(status=1),0),
          COALESCE(SUM(IF(status=1,actual_amount,0)),0),COALESCE(SUM(IF(status=2,actual_amount,0)),0)
        FROM recycle_order
        <if test="studentId != null">WHERE student_id=#{studentId}</if>
        </script>
        """)
    Stats stats(@Param("studentId") Long studentId);

    @Select(COLUMNS + FROM + " WHERE o.id=#{id}")
    RecycleOrder detail(Long id);

    @Select("SELECT * FROM recycle_order WHERE id=#{id} FOR UPDATE")
    RecycleOrder lock(Long id);

    @Select("""
        SELECT i.*, COALESCE(SUM(IF(r.check_result=1,r.quantity,0)),0) AS accepted,
               COALESCE(SUM(IF(r.check_result=2,r.quantity,0)),0) AS wrong_edition,
               COALESCE(SUM(IF(r.check_result=3,r.quantity,0)),0) AS pirated,
               COALESCE(SUM(IF(r.check_result=4,r.quantity,0)),0) AS damaged
        FROM recycle_order_item i LEFT JOIN used_book_recycle r ON r.recycle_item_id=i.id
        WHERE i.order_id=#{orderId} GROUP BY i.id ORDER BY i.id
        """)
    List<RecycleItem> items(Long orderId);

    @Select("SELECT * FROM recycle_order_item WHERE order_id=#{orderId} ORDER BY id FOR UPDATE")
    List<RecycleItem> lockItems(Long orderId);

    @Select("SELECT id,role,status FROM sys_user WHERE id=#{studentId} FOR UPDATE")
    SysUser lockStudent(Long studentId);

    @Select("SELECT id FROM market_copy WHERE recycle_order_id=#{orderId}")
    Long linkedCopy(Long orderId);

    // 老入口只有书目和数量，无法指定实物。已领但还没打开过书架的书也需要先选册。
    @Select("""
        SELECT EXISTS(SELECT 1 FROM market_copy WHERE owner_id=#{studentId} AND textbook_id=#{bookId})
            OR EXISTS(SELECT 1 FROM student_textbook st
                JOIN order_item oi ON oi.id=st.order_item_id
                JOIN textbook_selection ts ON ts.id=oi.selection_id
                WHERE st.student_id=#{studentId} AND ts.textbook_id=#{bookId}
                  AND st.receive_status=1 AND st.pay_status=1 AND st.after_sale_status=0)
            OR EXISTS(SELECT 1 FROM supplement_order WHERE student_id=#{studentId}
                AND textbook_id=#{bookId} AND status='COMPLETED' AND pay_status=1)
        """)
    boolean hasPersonalCopy(Long studentId, Long bookId);

    @Select("""
        SELECT o.order_no FROM recycle_order_item i JOIN recycle_order o ON o.id=i.order_id
        WHERE i.pending_student_id=#{studentId} AND i.textbook_id=#{textbookId}
        """)
    String pendingNo(Long studentId, Long textbookId);

    @Insert("""
        INSERT INTO recycle_order(order_no,student_id,creator_id,estimated_amount)
        VALUES(#{orderNo},#{studentId},#{creatorId},#{estimatedAmount})
        """)
    @Options(useGeneratedKeys=true, keyProperty="id")
    int insert(RecycleOrder order);

    @Insert("""
        INSERT INTO recycle_order_item(order_id,textbook_id,isbn,title,edition,quantity,recycle_price,pending_student_id)
        VALUES(#{order.id},#{item.textbookId},#{item.isbn},#{item.title},#{item.edition},
               #{item.quantity},#{item.recyclePrice},#{order.studentId})
        """)
    int insertItem(RecycleOrder order, RecycleItem item);

    @Update("UPDATE recycle_order SET estimated_amount=#{amount} WHERE id=#{id} AND status=0")
    int updateEstimate(Long id, BigDecimal amount);

    @Delete("DELETE FROM recycle_order_item WHERE order_id=#{orderId}")
    int deletePendingItems(Long orderId);

    @Update("UPDATE recycle_order_item SET pending_student_id=NULL WHERE order_id=#{orderId}")
    int release(Long orderId);

    @Update("UPDATE recycle_order SET status=4 WHERE id=#{id} AND status=0")
    int withdraw(Long id);

    @Insert("""
        INSERT INTO used_book_recycle(recycle_item_id,student_id,textbook_id,quantity,recycle_price,
                                      check_result,handler_id,check_time,create_time)
        SELECT #{recycleItemId},#{studentId},#{textbookId},#{quantity},#{recyclePrice},
               #{checkResult},#{handlerId},NOW(),o.create_time FROM recycle_order o
        JOIN recycle_order_item i ON i.order_id=o.id WHERE i.id=#{recycleItemId}
        """)
    @Options(useGeneratedKeys=true, keyProperty="id")
    int recordResult(RecycleResult result);

    @Update("""
        UPDATE recycle_order SET status=#{status},actual_amount=#{amount},handler_id=#{handlerId},check_time=NOW()
        WHERE id=#{id} AND status=0
        """)
    int finish(Long id, int status, BigDecimal amount, Long handlerId);

    @Update("""
        UPDATE recycle_order SET status=2,pay_method=#{method},payer_id=#{payer},pay_time=NOW()
        WHERE id=#{id} AND status=1 AND actual_amount>0
        """)
    int pay(Long id, String method, Long payer);
}
