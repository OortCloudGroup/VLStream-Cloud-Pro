import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import {
  STATUS_BASE_FIELD_KEYS,
  buildLivePropertyRows,
  buildShadowComparisonRows,
  filterPropertyRows,
  formatDurationFromSeconds,
  formatRelativeHeartbeat,
  mapLegacyDetailSectionToTab,
  partitionDetailBaseFields,
  resolveDeviceBootStatus,
  resolveRuntimeStatusTiles
} from '../src/utils/deviceRuntimeDetail.mjs'
import { DETAIL_BASE_FIELDS } from '../src/utils/deviceDetailView.mjs'

test('partitionDetailBaseFields splits status fields and static fields cleanly without duplicates', () => {
  const { statusFields, staticFields } = partitionDetailBaseFields(DETAIL_BASE_FIELDS)
  assert.deepEqual(statusFields.map(f => f.key), [
    'online',
    'bootTime',
    'onlineDuration',
    'lastHeartbeatTime',
    'location'
  ])
  assert.equal(statusFields.length, STATUS_BASE_FIELD_KEYS.length)
  assert.deepEqual(staticFields.map(f => f.key), [
    'deviceName',
    'deviceId',
    'deviceModel',
    'ipAddr',
    'firmwareVersion',
    'capabilities'
  ])
})

test('resolveDeviceBootStatus distinguishes real bootTime, heartbeat estimate, shadow uptime, and missing', () => {
  const now = Date.parse('2026-12-21T15:00:00+08:00')

  const realBoot = resolveDeviceBootStatus({ telemetryJson: JSON.stringify({ bootTime: now - 3725000 }) }, null, now)
  assert.equal(realBoot.available, true)
  assert.equal(realBoot.isEstimated, false)
  assert.equal(realBoot.source, 'telemetry')
  assert.equal(realBoot.durationText, '1 小时 2 分 5 秒')

  const estimated = resolveDeviceBootStatus({
    heartbeatIndex: 11,
    lastReportedAt: now - 60000
  }, null, now)
  assert.equal(estimated.available, true)
  assert.equal(estimated.isEstimated, true)
  assert.equal(estimated.source, 'heartbeat_estimate')
  assert.match(estimated.durationText, /^约 11 分/)

  const uptime = resolveDeviceBootStatus(null, { uptime_sec: 90061 }, now)
  assert.equal(uptime.available, true)
  assert.equal(uptime.isEstimated, false)
  assert.equal(uptime.source, 'shadow_uptime')
  assert.equal(uptime.durationText, '1 天 1 小时 1 分')

  const missing = resolveDeviceBootStatus({}, {}, now)
  assert.equal(missing.available, false)
  assert.equal(missing.durationText, '未上报')
})

test('formatDurationFromSeconds and formatRelativeHeartbeat return clean Chinese labels', () => {
  assert.equal(formatDurationFromSeconds(42), '42 秒')
  assert.equal(formatDurationFromSeconds(125), '2 分 5 秒')
  assert.equal(formatRelativeHeartbeat(Date.parse('2026-12-21T14:59:55Z'), Date.parse('2026-12-21T15:00:00Z')), '刚刚')
  assert.equal(formatRelativeHeartbeat(Date.parse('2026-12-21T14:55:00Z'), Date.parse('2026-12-21T15:00:00Z')), '5 分钟前')
})

test('resolveRuntimeStatusTiles supports both WVP cameras and IoT sub-devices with GPS or address', () => {
  const now = Date.parse('2026-12-21T15:00:00+08:00')
  const wvpTiles = resolveRuntimeStatusTiles({
    wvpDevice: {
      online: true,
      lastOnlineTime: now - 420000,
      lastHeartbeatTime: now - 10000,
      longitude: 114.1177,
      latitude: 22.5543,
      telemetryJson: JSON.stringify({ bootTime: now - 1080000 })
    },
    protocolLabel: 'VLStream MQTT',
    now
  })
  assert.equal(wvpTiles.length, 5)
  assert.equal(wvpTiles[0].value, '在线')
  assert.equal(wvpTiles[0].tone, 'is-online')
  assert.equal(wvpTiles[1].value, '7 分 0 秒')
  assert.equal(wvpTiles[2].value, '18 分 0 秒')
  assert.equal(wvpTiles[3].subtext.includes('刚刚'), true)
  assert.equal(wvpTiles[4].value, '114.1177°E, 22.5543°N')

  const subTiles = resolveRuntimeStatusTiles({
    iotDevice: {
      onlineStatus: 'ONLINE',
      address: '2F 配电房北侧机柜',
      lastHeartbeatAt: now - 120000
    },
    product: { protocolType: 'VLS_MQTT_V3' },
    now
  })
  assert.equal(subTiles.length, 5)
  assert.equal(subTiles[0].value, '在线')
  assert.equal(subTiles[1].value, '在线中')
  assert.equal(subTiles[2].value, '未上报')
  assert.equal(subTiles[3].subtext.includes('2 分钟前'), true)
  assert.equal(subTiles[4].value, '2F 配电房北侧机柜')

  const filtered = resolveRuntimeStatusTiles({
    wvpDevice: { online: false },
    visibleStatusKeys: ['online', 'lastHeartbeatTime'],
    now
  })
  assert.deepEqual(filtered.map(t => t.key), ['online', 'lastHeartbeatTime'])
})

