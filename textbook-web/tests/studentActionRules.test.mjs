import test from 'node:test'
import assert from 'node:assert/strict'
import * as orders from '../src/utils/studentOrders.js'

test('both kinds require a current seat, except a seat the student already has', () => {
  const offer = { newRemain: 0, oldRemain: 1 }
  assert.equal(orders.hasSeat(offer, 1), false)
  assert.equal(orders.hasSeat(offer, 2), true)
  assert.equal(orders.hasSeat(offer, 1, 1), true)
  assert.equal(orders.hasSeat({ newRemain: 1, oldRemain: 0 }, 2, 1), false)
  assert.equal(orders.hasSeat(null, 1), false)
})

test('a stale or expired unpaid record is not actionable', () => {
  const record = { actionable: true, deadline: '2026-12-29T10:00:00' }
  const cutoff = Date.parse('2026-12-29T10:00:00+08:00')
  assert.equal(orders.canAct(record, cutoff - 1, false), true)
  assert.equal(orders.canAct(record, cutoff, false), false)
  assert.equal(orders.canAct(record, cutoff - 1, true), false)
})
