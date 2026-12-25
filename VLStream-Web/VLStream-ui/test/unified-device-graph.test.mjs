import test from 'node:test'
import assert from 'node:assert/strict'
import {
  filterAndHighlightUnifiedGraph,
  layoutUnifiedTopology,
  normalizeUnifiedDevices,
  resolveDeviceVisualMeta,
  resolvePlayableVideoDevice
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

test('matches real WVP catalog sources to IoT nodes without duplication and keeps protocols isolated', () => {
  const videoDevices = [
    {
      id: 'VLSTREAM:2',
      deviceName: '大厅AI摄像机',
      protocols: ['VLSTREAM'],
      status: 'ONLINE',
      sources: [{ protocol: 'VLSTREAM', rowId: '2', deviceId: 'AETY-001', state: 'ONLINE' }]
    },
    {
      id: 'ONVIF:1',
      deviceName: '园区ONVIF枪机',
      protocols: ['ONVIF'],
      status: 'ONLINE',
      sources: [{ protocol: 'ONVIF', rowId: '1', state: 'ONLINE' }]
    }
  ]
  const iotGraph = {
    nodes: [
      {
        deviceId: 'dev-cam-vl-2',
        deviceName: '大厅AI摄像机',
        protocolType: 'VLS_MQTT_V2',
        nodeType: 'DIRECT',
        onlineStatus: 'OFFLINE',
        isVideoDevice: true,
        category: 'VIDEO',
        externalAdapterRef: JSON.stringify({ wvpProtocol: 'VLSTREAM', wvpRowId: '2' })
      },
      {
        deviceId: 'dev-cam-rtsp-1',
        deviceName: '西门RTSP摄像机',
        protocolType: 'RTSP',
        nodeType: 'DIRECT',
        onlineStatus: 'UNKNOWN',
        isVideoDevice: true,
        category: 'VIDEO',
        externalAdapterRef: JSON.stringify({ wvpProtocol: 'RTSP', wvpRowId: '1' })
      },
      {
        deviceId: 'dev-unbound-ipc',
        deviceName: '1111',
        protocolType: 'VLS_MQTT_V2',
        nodeType: 'DIRECT',
        onlineStatus: 'UNKNOWN',
        isVideoDevice: true,
        category: 'VIDEO'
      }
    ]
  }

  const merged = normalizeUnifiedDevices({ videoDevices, iotGraph })
  // 3 IoT nodes + 1 unmatched ONVIF:1 video device = 4 total (VLSTREAM:2 merges into dev-cam-vl-2; RTSP:1 must NOT match ONVIF:1)
  assert.equal(merged.nodes.length, 4)

  const vlCam = merged.nodes.find(n => n.deviceId === 'dev-cam-vl-2')
  assert.ok(vlCam?.videoDevice, 'VLSTREAM:2 should attach to dev-cam-vl-2')
  assert.equal(vlCam.onlineStatus, 'ONLINE', 'WVP real-time online status should win for matched video device')

  const rtspCam = merged.nodes.find(n => n.deviceId === 'dev-cam-rtsp-1')
  assert.equal(rtspCam?.videoDevice, null, 'ONVIF:1 must NOT collide with RTSP:1 by bare rowId')

  const unbound = merged.nodes.find(n => n.deviceId === 'dev-unbound-ipc')
  assert.equal(unbound?.videoDevice, null)

  const deviceMap = new Map(videoDevices.map(d => [d.id, d]))
  assert.equal(resolvePlayableVideoDevice(vlCam, deviceMap)?.id, 'VLSTREAM:2')
  assert.equal(resolvePlayableVideoDevice(rtspCam, deviceMap), null)
  assert.equal(resolvePlayableVideoDevice(unbound, deviceMap), null)
  assert.equal(
    resolvePlayableVideoDevice({ deviceId: 'other', externalAdapterRef: { wvpProtocol: 'VLSTREAM', wvpRowId: '2' } }, deviceMap)?.id,
    'VLSTREAM:2'
  )
})

test('resolveDeviceVisualMeta strictly reserves video icon for playable streams and classifies non-video roles and types', () => {
  assert.deepEqual(
    resolveDeviceVisualMeta({
      deviceId: 'ONVIF:13',
      deviceName: '摄像头-onvif-13',
      nodeType: 'DIRECT',
      isVideoDevice: true,
      category: 'VIDEO',
      videoDevice: { id: 'ONVIF:13' }
    }),
    {
      playableVideo: true,
      isSubDevice: false,
      role: 'video',
      iconKind: 'video',
      categoryLabel: '视频设备'
    }
  )

  // Sub-device inheriting stale VIDEO category with no playable stream must show sensor sub-device icon
  assert.deepEqual(
    resolveDeviceVisualMeta({
      deviceId: 'phase-a-sub-01',
      deviceName: 'RS485温湿度探头',
      nodeType: 'SUB_DEVICE',
      parentDeviceId: 'phase-a-main-01',
      isVideoDevice: true,
      category: 'VIDEO',
      productKey: 'VLS-7F713BF5',
      productName: 'AI 摄像机',
      videoDevice: null
    }),
    {
      playableVideo: false,
      isSubDevice: true,
      role: 'sub',
      iconKind: 'sensor',
      categoryLabel: '子设备 · 传感器'
    }
  )

  // Sub-device named 温度传感器 bound to a switch product should still show sensor icon
  assert.deepEqual(
    resolveDeviceVisualMeta({
      deviceId: 'dev-dc452223-14f',
      deviceName: '温度传感器',
      nodeType: 'SUB_DEVICE',
      parentDeviceId: 'AETY-00-D4AV',
      category: 'SWITCH',
      productKey: 'EDGE-GW-SWITCH-D505C631',
      videoDevice: null
    }),
    {
      playableVideo: false,
      isSubDevice: true,
      role: 'sub',
      iconKind: 'sensor',
      categoryLabel: '子设备 · 传感器'
    }
  )

  assert.deepEqual(
    resolveDeviceVisualMeta({
      deviceId: 'dev-55bfc148-723',
      deviceName: '报警继电器',
      nodeType: 'SUB_DEVICE',
      parentDeviceId: 'dev-dba79536-dbc',
      category: 'SWITCH',
      videoDevice: null
    }),
    {
      playableVideo: false,
      isSubDevice: true,
      role: 'sub',
      iconKind: 'switch',
      categoryLabel: '子设备 · 开关/控制'
    }
  )

  // Gateways inheriting stale VIDEO category with no stream must render as gateway
  for (const [id, name] of [['phase-a-main-01', '配电房主控盒'], ['111111', '麦克风']]) {
    assert.deepEqual(
      resolveDeviceVisualMeta({
        deviceId: id,
        deviceName: name,
        nodeType: 'GATEWAY',
        isVideoDevice: true,
        category: 'VIDEO',
        videoDevice: null
      }),
      {
        playableVideo: false,
        isSubDevice: false,
        role: 'gateway',
        iconKind: 'gateway',
        categoryLabel: '网关主设备'
      }
    )
  }

  // Unbound DIRECT camera archive renders as non-video IoT main device
  assert.deepEqual(
    resolveDeviceVisualMeta({
      deviceId: 'dev-b1b79efa-19c',
      deviceName: '1111',
      nodeType: 'DIRECT',
      isVideoDevice: true,
      category: 'VIDEO',
      videoDevice: null
    }),
    {
      playableVideo: false,
      isSubDevice: false,
      role: 'gateway',
      iconKind: 'gateway',
      categoryLabel: '联网主设备'
    }
  )

  // Generic sub-device falls back to sub icon
  assert.deepEqual(
    resolveDeviceVisualMeta({
      deviceId: 'dev-sub-generic',
      deviceName: '扩展模块A',
      nodeType: 'SUB_DEVICE',
      parentDeviceId: 'gw-1',
      category: 'OTHER',
      videoDevice: null
    }),
    {
      playableVideo: false,
      isSubDevice: true,
      role: 'sub',
      iconKind: 'sub',
      categoryLabel: '子设备'
    }
  )
})
