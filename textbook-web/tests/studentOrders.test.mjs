import test from 'node:test'
import assert from 'node:assert/strict'
import { quoteDisplay, describePendingView, orderRowPresentation } from '../src/utils/studentOrders.js'

test('displays server quotes verbatim without deriving old price from unitPrice', () => {
  const oldBook = quoteDisplay({ unitPrice: '42.01', newPrice: '42.01', oldPrice: '21.01', amountDue: '21.01' })
  assert.equal(oldBook.newPrice, '¥42.01')
  assert.equal(oldBook.oldPrice, '¥21.01')
  assert.equal(oldBook.amountDue, '¥21.01')

  const tricky = quoteDisplay({ unitPrice: '49.91', newPrice: '49.91', oldPrice: '24.96', amountDue: '24.96' })
  assert.equal(tricky.oldPrice, '¥24.96')
  assert.equal(tricky.amountDue, '¥24.96')
  assert.notEqual(tricky.oldPrice, '¥24.955')

  const noServerQuote = quoteDisplay({ unitPrice: '42.01', payStatus: 0 })
  assert.equal(noServerQuote.newPrice, '—')
  assert.equal(noServerQuote.oldPrice, '—')
  assert.equal(noServerQuote.amountDue, '—')
})

test('AVAILABLE exposes choosing only with a cached summary and shows the server message', () => {
  const view = describePendingView({ state: 'AVAILABLE', message: '请在截止前完成选书', hasCache: true })
  assert.equal(view.state, 'AVAILABLE')
  assert.equal(view.badgeLabel, '可选')
  assert.equal(view.canChoose, true)
  assert.equal(view.readOnly, false)
  assert.equal(view.stale, false)
  assert.equal(view.alert, null)
  assert.deepEqual(view.notice, { type: 'info', title: '选书提示', message: '请在截止前完成选书' })
})

test('ALL_CHOSEN is a success notice with no choosing controls', () => {
  const view = describePendingView({ state: 'ALL_CHOSEN', message: '所有教材均已选择，请前往缴费', hasCache: true })
  assert.equal(view.state, 'ALL_CHOSEN')
  assert.equal(view.badgeLabel, '已全部选完')
  assert.equal(view.canChoose, false)
  assert.equal(view.readOnly, true)
  assert.equal(view.rowTip, '已全部选完')
  assert.deepEqual(view.notice, { type: 'success', title: '已全部选完', message: '所有教材均已选择，请前往缴费' })
})

test('NO_BOOKS is an informational empty state with a default message', () => {
  const view = describePendingView({ state: 'NO_BOOKS', message: '', hasCache: true })
  assert.equal(view.state, 'NO_BOOKS')
  assert.equal(view.badgeLabel, '暂无待选教材')
  assert.equal(view.canChoose, false)
  assert.equal(view.readOnly, true)
  assert.deepEqual(view.notice, { type: 'info', title: '暂无待选教材', message: '当前没有需要选择的教材。' })
  assert.equal(view.emptyText, '当前没有需要选择的教材')
})

test('READ_ONLY_EXPIRED keeps rows visible with a clear expired read-only label and server message', () => {
  const view = describePendingView({ state: 'READ_ONLY_EXPIRED', message: '缴费截止时间已过，当前只能查看', hasCache: true })
  assert.equal(view.state, 'READ_ONLY_EXPIRED')
  assert.equal(view.badgeLabel, '已截止 · 只读')
  assert.equal(view.canChoose, false)
  assert.equal(view.readOnly, true)
  assert.equal(view.rowTip, '已截止 · 只读')
  assert.deepEqual(view.notice, { type: 'warning', title: '选书已截止，仅供查看', message: '缴费截止时间已过，当前只能查看' })
})

