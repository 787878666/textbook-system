package com.example.textbook.mapper;

import com.example.textbook.entity.TextbookFeedback;
import com.example.textbook.vo.TeacherFulfillmentVO;
import com.example.textbook.vo.TeacherHistoryVO;
import com.example.textbook.vo.TextbookFeedbackVO;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

public interface TeacherPortalMapper {

    @Select("""
            SELECT s.id AS selection_id, c.course_code, c.course_name,
                   cl.class_name, cl.class_no, s.semester, t.isbn, t.title AS textbook_title,
                   t.publisher, t.edition,
                   b.id AS batch_id, b.batch_no, b.batch_name, b.status AS batch_status,
                   CASE b.status
                       WHEN 0 THEN '草稿'
                       WHEN 1 THEN '征订中'
                       WHEN 2 THEN '已截止'
                       WHEN 3 THEN '已完成'
                       ELSE '未生成批次'
                   END AS batch_status_name,
                   b.deadline,
                   oi.id AS order_item_id,
                   COALESCE(oi.quantity, 0) AS quantity,
                   COALESCE(oi.use_old_qty, 0) AS use_old_qty,
                   COALESCE(oi.use_stock_qty, 0) AS use_stock_qty,
                   COALESCE(oi.purchase_qty, 0) AS purchase_qty,
                   CASE WHEN b.flow_mode=1 THEN
                       GREATEST(ds.purchase_new_qty - ds.cancelled_purchase_qty -
                           COALESCE((SELECT SUM(ps.received_qty) FROM purchase_source ps
                                     WHERE ps.settlement_id=ds.id),0),0)
                       WHEN oi.status < 2 THEN oi.purchase_qty ELSE 0 END AS shortage_qty,
                   COALESCE(oi.status, 0) AS item_status,
                   CASE oi.status
                       WHEN 0 THEN '待确认'
                       WHEN 1 THEN '已确认'
                       WHEN 2 THEN '已入库'
                       WHEN 3 THEN '已发放'
                       ELSE '未生成明细'
                   END AS item_status_name,
                   COALESCE(stats.choice_count, 0) AS choice_count,
                   COALESCE(stats.paid_total, 0) AS paid_total,
                   COALESCE(stats.paid_new_count, 0) AS paid_new_count,
                   COALESCE(stats.paid_old_count, 0) AS paid_old_count,
                   COALESCE(stats.received_total, 0) AS received_total
            FROM textbook_selection s
            JOIN course c ON c.id = s.course_id
            JOIN sys_class cl ON cl.id = s.class_id
            JOIN textbook t ON t.id = s.textbook_id
            LEFT JOIN order_item oi ON oi.selection_id = s.id
            LEFT JOIN order_batch b ON b.id = oi.batch_id
            LEFT JOIN demand_settlement ds ON ds.order_item_id = oi.id
            LEFT JOIN (
                SELECT order_item_id,
                       COUNT(*) AS choice_count,
                       SUM(CASE WHEN pay_status = 1 THEN 1 ELSE 0 END) AS paid_total,
                       SUM(CASE WHEN pay_status = 1 AND book_type = 1 THEN 1 ELSE 0 END) AS paid_new_count,
                       SUM(CASE WHEN pay_status = 1 AND book_type = 2 THEN 1 ELSE 0 END) AS paid_old_count,
                       SUM(CASE WHEN receive_status = 1 THEN 1 ELSE 0 END) AS received_total
                FROM student_textbook
                GROUP BY order_item_id
            ) stats ON stats.order_item_id = oi.id
            WHERE s.teacher_id = #{teacherId} AND s.status = 1
            ORDER BY COALESCE(b.id, 0) DESC, s.id DESC
            """)
    List<TeacherFulfillmentVO> selectFulfillment(@Param("teacherId") Long teacherId);

