import { formatCents, formatYuan, toCents } from './decimal.js'
import { errorText } from './loadErrors.js'
import { beforeCutoff } from './studentOrders.js'

export const CASE_CATEGORIES = [
  { value: 'MISSED_SELECTION', label: '漏选补订' },
  { value: 'MISSING_BOOK', label: '缺书/没有教材' },
  { value: 'WRONG_EDITION', label: '疑似错版' },
  { value: 'DAMAGED', label: '破损' },
  { value: 'OTHER', label: '其他' }
]

export const CASE_STATUS_OPTIONS = [
  { value: 'SUBMITTED', label: '待受理' },
  { value: 'ACCEPTED', label: '已受理' },
  { value: 'NEED_INFO', label: '待补充' },
  { value: 'RESOLVED', label: '已处理待确认' },
  { value: 'REJECTED', label: '已驳回' },
  { value: 'CLOSED', label: '已关闭' }
]

export const CASE_STATUS_LABELS = Object.fromEntries(CASE_STATUS_OPTIONS.map(item => [item.value, item.label]))
export const CASE_CATEGORY_LABELS = Object.fromEntries(CASE_CATEGORIES.map(item => [item.value, item.label]))

export const FULFILLMENT_LABELS = {
  WAIT_PAYMENT: '待缴费',
  WAIT_SETTLEMENT: '已付款，待征订截止',
  WAIT_ALLOCATION: '待备书',
  READY_FOR_PICKUP: '可领取',
  PARTIAL: '部分到货，等待教务通知',
  RECEIVED: '已领取',
  REFUND_PENDING: '模拟退款处理中',
  REFUNDED: '已模拟退款',
  SELF: '已自备',
  NOT_SELECTED: '待选书',
  WAITLIST: '候补旧书中'
}

export const CHOICE_STATE_LABELS = {
  NOT_SELECTED: '待选书',
  SELECTED: '已选书',
  WAITLIST: '候补旧书',
  SELF: '已自备'
}

export function formatDateTime(value) {
  return value ? String(value).replace('T', ' ').slice(0, 16) : '-'
}

export function serverAmount(value, { fallback = '—' } = {}) {
  return formatYuan(value, { fallback })
}

export function extractList(data) {
  if (Array.isArray(data)) return data
  if (data && typeof data === 'object') {
    for (const key of ['list', 'records', 'rows', 'items']) {
      if (Array.isArray(data[key])) return data[key]
    }
  }
  return []
}

export function bookTypeLabel(bookType) {
  if (Number(bookType) === 1) return '新书'
  if (Number(bookType) === 2) return '旧书'
  return '类型待确认'
}

export function choiceStateLabel(state) {
  return CHOICE_STATE_LABELS[state] || state || '未知状态'
}

export function describeCardProgress(card) {
  const text = typeof card?.fulfillmentText === 'string' ? card.fulfillmentText.trim() : ''
  if (text) return text
  const stage = card?.fulfillmentStage
  return FULFILLMENT_LABELS[stage] || stage || choiceStateLabel(card?.choiceState)
}

export function buildCaseContextOptions(cards) {
  const seen = new Set()
  const options = []
  const add = (type, id, label) => {
    if (id == null || id === '') return
    const key = `${type}:${id}`
    if (seen.has(key)) return
    seen.add(key)
    options.push({ type, id, value: key, label })
  }
  for (const card of Array.isArray(cards) ? cards : []) {
    if (!card) continue
    const courseName = card.courseName || card.courseCode || card.courseId
    add('COURSE', card.courseId, ['课程', courseName, card.semester].filter(Boolean).join(' · '))
    add('ORDER_ITEM', card.orderItemId, `购书明细 · ${card.courseName || ''} / 《${card.title || '未命名教材'}》`)
    if (card.recordId != null) {
      add('STUDENT_TEXTBOOK', card.recordId, `已选记录 · 《${card.title || '未命名教材'}》`)
    }
  }
  return options
}

export function canSupplementCase(row) {
  if (!row) return false
  if (row.category === 'MISSED_SELECTION') return true
  return row.category === 'MISSING_BOOK' && Boolean(row.courseId || row.contextType === 'COURSE' || row.contextId)
}

export function isPendingRequest(row) {
  if (!row) return false
  const status = row.status
  if (status === 0 || status === '0') return true
  if (typeof status === 'string') {
    if (['PENDING', 'SUBMITTED', 'WAIT_REVIEW', 'WAITING'].includes(status.toUpperCase())) return true
  }
  return typeof row.statusName === 'string' && row.statusName.includes('待审核')
}

function toNonNegativeInt(value) {
  if (value === '' || value == null) return 0
  if (typeof value === 'number') return Number.isInteger(value) && value >= 0 ? value : NaN
  if (typeof value === 'string' && /^\d+$/.test(value.trim())) return Number(value.trim())
  return NaN
}

