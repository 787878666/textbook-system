-- D/C 联合验收。先选中要核对的数据库，再执行。全部为只读查询。
-- 1. 每种教材的在库、预占和可用量。B 脚本写入过期初库存，不能只靠流水求当前库存。
SELECT isbn, title, new_stock, new_locked_stock, new_stock-new_locked_stock AS new_available,
       used_stock, used_locked_stock, used_stock-used_locked_stock AS used_available,
       CASE WHEN new_locked_stock BETWEEN 0 AND new_stock
                 AND used_locked_stock BETWEEN 0 AND used_stock THEN 'OK' ELSE 'CHECK' END AS stock_check
FROM textbook ORDER BY id;

-- 2. 按回收单看申请数量、合格数、应付金额和模拟付款记录。待验收和已撤销没有验收结果。
SELECT o.order_no, u.username, o.status, sum(i.quantity) AS submitted,
       sum(coalesce(r.accepted,0)) AS accepted, o.estimated_amount, o.actual_amount,
       sum(coalesce(r.accepted,0)*i.recycle_price) AS calculated_amount, o.pay_method, o.pay_time
FROM recycle_order o
JOIN sys_user u ON u.id=o.student_id
JOIN recycle_order_item i ON i.order_id=o.id
LEFT JOIN (
    SELECT recycle_item_id, sum(quantity) AS accepted
    FROM used_book_recycle WHERE check_result=1 GROUP BY recycle_item_id
) r ON r.recycle_item_id=i.id
GROUP BY o.id, u.username ORDER BY o.id DESC;

-- 3. 每种书的各验收结果之和须等于原申请数量。正常应返回零行。
SELECT o.order_no, i.isbn, i.quantity, coalesce(sum(r.quantity),0) AS inspected
FROM recycle_order_item i
JOIN recycle_order o ON o.id=i.order_id
LEFT JOIN used_book_recycle r ON r.recycle_item_id=i.id
GROUP BY o.order_no, o.status, i.id, i.isbn, i.quantity
HAVING inspected <> IF(o.status IN (1,2,3), i.quantity, 0);

-- 4. 仅合格结果对应一条回收入库流水。正常应返回零行。
SELECT r.id AS result_id, r.check_result, r.quantity, count(f.id) AS flows
FROM used_book_recycle r
LEFT JOIN inventory_record f ON f.ref_type='RECYCLE' AND f.ref_id=r.id AND f.change_type=8
WHERE r.recycle_item_id IS NOT NULL
GROUP BY r.id, r.check_result, r.quantity, r.textbook_id, r.handler_id
HAVING flows <> IF(r.check_result=1,1,0)
    OR (r.check_result=1 AND (sum(f.quantity) <> r.quantity OR max(f.textbook_id) <> r.textbook_id
        OR max(f.operator_id) <> r.handler_id));

-- 5. 旧整笔流程：有采购需求且已到货的征订明细只能有一条采购流水。新流程由后面的收货单检查核对。
SELECT i.id, i.status, i.purchase_qty, count(f.id) AS flows, coalesce(sum(f.quantity),0) AS received
FROM order_item i
JOIN order_batch b ON b.id=i.batch_id AND b.flow_mode=0
JOIN textbook_selection s ON s.id=i.selection_id
LEFT JOIN inventory_record f ON f.ref_type='ORDER_ITEM' AND f.ref_id=i.id AND f.change_type=1
GROUP BY i.id, i.status, i.purchase_qty, s.textbook_id
HAVING flows <> IF(i.status IN (2,3) AND i.purchase_qty>0,1,0)
    OR (flows>0 AND (received<>i.purchase_qty OR max(f.textbook_id)<>s.textbook_id));

-- 6. 每条明细的新旧发放流水笔数和数量必须与已领记录逐书种一致，且不超过本明细可发额度。正常应返回零行。
SELECT id, batch_id, textbook_id, use_old_qty, use_stock_qty, purchase_qty, item_status,
       received_new, new_flows, new_issued, received_old, old_flows, old_issued
