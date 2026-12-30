import test from 'node:test'
import assert from 'node:assert/strict'
import * as pricing from '../src/utils/recycleEstimate.js'

test('re-adding a removed book within the same edit restores the original offer', () => {
  const original = { textbookId: 4, quantity: 3, edition: '一版', recyclePrice: 20 }
  const current = { id: 4, edition: '二版', recyclePrice: 25 }
  const restored = pricing.lineForBook(current, [original])
  assert.equal(restored.recyclePrice, 20)
  assert.equal(restored.edition, '一版')
  assert.equal(restored.quantity, 1)
  assert.equal(pricing.lineForBook(current, []).recyclePrice, 25)
  assert.equal(original.quantity, 3)
})
import {
  recycleSubtotalCents,
  computeRecycleEstimate,
  describeRecycleSubmission
} from '../src/utils/recycleEstimate.js'

test('computes local recycle estimates from each row quote snapshot with exact integer cents', () => {
  const estimate = computeRecycleEstimate([
    { recyclePrice: '42.01', quantity: 1, priceSource: 'snapshot' },
    { recyclePrice: '24.96', quantity: 2, priceSource: 'current' }
  ])
  assert.equal(estimate.totalCents, 9193n)
  assert.equal(estimate.totalText, '¥91.93')
  assert.equal(estimate.count, 3)
})

test('exact cents avoid classic floating point drift for subtotals', () => {
  assert.equal(recycleSubtotalCents({ recyclePrice: '0.10', quantity: 3 }), 30n)
  assert.equal(recycleSubtotalCents({ recyclePrice: '24.96', quantity: 3 }), 7488n)
  assert.equal(recycleSubtotalCents({ recyclePrice: '1.005', quantity: 1 }), 101n)
  const estimate = computeRecycleEstimate([{ recyclePrice: '0.10', quantity: 3 }])
  assert.equal(estimate.totalText, '¥0.30')
  assert.equal(estimate.count, 3)
  assert.equal(computeRecycleEstimate([]).totalText, '¥0.00')
})

test('missing quotes contribute zero and are never guessed from another price field', () => {
  assert.equal(recycleSubtotalCents({ price: '50.00', quantity: 2 }), 0n)
  const estimate = computeRecycleEstimate([{ recyclePrice: '15.00', quantity: 1 }, { price: '50.00', quantity: 2 }])
  assert.equal(estimate.totalText, '¥15.00')
})

test('create requests always report normal creation success', () => {
  const result = describeRecycleSubmission({ orderId: undefined, response: { id: 9 }, localTotalCents: 4992n })
  assert.equal(result.kind, 'SAVED')
  assert.match(result.message, /已提交/)
  assert.equal(result.title, undefined)
})

test('edit success when numeric server estimate matches the local shown estimate', () => {
  for (const estimatedAmount of [49.92, '49.92', '49.920']) {
    const result = describeRecycleSubmission({
      orderId: 7,
      response: { id: 7, estimatedAmount },
      localTotalCents: 4992n
    })
    assert.equal(result.kind, 'SAVED')
    assert.equal(result.matches, true)
    assert.match(result.message, /已修改/)
    assert.equal(result.title, undefined)
    assert.equal(result.localText, result.serverText)
  }

  const wholeAmount = describeRecycleSubmission({
    orderId: 8,
    response: { id: 8, estimatedAmount: 50 },
    localTotalCents: 5000n
  })
  assert.equal(wholeAmount.kind, 'SAVED')
  assert.equal(wholeAmount.serverText, '¥50.00')
  assert.equal(wholeAmount.matches, true)
})

test('edit mismatch warns explicitly with both server and prior page estimates', () => {
  const result = describeRecycleSubmission({
    orderId: 7,
    response: { id: 7, estimatedAmount: 49.91 },
    localTotalCents: 4992n
  })
  assert.equal(result.kind, 'MISMATCH')
  assert.match(result.title, /不一致/)
  assert.equal(result.serverText, '¥49.91')
  assert.equal(result.localText, '¥49.92')
  assert.match(result.message, /服务端.*¥49\.91/)
  assert.match(result.message, /提交前页面预计.*¥49\.92/)
  assert.match(result.message, /相差 ¥0\.01/)
  assert.match(result.message, /以服务端.*为准/)
  assert.equal(result.serverCents, 4991n)
  assert.equal(result.localCents, 4992n)
  assert.equal(result.diffCents, 1n)
})

test('edit response without an estimatedAmount keeps legacy success behavior', () => {
  const result = describeRecycleSubmission({ orderId: 7, response: { id: 7 }, localTotalCents: 4992n })
  assert.equal(result.kind, 'SAVED')
  assert.match(result.message, /已修改/)
})
