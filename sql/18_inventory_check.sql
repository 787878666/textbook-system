-- D 模块验收。先选中要核对的数据库，再执行。全部为只读查询。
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

-- 5. 有采购需求且已到货的征订明细只能有一条采购流水，预占和发放不能计入。正常应返回零行。
SELECT i.id, i.status, i.purchase_qty, count(f.id) AS flows, coalesce(sum(f.quantity),0) AS received
FROM order_item i
JOIN textbook_selection s ON s.id=i.selection_id
LEFT JOIN inventory_record f ON f.ref_type='ORDER_ITEM' AND f.ref_id=i.id AND f.change_type=1
GROUP BY i.id, i.status, i.purchase_qty, s.textbook_id
HAVING flows <> IF(i.status IN (2,3) AND i.purchase_qty>0,1,0)
    OR (flows>0 AND (received<>i.purchase_qty OR max(f.textbook_id)<>s.textbook_id));
