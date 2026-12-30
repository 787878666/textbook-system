import { toCents, formatCents } from './decimal.js'

// 后端按教材 ID 判断是否沿用本单的报价，编辑时移除再添加也遵守同一规则。
export function lineForBook(book, originals) {
  const existing = originals.find(item => item.textbookId === book.id)
  return existing
    ? { ...existing, quantity: 1, priceSource: 'snapshot' }
    : { ...book, textbookId: book.id, quantity: 1, priceSource: 'current' }
}

export function formatRecycleAmount(cents) {
  if (cents == null) return '—'
  const value = typeof cents === 'bigint' ? cents : toCents(cents) ?? 0n
  const negative = value < 0n
  return `${negative ? '-' : ''}¥${formatCents(negative ? -value : value)}`
}

export function recycleSubtotalCents(row) {
  const price = toCents(row?.recyclePrice)
  if (price == null) return 0n
  const quantity = Number.isInteger(row?.quantity) && row.quantity > 0 ? BigInt(row.quantity) : 0n
  return price * quantity
}

export function computeRecycleEstimate(items = []) {
  let totalCents = 0n
  let count = 0
  for (const row of items || []) {
    totalCents += recycleSubtotalCents(row)
    if (Number.isInteger(row?.quantity) && row.quantity > 0) count += row.quantity
  }
  return { totalCents, count, totalText: formatRecycleAmount(totalCents) }
}

export function describeRecycleSubmission({ orderId, response, localTotalCents } = {}) {
  const localCents = typeof localTotalCents === 'bigint' ? localTotalCents : 0n
  const localText = formatRecycleAmount(localCents)
  if (!orderId) {
    return { kind: 'SAVED', message: '回收申请已提交', localText, localCents }
  }
  const serverCents = toCents(response?.estimatedAmount)
  if (serverCents == null) {
    return { kind: 'SAVED', message: '回收申请已修改', localText, localCents }
  }
  const serverText = formatRecycleAmount(serverCents)
  if (serverCents === localCents) {
    return {
      kind: 'SAVED',
      message: '回收申请已修改，预计回收金额与服务端一致',
      localText,
      localCents,
      serverText,
      serverCents,
      matches: true
    }
  }
  const diffCents = serverCents > localCents ? serverCents - localCents : localCents - serverCents
  return {
    kind: 'MISMATCH',
    title: '回收预计金额与服务端不一致',
    message: `服务端保存的预计回收金额为 ${serverText}，提交前页面预计为 ${localText}，相差 ${formatRecycleAmount(diffCents)}。已保存的申请以服务端预计金额为准，请核对回收明细。`,
    localText,
    localCents,
    serverText,
    serverCents,
    diffCents
  }
}