    @Select("""
            <script>
            SELECT COUNT(*)
            FROM selection_review sr
            JOIN textbook_selection s ON s.id = sr.selection_id
            JOIN course c ON c.id = s.course_id
            JOIN textbook t ON t.id = s.textbook_id
            JOIN sys_class cl ON cl.id = s.class_id
            WHERE s.teacher_id = #{teacherId}
            <if test="result != null"> AND sr.result = #{result}</if>
            <if test="keyword != null and keyword != ''">
                AND (c.course_code LIKE CONCAT('%', #{keyword}, '%')
                     OR c.course_name LIKE CONCAT('%', #{keyword}, '%')
                     OR t.title LIKE CONCAT('%', #{keyword}, '%')
                     OR cl.class_name LIKE CONCAT('%', #{keyword}, '%')
                     OR sr.comment LIKE CONCAT('%', #{keyword}, '%'))
            </if>
            </script>
            """)
    long countHistory(@Param("teacherId") Long teacherId,
                      @Param("result") Integer result,
                      @Param("keyword") String keyword);

    @Select("""
            <script>
            SELECT sr.id, sr.selection_id, c.course_code, c.course_name,
                   t.title AS textbook_title, cl.class_name, cl.class_no, s.semester,
                   sr.result,
                   CASE sr.result WHEN 1 THEN '通过' WHEN 2 THEN '驳回' ELSE '未知' END AS result_name,
                   sr.comment, sr.review_time, u.real_name AS reviewer_name,
                   s.status AS current_selection_status,
                   CASE s.status
                       WHEN 0 THEN '待审核'
                       WHEN 1 THEN '已通过'
                       WHEN 2 THEN '已驳回'
                       WHEN 3 THEN '已撤回'
                       ELSE '未知'
                   END AS current_status_name
            FROM selection_review sr
            JOIN textbook_selection s ON s.id = sr.selection_id
            JOIN course c ON c.id = s.course_id
            JOIN textbook t ON t.id = s.textbook_id
            JOIN sys_class cl ON cl.id = s.class_id
            LEFT JOIN sys_user u ON u.id = sr.reviewer_id
            WHERE s.teacher_id = #{teacherId}
            <if test="result != null"> AND sr.result = #{result}</if>
            <if test="keyword != null and keyword != ''">
                AND (c.course_code LIKE CONCAT('%', #{keyword}, '%')
                     OR c.course_name LIKE CONCAT('%', #{keyword}, '%')
                     OR t.title LIKE CONCAT('%', #{keyword}, '%')
                     OR cl.class_name LIKE CONCAT('%', #{keyword}, '%')
                     OR sr.comment LIKE CONCAT('%', #{keyword}, '%'))
            </if>
            ORDER BY sr.review_time DESC, sr.id DESC
            LIMIT #{offset}, #{size}
            </script>
            """)
    List<TeacherHistoryVO> selectHistory(@Param("teacherId") Long teacherId,
                                         @Param("result") Integer result,
                                         @Param("keyword") String keyword,
                                         @Param("offset") int offset,
                                         @Param("size") int size);

    @Insert("""
            INSERT INTO textbook_feedback (teacher_id, textbook_id, feedback_type, content, status)
            VALUES (#{teacherId}, #{textbookId}, #{feedbackType}, #{content}, 0)
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertFeedback(TextbookFeedback feedback);

    @Select("SELECT COUNT(*) FROM textbook_feedback WHERE teacher_id = #{teacherId}")
    long countFeedback(@Param("teacherId") Long teacherId);

    @Select("""
            SELECT f.id, f.textbook_id, t.isbn, t.title AS textbook_title, t.publisher,
                   f.feedback_type,
                   CASE f.feedback_type
                       WHEN 1 THEN '教材内容'
                       WHEN 2 THEN '版次印刷'
                       WHEN 3 THEN '使用建议'
                       ELSE '其他'
                   END AS feedback_type_name,
                   f.content, f.status,
                   CASE f.status WHEN 0 THEN '待处理' WHEN 1 THEN '已处理' ELSE '未知' END AS status_name,
                   f.reply, f.create_time
            FROM textbook_feedback f
            LEFT JOIN textbook t ON t.id = f.textbook_id
            WHERE f.teacher_id = #{teacherId}
            ORDER BY f.id DESC
            LIMIT #{offset}, #{size}
            """)
    List<TextbookFeedbackVO> selectFeedback(@Param("teacherId") Long teacherId,
                                            @Param("offset") int offset,
                                            @Param("size") int size);
}
