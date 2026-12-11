import test from 'node:test'
import assert from 'node:assert/strict'
import {
  filterAndHighlightUnifiedGraph,
  layoutUnifiedTopology,
  normalizeUnifiedDevices
} from '../src/utils/unifiedDeviceGraph.mjs'

test('merges video directory and IoT graph without duplicating enrolled cameras and computes depth', () => {
  const videoDevices = [
    { id: 9, deviceId: 'cam-rtsp-9', deviceName: '大门枪机', protocol: 'RTSP', online: true },
    { id: 'un-enrolled-gb', deviceName: '围墙球机', protocol: 'GB28181', status: 'OFFLINE' }
  ]
  const iotGraph = {
    nodes: [
      {
        deviceId: 'cam-rtsp-9',
        deviceName: '大门AI枪机',
        protocolType: 'RTSP',
        nodeType: 'DIRECT',
        parentDeviceId: null,
        onlineStatus: 'ONLINE',
        isVideoDevice: true,
        category: 'VIDEO',
        externalAdapterRef: JSON.stringify({ wvpRowId: '9', wvpProtocol: 'RTSP' }),
        shadowReported: { bit_rate: 4096 }
      },
      {
        deviceId: 'relay-sub-1',
        deviceName: '声光报警继电器',
        protocolType: 'VLS_MQTT_V3',
        nodeType: 'SUB_DEVICE',
        parentDeviceId: 'cam-rtsp-9',
        onlineStatus: 'ONLINE',
        isVideoDevice: false,
        category: 'SWITCH',
        shadowReported: { alarm_switch: false }
      },
      {
        deviceId: 'temp-sub-2',
        deviceName: '配电箱温湿度探头',
        protocolType: 'MODBUS',
        nodeType: 'SUB_DEVICE',
        parentDeviceId: 'relay-sub-1',
        onlineStatus: 'OFFLINE',
        isVideoDevice: false,
        category: 'SENSOR',
        shadowReported: { temperature: 28.4 }
      },
      {
        deviceId: 'lift-main-1',
        deviceName: '1号梯控主机',
        protocolType: 'TCP_RAW',
        nodeType: 'GATEWAY',
        parentDeviceId: null,
        onlineStatus: 'ONLINE',
        isVideoDevice: false,
        category: 'ELEVATOR'
      }
    ]
  }

  const merged = normalizeUnifiedDevices({ videoDevices, iotGraph })
  assert.equal(merged.nodes.length, 5)
  assert.equal(merged.summary.videoCount, 2)
  assert.equal(merged.summary.iotMainCount, 1)
  assert.equal(merged.summary.subDeviceCount, 2)

  const mergedCam = merged.nodes.find(n => n.deviceId === 'cam-rtsp-9')
  assert.ok(mergedCam.videoDevice)
  assert.equal(mergedCam.subDeviceCount, 1)
  assert.equal(merged.nodes.find(n => n.deviceId === 'temp-sub-2').depth, 3)
  assert.equal(merged.edges.length, 2)
})

test('supports category filtering, collapse/expand, search chain highlighting, and valid DAG coordinates', () => {
  const merged = normalizeUnifiedDevices({
    videoDevices: [{ id: 'cam-1', deviceName: '南门摄像头', protocol: 'GB28181', online: true }],
    iotGraph: {
      nodes: [
        { deviceId: 'cam-1', deviceName: '南门摄像头', protocolType: 'GB28181', nodeType: 'DIRECT', onlineStatus: 'ONLINE', isVideoDevice: true },
        { deviceId: 'sw-1', deviceName: '门禁电锁开关', protocolType: 'VLS_MQTT_V3', nodeType: 'SUB_DEVICE', parentDeviceId: 'cam-1', onlineStatus: 'ONLINE', category: 'SWITCH' },
        { deviceId: 'th-1', deviceName: '冷库温湿度', protocolType: 'VLS_MQTT_V3', nodeType: 'DIRECT', onlineStatus: 'OFFLINE', category: 'SENSOR' }
      ]
    }
  })

  // Search child highlights child + parent camera chain
  const searched = filterAndHighlightUnifiedGraph(merged, { keyword: '门禁' })
  assert.ok(searched.matchedIds.has('sw-1'))
  assert.ok(searched.highlightedIds.has('cam-1'))
  assert.equal(searched.highlightedIds.has('th-1'), false)

  // Collapse cam-1 hides sw-1
  const collapsed = filterAndHighlightUnifiedGraph(merged, { collapsedIds: ['cam-1'] })
  assert.equal(collapsed.nodes.some(n => n.deviceId === 'sw-1'), false)

  // Layout produces 4-column layered coordinates without NaN
  const layout = layoutUnifiedTopology(searched)
  assert.ok(layout.width >= 960 && layout.height >= 360)
  assert.ok(layout.edges.every(e => e.path && !/NaN|undefined/.test(e.path)))
  const core = layout.nodes.find(n => n.kind === 'core')
  const hub = layout.nodes.find(n => n.kind === 'hub' && n.protocolType === 'GB28181')
  const cam = layout.nodes.find(n => n.deviceId === 'cam-1')
  const sw = layout.nodes.find(n => n.deviceId === 'sw-1')
  assert.ok(core.x < hub.x && hub.x < cam.x && cam.x < sw.x)
})
