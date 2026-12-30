import test from 'node:test'
import assert from 'node:assert/strict'
import { createLatestGate, createKeyedSingleFlight } from '../src/utils/asyncGuards.js'

test('latest gate marks only the most recently started load as current', () => {
  const gate = createLatestGate()
  const first = gate.begin()
  assert.equal(first(), true)
  const second = gate.begin()
  assert.equal(first(), false)
  assert.equal(second(), true)
  const third = gate.begin()
  assert.equal(second(), false)
  assert.equal(third(), true)
})

test('single flight skips duplicate work for the same key and releases after completion', async () => {
  let release
  const pending = new Promise((resolve) => { release = resolve })
  let calls = 0
  const snapshots = []
  const guard = createKeyedSingleFlight((keys) => snapshots.push([...keys]))

  const first = guard.run('order:1', async () => {
    calls += 1
    await pending
    return 'paid'
  })
  const duplicate = await guard.run('order:1', async () => {
    calls += 1
    return 'should-not-run'
  })

  assert.equal(guard.isBusy('order:1'), true)
  assert.deepEqual(duplicate, { started: false, value: undefined })
  assert.equal(calls, 1)
  assert.deepEqual(snapshots[0], ['order:1'])

  release()
  assert.deepEqual(await first, { started: true, value: 'paid' })
  assert.equal(guard.isBusy('order:1'), false)
  assert.deepEqual(snapshots.at(-1), [])

  assert.deepEqual(await guard.run('order:1', async () => 'again'), { started: true, value: 'again' })
})

test('different keys run concurrently while each key stays single-flight', async () => {
  let releaseFirst
  let releaseSecond
  const firstTask = new Promise((resolve) => { releaseFirst = resolve })
  const secondTask = new Promise((resolve) => { releaseSecond = resolve })
  let started = 0
  const guard = createKeyedSingleFlight()

  const first = guard.run('choose:1', async () => { started += 1; await firstTask; return 1 })
  const second = guard.run('choose:2', async () => { started += 1; await secondTask; return 2 })
  assert.equal(started, 2)
  assert.equal(guard.isBusy('choose:1'), true)
  assert.equal(guard.isBusy('choose:2'), true)

  releaseSecond()
  assert.equal((await second).value, 2)
  assert.equal(guard.isBusy('choose:1'), true)
  releaseFirst()
  assert.equal((await first).value, 1)
  assert.equal(guard.isBusy('choose:1'), false)
})

test('a rejected task still releases its key', async () => {
  const guard = createKeyedSingleFlight()
  await assert.rejects(guard.run('order:9', async () => { throw new Error('boom') }), /boom/)
  assert.equal(guard.isBusy('order:9'), false)
  assert.equal((await guard.run('order:9', async () => 'recovered')).value, 'recovered')
})
