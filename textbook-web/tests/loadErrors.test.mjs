import test from 'node:test'
import assert from 'node:assert/strict'
import { errorText, classifyLoadError, describeLoadFailure } from '../src/utils/loadErrors.js'

test('classifies the unbound-class business rejection separately', () => {
  const error = new Error('当前账号未绑定班级，请联系教务')
  assert.equal(classifyLoadError(error), 'UNBOUND_CLASS')
  const view = describeLoadFailure(error, { subject: '待选教材' })
  assert.equal(view.kind, 'UNBOUND_CLASS')
  assert.equal(view.type, 'error')
  assert.match(view.title, /待选教材加载失败/)
  assert.match(view.title, /未绑定班级/)
  assert.match(view.message, /未绑定班级/)
  assert.doesNotMatch(view.title, /网络异常/)
})

test('classifies network and timeout failures separately from business rejections', () => {
  const offline = Object.assign(new Error('Network Error'), { code: 'ERR_NETWORK' })
  const timeout = Object.assign(new Error('timeout of 15000ms exceeded'), { code: 'ECONNABORTED' })
  for (const error of [offline, timeout]) {
    assert.equal(classifyLoadError(error), 'NETWORK')
    const view = describeLoadFailure(error, { subject: '我的教材' })
    assert.equal(view.kind, 'NETWORK')
    assert.match(view.title, /网络异常/)
    assert.doesNotMatch(view.title + view.message, /未绑定班级/)
  }
})

test('uses HTTP error response messages and otherwise falls back to a generic load error', () => {
  const httpError = {
    message: 'Request failed with status code 500',
    response: { status: 500, data: { msg: '服务器繁忙，请稍后再试' } }
  }
  assert.equal(errorText(httpError), '服务器繁忙，请稍后再试')
  assert.equal(classifyLoadError(httpError), 'UNKNOWN')
  const view = describeLoadFailure(httpError, { subject: '我的教材' })
  assert.equal(view.kind, 'UNKNOWN')
  assert.equal(view.type, 'error')
  assert.match(view.title, /我的教材加载失败/)
  assert.match(view.message, /服务器繁忙/)
  assert.doesNotMatch(view.title, /未绑定班级|网络异常/)

  const bare = describeLoadFailure(new Error(''), { subject: '我的教材' })
  assert.equal(bare.kind, 'UNKNOWN')
  assert.match(bare.message, /稍后重试/)
})

test('marks cached refresh failures as warnings that keep showing the last successful result', () => {
  const view = describeLoadFailure(new Error('尚未绑定班级'), { subject: '待选教材', hasCache: true })
  assert.equal(view.type, 'warning')
  assert.equal(view.hasCache, true)
  assert.equal(view.retryable, true)
  assert.match(view.title, /待选教材刷新失败/)
  assert.match(view.title, /未绑定班级/)
  assert.match(view.message, /上次成功加载的结果/)
})