function displayedPriceCents(value) {
  return toCents(value)
}

export function calculateProcurementTotal(lines) {
  const rows = []
  let total = 0n
  let valid = true
  for (const line of Array.isArray(lines) ? lines : []) {
    const quantity = toNonNegativeInt(line?.quantity)
    const priceCents = displayedPriceCents(line?.unitPrice)
    const rowValid = Number.isInteger(quantity) && priceCents != null
    const lineCents = rowValid ? priceCents * BigInt(quantity) : null
    if (!rowValid) valid = false
    if (lineCents != null) total += lineCents
    rows.push({
      lineId: line?.lineId ?? line?.id ?? null,
      valid: rowValid,
      quantity,
      priceCents,
      lineCents,
      lineCostText: lineCents == null ? '—' : `¥${formatCents(lineCents)}`
    })
  }
  return {
    valid: valid && rows.length > 0,
    rows,
    totalCents: valid ? total : null,
    totalText: valid ? `¥${formatCents(total)}` : '—'
  }
}

export function prepareReceiptRows(lines, inputByLineId = {}) {
  const rows = []
  for (const line of Array.isArray(lines) ? lines : []) {
    const lineId = line?.id ?? line?.lineId
    const input = inputByLineId?.[lineId] || {}
    const fields = ['qualifiedQty', 'damagedQty', 'wrongEditionQty', 'otherRejectedQty']
    const values = {}
    const errors = []
    for (const field of fields) {
      const parsed = toNonNegativeInt(input[field])
      if (!Number.isInteger(parsed)) {
        errors.push(`${RECEIPT_FIELD_LABELS[field]}必须为非负整数`)
        values[field] = 0
      } else {
        values[field] = parsed
      }
    }
    const actualQty = values.qualifiedQty + values.damagedQty + values.wrongEditionQty + values.otherRejectedQty
    const declaredShortage = toNonNegativeInt(line?.shortageQty)
    const quantity = toNonNegativeInt(line?.quantity)
    const computedRemaining = Math.max(0, (Number.isInteger(quantity) ? quantity : 0)
      - (toNonNegativeInt(line?.qualifiedQty) || 0)
      - (toNonNegativeInt(line?.cancelledQty) || 0))
    // 与后端口径一致：可收余量按“订购 - 已合格 - 已取消”计算；拒收不冲减欠交。
    const hasQuantityBase = Number.isInteger(quantity) && line?.qualifiedQty !== undefined
    const remainingBefore = hasQuantityBase
      ? computedRemaining
      : (Number.isInteger(declaredShortage) ? declaredShortage : computedRemaining)
    if (actualQty > 0 && remainingBefore <= 0) {
      errors.push('该行已无剩余可收数量')
    } else if (values.qualifiedQty > remainingBefore) {
      errors.push(`本次合格 ${values.qualifiedQty} 超过剩余可收 ${remainingBefore}`)
    }
    const laterShortage = Math.max(0, remainingBefore - values.qualifiedQty)
    rows.push({
      lineId,
      title: line?.title || '',
      quantity: line?.quantity,
      remainingBefore,
      qualifiedQty: values.qualifiedQty,
      damagedQty: values.damagedQty,
      wrongEditionQty: values.wrongEditionQty,
      otherRejectedQty: values.otherRejectedQty,
      remark: typeof input.remark === 'string' ? input.remark : '',
      actualQty,
      laterShortage,
      errors,
      valid: errors.length === 0
    })
  }
  return rows
}

const RECEIPT_FIELD_LABELS = {
  qualifiedQty: '本次合格',
  damagedQty: '破损',
  wrongEditionQty: '错版',
  otherRejectedQty: '其他拒收'
}

export function validateReceiptLines(lines, inputByLineId = {}) {
  const rows = prepareReceiptRows(lines, inputByLineId)
  const errors = []
  rows.forEach((row) => {
    for (const error of row.errors) errors.push(`第 ${rows.indexOf(row) + 1} 行：${error}`)
  })
  const nonZeroRows = rows.filter(row => row.actualQty > 0)
  if (nonZeroRows.length === 0) errors.push('请至少填写一行本次收货数量')
  return {
    valid: errors.length === 0 && nonZeroRows.length > 0,
    errors,
    rows,
    nonZeroRows,
    totalActual: nonZeroRows.reduce((sum, row) => sum + row.actualQty, 0),
    totalQualified: nonZeroRows.reduce((sum, row) => sum + row.qualifiedQty, 0),
    totalDamaged: nonZeroRows.reduce((sum, row) => sum + row.damagedQty, 0),
    totalWrongEdition: nonZeroRows.reduce((sum, row) => sum + row.wrongEditionQty, 0),
    totalOtherRejected: nonZeroRows.reduce((sum, row) => sum + row.otherRejectedQty, 0)
  }
}

