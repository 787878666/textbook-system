package com.example.textbook.mapper;

import com.example.textbook.entity.OrderBatch;
import com.example.textbook.entity.OrderItem;
import com.example.textbook.entity.StudentTextbook;
import com.example.textbook.vo.TextbookStockVO;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * 征订履约的事务内当前读与行锁。所有写入按批次、明细、领取记录、教材的顺序加锁。
 */
public interface OrderFulfillmentMapper {

    String STOCK_COLUMNS = """
            SELECT id, isbn, title, price, status,
                   new_stock, new_locked_stock, used_stock, used_locked_stock,
                   (new_stock - new_locked_stock) AS new_available,
                   (used_stock - used_locked_stock) AS used_available
            FROM textbook
            """;

    @Select("SELECT * FROM order_batch WHERE id = #{id} FOR UPDATE")
    OrderBatch lockBatch(@Param("id") Long id);

    /** 学生写操作共享锁定所属批次，排队等待行政截止后再读取最新批次状态。 */
    @Select("SELECT * FROM order_batch WHERE id = #{id} FOR SHARE")
    OrderBatch lockBatchShared(@Param("id") Long id);

    @Select("SELECT * FROM order_item WHERE id = #{id} AND batch_id = #{batchId} FOR UPDATE")
    OrderItem lockItemInBatch(@Param("batchId") Long batchId, @Param("id") Long id);

    @Select("SELECT * FROM order_item WHERE batch_id = #{batchId} ORDER BY id FOR UPDATE")
    List<OrderItem> lockItemsByBatch(@Param("batchId") Long batchId);

    @Select("SELECT * FROM student_textbook WHERE id = #{id} FOR UPDATE")
    StudentTextbook lockRecord(@Param("id") Long id);

    @Select("SELECT * FROM student_textbook WHERE order_item_id = #{orderItemId} ORDER BY id FOR UPDATE")
    List<StudentTextbook> lockRecordsByItem(@Param("orderItemId") Long orderItemId);

    @Select(STOCK_COLUMNS + " WHERE id = #{id} FOR UPDATE")
    TextbookStockVO lockStock(@Param("id") Long id);

    @Select("""
            <script>
            """ + STOCK_COLUMNS + """
            WHERE id IN
            <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
            ORDER BY id
            FOR UPDATE
            </script>
            """)
    List<TextbookStockVO> lockStocksByIds(@Param("ids") List<Long> ids);

    @Update("UPDATE order_item SET status = 3 WHERE id = #{id} AND status IN (1, 2)")
    int markIssued(@Param("id") Long id);
}
