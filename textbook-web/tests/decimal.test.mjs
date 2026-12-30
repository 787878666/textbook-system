import test from 'node:test'
import assert from 'node:assert/strict'
import { toCents, formatCents, formatYuan } from '../src/utils/decimal.js'

test('converts server decimal strings and numbers to integer cents without floating math', () => {
  assert.equal(toCents('42.01'), 4201n)
  assert.equal(toCents(42.01), 4201n)
  assert.equal(toCents('42.1'), 4210n)
  assert.equal(toCents('42'), 4200n)
  assert.equal(toCents('0'), 0n)
  assert.equal(toCents(0), 0n)
  assert.equal(toCents(' 24.96 '), 2496n)
})

test('rounds extra decimal places HALF_UP using integer arithmetic', () => {
  assert.equal(toCents('21.005'), 2101n)
  assert.equal(toCents('24.994'), 2499n)
  assert.equal(toCents('24.995'), 2500n)
  assert.equal(toCents('-1.005'), -101n)
})

test('rejects missing or malformed prices instead of guessing a value', () => {
  for (const value of [null, undefined, '', 'abc', '12,34', NaN, Infinity, '1e3']) {
    assert.equal(toCents(value), null)
  }
})

test('formats cents and yuan with exactly two decimals', () => {
  assert.equal(formatCents(4201n), '42.01')
  assert.equal(formatCents(2496n), '24.96')
  assert.equal(formatCents(-101n), '-1.01')
  assert.equal(formatCents(null), '—')
  assert.equal(formatYuan('42.01'), '¥42.01')
  assert.equal(formatYuan('0'), '¥0.00')
  assert.equal(formatYuan(null), '—')
  assert.equal(formatYuan('bad', { fallback: '未报价' }), '未报价')
})
