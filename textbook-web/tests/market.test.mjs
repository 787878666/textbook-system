import { test } from 'node:test'
import assert from 'node:assert/strict'
import { filterBooks, tradeActions, versionWarning } from '../src/utils/market.js'

const book = { title: '算法导论', isbn: '9781234567890', edition: '第3版', course: '算法', price: '10.20', campus: '主校区', quality: '八成新' }
test('筛选同时限定课程、版次、成色、校区和价格，ISBN 忽略分隔符', () => {
  const query = { q: '978-1234567890', course: '算法', edition: '3', campus: '主校区', quality: '八成新', min: '10.20', max: '10.20' }
  const books = [book, ...Object.entries({course:'编程', edition:'第2版', campus:'东校区', quality:'九成新', price:'10.21', isbn:'9781234567891'}).map(([k,v]) => ({...book,[k]:v}))]
  assert.deepEqual(filterBooks(books,query), [book])
  assert.equal(filterBooks(books,{q:'导论'}).length, books.length)
  assert.deepEqual(filterBooks([book],{min:'10.21'}), [])
})
test('购书入口保留推荐版本用于提醒', () => {
  assert.equal(versionWarning(book,{isbn:book.isbn,edition:book.edition}),false)
  assert.equal(versionWarning(book,{isbn:book.isbn,edition:'第4版'}),true)
  assert.equal(versionWarning(book,{isbn:'9781234567899'}),true)
})
test('交付后仅买家可收书，冻结和完成时不显示交易操作', () => {
  assert.deepEqual(tradeActions({status:'RESERVED',selling:1}), ['deliver','cancel','dispute'])
  assert.deepEqual(tradeActions({status:'DELIVERED',selling:0}), ['receive','dispute'])
  assert.deepEqual(tradeActions({status:'DELIVERED',selling:1}), ['dispute'])
  assert.deepEqual(tradeActions({status:'RESERVED',frozen:1}), [])
  assert.deepEqual(tradeActions({status:'SOLD'}), [])
})