FROM (
    SELECT i.id, i.batch_id, s.textbook_id, i.use_old_qty, i.use_stock_qty, i.purchase_qty,
           i.status AS item_status, b.flow_mode AS flow_mode,
           (SELECT COUNT(*) FROM student_textbook st
             WHERE st.order_item_id=i.id AND st.receive_status=1 AND st.book_type=1) AS received_new,
           (SELECT COUNT(*) FROM inventory_record f
             WHERE f.ref_type='ORDER_ITEM' AND f.ref_id=i.id AND f.change_type=2) AS new_flows,
           (SELECT COALESCE(-SUM(f.quantity),0) FROM inventory_record f
             WHERE f.ref_type='ORDER_ITEM' AND f.ref_id=i.id AND f.change_type=2) AS new_issued,
           (SELECT COUNT(*) FROM student_textbook st
             WHERE st.order_item_id=i.id AND st.receive_status=1 AND st.book_type=2) AS received_old,
           (SELECT COUNT(*) FROM inventory_record f
             WHERE f.ref_type='ORDER_ITEM' AND f.ref_id=i.id AND f.change_type=12) AS old_flows,
           (SELECT COALESCE(-SUM(f.quantity),0) FROM inventory_record f
             WHERE f.ref_type='ORDER_ITEM' AND f.ref_id=i.id AND f.change_type=12) AS old_issued,
           (SELECT COUNT(*) FROM student_textbook st
             WHERE st.order_item_id=i.id AND st.pay_status=1 AND st.book_type=1 AND st.after_sale_status=0) AS paid_new,
           (SELECT COUNT(*) FROM student_textbook st
             WHERE st.order_item_id=i.id AND st.pay_status=1 AND st.book_type=2 AND st.after_sale_status=0) AS paid_old
    FROM order_item i JOIN order_batch b ON b.id=i.batch_id JOIN textbook_selection s ON s.id=i.selection_id
) issued
WHERE received_new<>new_flows OR received_new<>new_issued
   OR received_old<>old_flows OR received_old<>old_issued
   OR received_new > IF(flow_mode=1, paid_new, use_stock_qty + IF(item_status>=2, purchase_qty, 0))
   OR received_old > IF(flow_mode=1, paid_old, use_old_qty);

-- A. 新流程：结算快照只能依据已付份额，分配数与预测分离且数值边界合法。正常应返回零行。
SELECT ds.id, ds.batch_id, ds.order_item_id, ds.forecast_qty, ds.paid_new_qty, ds.paid_old_qty,
       ds.stock_new_alloc, ds.purchase_new_qty, ds.cancelled_purchase_qty
FROM demand_settlement ds
WHERE ds.stock_new_alloc + ds.purchase_new_qty <> ds.paid_new_qty
   OR ds.stock_new_alloc < 0 OR ds.purchase_new_qty < 0
   OR ds.cancelled_purchase_qty < 0 OR ds.cancelled_purchase_qty > ds.purchase_new_qty
   OR ds.stock_old_alloc <> ds.paid_old_qty OR ds.old_shortage_qty <> 0;

-- B. 新流程：每条合格收货明细恰有一笔采购入库流水，业务幂等键可回溯，数量等于合格数。
--    全拒收行不生成入库流水。正常应返回零行。
SELECT rl.id AS receipt_line_id, rl.purchase_order_line_id, rl.qualified_qty, count(f.id) AS flows,
       coalesce(sum(f.quantity),0) AS posted
FROM receipt_line rl
LEFT JOIN inventory_record f ON f.biz_key=CONCAT('RECEIPT_LINE:',rl.id) AND f.change_type=1
GROUP BY rl.id, rl.purchase_order_line_id, rl.qualified_qty
HAVING flows <> IF(rl.qualified_qty>0,1,0)
    OR (rl.qualified_qty>0 AND posted<>rl.qualified_qty)
    OR (rl.qualified_qty=0 AND posted<>0);

-- C. 新流程：采购行数量/验收数/取消数必须等于各来源分配之和，来源不超收、不超取消。正常应返回零行。
SELECT pol.id, pol.quantity, pol.qualified_qty, pol.cancelled_qty,
       coalesce(sum(ps.quantity),0) AS source_qty,
       coalesce(sum(ps.received_qty),0) AS source_received,
       coalesce(sum(ps.cancelled_qty),0) AS source_cancelled
FROM purchase_order_line pol
LEFT JOIN purchase_source ps ON ps.purchase_order_line_id=pol.id
GROUP BY pol.id, pol.quantity, pol.qualified_qty, pol.cancelled_qty
HAVING source_qty<>pol.quantity OR source_received<>pol.qualified_qty
    OR source_cancelled<>pol.cancelled_qty
    OR pol.qualified_qty+pol.cancelled_qty>pol.quantity
    OR MAX(IF(ps.received_qty+ps.cancelled_qty>ps.quantity,1,0))=1;

