import assert from 'node:assert/strict'
import { test } from 'node:test'
import { ref } from 'vue'
import { createComparison } from '../src/data/comparison.ts'

const variant = (id, skuId, priceCents = 100, available = true) => ({
  id, skuId, priceCents, available, name: '咖啡' + id, spec: '规格' + skuId,
})
const a = variant('p1', 's1', 119)
const b = variant('p1', 's2', 113)
const c = variant('p2', 's3', 88)
const d = variant('p3', 's4', 55)

function setup(...items) {
  const account = ref('alice')
  const list = createComparison(() => account.value)
  for (const item of items) list.toggle(item)
  return { account, list }
}

test('compare by exact SKU, cap at four, and drop the budget with the final selection', () => {
  const extra = variant('p5', 's5')
  const { list } = setup(a, b, c, d, extra)
  assert.equal(list.entries.value.length, 4)
  assert.equal(list.has(extra), false)
  list.toggle(b)
  assert.ok(list.has(a))
  assert.ok(!list.has(b))
  list.toggle(extra)
  assert.ok(list.has(extra))
  list.budget.value = '8.20'
  for (const item of [a, c, d, extra]) list.remove(item)
  assert.equal(list.budget.value, '')
})

test('one read per product, refreshed cents and checked in-stock rows determine the budget', async () => {
  const { list } = setup(a, b, c)
  const calls = []
  await list.refresh(async id => {
    calls.push(id)
    return id === a.id ? [b, { ...a, priceCents: 120 }] : [c]
  })
  assert.deepEqual(calls, [a.id, c.id])
  assert.equal(list.entries.value[0].current.skuId, a.skuId)
  assert.equal(list.lowest.value, 88)
  assert.equal(list.total.value, 321)
  assert.equal(list.balance.value, undefined)
  list.budget.value = '3.21'
  assert.equal(list.balance.value, 0)
  list.budget.value = '3.2'
  assert.equal(list.balance.value, -1)
  list.entries.value[1].included = false
  assert.equal(list.total.value, 208)
  assert.equal(list.balance.value, 112)
  list.budget.value = '0'
  assert.equal(list.balance.value, -208)
  for (const invalid of ['-1', '0.001', '5e3', 'Infinity', '一百']) {
    list.budget.value = invalid
    assert.equal(list.budgetCents.value, null)
    assert.equal(list.balance.value, undefined)
  }
})

test('distinguish missing, sold out and failed lookups and never count stale prices', async () => {
  const { list } = setup(a, b, c, d)
  await list.refresh(async () => [a, b, c, d])
  await list.refresh(async id => {
    if (id === a.id) return [{ ...b, available: false }]
    if (id === c.id) throw new Error('offline')
    return [d]
  })
  assert.deepEqual(list.entries.value.map(e => e.state), ['missing', 'ready', 'failed', 'ready'])
  assert.equal(list.entries.value[1].current.available, false)
  assert.equal(list.total.value, d.priceCents)
  assert.equal(list.selected.value.length, 1)
  await list.refresh(async () => [])
  assert.equal(list.selected.value.length, 0)
  assert.equal(list.balance.value, undefined)
})

test('a late result cannot override a refresh or restore selections after account changes', async () => {
  const { list, account } = setup(a)
  const old = Promise.withResolvers()
  const previous = list.refresh(() => old.promise)
  await list.refresh(async () => [{ ...a, priceCents: 200 }])
  old.resolve([a])
  await previous
  assert.equal(list.total.value, 200)
  list.budget.value = '7'
  const pending = Promise.withResolvers()
  let signal
  const request = list.refresh((_id, current) => { signal = current; return pending.promise })
  assert.equal(list.balance.value, undefined)
  account.value = 'bob'
  assert.ok(signal.aborted)
  assert.equal(list.budget.value, '')
  assert.deepEqual(list.entries.value, [])
  pending.resolve([a])
  await request
  assert.equal(list.total.value, 0)
  list.toggle(c)
  account.value = undefined
  assert.equal(list.entries.value.length, 0)
})
