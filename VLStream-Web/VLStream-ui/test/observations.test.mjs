import test from 'node:test'
import { readFileSync } from 'node:fs'
import { LANGUAGES } from '../src/i18n/languages.js'
import { observationEnglish } from '../src/i18n/uiEnglish.js'
import { phraseCatalog, reviewedPhrases } from '../src/i18n/catalog.js'
import assert from 'node:assert/strict'
import {
  angleText, genericProperties, levels, mediaRowKey, polar, sampleState, sectorPath, trend, withoutRestrictedCameras
} from '../src/utils/observationView.mjs'
import { buildNewSmartRule, verifySmartReadback } from '../src/utils/smartRuleProtocol.mjs'

const measurement = (sampledMs, dbfs, dba, status = 'ok') => ({
  sampledMs, window_ms: 1000, channels: [{ channel: 1, status, rms_dbfs: dbfs, laeq_dba: dba }]
})

test('reports distinguish zero, a gap, a reset, a baseline and a disconnected source', () => {
  const empty = { sampledMs: 1000, enter_count: 0, leave_count: 0, observed: true }
  assert.equal(sampleState(empty, true, 2000, 3), 'ok')
  assert.equal(sampleState({ ...empty, observed: false }, true, 2000, 3), 'no_sample')
  for (const reason of ['reset', 'baseline', 'gap']) {
    assert.equal(sampleState({ ...empty, observed: false, reason }, true, 2000, 3), reason)
  }
  assert.equal(sampleState(empty, false, 2000, 3), 'offline')
  assert.equal(sampleState(null, true, 2000, 3), 'no_sample')
})

test('six microphones yield one direction, including 0, and stale pointers disappear after 3 seconds', () => {
  const doa = { sampledMs: 1000, doa_valid: true, relative_angle: 0 }
  assert.equal(angleText(doa), '0°')
  assert.equal(sampleState(doa, true, 4000, 3), 'ok')
  assert.equal(sampleState(doa, true, 4001, 3), 'stale')
  doa.doa_valid = false
  assert.equal(sampleState(doa, true, 1200, 3), 'invalid')
  assert.equal(angleText(doa), '')
})

test('compass directions and sectors use the device face and handle wrapping', () => {
  for (const [angle, x, y] of [[0, 100, 28], [90, 172, 100], [180, 100, 172], [270, 28, 100]]) {
    assert.deepEqual(polar(angle, 72).map(Math.round), [x, y])
  }
  assert.ok(polar(359, 72)[0] < 100)
  assert.match(sectorPath(345, 30), /A72 72 0 0 1/)
  assert.match(sectorPath(30, 345), /A72 72 0 1 1/)
  assert.equal(angleText({ doa_valid: true, sector: { name: 'A' }, relative_start: 345, relative_end: 30 }), 'A · 345°–30°')
})

test('missing channels, uncalibrated values and hardware faults cannot inherit earlier values', () => {
  const rows = levels({ channels: [
    { channel: 7, status: 'ok', rms_dbfs: 0, laeq_dba: 40 },
    { channel: 5, status: 'fault', rms_dbfs: -3, laeq_dba: 40 },
    { channel: 2, status: 'uncalibrated', rms_dbfs: -32, laeq_dba: 60 }
  ] })
  assert.equal(rows.length, 7)
  assert.deepEqual(rows[1], { channel: 2, status: 'uncalibrated', dbfs: -32, dba: null })
  assert.deepEqual(rows[4], { channel: 5, status: 'fault', dbfs: null, dba: null })
  assert.equal(rows[0].status, 'no_sample')
  assert.equal(rows[6].dbfs, 0)
  for (const state of ['stale', 'offline']) {
    assert.ok(levels(measurement(0, -4, 90), state).every(row => row.dbfs == null && row.dba == null))
  }
})

test('history separates units and breaks lines at absent samples, failed sensors and time gaps', () => {
  const items = [
    measurement(9000, 0, 58), measurement(5000, -4, 54), measurement(2000, -5, 51, 'uncalibrated'),
    measurement(1000, -6, 50), measurement(4000, -2, 52, 'fault'), measurement(3000, -3, 52)
  ]
  const values = unit => trend(items, 1, unit).map(group => group.map(p => p.y))
  assert.deepEqual(values('dbfs'), [[-6, -5, -3], [-4], [0]])
  assert.deepEqual(values('dba'), [[50], [52], [54], [58]])
  assert.deepEqual(trend(items, 7, 'dba'), [])
  assert.equal(items[0].sampledMs, 9000)
})

test('raw shadow readings never duplicate stale audio values on a live panel', () => {
  const props = ['mic1_dbfs', 'mic2_status', 'mic7_dba', 'doa_valid', 'doa_angle', 'doa_sector',
    'doa_sampled_at', 'sampled_at', 'temperature'].map(identifier => ({ identifier }))
  assert.equal(genericProperties(props, {}), props)
  assert.deepEqual(genericProperties(props, { observations: true }), [{ identifier: 'temperature' }])
})