export const COURSE_IMPORT_HEADERS = ['courseCode', 'courseName', 'teacherUsername', 'className', 'semester', 'credit']

function splitCsvLine(line, delimiter) {
  const cells = []
  let current = ''
  let inQuotes = false
  for (let i = 0; i < line.length; i += 1) {
    const char = line[i]
    if (char === '"') {
      if (inQuotes && line[i + 1] === '"') {
        current += '"'
        i += 1
      } else {
        inQuotes = !inQuotes
      }
    } else if (char === delimiter && !inQuotes) {
      cells.push(current.trim())
      current = ''
    } else {
      current += char
    }
  }
  cells.push(current.trim())
  return cells
}

function detectDelimiter(line) {
  if (line.includes('\t')) return '\t'
  if (line.includes('，') && !line.includes(',')) return '，'
  return ','
}

export function parseCourseImportCsv(text) {
  const errors = []
  const raw = typeof text === 'string' ? text.replace(/^\uFEFF/, '') : ''
  const lines = raw.split(/\r?\n/).map((value, index) => ({ value, lineNo: index + 1 })).filter(item => item.value.trim())
  if (lines.length === 0) {
    return { headerOk: false, headers: [], rows: [], errors: ['请粘贴要导入的课程数据'], validCount: 0, invalidCount: 0 }
  }
  const delimiter = detectDelimiter(lines[0].value)
  const headers = splitCsvLine(lines[0].value, delimiter).map(value => value.trim().toLowerCase())
  const missingHeaders = COURSE_IMPORT_HEADERS.filter(header => !headers.includes(header.toLowerCase()))
  if (missingHeaders.length > 0) {
    return {
      headerOk: false,
      delimiter,
      headers,
      rows: [],
      errors: [`CSV 表头缺少：${missingHeaders.join('、')}`],
      validCount: 0,
      invalidCount: 0
    }
  }
  const rows = []
  for (let i = 1; i < lines.length; i += 1) {
    const cells = splitCsvLine(lines[i].value, delimiter)
    const rowErrors = []
    if (cells.length !== headers.length) {
      rowErrors.push(`列数不符：预期 ${headers.length} 列，实际 ${cells.length} 列`)
    }
    const row = { rowIndex: i, sourceLine: lines[i].lineNo, errors: rowErrors, valid: false }
    for (const header of COURSE_IMPORT_HEADERS) {
      const index = headers.indexOf(header.toLowerCase())
      row[header] = index >= 0 ? (cells[index] || '').trim() : ''
    }
    for (const header of COURSE_IMPORT_HEADERS.filter(item => item !== 'credit')) {
      if (!row[header]) rowErrors.push(`${header} 不能为空`)
    }
    if (!row.credit) {
      rowErrors.push('credit 不能为空')
    } else if (!/^\d+(?:\.\d+)?$/.test(row.credit)) {
      rowErrors.push('credit 必须为非负数字')
    }
    row.valid = rowErrors.length === 0
    rows.push(row)
  }
  if (rows.length === 0) errors.push('未找到可导入的数据行')
  return {
    headerOk: true,
    delimiter,
    headers,
    rows,
    errors,
    validCount: rows.filter(row => row.valid).length,
    invalidCount: rows.filter(row => !row.valid).length
  }
}

export function importRowsPayload(rows) {
  return (Array.isArray(rows) ? rows : []).map(row => ({
    rowIndex: row?.rowIndex,
    courseCode: row?.courseCode ?? '',
    courseName: row?.courseName ?? '',
    teacherUsername: row?.teacherUsername ?? '',
    className: row?.className ?? '',
    semester: row?.semester ?? '',
    credit: row?.credit ?? ''
  }))
}

export function caseTarget(card) {
  if (card?.orderItemId != null) return { contextType: 'ORDER_ITEM', contextId: String(card.orderItemId) }
  if (card?.courseId != null) return { contextType: 'COURSE', contextId: String(card.courseId) }
  return {}
}

export function canIssue(batch, record) {
  const enabled = batch?.status === 2 || (batch?.status === 1 && batch.flowMode === 0)
  return enabled && (!record || (record.payStatus === 1 && record.receiveStatus === 0 && !record.afterSaleStatus))
}

export function canChooseNew(card) {
  return card?.flowMode === 1 || Number(card?.newRemain) > 0
}

export function allSeatsTaken(card) {
  return card?.flowMode === 0 && card.newRemain === 0 && card.oldRemain === 0
}

export function supplementPrice(choice, bookType) {
  if (!choice) return null
  return bookType === 1 ? choice.newPrice : bookType === 2 ? choice.oldPrice : null
}

