import test from 'node:test'
import assert from 'node:assert/strict'
import { DEFAULT_COLLAPSE_LIMITS, computeCollapsibleSlice } from '../src/utils/iotTableCollapse.mjs'

test('default collapse limits match UI specification', () => {
  assert.deepEqual(DEFAULT_COLLAPSE_LIMITS, {
    properties: 10,
    events: 6,
    shadowProperties: 10,
    services: 8
  })
})

test('handles empty and non-array inputs safely', () => {
  for (const input of [null, undefined, [], 'not-array']) {
    const view = computeCollapsibleSlice(input, { limit: 10 })
    assert.deepEqual(view.visibleItems, [])
    assert.equal(view.total, 0)
    assert.equal(view.hiddenCount, 0)
    assert.equal(view.canCollapse, false)
    assert.equal(view.isExpanded, true)
    assert.equal(view.forceExpand, false)
    assert.equal(view.limit, 10)
  }
})

test('does not collapse when item count is at or below limit', () => {
  const rows = Array.from({ length: 6 }, (_, i) => ({ identifier: `ev_${i}` }))
  const view = computeCollapsibleSlice(rows, { limit: 6, expanded: false })
  assert.equal(view.visibleItems.length, 6)
  assert.equal(view.hiddenCount, 0)
  assert.equal(view.canCollapse, false)
  assert.equal(view.isExpanded, true)
})

test('collapses rows beyond limit by default and expands on toggle', () => {
  const rows = Array.from({ length: 51 }, (_, i) => ({ identifier: `p_${i}` }))
  const collapsed = computeCollapsibleSlice(rows, { limit: 10, expanded: false })
  assert.equal(collapsed.visibleItems.length, 10)
  assert.equal(collapsed.visibleItems[0].identifier, 'p_0')
  assert.equal(collapsed.visibleItems[9].identifier, 'p_9')
  assert.equal(collapsed.total, 51)
  assert.equal(collapsed.hiddenCount, 41)
  assert.equal(collapsed.canCollapse, true)
  assert.equal(collapsed.isExpanded, false)

  const expanded = computeCollapsibleSlice(rows, { limit: 10, expanded: true })
  assert.equal(expanded.visibleItems.length, 51)
  assert.equal(expanded.hiddenCount, 0)
  assert.equal(expanded.canCollapse, true)
  assert.equal(expanded.isExpanded, true)
})

test('forceExpand overrides collapsed state during search filtering', () => {
  const rows = Array.from({ length: 15 }, (_, i) => ({ identifier: `svc_${i}` }))
  const view = computeCollapsibleSlice(rows, { limit: 8, expanded: false, forceExpand: true })
  assert.equal(view.visibleItems.length, 15)
  assert.equal(view.hiddenCount, 0)
  assert.equal(view.canCollapse, true)
  assert.equal(view.isExpanded, true)
  assert.equal(view.forceExpand, true)
})

test('invalid or non-positive limits fall back to 10', () => {
  const rows = Array.from({ length: 12 }, (_, i) => ({ identifier: `x_${i}` }))
  for (const badLimit of [0, -5, NaN, undefined, 'abc']) {
    const view = computeCollapsibleSlice(rows, { limit: badLimit })
    assert.equal(view.limit, 10)
    assert.equal(view.visibleItems.length, 10)
    assert.equal(view.hiddenCount, 2)
  }
})
