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
               o.id AS recycle_order_id,o.order_no,
               b.id AS batch_id,b.batch_no,b.batch_name,b.semester,
               b.status AS batch_status,
               CASE WHEN b.id IS NULL THEN NULL
                    WHEN b.status=0 THEN '草稿'
                    WHEN b.status=1 THEN '征订中'
                    WHEN b.status=2 THEN '已截止'
                    WHEN b.status=3 THEN '已完成'
                    ELSE '未知状态' END AS batch_status_name,
               i.id AS order_item_id,i.quantity AS item_quantity,i.use_old_qty,i.use_stock_qty,i.purchase_qty,
               i.status AS item_status,
               CASE WHEN i.id IS NULL THEN NULL
                    WHEN i.status=0 THEN '待确认'
                    WHEN i.status=1 THEN '已确认'
                    WHEN i.status=2 THEN '已入库'
                    WHEN i.status=3 THEN '已发放'
                    ELSE '未知状态' END AS item_status_name,
               s.class_id,cl.class_no,cl.class_name,c.course_name,
               ib.id AS item_textbook_id,ib.title AS item_textbook_title,ib.isbn AS item_isbn
        """ + FROM + """
        LEFT JOIN sys_user u ON u.id=r.operator_id
        LEFT JOIN used_book_recycle a ON r.ref_type='RECYCLE' AND r.ref_id=a.id
        LEFT JOIN recycle_order_item x ON x.id=a.recycle_item_id
        LEFT JOIN recycle_order o ON o.id=x.order_id
        LEFT JOIN order_item i ON r.ref_type='ORDER_ITEM' AND r.ref_id=i.id
        LEFT JOIN order_batch b ON b.id=i.batch_id
        LEFT JOIN textbook_selection s ON s.id=i.selection_id
        LEFT JOIN course c ON c.id=s.course_id
        LEFT JOIN sys_class cl ON cl.id=s.class_id
        LEFT JOIN textbook ib ON ib.id=s.textbook_id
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

    record UsedFlowStats(long recycled, long issued, long scrapped) {}

    String USED_REPORT_FILTER = """
            WHERE 1=1
            <if test="q.textbookId != null">AND r.textbook_id=#{q.textbookId}</if>
            <if test="q.keyword != null and q.keyword != ''">
              AND (t.title LIKE CONCAT('%',#{q.keyword},'%') OR t.isbn LIKE CONCAT('%',#{q.keyword},'%'))
            </if>
            <if test="q.startDate != null">AND r.create_time &gt;= #{q.startDate}</if>
            <if test="q.endDate != null">AND r.create_time &lt; DATE_ADD(#{q.endDate},INTERVAL 1 DAY)</if>
            """;
    String TEXTBOOK_FILTER = """
            WHERE 1=1
            <if test="q.textbookId != null">AND t.id=#{q.textbookId}</if>
            <if test="q.keyword != null and q.keyword != ''">
              AND (t.title LIKE CONCAT('%',#{q.keyword},'%') OR t.isbn LIKE CONCAT('%',#{q.keyword},'%'))
            </if>
            """;

    // 旧书期间汇总刻意不带 q.changeType；当前可用量只查教材表，避免与流水连表放大。
    @Select("""
        <script>
        SELECT COALESCE(SUM(IF(r.change_type=8,ABS(r.quantity),0)),0) AS recycled,
               COALESCE(SUM(IF(r.change_type=12,ABS(r.quantity),0)),0) AS issued,
               COALESCE(SUM(IF(r.change_type=9,ABS(r.quantity),0)),0) AS scrapped
        """ + FROM + USED_REPORT_FILTER + "</script>")
    UsedFlowStats usedFlowStats(@Param("q") Filter filter);

    @Select("<script>SELECT COALESCE(SUM(t.used_stock-t.used_locked_stock),0) FROM textbook t "
            + TEXTBOOK_FILTER + "</script>")
    long usedAvailable(@Param("q") Filter filter);
}
