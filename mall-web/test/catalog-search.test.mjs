import assert from 'node:assert/strict'
import { test } from 'node:test'
import { alternativeSearches, catalogParams, checkAlternative } from '../src/data/catalogSearch.ts'

test('an alternative removes exactly one optional constraint without changing the original route', () => {
  const fixed = {
    keyword: ' 咖啡 ', minCents: '0', maxCents: '6000', sort: 'price_asc', shop: '820000000000000002',
  }
  const original = Object.freeze({ ...fixed, brand: '12', category: '45', collection: 'new' })
  const choices = alternativeSearches(original)
  assert.deepEqual(choices.map(choice => choice.query), [
    { ...fixed, category: '45', collection: 'new' },
    { ...fixed, brand: '12', collection: 'new' },
    { ...fixed, brand: '12', category: '45' },
  ])
  assert.deepEqual(catalogParams(choices[2].query), {
    q: '咖啡', category: '45', shop: fixed.shop, brand: '12', minCents: '0', maxCents: '6000',
    sort: 'price_asc', recent: false,
  })
})

test('keyword, price, shop and unrecognized collection filters alone never trigger probes', () => {
  assert.deepEqual(alternativeSearches({ keyword: '灯', maxCents: '100', shop: '1', collection: 'other' }), [])
  assert.deepEqual(alternativeSearches({ brand: null, category: ['11', '12'] }), [])
})

const soldOut = { name: '缺货', available: false, priceCents: 5800 }
const inStock = { name: '挂耳咖啡', available: true, priceCents: 5900 }

test('show only an available example and retry only the failed query', async () => {
  const choices = alternativeSearches({ brand: '12', category: '45', collection: 'new', maxCents: '6000' })
  const { signal } = new AbortController()
  const fetchPage = async params => {
    if (!params.brand) return []
    if (!params.category) return [soldOut]
    throw new Error('offline')
  }
  await Promise.all(choices.map(choice => checkAlternative(choice, signal, fetchPage)))
  assert.deepEqual(choices.map(choice => choice.state), ['done', 'done', 'failed'])
  assert.ok(choices.every(choice => choice.example === undefined))
  let attempts = 0
  await Promise.all(choices.map(choice => checkAlternative(choice, signal, async () => {
    attempts++
    return [soldOut, inStock]
  })))
  assert.equal(attempts, 1)
  assert.equal(choices[2].example, inStock)
})

test('do not issue duplicate requests or publish results after route cancellation', async () => {
  const [choice] = alternativeSearches({ brand: '12' })
  const controller = new AbortController()
  const pending = Promise.withResolvers()
  let calls = 0
  const check = () => checkAlternative(choice, controller.signal, () => {
    calls++
    return pending.promise
  })
  const first = check()
  const duplicate = check()
  assert.equal(choice.state, 'loading')
  controller.abort()
  pending.resolve([inStock])
  await Promise.all([first, duplicate])
  assert.equal(calls, 1)
  assert.equal(choice.example, undefined)
})