export function cardStillOpen(card, now) {
  if (card?.batchStatus != null && (Number(card.batchStatus) !== 1 || !card.deadline)) return false
  return card?.actionable !== false && (!card?.deadline || beforeCutoff(card.deadline, now))
    && (!card?.holdExpiresAt || beforeCutoff(card.holdExpiresAt, now))
}

export function buildPendingPayments(cards, now = Date.now()) {
  return (Array.isArray(cards) ? cards : [])
    .filter(card => card && card.choiceState === 'SELECTED' && Number(card.payStatus) === 0
      && cardStillOpen(card, now))
    .map(card => ({
      key: String(card.recordId ?? `item-${card.orderItemId ?? card.selectionId ?? card.orderItemId}`),
      recordId: card.recordId ?? null,
      orderItemId: card.orderItemId ?? null,
      title: card.title || '未命名教材',
      courseName: card.courseName || '',
      courseCode: card.courseCode || '',
      bookType: card.bookType,
      bookTypeName: bookTypeLabel(card.bookType),
      amountDue: card.amountDue,
      amountText: formatYuan(card.amountDue),
      batchNo: card.batchNo || ''
    }))
}

export function toggleCheckedPayment(checkedKeys, key, checked) {
  const current = new Set(Array.isArray(checkedKeys) ? checkedKeys : [])
  if (checked) current.add(key)
  else current.delete(key)
  return [...current]
}

export function paymentSelectionTotal(items) {
  const rows = Array.isArray(items) ? items : []
  let total = 0n
  let missingCount = 0
  for (const item of rows) {
    const cents = toCents(item?.amountDue)
    if (cents == null) {
      missingCount += 1
    } else {
      total += cents
    }
  }
  const valid = rows.length > 0 && missingCount === 0
  return {
    valid,
    totalCents: valid ? total : null,
    totalText: valid ? `¥${formatCents(total)}` : '—',
    missingCount
  }
}

export function paymentConfirmMessage(items) {
  const rows = Array.isArray(items) ? items : []
  const lines = rows.map((item, index) => (
    `${index + 1}. 《${item.title}》（${item.bookTypeName || bookTypeLabel(item.bookType)}）${formatYuan(item.amountDue)}`
  ))
  const total = paymentSelectionTotal(rows)
  return [
    '请核对以下待付款记录（金额来自服务端）：',
    ...lines,
    `合计：${total.valid ? total.totalText : '部分金额暂未获取'}`
  ].join('\n')
}

export function summarizePaymentResults(results) {
  const list = Array.isArray(results) ? results : []
  const failures = list.filter(item => !item.ok)
  const successes = list.filter(item => item.ok)
  return {
    results: list,
    successCount: successes.length,
    failedCount: failures.length,
    failures,
    successes,
    message: `成功 ${successes.length} 本，失败 ${failures.length} 本`
  }
}

export async function runPaymentQueue(items, payFn) {
  const results = []
  for (const item of Array.isArray(items) ? items : []) {
    try {
      const response = await payFn(item)
      results.push({ key: item.key, recordId: item.recordId, ok: true, response })
    } catch (error) {
      results.push({
        key: item.key,
        recordId: item.recordId,
        ok: false,
        reason: errorText(error) || '支付失败，请稍后重试',
        error
      })
    }
  }
  return summarizePaymentResults(results)
}

export function recordPaymentFailures(failures, results) {
  const next = { ...(failures || {}) }
  for (const result of Array.isArray(results) ? results : []) {
    if (result.ok) delete next[result.key]
    else next[result.key] = { reason: result.reason || '支付失败', recordId: result.recordId }
  }
  return next
}

export function selectRetryPayments(pendingItems, failures) {
  return (Array.isArray(pendingItems) ? pendingItems : [])
    .filter(item => item && Object.prototype.hasOwnProperty.call(failures || {}, item.key))
}

const TEACHER_PROGRESS_FIELDS = [
  ['rosterCount', '应确认'],
  ['respondedCount', '已确认'],
  ['paidCount', '已付'],
  ['selfCount', '自备'],
  ['unpaidCount', '未付'],
  ['unresponsiveCount', '未响应'],
  ['arrivedQty', '已到'],
  ['deliveredCount', '已领'],
  ['shortageQty', '采购缺口'],
  ['lockedForItemQty', '待领占用']
]

function safeCount(value) {
  const number = Number(value)
  return Number.isFinite(number) && number >= 0 ? Math.trunc(number) : 0
}

export function teacherProgressMetrics(item) {
  return TEACHER_PROGRESS_FIELDS.map(([key, label]) => ({
    key,
    label,
    value: safeCount(item?.[key])
  }))
}
