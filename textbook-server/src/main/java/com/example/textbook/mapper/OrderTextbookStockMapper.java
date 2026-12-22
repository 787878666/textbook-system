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

    @Select("""
            <script>
            """ + STOCK_COLUMNS + """
            WHERE id IN
            <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
            </script>
            """)
    List<TextbookStockVO> selectByIds(@Param("ids") List<Long> ids);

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