-- D. 新流程：正式预占不得多于已付记录，短时预占不得多于未付记录；归属总量不得超过对应人数。正常应返回零行。
SELECT rs.order_item_id,
       SUM(IF(rs.status='OFFICIAL',rs.quantity,0)) AS official_qty,
       SUM(IF(rs.status='HELD',rs.quantity,0)) AS held_qty,
       (SELECT COUNT(*) FROM student_textbook st WHERE st.order_item_id=rs.order_item_id AND st.book_type=rs.book_type AND st.pay_status=1) AS paid_rows,
       (SELECT COUNT(*) FROM student_textbook st WHERE st.order_item_id=rs.order_item_id AND st.book_type=rs.book_type AND st.pay_status=0) AS unpaid_rows
FROM stock_reservation rs
JOIN order_batch b ON b.id=rs.batch_id AND b.flow_mode=1
WHERE rs.supplement_order_id IS NULL AND rs.status IN ('HELD','OFFICIAL') AND rs.quantity>0
GROUP BY rs.order_item_id, rs.book_type
HAVING official_qty > paid_rows OR held_qty > unpaid_rows;

-- E. 新流程：已完成批次不能遗留有效预占、未领已付款或未闭环问题。正常应返回零行。
SELECT b.id AS batch_id, b.batch_no,
       (SELECT COUNT(*) FROM stock_reservation rs WHERE rs.batch_id=b.id AND rs.supplement_order_id IS NULL AND rs.status IN ('HELD','OFFICIAL') AND rs.quantity>0) AS active_reservations,
       (SELECT COUNT(*) FROM student_textbook st JOIN order_item oi ON oi.id=st.order_item_id
         WHERE oi.batch_id=b.id AND st.pay_status=1 AND st.receive_status=0 AND COALESCE(st.after_sale_status,0)<>2) AS paid_unreceived,
       (SELECT COUNT(*) FROM service_case sc WHERE sc.batch_id=b.id AND sc.status IN ('SUBMITTED','ACCEPTED','NEED_INFO','RESOLVED')) AS open_cases
FROM order_batch b
WHERE b.flow_mode=1 AND b.status=3
HAVING active_reservations>0 OR paid_unreceived>0 OR open_cases>0;

-- F. 新流程：独立增补不得改写原采购行；增补采购来源应唯一对应 supplement_order。正常应返回零行。
SELECT ps.id, ps.source_code, ps.settlement_id, ps.supplement_order_id
FROM purchase_source ps
WHERE (ps.settlement_id IS NOT NULL AND ps.supplement_order_id IS NOT NULL)
   OR (ps.settlement_id IS NULL AND ps.supplement_order_id IS NULL)
   OR (ps.settlement_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM demand_settlement ds WHERE ds.id=ps.settlement_id))
   OR (ps.supplement_order_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM supplement_order so WHERE so.id=ps.supplement_order_id));

-- 7. 教材表的新旧锁定合计必须等于存量旧流程未消耗预占 + 全部第二阶段有效归属预占；完成批次不保留锁定。
--    正常应返回零行。第二阶段预占按明细/增补归属，不再凭总量释放他班库存。
SELECT t.id, t.isbn, t.new_locked_stock, t.used_locked_stock,
       COALESCE(SUM(r.remain_new),0) AS expected_new_locked,
       COALESCE(SUM(r.remain_old),0) AS expected_old_locked
FROM textbook t
LEFT JOIN (
    SELECT s.textbook_id,
           GREATEST(i.use_stock_qty - SUM(IF(st.book_type=1, 1, 0)), 0) AS remain_new,
           GREATEST(i.use_old_qty - SUM(IF(st.book_type=2, 1, 0)), 0) AS remain_old
    FROM order_item i
    JOIN order_batch b ON b.id=i.batch_id AND b.flow_mode=0 AND b.status IN (1,2)
    JOIN textbook_selection s ON s.id=i.selection_id
    LEFT JOIN student_textbook st ON st.order_item_id=i.id AND st.receive_status=1
    GROUP BY s.textbook_id, i.id, i.use_stock_qty, i.use_old_qty
    UNION ALL
    SELECT rs.textbook_id,
           COALESCE(SUM(IF(rs.book_type=1 AND rs.status IN ('HELD','OFFICIAL'), rs.quantity, 0)),0) AS remain_new,
           COALESCE(SUM(IF(rs.book_type=2 AND rs.status IN ('HELD','OFFICIAL'), rs.quantity, 0)),0) AS remain_old
    FROM stock_reservation rs
    WHERE rs.status IN ('HELD','OFFICIAL')
    GROUP BY rs.textbook_id
) r ON r.textbook_id=t.id
GROUP BY t.id, t.isbn, t.new_locked_stock, t.used_locked_stock
HAVING t.new_locked_stock<>expected_new_locked OR t.used_locked_stock<>expected_old_locked;
