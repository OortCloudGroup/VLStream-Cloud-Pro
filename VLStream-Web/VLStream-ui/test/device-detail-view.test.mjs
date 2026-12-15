import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import {
  DETAIL_BASE_FIELDS,
  createDeviceDetailViewController,
  formatReportedValue,
  resolveDeviceDetailView
} from '../src/utils/deviceDetailView.mjs'

test('published view combines selected WVP telemetry and shadow values with model enumMap', () => {
  const payload = {
    view: { baseFields: [], properties: ['cpu_usage', 'mode', 'ai_enabled'] },
    properties: [
      { identifier: 'cpu_usage', dataType: 'DOUBLE', specs: { unit: '%' } },
      { identifier: 'mode', dataType: 'ENUM', specs: { enumMap: { '0': '关闭' } } },
      { identifier: 'ai_enabled', dataType: 'BOOL' }
    ],
    reported: { mode: 0, ai_enabled: false, ignored: 99 }
  }
  const device = { telemetryJson: '{"cpu":0,"mem":20}', serviceStatusJson: '{"aiInfer":true}' }
  const view = resolveDeviceDetailView(payload, { device })
  assert.deepEqual(view.baseFields, [])
  assert.deepEqual(view.properties.map(item => item.text), ['0%', '关闭', '否'])
})

test('DETAIL_BASE_FIELDS exports the 11 base fields in canonical order with Chinese labels', () => {
  assert.deepEqual(DETAIL_BASE_FIELDS, [
    { key: 'deviceName', label: '设备名称' },
    { key: 'deviceId', label: '设备 ID' },
    { key: 'deviceModel', label: '设备型号' },
    { key: 'online', label: '在线状态' },
    { key: 'ipAddr', label: 'IP 地址' },
    { key: 'firmwareVersion', label: 'RootFS 版本' },
    { key: 'bootTime', label: '开机时间' },
    { key: 'onlineDuration', label: '在线时长' },
    { key: 'lastHeartbeatTime', label: '最后心跳' },
    { key: 'capabilities', label: '设备能力' },
    { key: 'location', label: '位置坐标' }
  ])
})

test('formatReportedValue marks missing values as 未上报 and supports translation hook', () => {
  const prop = { identifier: 'cpu_usage', name: 'CPU 使用率', dataType: 'float', specs: { unit: '%' } }
  assert.equal(formatReportedValue(prop, undefined), '未上报')
  assert.equal(formatReportedValue(prop, null), '未上报')
  assert.equal(formatReportedValue(prop, ''), '未上报')
  assert.equal(formatReportedValue(prop, '   '), '未上报')
  assert.equal(formatReportedValue(prop, Number.NaN), '未上报')
  assert.equal(
    formatReportedValue(prop, undefined, { translate: text => (text === '未上报' ? 'Not reported' : text) }),
    'Not reported'
  )
})

