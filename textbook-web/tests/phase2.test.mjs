import test from 'node:test'
import assert from 'node:assert/strict'
import {
  calculateProcurementTotal,
  validateReceiptLines,
  parseCourseImportCsv,
  importRowsPayload,
  buildPendingPayments,
  paymentSelectionTotal,
  paymentConfirmMessage,
  runPaymentQueue,
  summarizePaymentResults,
  recordPaymentFailures,
  selectRetryPayments,
  toggleCheckedPayment,
  teacherProgressMetrics,
  describeCardProgress,
  buildCaseContextOptions,
  canSupplementCase,
  isPendingRequest,
  serverAmount,
  formatDateTime
} from '../src/utils/phase2.js'

test('采购金额按服务端单价与数量用整数分合计，不产生浮点误差', () => {
  const total = calculateProcurementTotal([
    { id: 1, quantity: 3, unitPrice: '19.99' },
    { id: 2, quantity: 2, unitPrice: 0.1 },
    { id: 3, quantity: 1, unitPrice: '0.01' }
  ])
  assert.equal(total.valid, true)
  assert.equal(total.totalCents, 6018n)
  assert.equal(total.totalText, '¥60.18')
  assert.equal(total.rows[0].lineCostText, '¥59.97')
})

test('采购金额缺少或非法单价时返回无效而不是猜测金额', () => {
  const total = calculateProcurementTotal([{ id: 1, quantity: 2, unitPrice: null }])
  assert.equal(total.valid, false)
  assert.equal(total.totalText, '—')
  assert.equal(total.rows[0].valid, false)
})

test('收货行正确计算本次实到、剩余可收与拒收不冲减的后续欠交', () => {
  const result = validateReceiptLines(
    [{ id: 11, quantity: 10, qualifiedQty: 2, cancelledQty: 1, shortageQty: 7 }],
    { 11: { qualifiedQty: 4, damagedQty: 1, wrongEditionQty: 0, otherRejectedQty: 0 } }
  )
  assert.equal(result.valid, true)
  assert.equal(result.rows[0].actualQty, 5)
  assert.equal(result.rows[0].remainingBefore, 7)
  assert.equal(result.rows[0].laterShortage, 3)
  assert.equal(result.totalActual, 5)
  assert.equal(result.totalQualified, 4)
  assert.equal(result.totalDamaged, 1)
})

test('收货数量拒绝负数、小数和本次合格超过剩余可收的输入', () => {
  const negative = validateReceiptLines([{ id: 1, quantity: 5, qualifiedQty: 0, cancelledQty: 0 }], { 1: { qualifiedQty: -1 } })
  assert.equal(negative.valid, false)
  assert.match(negative.errors.join(' '), /非负整数/)
  const decimal = validateReceiptLines([{ id: 1, quantity: 5, qualifiedQty: 0, cancelledQty: 0 }], { 1: { damagedQty: 1.5 } })
  assert.equal(decimal.valid, false)
  const over = validateReceiptLines([{ id: 1, quantity: 5, qualifiedQty: 2, cancelledQty: 0, shortageQty: 3 }], { 1: { qualifiedQty: 4 } })
  assert.equal(over.valid, false)
  assert.match(over.errors.join(' '), /本次合格 4 超过剩余可收 3/)
  const rejectedKeepsOwed = validateReceiptLines([{ id: 1, quantity: 5, qualifiedQty: 2, cancelledQty: 0, shortageQty: 3 }], { 1: { qualifiedQty: 2, wrongEditionQty: 2 } })
  assert.equal(rejectedKeepsOwed.valid, true)
  assert.equal(rejectedKeepsOwed.rows[0].actualQty, 4)
  assert.equal(rejectedKeepsOwed.rows[0].laterShortage, 1)
  const exhausted = validateReceiptLines([{ id: 1, quantity: 5, qualifiedQty: 5, cancelledQty: 0, shortageQty: 0 }], { 1: { damagedQty: 1 } })
  assert.equal(exhausted.valid, false)
  assert.match(exhausted.errors.join(' '), /已无剩余可收/)
  const empty = validateReceiptLines([{ id: 1, quantity: 5, qualifiedQty: 0, cancelledQty: 0 }], {})
  assert.equal(empty.valid, false)
  assert.match(empty.errors.join(' '), /至少填写一行/)
})

