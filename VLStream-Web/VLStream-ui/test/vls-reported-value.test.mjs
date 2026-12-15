import test from 'node:test'
import assert from 'node:assert/strict'
import { vlsReportedValue } from '../src/utils/vlsReportedValue.mjs'

test('prefers own non-empty reported value over device fallback', () => {
  const device = {
    firmwareVersion: '1.0.0',
    telemetryJson: '{"cpu": 55, "mem": 66}',
    serviceStatusJson: '{"aiInfer": true}',
    modelsJson: '[{"name": "old"}]'
  }
  const reported = {
    firmware_version: '2.0.0',
    cpu_usage: 12.5,
    mem_usage: 40,
    ai_enabled: false,
    deployed_models: [{ name: 'new' }],
    custom_metric: 'ok'
  }

  assert.equal(vlsReportedValue(device, reported, 'firmware_version'), '2.0.0')
  assert.equal(vlsReportedValue(device, reported, 'cpu_usage'), 12.5)
  assert.equal(vlsReportedValue(device, reported, 'mem_usage'), 40)
  assert.equal(vlsReportedValue(device, reported, 'ai_enabled'), false)
  assert.deepEqual(vlsReportedValue(device, reported, 'deployed_models'), [{ name: 'new' }])
  assert.equal(vlsReportedValue(device, reported, 'custom_metric'), 'ok')
})

test('treats 0, false, and empty array as valid reported values', () => {
  const device = {
    telemetryJson: { cpu: 80, mem: 90 },
    serviceStatusJson: { aiInfer: true },
    modelsJson: ['m1']
  }
  const reported = Object.assign(Object.create(null), {
    cpu_usage: 0,
    mem_usage: 0,
    ai_enabled: false,
    deployed_models: [],
    flag: false,
    count: 0
  })

  assert.equal(vlsReportedValue(device, reported, 'cpu_usage'), 0)
  assert.equal(vlsReportedValue(device, reported, 'mem_usage'), 0)
  assert.equal(vlsReportedValue(device, reported, 'ai_enabled'), false)
  assert.deepEqual(vlsReportedValue(device, reported, 'deployed_models'), [])
  assert.equal(vlsReportedValue(device, reported, 'flag'), false)
  assert.equal(vlsReportedValue(device, reported, 'count'), 0)
})

test('ignores inherited or empty keys on reported and falls back to device', () => {
  const proto = { firmware_version: 'inherited', extra: 'inherited' }
  const reported = Object.create(proto)
  reported.cpu_usage = null
  reported.mem_usage = undefined
  reported.ai_enabled = ''
  reported.deployed_models = '   '

  const device = {
    firmwareVersion: '1.2.3',
    telemetryJson: '{"cpu": 0, "mem": 42.5}',
    serviceStatusJson: '{"aiInfer": false}',
    modelsJson: '["yolov8"]'
  }

  assert.equal(vlsReportedValue(device, reported, 'firmware_version'), '1.2.3')
  assert.equal(vlsReportedValue(device, reported, 'cpu_usage'), 0)
  assert.equal(vlsReportedValue(device, reported, 'mem_usage'), 42.5)
  assert.equal(vlsReportedValue(device, reported, 'ai_enabled'), false)
  assert.deepEqual(vlsReportedValue(device, reported, 'deployed_models'), ['yolov8'])
  assert.equal(vlsReportedValue(device, reported, 'extra'), undefined)
  assert.equal(vlsReportedValue(device, {}, 'toString'), undefined)
  assert.equal(vlsReportedValue(device, {}, 'constructor'), undefined)
})

test('supports verified device fallback mappings with JSON strings and parsed values', () => {
  const fromStrings = {
    firmwareVersion: 'v3.1.0',
    telemetryJson: '  {"cpu": 23.4, "mem": 0}  ',
    serviceStatusJson: '{"aiInfer": true}',
    modelsJson: '[{"id": 1, "name": "det"}]'
  }

  assert.equal(vlsReportedValue(fromStrings, null, 'firmware_version'), 'v3.1.0')
  assert.equal(vlsReportedValue(fromStrings, undefined, 'cpu_usage'), 23.4)
  assert.equal(vlsReportedValue(fromStrings, {}, 'mem_usage'), 0)
  assert.equal(vlsReportedValue(fromStrings, {}, 'ai_enabled'), true)
  assert.deepEqual(vlsReportedValue(fromStrings, {}, 'deployed_models'), [{ id: 1, name: 'det' }])

  const fromObjects = {
    firmwareVersion: 'v3.2.0',
    telemetryJson: { cpu: 0, mem: 71.2 },
    serviceStatusJson: { aiInfer: false },
    modelsJson: []
  }

  assert.equal(vlsReportedValue(fromObjects, {}, 'firmware_version'), 'v3.2.0')
  assert.equal(vlsReportedValue(fromObjects, {}, 'cpu_usage'), 0)
  assert.equal(vlsReportedValue(fromObjects, {}, 'mem_usage'), 71.2)
  assert.equal(vlsReportedValue(fromObjects, {}, 'ai_enabled'), false)
  assert.deepEqual(vlsReportedValue(fromObjects, {}, 'deployed_models'), [])
})