test('buildLivePropertyRows, filterPropertyRows, buildShadowComparisonRows, and legacy section mapping', () => {
  const properties = [
    { identifier: 'cpu_usage', name: 'CPU 使用率', dataType: 'DOUBLE', accessMode: 'r', specs: { unit: '%' } },
    { identifier: 'retention_days', name: '保留天数', dataType: 'INT', accessMode: 'rw', specs: { unit: '天' } },
    { identifier: 'note', name: '备注', dataType: 'TEXT', accessMode: 'r' }
  ]
  const rows = buildLivePropertyRows({
    properties,
    reported: { retention_days: 7 },
    desired: { retention_days: 14 },
    delta: { retention_days: 14 },
    wvpDevice: { telemetryJson: '{"cpu":36}' }
  })
  assert.equal(rows[0].valueText, '36%')
  assert.equal(rows[0].isNumeric, true)
  assert.equal(rows[1].isWritable, true)
  assert.equal(rows[1].hasDelta, true)
  assert.equal(rows[1].desiredText, '14 天')
  assert.equal(rows[2].missing, true)

  assert.equal(filterPropertyRows(rows, { accessFilter: 'rw' }).length, 1)
  assert.equal(filterPropertyRows(rows, { accessFilter: 'r' }).length, 2)
  assert.equal(filterPropertyRows(rows, { keyword: 'cpu' }).length, 1)

  const shadowRows = buildShadowComparisonRows({
    properties,
    reported: { retention_days: 7, extra_flag: true },
    desired: { retention_days: 14 },
    delta: { retention_days: 14 },
    wvpDevice: { telemetryJson: '{"cpu":36}' }
  })
  assert.equal(shadowRows.find(r => r.identifier === 'retention_days').syncState, 'pending')
  assert.equal(shadowRows.find(r => r.identifier === 'cpu_usage').syncState, 'synced')
  assert.equal(shadowRows.find(r => r.identifier === 'note').syncState, 'unreported')
  assert.equal(shadowRows.find(r => r.identifier === 'extra_flag').reportedText, '是')

  assert.equal(mapLegacyDetailSectionToTab('property'), 'properties')
  assert.equal(mapLegacyDetailSectionToTab('telemetry'), 'properties')
  assert.equal(mapLegacyDetailSectionToTab('service'), 'control')
  assert.equal(mapLegacyDetailSectionToTab(''), 'overview')
})

test('both VlstreamMqttDevice and IotDeviceDetail share UnifiedDeviceDetailPanel and DeviceStatusBlock', () => {
  const vlsVue = readFileSync(new URL('../src/views/VideoAggregation/VlstreamMqttDevice.vue', import.meta.url), 'utf8')
  const iotVue = readFileSync(new URL('../src/views/VideoAggregation/IotDeviceDetail.vue', import.meta.url), 'utf8')
  const panelVue = readFileSync(new URL('../src/components/UnifiedDeviceDetailPanel.vue', import.meta.url), 'utf8')

  assert.match(vlsVue, /UnifiedDeviceDetailPanel/)
  assert.match(vlsVue, /SubDeviceDetailPanel/)
  assert.match(vlsVue, /v-if="detailSubDevices\.length > 0"/)
  assert.match(vlsVue, /vls-advanced-drawer/)
  assert.match(vlsVue, /tab-layout="grouped"/)
  assert.match(vlsVue, /#control-extra/)
  assert.match(vlsVue, /#business/)
  assert.match(vlsVue, /listIotTriggers/)
  assert.match(vlsVue, /getIotDeviceRuntimeProfile/)
  assert.match(vlsVue, /partitionDetailBaseFields/)
  assert.match(vlsVue, /getIotDeviceDetailView/)
  assert.match(iotVue, /UnifiedDeviceDetailPanel/)
  assert.match(iotVue, /getIotDeviceRuntimeProfile/)
  assert.match(iotVue, /mapLegacyDetailSectionToTab/)
  assert.match(panelVue, /DeviceStatusBlock/)
  assert.match(panelVue, /DeviceModelBindDialog/)
  assert.match(panelVue, /statusSubTab/)
  assert.match(panelVue, /hasSubDeviceTopology/)
  assert.match(panelVue, /const showSwitcher = computed\(\(\) => hasSubDeviceTopology\.value\)/)
  assert.equal(panelVue.includes('挂载子设备'), false)
  assert.equal(panelVue.includes('open-sub-manager'), false)
  assert.equal(vlsVue.includes('SubDeviceManagerDrawer'), false)
  assert.equal(iotVue.includes('SubDeviceManagerDrawer'), false)
})