test('CSV 导入支持英文逗号、中文逗号、制表符并忽略空行', () => {
  const header = 'courseCode,courseName,teacherUsername,className,semester,credit'
  const english = parseCourseImportCsv(`${header}\nCS01,软件工程,T001,软工1班,2026-2027-1,3\n\nCS02,数据库,T002,软工2班,2026-2027-1,2.5`)
  assert.equal(english.headerOk, true)
  assert.equal(english.rows.length, 2)
  assert.equal(english.validCount, 2)
  assert.equal(english.rows[1].credit, '2.5')
  const chinese = parseCourseImportCsv('courseCode，courseName，teacherUsername，className，semester，credit\nCS03，操作系统，T003，软工1班，2026-2027-1，4')
  assert.equal(chinese.headerOk, true)
  assert.equal(chinese.rows[0].courseCode, 'CS03')
  const tabs = parseCourseImportCsv('courseCode\tcourseName\tteacherUsername\tclassName\tsemester\tcredit\nCS04\t网络\tT004\t网工1班\t2026-2027-1\t3')
  assert.equal(tabs.rows[0].courseName, '网络')
  assert.equal(tabs.validCount, 1)
})

test('CSV 错误行保留行号与错误原因，不丢弃坏行也不自动提交', () => {
  const parsed = parseCourseImportCsv('courseCode,courseName,teacherUsername,className,semester,credit\nCS01,软件工程,T001,软工1班,2026-2027-1,abc\n,缺课程,T002,软工2班,2026-2027-1,2')
  assert.equal(parsed.headerOk, true)
  assert.equal(parsed.rows.length, 2)
  assert.equal(parsed.validCount, 0)
  assert.equal(parsed.invalidCount, 2)
  assert.equal(parsed.rows[0].rowIndex, 1)
  assert.match(parsed.rows[0].errors.join(' '), /credit/)
  assert.match(parsed.rows[1].errors.join(' '), /courseCode/)
})

test('CSV 表头缺失或空文本给出明确错误', () => {
  const empty = parseCourseImportCsv('   ')
  assert.equal(empty.headerOk, false)
  assert.match(empty.errors[0], /请粘贴/)
  const missing = parseCourseImportCsv('courseCode,courseName\nCS01,软件工程')
  assert.equal(missing.headerOk, false)
  assert.match(missing.errors[0], /teacherUsername/)
  const payload = importRowsPayload([{ rowIndex: 1, courseCode: ' CS01 ', courseName: '软件工程', extra: 'ignored' }])
  assert.deepEqual(payload, [{ rowIndex: 1, courseCode: ' CS01 ', courseName: '软件工程', teacherUsername: '', className: '', semester: '', credit: '' }])
})

test('待付款清单只取已选未付记录并原样展示服务端金额', () => {
  const payments = buildPendingPayments([
    { recordId: 1, orderItemId: 10, title: '软件工程', choiceState: 'SELECTED', payStatus: 0, bookType: 2, amountDue: '21.005', unitPrice: '99.00' },
    { recordId: 2, orderItemId: 11, title: '数据库', choiceState: 'SELECTED', payStatus: 1, bookType: 1, amountDue: '40.00' },
    { recordId: 3, orderItemId: 12, title: '网络', choiceState: 'NOT_SELECTED', payStatus: 0, bookType: 1, amountDue: '30.00' }
  ])
  assert.equal(payments.length, 1)
  assert.equal(payments[0].recordId, 1)
  assert.equal(payments[0].amountDue, '21.005')
  assert.equal(payments[0].amountText, '¥21.01')
  assert.equal(payments[0].bookTypeName, '旧书')
  assert.equal(paymentSelectionTotal(payments).totalText, '¥21.01')
  assert.match(paymentConfirmMessage(payments), /合计：¥21.01/)
})

test('勾选支付与失败重试集合只包含被勾选或失败的记录', () => {
  let checked = toggleCheckedPayment([], '1', true)
  checked = toggleCheckedPayment(checked, '2', true)
  checked = toggleCheckedPayment(checked, '1', false)
  assert.deepEqual(checked, ['2'])
  const pending = [{ key: '1' }, { key: '2' }, { key: '3' }]
  const failures = { 2: { reason: '余额不足' }, 3: { reason: '超时' } }
  assert.deepEqual(selectRetryPayments(pending, failures).map(item => item.key), ['2', '3'])
  const next = recordPaymentFailures(failures, [{ key: '2', ok: true }, { key: '3', ok: false, reason: '仍超时' }])
  assert.equal(Object.prototype.hasOwnProperty.call(next, '2'), false)
  assert.equal(next['3'].reason, '仍超时')
})

