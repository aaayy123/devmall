import assert from 'node:assert/strict'
import { test } from 'node:test'
import { restockEstimate } from '../src/data/stockPlan.ts'

test('reservation scenarios bound the replenishment gap without changing actual balances', () => {
  const stock = Object.freeze({ availableQty: 2, reservedQty: 6 })
  assert.deepEqual(restockEstimate(stock, 10, 0), { released: 0, quantity: 8, minimum: 2, maximum: 8 })
  assert.deepEqual(restockEstimate(stock, 10, 50), { released: 3, quantity: 5, minimum: 2, maximum: 8 })
  assert.deepEqual(restockEstimate(stock, 10, 100), { released: 6, quantity: 2, minimum: 2, maximum: 8 })
})

test('only whole released units count, and meeting the target requires no replenishment', () => {
  const stock = { availableQty: 0, reservedQty: 3 }
  assert.equal(restockEstimate(stock, 2, 50).quantity, 1)
  assert.equal(restockEstimate(stock, 2, 100).quantity, 0)
  assert.equal(restockEstimate({ availableQty: 12, reservedQty: 0 }, 10, 0).quantity, 0)
  assert.equal(restockEstimate({ availableQty: 0, reservedQty: 0 }, 10, 100).quantity, 10)
})

test('release percentage preserves whole units near the database capacity limit', () => {
  const stock = { availableQty: 0, reservedQty: 8_999_999_999_999_999 }
  assert.equal(restockEstimate(stock, 9_000_000_000_000_000, 90).released, 8_099_999_999_999_999)
})
