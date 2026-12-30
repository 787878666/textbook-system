package com.example.textbook.mapper;

import com.example.textbook.entity.StudentTextbook;
import com.example.textbook.vo.StudentTextbookVO;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 学生教材领用（student_textbook）。
 */
public interface StudentTextbookMapper {

    String VO_COLUMNS = """
            SELECT st.id, st.order_item_id, st.student_id,
                   su.username AS student_username, su.real_name AS student_name,
                   st.book_type,
                   CASE st.book_type WHEN 1 THEN '新书' WHEN 2 THEN '旧书' ELSE '未知' END AS book_type_name,
                   st.pay_status,
                   CASE st.pay_status WHEN 1 THEN '已缴费' ELSE '未缴费' END AS pay_status_name,
                   st.pay_amount, st.pay_time,
                   st.receive_status,
                   CASE st.receive_status WHEN 1 THEN '已领取' ELSE '未领取' END AS receive_status_name,
                   st.receive_time, st.after_sale_status, st.refund_amount, st.refund_time, st.refund_remark,
                   st.create_time,
                   oi.batch_id, b.flow_mode, b.batch_no, b.batch_name, b.semester, b.deadline, b.status AS batch_status,
                   CASE b.status
                       WHEN 0 THEN '草稿'
                       WHEN 1 THEN '征订中'
                       WHEN 2 THEN '已截止'
                       WHEN 3 THEN '已完成'
                       ELSE '未知状态'
                   END AS batch_status_name,
                   t.id AS textbook_id, t.isbn, t.title AS textbook_title, t.publisher, t.edition,
                   oi.unit_price, c.id AS course_id, c.course_name, c.course_code,
                   s.class_id, cl.class_name, cl.class_no,
                   CASE WHEN st.book_type = 2 THEN ROUND(oi.unit_price * 0.5, 2) ELSE oi.unit_price END AS amount_due
            """;

    String VO_FROM = """
            FROM student_textbook st
            JOIN sys_user su ON su.id = st.student_id
            JOIN order_item oi ON oi.id = st.order_item_id
            JOIN order_batch b ON b.id = oi.batch_id
            JOIN textbook_selection s ON s.id = oi.selection_id
            JOIN course c ON c.id = s.course_id
            JOIN textbook t ON t.id = s.textbook_id
            JOIN sys_class cl ON cl.id = s.class_id
            """;

    @Select("SELECT * FROM student_textbook WHERE id = #{id}")
    StudentTextbook selectById(@Param("id") Long id);

    /** 行锁：须先持有对应 order_item 行锁，再锁选书记录，保证取消/改选/缴费串行。 */
    @Select("SELECT * FROM student_textbook WHERE id = #{id} FOR UPDATE")
    StudentTextbook selectByIdForUpdate(@Param("id") Long id);

    @Select("SELECT order_item_id FROM student_textbook WHERE student_id = #{studentId}")
    List<Long> selectOrderItemIdsByStudent(@Param("studentId") Long studentId);

    @Select("<script>" + VO_COLUMNS + VO_FROM + " WHERE st.id = #{id}</script>")
    StudentTextbookVO selectVoById(@Param("id") Long id);

    @Select("<script>" + VO_COLUMNS + VO_FROM + " WHERE st.student_id = #{studentId} ORDER BY st.id DESC</script>")
    List<StudentTextbookVO> selectVoByStudentId(@Param("studentId") Long studentId);

    @Select("<script>" + VO_COLUMNS + VO_FROM + " WHERE st.order_item_id = #{orderItemId} ORDER BY st.id ASC</script>")
    List<StudentTextbookVO> selectVoByOrderItemId(@Param("orderItemId") Long orderItemId);

    @Select("""
            <script>
            """ + VO_COLUMNS + VO_FROM + """
            WHERE oi.batch_id = #{batchId}
            <if test="payStatus != null"> AND st.pay_status = #{payStatus}</if>
            <if test="receiveStatus != null"> AND st.receive_status = #{receiveStatus}</if>
            <if test="bookType != null"> AND st.book_type = #{bookType}</if>
            ORDER BY st.id ASC
            </script>
            """)
    List<StudentTextbookVO> selectVoByBatchId(@Param("batchId") Long batchId,
                                              @Param("payStatus") Integer payStatus,
                                              @Param("receiveStatus") Integer receiveStatus,
                                              @Param("bookType") Integer bookType);

    @Select("SELECT * FROM student_textbook WHERE order_item_id = #{orderItemId} AND student_id = #{studentId}")
    StudentTextbook selectByItemAndStudent(@Param("orderItemId") Long orderItemId,
                                           @Param("studentId") Long studentId);

    @Select("SELECT COUNT(*) FROM student_textbook WHERE order_item_id = #{orderItemId} AND book_type = #{bookType}")
    long countByItemAndBookType(@Param("orderItemId") Long orderItemId,
                                @Param("bookType") Integer bookType);

    @Select("SELECT COUNT(*) FROM student_textbook WHERE order_item_id = #{orderItemId}")
    long countByOrderItemId(@Param("orderItemId") Long orderItemId);

    @Insert("""
            INSERT INTO student_textbook (order_item_id, student_id, book_type, pay_status, pay_amount, receive_status)
            VALUES (#{orderItemId}, #{studentId}, #{bookType}, 0, 0, 0)
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(StudentTextbook record);

    @Update("""
            UPDATE student_textbook
            SET book_type = #{bookType}
            WHERE id = #{id} AND pay_status = 0 AND receive_status = 0
            """)
    int updateBookType(@Param("id") Long id, @Param("bookType") Integer bookType);

    @Update("""
            UPDATE student_textbook
            SET pay_status = 1, pay_amount = #{payAmount}, pay_time = #{payTime}
            WHERE id = #{id} AND pay_status = 0
            """)
    int pay(@Param("id") Long id,
            @Param("payAmount") BigDecimal payAmount,
            @Param("payTime") LocalDateTime payTime);

    @Update("""
            UPDATE student_textbook
            SET receive_status = 1, receive_time = #{receiveTime}
            WHERE id = #{id} AND pay_status = 1 AND receive_status = 0
            """)
    int deliver(@Param("id") Long id, @Param("receiveTime") LocalDateTime receiveTime);

    @Delete("DELETE FROM student_textbook WHERE id = #{id} AND pay_status = 0 AND receive_status = 0")
    int deleteUnpaid(@Param("id") Long id);
}