test('批量支付按顺序执行，失败行保留原因，部分成功汇总准确', async () => {
  const calls = []
  const items = [{ key: '1', recordId: 1, amountDue: '20.00' }, { key: '2', recordId: 2, amountDue: '30.00' }, { key: '3', recordId: 3, amountDue: '40.00' }]
  const summary = await runPaymentQueue(items, async (item) => {
    calls.push(item.key)
    if (item.key === '2') throw new Error('库存锁定失败')
    return { ok: true }
  })
  assert.deepEqual(calls, ['1', '2', '3'])
  assert.equal(summary.successCount, 2)
  assert.equal(summary.failedCount, 1)
  assert.equal(summary.message, '成功 2 本，失败 1 本')
  assert.equal(summary.failures[0].reason, '库存锁定失败')
  const totals = summarizePaymentResults([{ key: '1', ok: true }])
  assert.equal(totals.message, '成功 1 本，失败 0 本')
})

test('教师进度只映射允许的数量字段，不读取任何学生金额字段', () => {
  const poison = {
    rosterCount: 40,
    respondedCount: 35,
    paidCount: 30,
    selfCount: 2,
    unpaidCount: 5,
    unresponsiveCount: 5,
    arrivedQty: 31,
    deliveredCount: 20,
    shortageQty: 4,
    lockedForItemQty: 11
  }
  for (const key of ['amountDue', 'price', 'unitPrice', 'paidAmount', 'totalAmount']) {
    Object.defineProperty(poison, key, { get() { throw new Error(`不应读取 ${key}`) } })
  }
  const metrics = teacherProgressMetrics(poison)
  assert.deepEqual(metrics.map(item => item.label), ['应确认', '已确认', '已付', '自备', '未付', '未响应', '已到', '已领', '采购缺口', '待领占用'])
  assert.equal(metrics.find(item => item.key === 'paidCount').value, 30)
  assert.equal(metrics.find(item => item.key === 'shortageQty').value, 4)
})

test('进度展示优先采用后端 fulfillmentText，并保留未知阶段而非编造', () => {
  assert.equal(describeCardProgress({ fulfillmentText: '已到书，请到教材科领取', fulfillmentStage: 'READY_FOR_PICKUP' }), '已到书，请到教材科领取')
  assert.equal(describeCardProgress({ fulfillmentStage: 'WAIT_ALLOCATION' }), '待备书')
  assert.equal(describeCardProgress({ fulfillmentStage: 'REFUND_PENDING' }), '模拟退款处理中')
  assert.equal(describeCardProgress({ choiceState: 'WAITLIST' }), '候补旧书')
})

test('学生需求上下文由真实 overview 卡片去重生成', () => {
  const options = buildCaseContextOptions([
    { courseId: 1, courseName: '软件工程', orderItemId: 11, recordId: 21, title: '软件工程导论' },
    { courseId: 1, courseName: '软件工程', orderItemId: 12, recordId: null, title: '软件测试' }
  ])
  assert.deepEqual(options.map(item => item.type), ['COURSE', 'ORDER_ITEM', 'STUDENT_TEXTBOOK', 'ORDER_ITEM'])
  assert.equal(options[2].id, 21)
  assert.match(options[1].label, /软件工程导论/)
})

test('教务增补与审核待办判定符合契约', () => {
  assert.equal(canSupplementCase({ category: 'MISSED_SELECTION' }), true)
  assert.equal(canSupplementCase({ category: 'MISSING_BOOK', courseId: 5 }), true)
  assert.equal(canSupplementCase({ category: 'MISSING_BOOK', contextType: 'COURSE', contextId: 5 }), true)
  assert.equal(canSupplementCase({ category: 'DAMAGED', courseId: 5 }), false)
  assert.equal(isPendingRequest({ status: 0 }), true)
  assert.equal(isPendingRequest({ status: 'PENDING' }), true)
  assert.equal(isPendingRequest({ status: 1, statusName: '已通过' }), false)
})

test('金额与日期展示只消费服务端值，缺失时显示占位符', () => {
  assert.equal(serverAmount('12.3'), '¥12.30')
  assert.equal(serverAmount(null), '—')
  assert.equal(serverAmount('bad', { fallback: '未返回' }), '未返回')
  assert.equal(formatDateTime('2026-12-29T10:00:00'), '2026-12-29 10:00')
  assert.equal(formatDateTime(''), '-')
})