test('unknown or missing state never enables choosing', () => {
  const view = describePendingView({ state: 'SOMETHING_NEW', hasCache: true })
  assert.equal(view.state, 'UNKNOWN')
  assert.equal(view.canChoose, false)
  assert.equal(view.readOnly, true)
  assert.match(view.notice.message, /暂不可选书/)
})

test('unbound-class and network errors produce distinct alerts without fake empty states', () => {
  const unbound = describePendingView({ state: null, error: new Error('当前账号未绑定班级'), hasCache: false })
  assert.equal(unbound.alert.kind, 'UNBOUND_CLASS')
  assert.equal(unbound.alert.type, 'error')
  assert.match(unbound.alert.title, /未绑定班级/)
  assert.equal(unbound.canChoose, false)
  assert.equal(unbound.notice, null)
  assert.match(unbound.emptyText, /失败/)

  const network = describePendingView({
    state: null,
    error: Object.assign(new Error('Network Error'), { code: 'ERR_NETWORK' }),
    hasCache: false
  })
  assert.equal(network.alert.kind, 'NETWORK')
  assert.match(network.alert.title, /网络异常/)
  assert.doesNotMatch(network.alert.title + network.alert.message, /未绑定班级/)
  assert.equal(network.notice, null)
})

test('cached data stays presented as stale read-only while a refresh failure is retried', () => {
  const error = Object.assign(new Error('timeout of 15000ms exceeded'), { code: 'ECONNABORTED' })
  const view = describePendingView({ state: 'AVAILABLE', message: '请尽快选书', error, hasCache: true })
  assert.equal(view.stale, true)
  assert.equal(view.state, 'AVAILABLE')
  assert.equal(view.badgeLabel, '可选')
  assert.equal(view.canChoose, false)
  assert.equal(view.readOnly, true)
  assert.equal(view.alert.type, 'warning')
  assert.equal(view.alert.retryable, true)
  assert.equal(view.alert.kind, 'NETWORK')
  assert.match(view.alert.title, /刷新失败/)
  assert.match(view.alert.message, /上次成功加载的结果/)
  assert.equal(view.notice.message, '请尽快选书')
})

test('orders show actions only for unpaid, unreceived rows the server marks actionable', () => {
  const active = orderRowPresentation({ payStatus: 0, receiveStatus: 0, actionable: true })
  assert.equal(active.kind, 'ACTIONABLE')
  assert.equal(active.showActions, true)
  assert.equal(active.readOnly, false)
  assert.equal(active.showWaiting, false)
  assert.equal(active.showCompleted, false)

  const staleFlag = orderRowPresentation({ payStatus: 1, receiveStatus: 0, actionable: true })
  assert.equal(staleFlag.kind, 'AWAITING_RECEIVE')
  assert.equal(staleFlag.showActions, false)
  assert.equal(staleFlag.showWaiting, true)
  assert.match(staleFlag.label, /等待教务发放/)

  const done = orderRowPresentation({ payStatus: 1, receiveStatus: 1, actionable: true })
  assert.equal(done.kind, 'COMPLETED')
  assert.equal(done.showActions, false)
  assert.equal(done.showCompleted, true)
  assert.match(done.label, /已完成/)
})

test('unpaid expired rows stay read-only and missing actionable never grants actions', () => {
  const expired = orderRowPresentation({ payStatus: 0, receiveStatus: 0, actionable: false })
  assert.equal(expired.kind, 'READ_ONLY')
  assert.equal(expired.showActions, false)
  assert.equal(expired.readOnly, true)
  assert.match(expired.label, /已过期/)
  assert.match(expired.label, /只读/)

  const unpaidNoFlag = orderRowPresentation({ payStatus: 0, receiveStatus: 0 })
  assert.equal(unpaidNoFlag.kind, 'READ_ONLY')
  assert.equal(unpaidNoFlag.showActions, false)

  const unknownFlag = orderRowPresentation({ payStatus: 0, receiveStatus: 0, actionable: 'true' })
  assert.equal(unknownFlag.showActions, false)
})
