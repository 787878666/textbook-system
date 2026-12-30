package com.example.textbook.service;

import com.example.textbook.auth.UserContext;
import com.example.textbook.common.BizException;
import com.example.textbook.dto.MarketRequests.Listing;
import com.example.textbook.dto.MarketRequests.Resolution;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.READ_COMMITTED)
public class MarketService {
    private final JdbcTemplate db;
    private final MarketShelfService shelf;

    private static final Pattern PRIVATE = Pattern.compile(
            "(?i)宿舍|寝室|公寓|学号|微信|电话|手机号|联系方式|QQ号|@|\\d{7,}|[0-9]{3,4}室");

    static void checkPublic(String... fields) {
        for (String field : fields) {
            if (field != null && PRIVATE.matcher(field.replaceAll("[\\s\\p{Z}.-]", "")).find()) {
                throw new BizException("公开信息请勿填写学号、联系方式或住宿地址");
            }
        }
    }

    private long student() {
        if (!"STUDENT".equals(UserContext.getRole())) throw new BizException(403, "仅学生可访问书市");
        return UserContext.getUserId();
    }

    private long admin() {
        if (!"ADMIN".equals(UserContext.getRole())) throw new BizException(403, "仅教务可处理举报");
        return UserContext.getUserId();
    }

    // 所有新增操作都在同一事务连接内读取本次生成的编号。
    private long insert(String sql, Object... args) {
        db.update(sql, args);
        return db.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    private Map<String,Object> one(String sql, Object... args) {
        return db.queryForList(sql, args).stream().findFirst()
                .orElseThrow(() -> new BizException(404, "记录不存在或不可见"));
    }

    private static long number(Map<String,Object> row, String field) {
        return ((Number) row.get(field)).longValue();
    }

    public long publish(Listing form) {
        student();
        checkPublic(form.notes(), form.campus());
        String photo = MarketPhoto.normalize(form.photo());
        shelf.lockForListing(form.copyId());
        return insert("""
                INSERT INTO market_listing(copy_id,price,quality,notes,campus,area,slot,meeting,photo,alias_name)
                VALUES(?,?,?,?,?,?,?,?,?,?)
                """, form.copyId(), form.price(), form.quality(), form.notes().trim(), form.campus().trim(),
                form.area(), form.slot(), form.meeting().trim(), photo, "书友" + UUID.randomUUID().toString().substring(0,6));
    }

    // 公开投影不包含账号、实物来源或面交细节。图片只随详情返回。
    private static final String PUBLIC = """
            SELECT l.id,c.isbn,c.title,c.edition,c.publisher,c.course,l.price,l.quality,l.notes,
                   l.campus,l.area,l.slot,l.alias_name AS aliasName,
                   IF(c.owner_id=?,1,0) AS mine, IF(l.photo IS NULL,0,1) AS hasPhoto
            """;
    private static final String ON_SALE = """
             FROM market_listing l JOIN market_copy c ON c.id=l.copy_id
             LEFT JOIN market_report r ON r.pending_listing=l.id
             WHERE l.status='OPEN' AND r.id IS NULL
            """;

    public List<Map<String,Object>> listings() {
        return db.queryForList(PUBLIC + ON_SALE + " ORDER BY l.id DESC", student());
    }

    public Map<String,Object> detail(long id) {
        return one(PUBLIC + ",l.photo " + ON_SALE + " AND l.id=?", student(), id);
    }

    private static final String TRADES = """
            SELECT t.id,l.id AS listingId,c.title,c.isbn,c.edition,t.price,l.campus,l.area,l.slot,
                   l.meeting,t.status,t.expires_at AS expiresAt,t.delivered_at AS deliveredAt,
                   t.completed_at AS completedAt,IF(c.owner_id=?,1,0) AS selling,IF(r.id IS NULL,0,1) AS frozen
            FROM market_trade t JOIN market_listing l ON l.id=t.listing_id JOIN market_copy c ON c.id=l.copy_id
            LEFT JOIN market_report r ON r.pending_listing=l.id AND r.trade_id=t.id
            WHERE (t.buyer_id=? OR c.owner_id=?)
            """;

    public List<Map<String,Object>> trades() {
        long me = student();
        return db.queryForList(TRADES + " ORDER BY t.id DESC", me, me, me);
    }

    public Map<String,Object> trade(long id) {
        long me = student();
        return one(TRADES + " AND t.id=?", me, me, me, id);
    }

    // 商品是并发操作的第一把锁。拿锁后再查当前预约，旧单不可改变新预约。
    private record Item(long id, long seller, String status, boolean frozen) {
        void available() {
            if (frozen) throw new BizException("正在等待教务处理");
        }

        void require(String expected) {
            available();
            if (!expected.equals(status)) throw new BizException("商品状态已变化，请刷新");
        }
    }

    private Item lock(long id) {
        var row = one("SELECT copy_id,status FROM market_listing WHERE id=? FOR UPDATE", id);
        long seller = db.queryForObject("SELECT owner_id FROM market_copy WHERE id=?", Long.class, row.get("copy_id"));
        boolean frozen = db.queryForObject("SELECT COUNT(*) FROM market_report WHERE pending_listing=?", Integer.class, id) > 0;
        String status = (String) row.get("status");
        if (!frozen && "RESERVED".equals(status) && db.update("""
                UPDATE market_trade SET status='EXPIRED'
                WHERE active_listing=? AND status='RESERVED' AND expires_at<=NOW()
                """, id) == 1) {
            updateListing(id, status, "OPEN");
            status = "OPEN";
        }
        return new Item(id, seller, status, frozen);
    }

    private void updateListing(long id, String from, String to) {
        if (db.update("UPDATE market_listing SET status=? WHERE id=? AND status=?", to, id, from) != 1)
            throw new BizException("商品状态已变化，请刷新");
    }

    @Scheduled(fixedDelay = 60000, initialDelay = 60000)
    public void expire() {
        var ids = db.queryForList("""
                SELECT t.listing_id FROM market_trade t LEFT JOIN market_report r ON r.pending_listing=t.listing_id
                WHERE t.status='RESERVED' AND t.expires_at<=NOW() AND r.id IS NULL ORDER BY t.listing_id
                """, Long.class);
        for (long id : ids) lock(id);
    }

    public void remove(long id) {
        Item item = lock(id);
        if (item.seller != student()) throw new BizException(403, "仅卖家可以下架");
        item.require("OPEN");
        updateListing(id, "OPEN", "REMOVED");
    }

    public long reserve(long id) {
        Item item = lock(id);
        long buyer = student();
        if (item.seller == buyer) throw new BizException("不能预约自己发布的教材");
        item.require("OPEN");
        updateListing(id, "OPEN", "RESERVED");
        return insert("""
                INSERT INTO market_trade(listing_id,buyer_id,price,expires_at)
                SELECT id,?,price,DATE_ADD(NOW(), INTERVAL 24 HOUR) FROM market_listing WHERE id=?
                """, buyer, id);
    }

    private Item lockTrade(long id) {
        long me = student();
        long listing = number(one("""
                SELECT t.listing_id FROM market_trade t JOIN market_listing l ON t.listing_id=l.id
                JOIN market_copy c ON l.copy_id=c.id WHERE t.id=? AND (t.buyer_id=? OR c.owner_id=?)
                """, id, me, me), "listing_id");
        Item item = lock(listing);
        item.available();
        return item;
    }

    public enum Action { CANCEL, DELIVER, RECEIVE }

    public void transition(long id, Action action) {
        Item item = lockTrade(id);
        boolean selling = item.seller == student();
        String current = db.queryForObject("SELECT status FROM market_trade WHERE id=?", String.class, id);
        switch (action) {
            case DELIVER -> {
                if (!selling) throw new BizException(403, "仅卖家能确认交付");
                if ("DELIVERED".equals(current) || "SOLD".equals(current)) return;
                item.require("RESERVED");
                changed(db.update("""
                        UPDATE market_trade SET status='DELIVERED',delivered_at=NOW()
                        WHERE id=? AND status='RESERVED' AND expires_at>NOW()
                        """, id));
                updateListing(item.id, "RESERVED", "DELIVERED");
            }
            case RECEIVE -> {
                if (selling) throw new BizException(403, "仅买家能确认收到");
                if ("SOLD".equals(current)) return;
                item.require("DELIVERED");
                changed(db.update("""
                        UPDATE market_trade SET status='SOLD',completed_at=NOW()
                        WHERE id=? AND status='DELIVERED'
                        """, id));
                updateListing(item.id, "DELIVERED", "SOLD");
            }
            case CANCEL -> {
                item.require("RESERVED");
                changed(db.update("UPDATE market_trade SET status='CANCELLED' WHERE id=? AND status='RESERVED'", id));
                updateListing(item.id, "RESERVED", "OPEN");
            }
        }
    }

    private void changed(int count) {
        if (count != 1) throw new BizException("交易已变化，请刷新后重试");
    }

    public long report(long listingId, String reason) {
        Item item = lock(listingId);
        item.require("OPEN");
        if (item.seller == student()) throw new BizException("本人发布的商品可以直接下架");
        return insert("INSERT INTO market_report(listing_id,reporter_id,reason) VALUES(?,?,?)",
                listingId, student(), reason);
    }

    public long dispute(long tradeId, String reason) {
        Item item = lockTrade(tradeId);
        if (!List.of("RESERVED", "DELIVERED").contains(item.status)
                || db.queryForObject("SELECT COUNT(*) FROM market_trade WHERE id=? AND active_listing=?",
                    Integer.class, tradeId, item.id) != 1) {
            throw new BizException("仅当前进行中的交易可以发起争议");
        }
        return insert("INSERT INTO market_report(listing_id,trade_id,reporter_id,reason) VALUES(?,?,?,?)",
                item.id, tradeId, student(), reason);
    }

    private static final String REPORT_FIELDS = """
            SELECT r.id,r.listing_id AS listingId,r.trade_id AS tradeId,c.title,r.decision,r.result,
                   r.created_at AS createdAt,l.notes
            """;
    private static final String REPORT_FROM = """
             FROM market_report r JOIN market_listing l ON r.listing_id=l.id JOIN market_copy c ON c.id=l.copy_id
             LEFT JOIN market_trade t ON r.trade_id=t.id
            """;

    public List<Map<String,Object>> myReports() {
        long me = student();
        return db.queryForList(REPORT_FIELDS + ",IF(r.reporter_id=?,r.reason,NULL) AS reason " + REPORT_FROM
                + " WHERE r.reporter_id=? OR c.owner_id=? OR t.buyer_id=? ORDER BY r.id DESC", me, me, me, me);
    }

    public List<Map<String,Object>> pending() {
        admin();
        return db.queryForList(REPORT_FIELDS + ",r.reason,l.photo,t.status AS tradeStatus " + REPORT_FROM
                + " WHERE r.decision IS NULL ORDER BY r.id");
    }

    public void resolve(long id, Resolution form) {
        long handler = admin();
        var report = one("SELECT listing_id,trade_id FROM market_report WHERE id=?", id);
        Item item = lock(number(report, "listing_id"));
        changed(db.update("""
                UPDATE market_report SET decision=?,result=?,handler_id=?,resolved_at=NOW()
                WHERE id=? AND decision IS NULL
                """, form.decision(), form.result(), handler, id));
        if ("REMOVE".equals(form.decision())) {
            if (report.get("trade_id") != null) {
                changed(db.update("""
                        UPDATE market_trade SET status='CANCELLED' WHERE id=? AND status IN ('RESERVED','DELIVERED')
                        """, report.get("trade_id")));
            }
            updateListing(item.id, item.status, "REMOVED");
        } else if ("RESERVED".equals(item.status)) {
            // 处理期间不消耗预约时间，解冻后补回冻结时长。
            changed(db.update("""
                    UPDATE market_trade t JOIN market_report r ON t.id=r.trade_id
                    SET t.expires_at=TIMESTAMPADD(SECOND,TIMESTAMPDIFF(SECOND,r.created_at,NOW()),t.expires_at)
                    WHERE r.id=? AND t.status='RESERVED'
                    """, id));
        }
    }
}