test('formatReportedValue preserves 0 and false and applies units and enum mappings', () => {
  assert.equal(
    formatReportedValue({ identifier: 'cpu_usage', dataType: 'float', specs: { unit: '%' } }, 0),
    '0%'
  )
  assert.equal(
    formatReportedValue({ identifier: 'cpu_usage', dataType: 'float', specs: '{"unit":"%"}' }, -0),
    '0%'
  )
  assert.equal(
    formatReportedValue({ identifier: 'temp', dataType: 'float', specs: { unit: '°C' } }, 26.5),
    '26.5°C'
  )
  assert.equal(
    formatReportedValue({ identifier: 'mem', dataType: 'int', specs: { unit: 'MB' } }, 512),
    '512 MB'
  )
  assert.equal(
    formatReportedValue({ identifier: 'ratio', dataType: 'text', specs: { unit: '%' } }, '50%'),
    '50%'
  )
  assert.equal(formatReportedValue({ identifier: 'count', dataType: 'int' }, 0), '0')

  const boolSpecProp = { identifier: 'switch', dataType: 'bool', specs: { '0': '关闭', '1': '开启' } }
  assert.equal(formatReportedValue(boolSpecProp, false), '关闭')
  assert.equal(formatReportedValue(boolSpecProp, true), '开启')
  assert.equal(formatReportedValue(boolSpecProp, 0), '关闭')
  assert.equal(formatReportedValue(boolSpecProp, 1), '开启')

  const boolPlainProp = { identifier: 'armed', dataType: 'bool' }
  assert.equal(formatReportedValue(boolPlainProp, false), '否')
  assert.equal(formatReportedValue(boolPlainProp, true), '是')
  assert.equal(
    formatReportedValue(boolPlainProp, false, { translate: text => (text === '否' ? 'No' : text) }),
    'No'
  )

  const enumDirectProp = { identifier: 'mode', dataType: 'enum', specs: { '0': '待机', '1': '运行中' } }
  assert.equal(formatReportedValue(enumDirectProp, 0), '待机')
  assert.equal(formatReportedValue(enumDirectProp, '1'), '运行中')
  assert.equal(formatReportedValue(enumDirectProp, 9), '9')

  const enumOptionsProp = {
    identifier: 'level',
    dataType: 'enum',
    specs: { options: [{ value: 'low', label: '低' }, { value: 'high', label: '高' }] }
  }
  assert.equal(formatReportedValue(enumOptionsProp, 'high'), '高')

  const nestedTypeProp = {
    identifier: 'state',
    dataType: { type: 'enum', specs: { '0': '停止', '1': '启动' } }
  }
  assert.equal(formatReportedValue(nestedTypeProp, 0), '停止')
})

test('formatReportedValue formats objects, arrays, circular values, and long text safely', () => {
  assert.equal(
    formatReportedValue({ identifier: 'metrics', dataType: 'struct' }, { cpu: 0, ok: false, name: 'ipc' }),
    '{"cpu":0,"ok":false,"name":"ipc"}'
  )
  assert.equal(formatReportedValue({ identifier: 'tags', dataType: 'array' }, [1, 0, false]), '[1,0,false]')
  assert.equal(formatReportedValue({ identifier: 'emptyObj', dataType: 'struct' }, {}), '{}')
  assert.equal(formatReportedValue({ identifier: 'emptyArr', dataType: 'array' }, []), '[]')

  const circular = { name: 'self' }
  circular.self = circular
  assert.equal(typeof formatReportedValue({ identifier: 'loop', dataType: 'struct' }, circular), 'string')

  const longText = '设备运行诊断摘要：'.repeat(12)
  assert.equal(formatReportedValue({ identifier: 'summary', dataType: 'text' }, longText), longText)
})

test('resolveDeviceDetailView falls back to full legacy base fields when unconfigured', () => {
  for (const payload of [undefined, null, {}, { productId: 'p1', version: 1, view: null }]) {
    const view = resolveDeviceDetailView(payload)
    assert.equal(view.configured, false)
    assert.deepEqual(view.baseFields, DETAIL_BASE_FIELDS)
    assert.deepEqual(view.properties, [])
  }
})

