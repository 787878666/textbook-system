package com.example.textbook.mapper;

import com.example.textbook.vo.InventoryRecordVO;
import org.apache.ibatis.annotations.*;
import java.time.LocalDate;
import java.util.List;

public interface InventoryRecordMapper {
    record Arrival(Long textbookId, int purchaseQty, int itemStatus, int batchStatus, String batchNo) {}

    @Select("""
        SELECT s.textbook_id, i.purchase_qty, i.status AS item_status, b.status AS batch_status, b.batch_no
        FROM order_item i JOIN order_batch b ON b.id=i.batch_id
        JOIN textbook_selection s ON s.id=i.selection_id
        WHERE i.id=#{itemId} AND b.id=#{batchId} FOR UPDATE
        """)
    Arrival lockArrival(Long batchId, Long itemId);

    @Update("UPDATE order_item SET status=2 WHERE id=#{itemId} AND status=1")
    int markArrived(Long itemId);

    @Insert("""
        INSERT INTO inventory_record(textbook_id,change_type,quantity,before_stock,after_stock,
                                     ref_type,ref_id,operator_id,remark)
        VALUES(#{bookId},#{type},#{quantity},#{before},#{after},#{refType},#{refId},#{operator},#{remark})
        """)
    int insert(Long bookId, int type, int quantity, int before, int after,
               String refType, Long refId, Long operator, String remark);

    record Filter(Long textbookId, String keyword, Integer changeType, LocalDate startDate, LocalDate endDate) {}

    String FROM = """
            FROM inventory_record r JOIN textbook t ON t.id=r.textbook_id
            """;
    String FILTER = """
            WHERE 1=1
            <if test="q.textbookId != null">AND r.textbook_id=#{q.textbookId}</if>
            <if test="q.keyword != null and q.keyword != ''">
              AND (t.title LIKE CONCAT('%',#{q.keyword},'%') OR t.isbn LIKE CONCAT('%',#{q.keyword},'%'))
            </if>
            <if test="q.changeType != null">AND r.change_type=#{q.changeType}</if>
            <if test="q.startDate != null">AND r.create_time &gt;= #{q.startDate}</if>
            <if test="q.endDate != null">AND r.create_time &lt; DATE_ADD(#{q.endDate},INTERVAL 1 DAY)</if>
            """;

    @Select("<script>SELECT COUNT(*) " + FROM + FILTER + "</script>")
    long count(@Param("q") Filter filter);

    @Select("""
        <script>
        SELECT r.*, t.title, t.isbn, u.real_name AS operator_name,
               o.id AS recycle_order_id,o.order_no,b.batch_no
        """ + FROM + """
        LEFT JOIN sys_user u ON u.id=r.operator_id
        LEFT JOIN used_book_recycle a ON r.ref_type='RECYCLE' AND r.ref_id=a.id
        LEFT JOIN recycle_order_item x ON x.id=a.recycle_item_id
        LEFT JOIN recycle_order o ON o.id=x.order_id
        LEFT JOIN order_item i ON r.ref_type='ORDER_ITEM' AND r.ref_id=i.id
        LEFT JOIN order_batch b ON b.id=i.batch_id
        """ + FILTER + " ORDER BY r.create_time DESC,r.id DESC LIMIT #{offset},#{size}</script>")
    List<InventoryRecordVO> page(@Param("q") Filter filter, @Param("offset") long offset, @Param("size") int size);

    record Stats(long newIn, long newOut, long usedIn, long usedOut) {}

    // C 的 6、7、10、11 是可用量变化，不是实物出入库。
    @Select("""
        <script>
        SELECT COALESCE(SUM(IF(r.change_type IN (1,4),r.quantity,0)),0),
               COALESCE(SUM(IF(r.change_type IN (2,3,5),-r.quantity,0)),0),
               COALESCE(SUM(IF(r.change_type=8,r.quantity,0)),0),
               COALESCE(SUM(IF(r.change_type IN (9,12),-r.quantity,0)),0)
        """ + FROM + FILTER + "</script>")
    Stats stats(@Param("q") Filter filter);
}
