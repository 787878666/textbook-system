import test from 'node:test'
import assert from 'node:assert/strict'
import * as flow from '../src/utils/phase2.js'

const cutoff = Date.parse('2027-01-12T12:00:00+08:00')
const item = { orderItemId: 3, courseId: 4, recordId: 10, choiceState: 'SELECTED', payStatus: 0,
  deadline: '2027-01-12T12:00:00', amountDue: 42, actionable: true }

test('书单未发布时仍可按课程报缺书，选项保留学期且不重复', () => {
  const choices = flow.buildCaseContextOptions([{courseId: 1, courseName: '软件工程', semester: '2026-2027-1'}])
  assert.equal(choices.length, 1)
  assert.equal(choices[0].value, 'COURSE:1')
  assert.match(choices[0].label, /2026-2027-1/)
})

test('截止、失效、已移出名单的选择不能参与付款或重试', () => {
  assert.equal(flow.buildPendingPayments([item], cutoff - 1).length, 1)
  assert.equal(flow.buildPendingPayments([item], cutoff).length, 0)
  assert.equal(flow.buildPendingPayments([{ ...item, actionable: false }], cutoff - 1).length, 0)
  assert.equal(flow.buildPendingPayments([{ ...item, holdExpiresAt: '2027-01-12 11:30:00' }], cutoff - 1).length, 0)
})

test('购书卡片发起缺书或错版请求时绑定所选教材，不能丢失明细', () => {
  assert.deepEqual(flow.caseTarget({ orderItemId: 3, courseId: 4 }), { contextType: 'ORDER_ITEM', contextId: '3' })
  assert.deepEqual(flow.caseTarget({ courseId: 4 }), { contextType: 'COURSE', contextId: '4' })
})

test('在征订中的分次批次和退费订单不显示发书按钮', () => {
  const order = { payStatus: 1, receiveStatus: 0, afterSaleStatus: 0 }
  assert.equal(flow.canIssue({ flowMode: 1, status: 1 }, order), false)
  assert.equal(flow.canIssue({ flowMode: 0, status: 1 }, order), true)
  assert.equal(flow.canIssue({ flowMode: 1, status: 2 }, order), true)
  assert.equal(flow.canIssue({ flowMode: 1, status: 2 }, { ...order, afterSaleStatus: 1 }), false)
  assert.equal(flow.canIssue({ flowMode: 1, status: 3 }, order), false)
})

test('改选不能丢失原本名额，旧模式不展示候补或自备的专用入口', () => {
  assert.equal(flow.canChooseNew({ flowMode: 0, newRemain: 0 }), false)
  assert.equal(flow.canChooseNew({ flowMode: 0, newRemain: 1 }), true)
  assert.equal(flow.canChooseNew({ flowMode: 1, newRemain: 0, bookType: 2 }), true)
})

test('补订价格以教务选中的版本和后端报价为准，切换新旧不重算小数', () => {
  const choice = { selectionId: 23, newPrice: 42.01, oldPrice: 21.01 }
  assert.equal(flow.supplementPrice(choice, 1), 42.01)
  assert.equal(flow.supplementPrice(choice, 2), 21.01)
  assert.equal(flow.supplementPrice(undefined, 1), null)
})

test('仅旧批次新旧两类都没有余量时展示满额，名单批次允许按实购选新书', () => {
  const card = { flowMode: 0, newRemain: 0, oldRemain: 0 }
  assert.equal(flow.allSeatsTaken(card), true)
  assert.equal(flow.allSeatsTaken({ ...card, oldRemain: 1 }), false)
  assert.equal(flow.allSeatsTaken({ ...card, newRemain: 1 }), false)
  assert.equal(flow.allSeatsTaken({ ...card, flowMode: 1 }), false)
})

test('批次已关闭、截止时间已到或在读数据失效时不可继续支付', () => {
  assert.equal(flow.cardStillOpen({ ...item, batchStatus: 2 }, cutoff - 1), false)
  assert.equal(flow.cardStillOpen({ ...item, batchStatus: 1 }, cutoff), false)
  assert.equal(flow.cardStillOpen({ ...item, batchStatus: 1, deadline: null }, cutoff), false)
  assert.equal(flow.cardStillOpen({ ...item, batchStatus: 1 }, cutoff - 1), true)
})
