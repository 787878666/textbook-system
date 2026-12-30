package com.example.textbook.service;

import com.example.textbook.auth.UserContext;
import com.example.textbook.common.BizException;
import com.example.textbook.dto.MarketRequests;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.READ_COMMITTED)
public class MarketShelfService {
    private final JdbcTemplate db;
    private final RecycleService recycles;

    // 以学生为互斥点，覆盖首次导入、手动添加、发布、旧版按量回收及教务代办。
    private long lockOwner() {
        if (!"STUDENT".equals(UserContext.getRole())) throw new BizException(403, "仅学生可使用书架");
        long id = UserContext.getUserId();
        recycles.lockStudent(id);
        return id;
    }

    // 状态来自实物关联的单据。撤销、退回和下架不需要另外维护同步标记。
    // 未指明册次的旧申请暂时占用同一书目，已绑定到别册的申请不占用本册。
    private static final String SHELF = """
            SELECT c.id,c.source,c.title,c.isbn,c.edition,c.publisher,c.course,c.semester,
                   c.textbook_id AS textbookId,ROUND(t.price * 0.5,2) AS recyclePrice,
                   CASE WHEN r.status IN (0,1,2) THEN r.id
                        WHEN bound.id IS NULL THEN i.order_id END AS recycleOrderId,
                   CASE WHEN l.id IS NOT NULL THEN l.status
                        WHEN r.status IN (1,2) THEN 'RECYCLED'
                        WHEN r.status=0 OR (i.id IS NOT NULL AND bound.id IS NULL) THEN 'RECYCLING'
                        ELSE 'AVAILABLE' END AS status,
                   l.id AS listingId,IF(p.id IS NULL,0,1) AS frozen
              FROM market_copy c
              LEFT JOIN textbook t ON t.id=c.textbook_id
              LEFT JOIN recycle_order r ON r.id=c.recycle_order_id
              LEFT JOIN recycle_order_item i ON i.pending_student_id=c.owner_id AND i.textbook_id=c.textbook_id
              LEFT JOIN market_copy bound ON bound.recycle_order_id=i.order_id
              LEFT JOIN market_listing l ON l.active_copy=c.id
              LEFT JOIN market_report p ON p.pending_listing=l.id
             WHERE c.owner_id=?
            """;

    public List<Map<String,Object>> shelf() {
        long student = lockOwner();
        db.update("""
                INSERT INTO market_copy(owner_id,source,source_id,textbook_id,isbn,title,edition,publisher,course,semester)
                SELECT st.student_id,'ORDER',st.id,t.id,t.isbn,t.title,t.edition,t.publisher,c.course_name,b.semester
                  FROM student_textbook st
                  JOIN order_item oi ON oi.id=st.order_item_id
                  JOIN order_batch b ON b.id=oi.batch_id
                  JOIN textbook_selection ts ON ts.id=oi.selection_id
                  JOIN course c ON c.id=ts.course_id
                  JOIN textbook t ON t.id=ts.textbook_id
                  LEFT JOIN market_copy mc ON mc.source='ORDER' AND mc.source_id=st.id
                 WHERE st.student_id=? AND st.receive_status=1 AND st.pay_status=1
                   AND st.after_sale_status=0 AND mc.id IS NULL
                """, student);
        db.update("""
                INSERT INTO market_copy(owner_id,source,source_id,textbook_id,isbn,title,edition,publisher,course,semester)
                SELECT s.student_id,'SUPPLEMENT',s.id,s.textbook_id,s.isbn,s.title,s.edition,t.publisher,c.course_name,c.semester
                  FROM supplement_order s
                  JOIN course c ON c.id=s.course_id
                  JOIN textbook t ON t.id=s.textbook_id
                  LEFT JOIN market_copy mc ON mc.source='SUPPLEMENT' AND mc.source_id=s.id
                 WHERE s.student_id=? AND s.status='COMPLETED' AND s.pay_status=1 AND mc.id IS NULL
                """, student);
        return db.queryForList(SHELF + " ORDER BY c.semester DESC,c.id DESC", student);
    }

    public long add(MarketRequests.Copy req) {
        long student = lockOwner();
        String isbn = req.isbn().trim().replaceAll("[-\\s]", "").toUpperCase(Locale.ROOT);
        MarketService.checkPublic(req.course());
        int matched = db.update("""
                INSERT INTO market_copy(owner_id,source,textbook_id,isbn,title,edition,publisher,course)
                SELECT ?,'MANUAL',id,isbn,title,edition,publisher,? FROM textbook
                 WHERE REPLACE(REPLACE(isbn,'-',''),' ','')=?
                 ORDER BY (isbn=?) DESC,id LIMIT 1
                """, student, req.course(), isbn, req.isbn().trim());
        if (matched == 0) {
            if (!isbn.matches("97[89][0-9]{10}|[0-9]{9}[0-9X]"))
                throw new BizException("请填写 10 位或 13 位 ISBN");
            if (req.title() == null || req.title().isBlank()) throw new BizException("未匹配到学校书目，请填写书名");
            MarketService.checkPublic(req.title(), req.publisher(), req.edition());
            db.update("""
                    INSERT INTO market_copy(owner_id,source,isbn,title,edition,publisher,course)
                    VALUES(?,'MANUAL',?,?,?,?,?)
                    """, student, isbn, req.title().trim(), req.edition(), req.publisher(), req.course());
        }
        return db.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    private Map<String,Object> lockAvailable(long copyId) {
        long student = lockOwner();
        var ids = db.queryForList("SELECT id FROM market_copy WHERE id=? AND owner_id=? FOR UPDATE",
                Long.class, copyId, student);
        if (ids.isEmpty()) throw new BizException(404, "书架中没有这本教材");
        var row = db.queryForMap(SHELF + " AND c.id=?", student, copyId);
        if (!"AVAILABLE".equals(row.get("status"))) throw new BizException("这册教材已申请回收或转卖，请刷新书架");
        return row;
    }

    public void lockForListing(long copyId) {
        lockAvailable(copyId);
    }

    public long recycle(long copyId) {
        var row = lockAvailable(copyId);
        Number bookId = (Number) row.get("textbookId");
        if (bookId == null) throw new BizException("学校暂无此书目，不能申请校方回收");
        long order = recycles.createForCopy(bookId.longValue());
        if (db.update("UPDATE market_copy SET recycle_order_id=? WHERE id=?", order, copyId) != 1)
            throw new BizException("绑定回收单失败，请重试");
        return order;
    }
}