test('does not guess unmapped device fields', () => {
  const device = {
    firmwareVersion: '1.0.0',
    ipAddress: '192.168.1.10',
    temperature: 48,
    telemetryJson: { cpu: 10, mem: 20, disk: 30, temp: 48 },
    serviceStatusJson: { aiInfer: true, rtsp: true },
    modelsJson: ['m1']
  }

  assert.equal(vlsReportedValue(device, {}, 'ip_address'), undefined)
  assert.equal(vlsReportedValue(device, {}, 'ipAddress'), undefined)
  assert.equal(vlsReportedValue(device, {}, 'temperature'), undefined)
  assert.equal(vlsReportedValue(device, {}, 'disk_usage'), undefined)
  assert.equal(vlsReportedValue(device, {}, 'rtsp_enabled'), undefined)
  assert.equal(vlsReportedValue(device, {}, 'firmwareVersion'), undefined)
  assert.equal(vlsReportedValue(device, {}, 'cpu'), undefined)
})

test('returns undefined for missing or malformed inputs', () => {
  assert.equal(vlsReportedValue(null, null, 'firmware_version'), undefined)
  assert.equal(vlsReportedValue(undefined, undefined, 'cpu_usage'), undefined)
  assert.equal(vlsReportedValue([], [], 'cpu_usage'), undefined)
  assert.equal(vlsReportedValue({ firmwareVersion: '1.0' }, { firmware_version: '2.0' }, ''), undefined)
  assert.equal(vlsReportedValue({ firmwareVersion: '1.0' }, { firmware_version: '2.0' }, null), undefined)
  assert.equal(vlsReportedValue({ firmwareVersion: '1.0' }, { firmware_version: '2.0' }, 123), undefined)

  assert.equal(vlsReportedValue({ firmwareVersion: '' }, {}, 'firmware_version'), undefined)
  assert.equal(vlsReportedValue({ firmwareVersion: '   ' }, {}, 'firmware_version'), undefined)
  assert.equal(vlsReportedValue({ firmwareVersion: null }, {}, 'firmware_version'), undefined)

  assert.equal(vlsReportedValue({ telemetryJson: '{bad json' }, {}, 'cpu_usage'), undefined)
  assert.equal(vlsReportedValue({ telemetryJson: '[]' }, {}, 'cpu_usage'), undefined)
  assert.equal(vlsReportedValue({ telemetryJson: 'null' }, {}, 'mem_usage'), undefined)
  assert.equal(vlsReportedValue({ telemetryJson: 123 }, {}, 'cpu_usage'), undefined)
  assert.equal(vlsReportedValue({ telemetryJson: { cpu: NaN, mem: Infinity } }, {}, 'cpu_usage'), undefined)
  assert.equal(vlsReportedValue({ telemetryJson: { cpu: NaN, mem: Infinity } }, {}, 'mem_usage'), undefined)

  assert.equal(vlsReportedValue({ serviceStatusJson: '{bad json' }, {}, 'ai_enabled'), undefined)
  assert.equal(vlsReportedValue({ serviceStatusJson: '[]' }, {}, 'ai_enabled'), undefined)
  assert.equal(vlsReportedValue({ serviceStatusJson: 'false' }, {}, 'ai_enabled'), undefined)
  assert.equal(vlsReportedValue({ serviceStatusJson: { aiInfer: null } }, {}, 'ai_enabled'), undefined)

  assert.equal(vlsReportedValue({ modelsJson: '{bad json' }, {}, 'deployed_models'), undefined)
  assert.equal(vlsReportedValue({ modelsJson: '{}' }, {}, 'deployed_models'), undefined)
  assert.equal(vlsReportedValue({ modelsJson: { name: 'not-array' } }, {}, 'deployed_models'), undefined)
  assert.equal(vlsReportedValue({ modelsJson: 'null' }, {}, 'deployed_models'), undefined)
  assert.equal(vlsReportedValue({ modelsJson: '"text"' }, {}, 'deployed_models'), undefined)
  assert.equal(vlsReportedValue({ modelsJson: '' }, {}, 'deployed_models'), undefined)
  assert.equal(vlsReportedValue({ modelsJson: 42 }, {}, 'deployed_models'), undefined)
})

test('does not mutate input objects', () => {
  const device = Object.freeze({
    firmwareVersion: '1.0.0',
    telemetryJson: Object.freeze({ cpu: 15, mem: 25 }),
    serviceStatusJson: Object.freeze({ aiInfer: true }),
    modelsJson: Object.freeze(['a'])
  })
  const reported = Object.freeze({ cpu_usage: 5 })

  assert.equal(vlsReportedValue(device, reported, 'cpu_usage'), 5)
  assert.equal(vlsReportedValue(device, reported, 'mem_usage'), 25)
  assert.equal(vlsReportedValue(device, reported, 'ai_enabled'), true)
  assert.deepEqual(vlsReportedValue(device, reported, 'deployed_models'), ['a'])
})
