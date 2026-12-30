package com.example.textbook.mapper;

import com.example.textbook.entity.OrderBatch;
import com.example.textbook.vo.OrderBatchVO;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 征订批次（order_batch）。
 */
public interface OrderBatchMapper {

    String VO_COLUMNS = """
            SELECT b.id, b.batch_no, b.batch_name, b.semester, b.deadline, b.status,
                   b.creator_id, b.remark, b.flow_mode, b.create_time, b.update_time,
                   u.real_name AS creator_name,
                   CASE b.status
                       WHEN 0 THEN '草稿'
                       WHEN 1 THEN '征订中'
                       WHEN 2 THEN '已截止'
                       WHEN 3 THEN '已完成'
                       ELSE '未知状态'
                   END AS status_name,
                   (SELECT COUNT(*) FROM order_item oi WHERE oi.batch_id = b.id) AS item_count,
                   (SELECT COALESCE(SUM(oi.quantity), 0) FROM order_item oi WHERE oi.batch_id = b.id) AS total_quantity,
                   (SELECT COALESCE(SUM(oi.use_old_qty), 0) FROM order_item oi WHERE oi.batch_id = b.id) AS total_use_old_qty,
                   (SELECT COALESCE(SUM(oi.use_stock_qty), 0) FROM order_item oi WHERE oi.batch_id = b.id) AS total_use_stock_qty,
                   (SELECT COALESCE(SUM(oi.purchase_qty), 0) FROM order_item oi WHERE oi.batch_id = b.id) AS total_purchase_qty,
                   (SELECT SUM(ds.purchase_new_qty) FROM demand_settlement ds WHERE ds.batch_id=b.id) AS settled_purchase_qty,
                   (SELECT COALESCE(SUM(oi.amount), 0) FROM order_item oi WHERE oi.batch_id = b.id) AS total_amount,
                   (SELECT COUNT(*) FROM student_textbook st
                      JOIN order_item oi ON oi.id = st.order_item_id
                     WHERE oi.batch_id = b.id) AS chosen_count,
                   (SELECT COUNT(*) FROM student_textbook st
                      JOIN order_item oi ON oi.id = st.order_item_id
                     WHERE oi.batch_id = b.id AND st.pay_status = 1) AS paid_count,
                   (SELECT COALESCE(SUM(st.pay_amount), 0) FROM student_textbook st
                      JOIN order_item oi ON oi.id = st.order_item_id
                     WHERE oi.batch_id = b.id AND st.pay_status = 1) AS paid_amount,
                   (SELECT COUNT(*) FROM student_textbook st
                      JOIN order_item oi ON oi.id = st.order_item_id
                     WHERE oi.batch_id = b.id AND st.receive_status = 1) AS received_count
            """;

    String PAGE_WHERE = """
            WHERE 1 = 1
            <if test="status != null"> AND b.status = #{status}</if>
            <if test="semester != null and semester != ''"> AND b.semester = #{semester}</if>
            <if test="keyword != null and keyword != ''">
                AND (b.batch_no LIKE CONCAT('%', #{keyword}, '%')
                     OR b.batch_name LIKE CONCAT('%', #{keyword}, '%'))
            </if>
            """;

    @Select("SELECT * FROM order_batch WHERE id = #{id}")
    OrderBatch selectById(@Param("id") Long id);

    @Select("SELECT * FROM order_batch WHERE batch_no = #{batchNo}")
    OrderBatch selectByBatchNo(@Param("batchNo") String batchNo);

    @Select("<script>" + VO_COLUMNS + " FROM order_batch b LEFT JOIN sys_user u ON u.id = b.creator_id WHERE b.id = #{id}</script>")
    OrderBatchVO selectVoById(@Param("id") Long id);

    @Select("<script>SELECT COUNT(*) FROM order_batch b " + PAGE_WHERE + "</script>")
    long countPage(@Param("status") Integer status,
                   @Param("semester") String semester,
                   @Param("keyword") String keyword);

    @Select("<script>" + VO_COLUMNS + " FROM order_batch b LEFT JOIN sys_user u ON u.id = b.creator_id "
            + PAGE_WHERE + " ORDER BY b.id DESC LIMIT #{offset}, #{size}</script>")
    List<OrderBatchVO> selectPage(@Param("status") Integer status,
                                  @Param("semester") String semester,
                                  @Param("keyword") String keyword,
                                  @Param("offset") int offset,
                                  @Param("size") int size);

    @Select("SELECT COUNT(*) FROM order_batch WHERE batch_no LIKE CONCAT(#{prefix}, '%')")
    long countByBatchNoPrefix(@Param("prefix") String prefix);

    @Insert("""
            INSERT INTO order_batch (batch_no, batch_name, semester, deadline, status, creator_id, remark, flow_mode)
            VALUES (#{batchNo}, #{batchName}, #{semester}, #{deadline}, 0, #{creatorId}, #{remark}, #{flowMode})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(OrderBatch batch);

    @Update("""
            UPDATE order_batch
            SET batch_name = #{batchName}, semester = #{semester},
                deadline = #{deadline}, remark = #{remark}
            WHERE id = #{id} AND status = 0
            """)
    int updateDraft(@Param("id") Long id,
                    @Param("batchName") String batchName,
                    @Param("semester") String semester,
                    @Param("deadline") LocalDateTime deadline,
                    @Param("remark") String remark);

    @Update("""
            UPDATE order_batch
            SET status = #{toStatus}
            WHERE id = #{id} AND status = #{fromStatus}
            """)
    int updateStatus(@Param("id") Long id,
                     @Param("fromStatus") Integer fromStatus,
                     @Param("toStatus") Integer toStatus);

    @Delete("DELETE FROM order_batch WHERE id = #{id} AND status = 0")
    int deleteDraft(@Param("id") Long id);
}
