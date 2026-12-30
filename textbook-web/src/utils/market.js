import { toCents } from './decimal.js'

export const market = '/student/market'
export const qualities = ['近全新', '九成新', '八成新', '七成及以下']
export const actions = { deliver: '确认交付', receive: '确认收到', cancel: '取消预约', dispute: '发起申诉' }
export const statusText = {
  AVAILABLE: '可处理', RECYCLING: '待验收', RECYCLED: '已回收', OPEN: '在售',
  RESERVED: '已预约', DELIVERED: '待买家确认', SOLD: '已成交', CANCELLED: '已取消', EXPIRED: '已过期'
}
export const isbnKey = value => String(value ?? '').replace(/[-\s]/g, '').toUpperCase()
const key = value => String(value ?? '').trim().toLowerCase()

export function filterBooks(books, filters) {
  const q = key(filters.q)
  const min = toCents(filters.min)
  const max = toCents(filters.max)
  return books.filter(book => {
    if (q && !key(book.title).includes(q) && !isbnKey(book.isbn).includes(isbnKey(q))) return false
    if (filters.quality && filters.quality !== book.quality) return false
    if (!['course', 'edition', 'campus'].every(field => key(book[field]).includes(key(filters[field])))) return false
    const price = toCents(book.price)
    return (min === null || price >= min) && (max === null || price <= max)
  })
}

export function versionWarning(book, recommended) {
  return Boolean((recommended.isbn && isbnKey(book.isbn) !== isbnKey(recommended.isbn))
    || (recommended.edition && key(book.edition) !== key(recommended.edition)))
}

export function tradeActions(trade) {
  if (trade.frozen) return []
  if (trade.status === 'RESERVED') return trade.selling ? ['deliver', 'cancel', 'dispute'] : ['cancel', 'dispute']
  if (trade.status === 'DELIVERED') return trade.selling ? ['dispute'] : ['receive', 'dispute']
  return []
}