test('resolveDeviceDetailView respects configured empty arrays, field filtering, and property values', () => {
  const onlyProps = resolveDeviceDetailView({
    productId: 'prod-1',
    version: 3,
    view: { baseFields: [], properties: ['cpu_usage', 'missing_prop', 'toString', 'cpu_usage'] },
    properties: [
      { identifier: 'cpu_usage', name: 'CPU 使用率', dataType: 'float', specs: { unit: '%' } },
      { identifier: 'missing_prop', name: '磁盘温度', dataType: 'float', specs: { unit: '°C' } },
      { identifier: 'ignored_prop', name: '未选中属性', dataType: 'int' }
    ],
    reported: { cpu_usage: 0, ignored_prop: 99 }
  })
  assert.equal(onlyProps.configured, true)
  assert.deepEqual(onlyProps.baseFields, [])
  assert.equal(onlyProps.properties.length, 3)
  assert.equal(onlyProps.properties[0].identifier, 'cpu_usage')
  assert.equal(onlyProps.properties[0].label, 'CPU 使用率')
  assert.equal(onlyProps.properties[0].text, '0%')
  assert.equal(onlyProps.properties[0].missing, false)
  assert.equal(onlyProps.properties[1].identifier, 'missing_prop')
  assert.equal(onlyProps.properties[1].text, '未上报')
  assert.equal(onlyProps.properties[1].missing, true)
  assert.equal(onlyProps.properties[2].identifier, 'toString')
  assert.equal(onlyProps.properties[2].text, '未上报')
  assert.equal(onlyProps.properties[2].missing, true)

  const bothEmpty = resolveDeviceDetailView({
    productId: 'prod-1',
    version: 4,
    view: { baseFields: [], properties: [] },
    properties: [],
    reported: {}
  })
  assert.equal(bothEmpty.configured, true)
  assert.deepEqual(bothEmpty.baseFields, [])
  assert.deepEqual(bothEmpty.properties, [])

  const filteredBase = resolveDeviceDetailView({
    view: { baseFields: ['location', 'unknown_key', 'deviceName', 'deviceName'], properties: ['note'] },
    properties: [{ identifier: 'note', name: '备注', dataType: 'text' }],
    reported: { note: 'A'.repeat(60) }
  })
  assert.deepEqual(filteredBase.baseFields.map(item => item.key), ['deviceName', 'location'])
  assert.equal(filteredBase.properties[0].isLong, true)
})

