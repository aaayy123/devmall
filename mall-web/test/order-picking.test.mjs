import assert from 'node:assert/strict'
import { test } from 'node:test'
import {
  canExportPicking, fillPickingSelection, pickableIds, pickingSections, pickingText,
} from '../src/data/orderPicking.ts'

const skuId = '820000000000001022'
const line = { skuId, name: '便携\n杯', spec: '白色\t大号', quantity: 2 }
const sample = {
  checkedAt: 1735696900000, totalQuantity: 3, duplicates: 0, excluded: [],
  summary: [{ ...line, quantity: 3, orderCount: 2 }],
  packs: [
    { orderId: '880000000000000001', quantity: 2, items: [line] },
    { orderId: '880000000000000002', quantity: 1, items: [{ ...line, quantity: 1 }] },
  ],
}

test('only eligible, distinct order IDs are selected, preserving earlier picks within the batch limit', () => {
  const ids = Array.from({ length: 23 }, (_, n) => String(880000000000000001n + BigInt(n)))
  const eligible = pickableIds([
    { id: '77', status: 30 }, { id: '78', status: 10 },
    ...ids.map(id => ({ id, status: 20 })), { id: ids[0], status: 20 },
  ])
  assert.deepEqual(eligible, ids)
  assert.deepEqual(fillPickingSelection(['77', ids[22], ids[22]], eligible), [ids[22], ...ids.slice(0, 19)])
})

test('a changed order blocks copying and printing even when SKU counts are unchanged', () => {
  const fresh = structuredClone(sample)
  fresh.checkedAt++
  assert.equal(canExportPicking(sample, fresh), true)
  fresh.packs[0].orderId = '880000000000000003'
  assert.equal(canExportPicking(sample, fresh), false)
  const excluded = { ...sample, excluded: [{ orderId: '4', reason: 'STATUS_CHANGED' }] }
  assert.equal(canExportPicking(excluded, sample), false)
  assert.equal(canExportPicking(sample, excluded), false)
  assert.equal(canExportPicking(sample, { ...sample, packs: [] }), false)
  assert.equal(canExportPicking(sample, { ...sample, summary: [] }), false)
})

test('copy and print use the same summary and per-order lines with full IDs and single-line labels', () => {
  const sections = pickingSections(sample)
  const text = pickingText(sample)
  assert.equal(text, sections.map(group => group.join('\n')).join('\n\n'))
  assert.match(text, /2 笔订单 · 1 个规格 · 3 件/)
  assert.match(sections[1][1], /SKU 820000000000001022  便携 杯 · 白色 大号  × 3  （2 单）/)
  assert.match(sections[3][0], /880000000000000001  共 2 件/)
  assert.match(sections[4][0], /880000000000000002  共 1 件/)
  assert.ok(sections.flat().every(row => !/[\t\r\n]/.test(row)))
})
