package com.example.textbook.mapper;

import com.example.textbook.entity.OrderItem;
import com.example.textbook.vo.OrderItemVO;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.math.BigDecimal;
import java.util.List;

/**
 * 征订明细（order_item）。purchase_qty / amount 为数据库生成列，只读。
 */
public interface OrderItemMapper {

    String VO_COLUMNS = """
            SELECT oi.id, oi.batch_id, oi.selection_id, oi.quantity, oi.use_old_qty, oi.use_stock_qty,
                   oi.purchase_qty, oi.unit_price, oi.amount, oi.status, oi.create_time, oi.update_time,
                   CASE oi.status
                       WHEN 0 THEN '待确认'
                       WHEN 1 THEN '已确认'
                       WHEN 2 THEN '已入库'
                       WHEN 3 THEN '已发放'
                       ELSE '未知状态'
                   END AS status_name,
                   b.batch_no, b.batch_name, b.semester, b.deadline, b.status AS batch_status,
                   CASE b.status
                       WHEN 0 THEN '草稿'
                       WHEN 1 THEN '征订中'
                       WHEN 2 THEN '已截止'
                       WHEN 3 THEN '已完成'
                       ELSE '未知状态'
                   END AS batch_status_name,
                   s.course_id, c.course_code, c.course_name,
                   s.teacher_id, u.real_name AS teacher_name,
                   s.class_id, cl.class_no, cl.class_name, cl.student_count AS class_student_count,
                   s.student_count AS selection_student_count,
                   t.id AS textbook_id, t.isbn, t.title AS textbook_title, t.author AS textbook_author,
                   t.publisher, t.edition, t.price,
                   t.new_stock, t.new_locked_stock, t.used_stock, t.used_locked_stock,
                   (t.new_stock - t.new_locked_stock) AS new_available,
                   (t.used_stock - t.used_locked_stock) AS used_available,
                   oi.chosen_count,
                   (oi.chosen_count - oi.old_chosen_count) AS new_chosen_count,
                   oi.old_chosen_count,
                   (SELECT COUNT(*) FROM student_textbook st WHERE st.order_item_id = oi.id AND st.pay_status = 1) AS paid_count,
                   (SELECT COALESCE(SUM(st.pay_amount), 0) FROM student_textbook st
                     WHERE st.order_item_id = oi.id AND st.pay_status = 1) AS paid_amount,
                   (SELECT COUNT(*) FROM student_textbook st WHERE st.order_item_id = oi.id AND st.receive_status = 1) AS received_count
            """;

    String VO_FROM = """
            FROM order_item oi
            JOIN order_batch b ON b.id = oi.batch_id
            JOIN textbook_selection s ON s.id = oi.selection_id
            JOIN course c ON c.id = s.course_id
            JOIN textbook t ON t.id = s.textbook_id
            JOIN sys_class cl ON cl.id = s.class_id
            JOIN sys_user u ON u.id = s.teacher_id
            """;

    @Select("SELECT * FROM order_item WHERE id = #{id}")
    OrderItem selectById(@Param("id") Long id);

    @Select("<script>" + VO_COLUMNS + VO_FROM + " WHERE oi.id = #{id}</script>")
    OrderItemVO selectVoById(@Param("id") Long id);

    @Select("<script>" + VO_COLUMNS + VO_FROM + " WHERE oi.batch_id = #{batchId} ORDER BY oi.id ASC</script>")
    List<OrderItemVO> selectVoByBatchId(@Param("batchId") Long batchId);

    /**
     * 学生端：本人所在班级、且批次处于征订中的征订明细。
     */
    @Select("<script>" + VO_COLUMNS + VO_FROM
            + " WHERE s.class_id = #{classId} AND b.status = 1 AND b.deadline >= NOW() ORDER BY b.deadline ASC, oi.id ASC</script>")
    List<OrderItemVO> selectOpenItemsByClassId(@Param("classId") Long classId);

