import assert from 'node:assert/strict'
import { test } from 'node:test'
import { feedbackSummary } from '../src/data/storeGuides.ts'

test('no feedback is distinct from zero helpful ratings', () => {
  assert.equal(feedbackSummary([]).percent, null)
  assert.equal(feedbackSummary([{ rating: 2, reason: null, total: 8 }]).percent, 0)
})

test('calculates helpful share and sorts unresolved reasons by frequency', () => {
  const summary = feedbackSummary([
    { rating: 2, reason: 'OUTDATED', total: 2 },
    { rating: 1, reason: null, total: 7 },
    { rating: 2, reason: null, total: 3 },
  ])
  assert.equal(summary.total, 12)
  assert.equal(summary.unresolved, 5)
  assert.equal(summary.percent, 58)
  assert.deepEqual(summary.reasons, [{ label: '未选择原因', count: 3 }, { label: '信息过时', count: 2 }])
})
