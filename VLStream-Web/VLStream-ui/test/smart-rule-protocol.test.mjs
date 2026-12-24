import assert from 'node:assert/strict'
import test from 'node:test'
import {
  SMART_EVENT_CATALOG,
  SMART_EVENT_CATEGORIES,
  SMART_PRESET_EVENT_CATALOG,
  buildNewSmartRule,
  buildQuickFullGeometry,
  buildSmartCatalogCards,
  eventMatchesCategory,
  testInstructionForEvent,
  validateAndNormalizeSmartConfig,
  validateSmartGeometry,
  validateSmartSchedule
} from '../src/utils/smartRuleProtocol.mjs'

const fullCaps = {
  configuration_supported: true,
  execution_supported: true,
  max_rules: 24,
  max_enabled_rules: 8,
  max_concurrent_models: 2,
  execution_event_types: SMART_EVENT_CATALOG.filter(e => !e.draftOnly).map(e => e.id),
  builtin_face_model_id: 'builtin-face-detection',
  builtin_person_vehicle_model_id: 'builtin-person-vehicle-6cls',
  builtin_ppe_suite_model_id: 'builtin-ppe-suite',
  builtin_fire_smoke_model_id: 'builtin-fire-smoke',
  builtin_behavior_suite_model_id: 'builtin-behavior-suite',
  builtin_kitchen_suite_model_id: 'builtin-kitchen-suite',
  builtin_facility_safety_model_id: 'builtin-facility-safety'
}

test('catalog keeps 50 protocol types, exposes 48 preset cards, and supports smart_campus cross-category', () => {
  assert.equal(SMART_EVENT_CATALOG.length, 50)
  assert.equal(SMART_PRESET_EVENT_CATALOG.length, 48)
  assert.equal(SMART_EVENT_CATEGORIES.length, 7)

  const primaryCounts = SMART_EVENT_CATEGORIES
    .filter(c => c.id !== 'all' && c.id !== 'smart_campus')
    .map(c => SMART_PRESET_EVENT_CATALOG.filter(item => item.category === c.id).length)
  assert.deepEqual(primaryCounts, [22, 6, 7, 6, 7])

  const campusCount = SMART_PRESET_EVENT_CATALOG.filter(item => eventMatchesCategory(item, 'smart_campus')).length
  assert.equal(campusCount, 26)
  assert.equal(SMART_PRESET_EVENT_CATALOG.filter(item => eventMatchesCategory(item, 'all')).length, 48)

  const flowRule = buildNewSmartRule('passenger_flow', { ...fullCaps, people_flow_region_supported: true })
  assert.equal(flowRule.parameters.counting_mode, 'region')
  assert.equal(flowRule.parameters.flow_shape, 'polygon')
  assert.equal(flowRule.parameters.geometry.points.length, 4)
  assert.match(testInstructionForEvent('line_crossing'), /警戒线/)
})

test('enforces ordinary_ prefix, revision upper bound, rule/enabled/model limits', () => {
  const bad = buildNewSmartRule('motion_detection', fullCaps)
  bad.id = 'ordinary_motion'
  assert.throws(() => validateAndNormalizeSmartConfig({ revision: 0, rules: [bad] }, fullCaps), /ordinary_/)
  assert.throws(() => validateAndNormalizeSmartConfig({ revision: 1000000000, rules: [] }, fullCaps), /1000000000/)

  const tooMany = Array.from({ length: 25 }, (_, i) => {
    const r = buildNewSmartRule('motion_detection', fullCaps)
    r.id = `r-${i}`
    return r
  })
  assert.throws(() => validateAndNormalizeSmartConfig({ revision: 1, rules: tooMany }, fullCaps), /24/)

  const nineEnabled = Array.from({ length: 9 }, (_, i) => {
    const r = buildNewSmartRule('motion_detection', fullCaps)
    r.id = `m-${i}`
    r.enabled = true
    return r
  })
  assert.throws(() => validateAndNormalizeSmartConfig({ revision: 1, rules: nineEnabled }, fullCaps), /8/)

  const r1 = buildNewSmartRule('face_detection', fullCaps)
  const r2 = buildNewSmartRule('no_helmet', fullCaps)
  const r3 = buildNewSmartRule('fire', fullCaps)
  r1.enabled = true
  r2.enabled = true
  r3.enabled = true
  assert.throws(() => validateAndNormalizeSmartConfig({ revision: 1, rules: [r1, r2, r3] }, fullCaps), /2 个/)
})