    @Select("SELECT * FROM order_item WHERE batch_id = #{batchId} AND selection_id = #{selectionId}")
    OrderItem selectByBatchAndSelection(@Param("batchId") Long batchId,
                                        @Param("selectionId") Long selectionId);

    @Select("SELECT COUNT(*) FROM order_item WHERE selection_id = #{selectionId}")
    long countBySelectionId(@Param("selectionId") Long selectionId);

    @Select("SELECT COUNT(*) FROM order_item WHERE batch_id = #{batchId}")
    long countByBatchId(@Param("batchId") Long batchId);

    @Select("SELECT * FROM order_item WHERE batch_id = #{batchId} ORDER BY id ASC")
    List<OrderItem> selectByBatchId(@Param("batchId") Long batchId);

    @Insert("""
            INSERT INTO order_item (batch_id, selection_id, quantity, use_old_qty, use_stock_qty, unit_price, status)
            VALUES (#{batchId}, #{selectionId}, #{quantity}, #{useOldQty}, #{useStockQty}, #{unitPrice}, #{status})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(OrderItem item);

    @Update("""
            UPDATE order_item
            SET quantity = #{quantity}, use_old_qty = #{useOldQty}, use_stock_qty = #{useStockQty}
            WHERE id = #{id}
            """)
    int updatePlan(@Param("id") Long id,
                   @Param("quantity") Integer quantity,
                   @Param("useOldQty") Integer useOldQty,
                   @Param("useStockQty") Integer useStockQty);

    @Update("""
            UPDATE order_item
            SET status = #{toStatus}
            WHERE id = #{id} AND status = #{fromStatus}
            """)
    int updateStatus(@Param("id") Long id,
                     @Param("fromStatus") Integer fromStatus,
                     @Param("toStatus") Integer toStatus);

    @Update("""
            UPDATE order_item
            SET status = #{toStatus}
            WHERE id = #{id} AND status IN (0, 1, 2)
            """)
    int updateStatusForward(@Param("id") Long id, @Param("toStatus") Integer toStatus);

    @Delete("DELETE FROM order_item WHERE id = #{id} AND batch_id = #{batchId}")
    int deleteById(@Param("id") Long id, @Param("batchId") Long batchId);

    // 选书时原子占用名额：总人数不能超 quantity，选旧书时旧书人数不能超 use_old_qty。
    // 返回 1 表示占到了，返回 0 表示名额已满。oldDelta 选旧书传 1，选新书传 0。
    @Update("""
            UPDATE order_item
            SET chosen_count = chosen_count + 1,
                old_chosen_count = old_chosen_count + #{oldDelta}
            WHERE id = #{id} AND chosen_count < quantity
              AND (#{oldDelta} = 0 OR old_chosen_count < use_old_qty)
            """)
    int tryChoose(@Param("id") Long id, @Param("oldDelta") int oldDelta);

    // 取消选书时释放名额，和 tryChoose 对应
    @Update("""
            UPDATE order_item
            SET chosen_count = GREATEST(chosen_count - 1, 0),
                old_chosen_count = GREATEST(old_chosen_count - #{oldDelta}, 0)
            WHERE id = #{id}
            """)
    int releaseChoose(@Param("id") Long id, @Param("oldDelta") int oldDelta);

    // 改选成旧书时只占旧书名额，总人数不变
    @Update("""
            UPDATE order_item
            SET old_chosen_count = old_chosen_count + 1
            WHERE id = #{id} AND old_chosen_count < use_old_qty
            """)
    int tryChangeToOld(@Param("id") Long id);

    // 改选成新书时释放旧书名额
    @Update("""
            UPDATE order_item
            SET old_chosen_count = GREATEST(old_chosen_count - 1, 0)
            WHERE id = #{id}
            """)
    int releaseOld(@Param("id") Long id);

    @Select("SELECT COALESCE(SUM(quantity), 0) FROM order_item WHERE batch_id = #{batchId}")
    int sumQuantity(@Param("batchId") Long batchId);

    @Select("SELECT unit_price FROM order_item WHERE id = #{id}")
    BigDecimal selectUnitPrice(@Param("id") Long id);
}
