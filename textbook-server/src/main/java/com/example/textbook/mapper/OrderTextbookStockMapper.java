package com.example.textbook.mapper;

import com.example.textbook.vo.TextbookStockVO;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * C 模块专用的教材库存读写（征订预占 / 释放 / 发放扣减）。
 * <p>
 * 只操作 textbook 表的库存字段，不涉及教材信息维护（由 D 模块负责），
 * 所有更新都带条件，保证并发下不会超卖或把预占扣成负数。
 */
public interface OrderTextbookStockMapper {

    String STOCK_COLUMNS = """
            SELECT id, isbn, title, price, status,
                   new_stock, new_locked_stock, used_stock, used_locked_stock,
                   (new_stock - new_locked_stock) AS new_available,
                   (used_stock - used_locked_stock) AS used_available
            FROM textbook
            """;

    @Select(STOCK_COLUMNS + " WHERE id = #{id}")
    TextbookStockVO selectById(@Param("id") Long id);

    // 采购入库不重复记发布预占。未结案时，原明细先消耗发布预占，剩余采购额仍留给原批次。
    @Select("""
            <script>
            SELECT t.id, t.new_stock - t.new_locked_stock - COALESCE((
                SELECT SUM(GREATEST(0, LEAST(i.purchase_qty,
                    i.use_stock_qty + i.purchase_qty - CAST((
                        SELECT COUNT(*) FROM student_textbook st
                        WHERE st.order_item_id = i.id AND st.book_type = 1 AND st.receive_status = 1
                    ) AS SIGNED))))
                FROM order_item i
                JOIN order_batch b ON b.id = i.batch_id
                JOIN textbook_selection s ON s.id = i.selection_id
                WHERE s.textbook_id = t.id AND b.flow_mode = 0 AND b.status IN (1,2)
                  AND i.status IN (2,3) AND i.purchase_qty > 0
            ), 0) AS new_available, t.used_stock - t.used_locked_stock AS used_available
            FROM textbook t WHERE t.id IN
            <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
            </script>
            """)
    List<TextbookStockVO> selectAllocatable(@Param("ids") List<Long> ids);

    /** 新书预占：可用量不足时返回 0 */
    @Update("""
            UPDATE textbook
            SET new_locked_stock = new_locked_stock + #{qty}
            WHERE id = #{id} AND new_stock - new_locked_stock >= #{qty}
            """)
    int lockNewStock(@Param("id") Long id, @Param("qty") int qty);

    /** 旧书预占：可用量不足时返回 0 */
    @Update("""
            UPDATE textbook
            SET used_locked_stock = used_locked_stock + #{qty}
            WHERE id = #{id} AND used_stock - used_locked_stock >= #{qty}
            """)
    int lockUsedStock(@Param("id") Long id, @Param("qty") int qty);

    /** 释放新书预占：预占不足时返回 0（调用方忽略即可） */
    @Update("""
            UPDATE textbook
            SET new_locked_stock = new_locked_stock - #{qty}
            WHERE id = #{id} AND new_locked_stock >= #{qty}
            """)
    int releaseNewLock(@Param("id") Long id, @Param("qty") int qty);

    /** 释放旧书预占 */
    @Update("""
            UPDATE textbook
            SET used_locked_stock = used_locked_stock - #{qty}
            WHERE id = #{id} AND used_locked_stock >= #{qty}
            """)
    int releaseUsedLock(@Param("id") Long id, @Param("qty") int qty);

    /** 新书出库：库存不足时返回 0 */
    @Update("""
            UPDATE textbook
            SET new_stock = new_stock - #{qty}
            WHERE id = #{id} AND new_stock >= #{qty}
            """)
    int deductNewStock(@Param("id") Long id, @Param("qty") int qty);

    /** 旧书出库：库存不足时返回 0 */
    @Update("""
            UPDATE textbook
            SET used_stock = used_stock - #{qty}
            WHERE id = #{id} AND used_stock >= #{qty}
            """)
    int deductUsedStock(@Param("id") Long id, @Param("qty") int qty);
}
