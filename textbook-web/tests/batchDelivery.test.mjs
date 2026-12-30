import test from 'node:test'
import assert from 'node:assert/strict'
import { describeBatchDeliverySuccess, describeBatchDeliveryFailure } from '../src/utils/batchDelivery.js'

test('success shows the actual whole-batch success count', () => {
  const result = describeBatchDeliverySuccess({ total: 5, success: 5, fail: 0, failures: [] })
  assert.equal(result.type, 'success')
  assert.match(result.title, /成功/)
  assert.match(result.message, /5 本/)
  assert.equal(result.successCount, 5)
  assert.doesNotMatch(result.title + result.message, /失败|部分/)
})

test('success with zero eligible records reports zero, not an invented count', () => {
  const result = describeBatchDeliverySuccess({ total: 0, success: 0, fail: 0, failures: [] })
  assert.equal(result.type, 'success')
  assert.match(result.message, /成功发放 0 本/)
  assert.equal(result.successCount, 0)
})

test('a partial-looking success payload is never presented as partial or full success', () => {
  const result = describeBatchDeliverySuccess({ success: 3, fail: 1, failures: ['库存不足'] })
  assert.equal(result.type, 'error')
  assert.doesNotMatch(result.title + result.message, /成功\s*[1-9]|已发放\s*[1-9]|部分成功/)
  assert.match(result.message, /核对/)
})

test('business rejection displays the server rollback message and zero successes', () => {
  const serverMsg = '批量发放失败：库存不足，整批已回滚，成功 0 本'
  const result = describeBatchDeliveryFailure(new Error(serverMsg))
  assert.equal(result.type, 'error')
  assert.match(result.title, /整批已回滚/)
  assert.match(result.title, /成功 0 本/)
  assert.match(result.message, /整批已回滚/)
  assert.match(result.message, /成功 0 本/)
  assert.match(result.message, /核对/)
  assert.doesNotMatch(result.title + result.message, /成功\s*[1-9]|已发放\s*[1-9]|部分成功/)
})

test('failure without a server message still reports rollback and zero successes', () => {
  const result = describeBatchDeliveryFailure({ message: '操作失败' })
  assert.equal(result.type, 'error')
  assert.match(result.title, /整批已回滚/)
  assert.match(result.title, /成功 0 本/)
  assert.match(result.message, /核对/)
})

test('network failures do not claim rollback or success and ask for verification', () => {
  const error = Object.assign(new Error('Network Error'), { code: 'ERR_NETWORK' })
  const result = describeBatchDeliveryFailure(error)
  assert.equal(result.type, 'error')
  assert.match(result.title, /结果未确认/)
  assert.match(result.message, /核对/)
  assert.doesNotMatch(result.title + result.message, /已回滚|成功\s*[1-9]|已发放\s*[1-9]|部分成功/)
})
