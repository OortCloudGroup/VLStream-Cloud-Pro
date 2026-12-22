import test from 'node:test'
import assert from 'node:assert/strict'
import {
  CANONICAL_MODEL_ICONS,
  isImageMediaUrl,
  normalizeModelIconKey,
  resolveModelIconMeta,
  resolveModelMediaUrl
} from '../src/utils/proModelIcons.js'
import { formatDispatchStatus, formatGatewayProtocol, formatNotifyChannel } from '../src/utils/proLabels.js'
import { buildDetailPreviewModel } from '../src/views/VideoAggregation/deviceModelViewConfig.mjs'

test('proModelIcons normalizes canonical and legacy icon keys consistently', () => {
  assert.equal(CANONICAL_MODEL_ICONS.length, 8)
  assert.equal(normalizeModelIconKey('icon:camera'), 'icon:camera')
  assert.equal(normalizeModelIconKey('video-camera'), 'icon:camera')
  assert.equal(normalizeModelIconKey('odometer'), 'icon:sensor')
  assert.equal(normalizeModelIconKey('switch-button'), 'icon:switch')
  assert.equal(resolveModelIconMeta('video-camera').key, 'icon:camera')
  assert.equal(resolveModelIconMeta('iot-media:oss:tenant/t1/iot/products/icon/a.png', 'camera').key, 'icon:camera')
})

test('proModelIcons detects and resolves same-origin signed media URLs', () => {
  assert.equal(isImageMediaUrl('/vls/iot/products/media/view?ref=x&exp=1&sig=y'), true)
  assert.equal(isImageMediaUrl('iot-media:local:tenant/t1/iot/products/icon/a.png'), true)
  assert.equal(isImageMediaUrl('icon:camera'), false)
  assert.equal(
    resolveModelMediaUrl('/vls/iot/products/media/view?ref=a', '/api'),
    '/api/vls/iot/products/media/view?ref=a'
  )
})

test('proLabels reports honest offline command statuses and UDP protocol', () => {
  assert.equal(formatDispatchStatus('PENDING'), '待同步（设备离线）')
  assert.equal(formatDispatchStatus('UNKNOWN'), '结果未确认')
  assert.equal(formatDispatchStatus('TIMEOUT'), '已超时')
  assert.equal(formatGatewayProtocol('UDP'), 'UDP 数据报网关')
  assert.equal(formatNotifyChannel('WECOM'), '企业微信')
  assert.equal(formatNotifyChannel('DINGTALK'), '钉钉机器人')
})

test('buildDetailPreviewModel resolves lastHeartbeatAt and location coordinates', () => {
  const preview = buildDetailPreviewModel({
    selectedBaseFields: ['lastHeartbeatTime', 'location'],
    sampleDevice: {
      lastHeartbeatAt: '2026-12-21 15:00:00',
      longitude: 114.1177,
      latitude: 22.5543
    }
  })
  const hb = preview.baseItems.find(item => item.key === 'lastHeartbeatTime')
  const loc = preview.baseItems.find(item => item.key === 'location')
  assert.equal(hb.value, '2026-12-21 15:00:00')
  assert.equal(loc.value, '114.1177, 22.5543')
})
