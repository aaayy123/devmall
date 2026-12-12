import assert from 'node:assert/strict'
import { test } from 'node:test'
import { ref } from 'vue'
import { createRecentViews } from '../src/data/recentViews.ts'

const visit = skuId => ({ kind: 'record', productId: '820000000000002005', skuId: String(skuId) })
const empty = () => ({ enabled: true, items: [] })
function setup(owner = 'guest', request = () => assert.fail('unexpected server access')) {
  const account = ref(owner)
  const storage = new Map()
  const start = () => createRecentViews(() => account.value, request, () => ({
    getItem: key => storage.get(key) ?? null,
    setItem: (key, value) => storage.set(key, value),
    removeItem: key => storage.delete(key),
  }))
  return { account, storage, start, store: start() }
}

test('guest stores exact SKUs in the tab, most recent first, with no text or identifiers beyond the selection', async () => {
  const { store, storage, start } = setup()
  for (let n = 1; n <= 12; n++) await store.run(visit(n))
  await store.run({ ...visit(4), name: 'sensitive', keyword: 'private text' })
  const restored = start().history.value
  assert.equal(restored.items.length, 10)
  assert.deepEqual(restored.items.map(row => row.skuId), ['4','12','11','10','9','8','7','6','5','3'])
  assert.deepEqual(Object.keys(restored.items[0]).sort(), ['productId', 'skuId', 'viewedAt'])
  assert.doesNotMatch([...storage.values()].join(''), /sensitive|private text/)
  await store.run({ ...visit(4), kind: 'remove' })
  assert.equal(store.history.value.items[0].skuId, '12')
  await store.run({ kind: 'preference', enabled: false })
  await store.run({ kind: 'clear' })
  await store.run(visit(19))
  assert.deepEqual(start().history.value, { enabled: false, items: [] })
})

test('guest entries never transfer on login and paused customers send no SKU', async () => {
  const actions = []
  const { store, account } = setup('guest', async action => {
    actions.push(action)
    return { enabled: false, items: [] }
  })
  await store.run(visit(10))
  account.value = 'customer-a'
  assert.equal(store.history.value, undefined)
  await store.run(visit(11))
  assert.deepEqual(actions, [{ kind: 'read' }])
  account.value = 'guest'
  assert.deepEqual(store.history.value, empty())
})

test('a delayed read and queued writes never publish or execute for a new account', async () => {
  const started = Promise.withResolvers()
  const blocked = Promise.withResolvers()
  const actions = []
  const { store, account } = setup('one', async (action, signal) => {
    actions.push(action.kind)
    if (actions.length > 1) return empty()
    started.resolve(signal)
    return blocked.promise
  })
  const previous = store.run(visit(11))
  const clear = store.run({ kind: 'clear' })
  const signal = await started.promise
  account.value = 'two'
  assert.equal(signal.aborted, true)
  await store.run({ kind: 'read' })
  blocked.resolve({ enabled: true, items: [{ ...visit(10), viewedAt: 100 }] })
  await Promise.all([clear, previous])
  assert.deepEqual(actions, ['read', 'read'])
  assert.deepEqual(store.history.value, empty())
  assert.equal(store.busy.value, false)
})

test('record, subsequent page read and clear run in order across route changes', async () => {
  const actions = []
  const { store } = setup('one', async action => {
    actions.push(action.kind)
    return empty()
  })
  await Promise.all([store.run(visit(1)), store.run({ kind: 'read' }), store.run({ kind: 'clear' })])
  assert.deepEqual(actions, ['read', 'record', 'read', 'clear'])
})

test('unavailable storage leaves a working memory list and disabled guest tracking', async () => {
  const store = createRecentViews(() => 'guest', () => assert.fail(), () => { throw new Error('denied') })
  await store.run(visit(42))
  await store.run({ kind: 'preference', enabled: false })
  await store.run(visit(44))
  assert.equal(store.temporary.value, true)
  assert.deepEqual(store.history.value.items.map(item => item.skuId), ['42'])
})