test('media checks cover direct requests, the square, cloud analysis, recording and monitoring', () => {
  for (const url of ['/vlstream/device/82/preview', '/vlstream/device/82/square-preview',
    '/vlstream/device/82/streams', '/vlstream/device/82/square-streams', '/video/cloud-ai/sources/VLSTREAM/82']) {
    assert.equal(mediaRowKey({ url }), 'row#82')
  }
  for (const url of ['/video/cloud-ai/grants', '/video/cloud-ai/previews']) {
    assert.equal(mediaRowKey({ url, method: 'POST', data: { protocol: 'VLSTREAM', deviceRowId: 82 } }), 'row#82')
    assert.equal(mediaRowKey({ url, method: 'POST', data: { protocol: 'ONVIF', deviceRowId: 82 } }), '')
  }
  for (const url of ['/vlstream/device/82/detail', '/vlstream/device/82/firmware-upgrades',
    '/vlstream/device/list', '/video/cloud-ai/sources/ONVIF/82']) assert.equal(mediaRowKey({ url }), '')
})

test('a different protocol or business identifier cannot collide with a WVP row number', () => {
  const normal = { deviceId: '82', sources: [{ protocol: 'VLSTREAM', rowId: '99' }] }
  const other = { deviceId: 'other', sources: [{ protocol: 'ONVIF', rowId: '82' }] }
  const restricted = { deviceId: 'hidden', sources: [{ protocol: 'VLSTREAM', rowId: 82 }] }
  assert.deepEqual(withoutRestrictedCameras([normal, other, restricted], new Set(['row#82'])), [normal, other])
  assert.deepEqual(withoutRestrictedCameras([normal, other, restricted], new Set(['hidden'])), [normal, other])
})

test('full Smart readback preserves other rules, revision, numeric coordinates and direction', () => {
  const rule = buildNewSmartRule('passenger_flow', {})
  rule.id = 'gate-01'
  rule.parameters.counting_mode = 'directional'
  rule.parameters.flow_shape = 'line'
  rule.parameters.geometry.points = [{ x: .21, y: .33 }, { x: .75, y: .33 }]
  const rules = [rule, { ...rule, id: 'other' }]
  const saved = { revision: 13, saved: true }
  const reply = { revision: 13, rules: structuredClone(rules).reverse() }
  reply.rules[0].parameters.geometry.points[0].x = '0.21'
  assert.equal(verifySmartReadback({ rules }, saved, reply), reply)
  assert.throws(() => verifySmartReadback({ rules }, saved, { ...reply, revision: 14 }))
  assert.throws(() => verifySmartReadback({ rules }, saved, { ...reply, rules: [rule] }))
  reply.rules[1].parameters.geometry.points.reverse()
  assert.throws(() => verifySmartReadback({ rules }, saved, reply))
})

test('new observation keys are available for the whole registry, including English and Italian direction labels', async () => {
  for (const lang of LANGUAGES) {
    if (lang.code === 'zh-CN' || lang.catalogAlias) continue
    const dict = lang.code === 'en-US' ? phraseCatalog[lang.code]
      : (await import('../src/i18n/locales/' + lang.dictionary + '.js')).default
    for (const key of Object.keys(observationEnglish)) {
      assert.ok(dict[key]?.trim() || reviewedPhrases[lang.code]?.has(key), lang.code + ' ' + key)
      if (!['zh-TW', 'ja-JP'].includes(lang.code) && dict[key]) assert.doesNotMatch(dict[key], /[\u3400-\u9fff]/)
    }
    if (lang.code === 'it-IT') assert.deepEqual([dict.正前方, dict.正后方], ['Fronte', 'Retro'])
  }
})

test('a restricted second listing cannot reappear through the gateway catalog or its counters', async () => {
  const src = readFileSync(new URL('../src/api/videoDeviceCatalog.js', import.meta.url), 'utf8')
    .replace(/^import .*$/gm, '').replace('export const', 'const')
  const load = new Function('deps', 'with (deps) { ' + src + '\nreturn getVideoDeviceCatalog }')
  const rows = [
    { id: 'a', deviceId: 'restricted', sources: [{ protocol: 'VLSTREAM', rowId: 44 }] },
    { id: 'b', deviceId: 'normal', sources: [{ protocol: 'ONVIF', rowId: 44 }] }
  ]
  const deps = {
    loadVideoDeviceCatalog: async () => ({ devices: rows }),
    getGatewayCatalog: async () => ({ data: { rows: [
      { id: 'x', deviceId: 'restricted', sources: [{ protocol: 'ISUP', rowId: 88 }] },
      { id: 'y', deviceId: 'second', sources: [{ protocol: 'DAHUA', rowId: 44 }] }
    ] } }),
    dataOnlyIds: async ids => { assert.ok(ids.includes('second')); return new Set(['restricted', 'row#44']) },
    withoutRestrictedCameras, normalizeVideoDevice: d => d, sortVideoDevices: devices => devices,
    videoDeviceStats: devices => ({ total: devices.length })
  }
  const result = await load(deps)()
  assert.deepEqual(result.devices.map(d => d.id), ['b', 'y'])
  assert.equal(result.stats.total, 2)
  deps.dataOnlyIds = async () => { throw new Error('policy unavailable') }
  await assert.rejects(load(deps)(), /policy unavailable/)
})