test('validates geometry constraints across line, rect, convex polygon, and directional flow', () => {
  assert.throws(() => validateSmartGeometry({ points: [{ x: 0.1, y: 0.1 }, { x: 0.12, y: 0.1 }] }, 'line_crossing'), /过短/)
  assert.doesNotThrow(() => validateSmartGeometry({ points: [{ x: 0.1, y: 0.5 }, { x: 0.9, y: 0.5 }] }, 'line_crossing'))

  const rotatedQuad = {
    points: [{ x: 0.1, y: 0.1 }, { x: 0.8, y: 0.2 }, { x: 0.9, y: 0.9 }, { x: 0.1, y: 0.8 }]
  }
  assert.throws(() => validateSmartGeometry(rotatedQuad, 'object_left'), /轴对齐/)

  const concaveL = {
    points: [
      { x: 0.1, y: 0.1 }, { x: 0.6, y: 0.1 }, { x: 0.6, y: 0.4 },
      { x: 0.9, y: 0.4 }, { x: 0.9, y: 0.9 }, { x: 0.1, y: 0.9 }
    ]
  }
  assert.throws(() => validateSmartGeometry(concaveL, 'region_intrusion'), /凸多边形/)
  assert.doesNotThrow(() => validateSmartGeometry(concaveL, 'passenger_flow', 'directional', 'polygon'))
})

test('enforces audio constraints, schedules, whitelists, and catalog cards', () => {
  const audio = buildNewSmartRule('audio_anomaly_detection', fullCaps)
  audio.enabled = true
  audio.parameters.low_level_enabled = true
  audio.parameters.low_level_dbfs = -55
  audio.parameters.low_level_seconds = 10
  assert.doesNotThrow(() => validateAndNormalizeSmartConfig({ revision: 1, rules: [audio] }, fullCaps))

  audio.linkage_mode.upload_center = true
  assert.throws(() => validateAndNormalizeSmartConfig({ revision: 1, rules: [audio] }, fullCaps), /联动/)

  assert.throws(() => validateSmartSchedule({
    frequency: '每天',
    anchor_date: '2026-12-23',
    time_periods: [{ start: '08:00', end: '12:00' }, { start: '11:00', end: '14:00' }]
  }), /重叠/)

  assert.doesNotThrow(() => validateSmartSchedule({
    frequency: '每周',
    anchor_date: '2026-12-23',
    time_periods: [[{ weekday: 1 }, { start: '00:00', end: '24:00' }]]
  }))

  const customBad = buildNewSmartRule('no_helmet', fullCaps, 'custom-om')
  customBad.model_id = 'custom-om'
  customBad.parameters.class_ids = [0]
  customBad.parameters.class_names = ['helmet_on']
  customBad.enabled = true
  assert.throws(() => validateAndNormalizeSmartConfig({ revision: 1, rules: [customBad] }, fullCaps), /白名单/)

  const hotWork = buildNewSmartRule('unattended_hot_work', fullCaps, 'custom-hw')
  hotWork.model_id = 'custom-hw'
  hotWork.parameters.class_ids = [0, 1]
  hotWork.parameters.class_names = ['FIRE_SPARK', 'person']
  hotWork.enabled = true
  assert.doesNotThrow(() => validateAndNormalizeSmartConfig({ revision: 1, rules: [hotWork] }, fullCaps))

  const cards = buildSmartCatalogCards({
    revision: 43,
    capabilities: fullCaps,
    rules: [buildNewSmartRule('region_intrusion', fullCaps)],
    runtime: []
  })
  assert.equal(cards.length, 48)
  assert.equal(cards.some(c => c.id === 'structured_detection' || c.id === 'face_recognition'), false)
  const intrusion = cards.find(c => c.id === 'region_intrusion')
  assert.equal(intrusion.canQuickToggle, true)
  assert.equal(intrusion.rules.length, 1)
})

test('buildQuickFullGeometry produces valid full-frame rect, centered line, or empty audio geometry', () => {
  for (const [type, mode, shape, expectedLen] of [
    ['face_detection', null, null, 4],
    ['region_intrusion', null, null, 4],
    ['motion_detection', null, null, 4],
    ['object_left', null, null, 4],
    ['line_crossing', null, null, 2],
    ['passenger_flow', null, null, 2],
    ['passenger_flow', 'region', null, 4],
    ['passenger_flow', 'directional', 'line', 2],
    ['passenger_flow', 'directional', 'polygon', 4],
    ['audio_anomaly_detection', null, null, 0]
  ]) {
    const geom = buildQuickFullGeometry(type, mode, shape)
    assert.equal(geom.points.length, expectedLen, `${type}/${mode}/${shape}`)
    assert.doesNotThrow(() => validateSmartGeometry(geom, type, mode, shape), `${type}/${mode}/${shape}`)
  }
  const rect = buildQuickFullGeometry('face_detection')
  assert.deepEqual(rect.points, [
    { x: 0.02, y: 0.025 },
    { x: 0.98, y: 0.025 },
    { x: 0.98, y: 0.975 },
    { x: 0.02, y: 0.975 }
  ])
  const line = buildQuickFullGeometry('line_crossing')
  assert.deepEqual(line.points, [
    { x: 0.15, y: 0.5 },
    { x: 0.85, y: 0.5 }
  ])
})