test('createDeviceDetailViewController prevents device cross-talk and stale races, and retains last success on error', async () => {
  const pending = new Map()
  const fetchDetailView = deviceId => new Promise((resolve, reject) => {
    const queue = pending.get(deviceId) || []
    queue.push({ resolve, reject })
    pending.set(deviceId, queue)
  })
  const history = []
  const ctrl = createDeviceDetailViewController({
    fetchDetailView,
    onChange: state => history.push(state)
  })

  // Open device A and start initial load
  ctrl.open('dev-A')
  const loadA1 = ctrl.load('dev-A', { force: true })
  // Switch to device B before A responds
  ctrl.open('dev-B')
  const loadB1 = ctrl.load('dev-B', { force: true })

  // Device B resolves first, then stale device A resolves later
  pending.get('dev-B').shift().resolve({
    code: 200,
    data: { view: { baseFields: ['deviceId'], properties: [] }, properties: [], reported: {} }
  })
  assert.equal(await loadB1, true)
  assert.equal(ctrl.getState().deviceId, 'dev-B')
  assert.deepEqual(ctrl.getState().payload.view.baseFields, ['deviceId'])

  pending.get('dev-A').shift().resolve({
    code: 200,
    data: { view: { baseFields: ['deviceName'], properties: ['cpu_usage'] }, properties: [], reported: { cpu_usage: 80 } }
  })
  assert.equal(await loadA1, false)
  assert.equal(ctrl.getState().deviceId, 'dev-B')
  assert.deepEqual(ctrl.getState().payload.view.baseFields, ['deviceId'])

  // Error on subsequent refresh keeps device B's last successful config
  const loadB2 = ctrl.load('dev-B')
  pending.get('dev-B').shift().reject(new Error('network error'))
  assert.equal(await loadB2, false)
  assert.equal(ctrl.getState().deviceId, 'dev-B')
  assert.deepEqual(ctrl.getState().payload.view.baseFields, ['deviceId'])

  // Forced refresh supersedes older in-flight request for the same device
  const loadB3 = ctrl.load('dev-B')
  const loadB4 = ctrl.load('dev-B', { force: true })
  const reqB3 = pending.get('dev-B').shift()
  const reqB4 = pending.get('dev-B').shift()
  reqB4.resolve({
    code: 200,
    data: { view: { baseFields: ['ipAddr'], properties: [] }, properties: [], reported: {} }
  })
  assert.equal(await loadB4, true)
  reqB3.resolve({
    code: 200,
    data: { view: { baseFields: ['deviceModel'], properties: [] }, properties: [], reported: {} }
  })
  assert.equal(await loadB3, false)
  assert.deepEqual(ctrl.getState().payload.view.baseFields, ['ipAddr'])

  // Non-forced poll skips duplicate request while one is already in flight
  const loadB5 = ctrl.load('dev-B')
  const loadB5Dup = ctrl.load('dev-B')
  assert.equal(await loadB5Dup, false)
  assert.equal(pending.get('dev-B').length, 1)
  pending.get('dev-B').shift().resolve({
    code: 200,
    data: { view: { baseFields: ['ipAddr'], properties: [] }, properties: [], reported: {} }
  })
  assert.equal(await loadB5, true)

  // Switching to device C whose initial request fails falls back to legacy view (never device B's config)
  ctrl.open('dev-C')
  const loadC1 = ctrl.load('dev-C', { force: true })
  pending.get('dev-C').shift().reject(new Error('503'))
  assert.equal(await loadC1, false)
  assert.equal(ctrl.getState().deviceId, 'dev-C')
  assert.equal(ctrl.getState().payload, null)
  assert.equal(resolveDeviceDetailView(ctrl.getState().payload).configured, false)

  // Unconfigured {} response transitions cleanly back to legacy view
  ctrl.open('dev-D')
  const loadD1 = ctrl.load('dev-D', { force: true })
  pending.get('dev-D').shift().resolve({
    code: 200,
    data: { view: { baseFields: [], properties: [] }, properties: [], reported: {} }
  })
  assert.equal(await loadD1, true)
  assert.equal(resolveDeviceDetailView(ctrl.getState().payload).configured, true)

  const loadD2 = ctrl.load('dev-D', { force: true })
  pending.get('dev-D').shift().resolve({ code: 200, data: {} })
  assert.equal(await loadD2, true)
  assert.equal(resolveDeviceDetailView(ctrl.getState().payload).configured, false)

  // Non-200 business error code keeps previous state
  const loadD3 = ctrl.load('dev-D', { force: true })
  pending.get('dev-D').shift().resolve({ code: 500, msg: 'error' })
  assert.equal(await loadD3, false)

  ctrl.reset()
  assert.deepEqual(ctrl.getState(), { deviceId: '', payload: null })
  assert.ok(history.length > 0)
})

test('proIot API and VlstreamMqttDevice wire detail-view while preserving management and model sections', () => {
  const apiSource = readFileSync(new URL('../src/api/proIot.js', import.meta.url), 'utf8')
  assert.match(
    apiSource,
    /export const publishIotProductTsl = \(id,\s*data\)\s*=>\s*request\(\{[\s\S]*?url:\s*`\/vls\/iot\/products\/\$\{p\(id\)\}\/tsl\/publish`[\s\S]*?method:\s*'post'[\s\S]*?data/
  )
  assert.match(
    apiSource,
    /export const getIotDeviceDetailView = \(deviceId\)\s*=>\s*request\(\{[\s\S]*?url:\s*`\/vls\/iot\/devices\/\$\{p\(deviceId\)\}\/detail-view`[\s\S]*?method:\s*'get'[\s\S]*?silentError:\s*true/
  )

  const vueSource = readFileSync(new URL('../src/views/VideoAggregation/VlstreamMqttDevice.vue', import.meta.url), 'utf8')
  assert.match(vueSource, /getIotDeviceDetailView/)
  assert.match(vueSource, /resolveDeviceDetailView/)
  assert.match(vueSource, /createDeviceDetailViewController/)
  assert.match(vueSource, /\$tp\('设备管理后台'\)/)
  assert.match(vueSource, /\$tp\('设备运行模型'\)/)
  assert.match(vueSource, /\$tp\('视频源'\)/)
})
