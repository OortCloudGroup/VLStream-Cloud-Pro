import { test } from 'node:test'
import assert from 'node:assert/strict'
import {
  buildSubDeviceIndex,
  createSubDeviceIndexCache,
  findSubDevicesForRow,
  parseExternalRef
} from '../src/utils/subDeviceLookup.mjs'

test('parseExternalRef handles strings, objects and malformed values safely', () => {
  assert.deepEqual(parseExternalRef(null), {})
  assert.deepEqual(parseExternalRef('{bad-json'), {})
  assert.deepEqual(parseExternalRef('[1,2,3]'), {})
  assert.deepEqual(parseExternalRef('{"wvpProtocol":"VLSTREAM","wvpRowId":"12"}'), {
    wvpProtocol: 'VLSTREAM',
    wvpRowId: '12'
  })
  assert.deepEqual(parseExternalRef({ wvpProtocol: 'RTSP', wvpRowId: 6 }), {
    wvpProtocol: 'RTSP',
    wvpRowId: 6
  })
})

test('findSubDevicesForRow matches by deviceId, protocol:rowId, synthetic id and returns empty when unmounted', () => {
  const index = buildSubDeviceIndex({
    nodes: [
      {
        deviceId: 'AETY-00-84L2-QE81-00004998',
        deviceName: 'OORT AI_BOX',
        externalAdapterRef: { wvpProtocol: 'VLSTREAM', wvpRowId: '12' }
      },
      {
        deviceId: 'sub-temp-01',
        deviceName: '机房温湿度',
        parentDeviceId: 'AETY-00-84L2-QE81-00004998'
      },
      {
        deviceId: 'custom-camera-7',
        deviceName: '自定义摄像机',
        externalAdapterRefJson: '{"wvpProtocol":"CUSTOM","wvpRowId":"7"}'
      },
      {
        deviceId: 'sub-relay-01',
        deviceName: '门禁继电器',
        parentGatewayDeviceId: 'custom-camera-7'
      },
      {
        deviceId: 'ehome-5',
        deviceName: 'EHome IPC',
        externalAdapterRef: { wvpProtocol: 'EHOME', wvpRowId: '5' }
      },
      {
        deviceId: 'sub-smoke-01',
        deviceName: '烟雾传感',
        parentDeviceId: 'ehome-5'
      },
      {
        deviceId: 'camera-no-children',
        deviceName: '孤立摄像机',
        externalAdapterRef: { wvpProtocol: 'ONVIF', wvpRowId: '23' }
      }
    ]
  })

  const vls = findSubDevicesForRow(index, {
    deviceId: 'AETY-00-84L2-QE81-00004998',
    protocol: 'VLSTREAM',
    rowId: 12
  })
  assert.equal(vls.parentIotDeviceId, 'AETY-00-84L2-QE81-00004998')
  assert.deepEqual(vls.subDevices.map(d => d.deviceId), ['sub-temp-01'])

  const customByRow = findSubDevicesForRow(index, {
    deviceId: 'another-code',
    protocol: 'CUSTOM',
    rowId: 7
  })
  assert.equal(customByRow.parentIotDeviceId, 'custom-camera-7')
  assert.deepEqual(customByRow.subDevices.map(d => d.deviceId), ['sub-relay-01'])

  const ehomeSynthetic = findSubDevicesForRow(index, {
    deviceId: '',
    protocol: 'EHOME',
    rowId: 5
  })
  assert.equal(ehomeSynthetic.parentIotDeviceId, 'ehome-5')
  assert.deepEqual(ehomeSynthetic.subDevices.map(d => d.deviceId), ['sub-smoke-01'])

  const emptyChildCamera = findSubDevicesForRow(index, {
    deviceId: 'onvif-23',
    protocol: 'ONVIF',
    rowId: 23
  })
  assert.equal(emptyChildCamera.parentIotDeviceId, 'camera-no-children')
  assert.deepEqual(emptyChildCamera.subDevices, [])

  const unenrolled = findSubDevicesForRow(index, {
    deviceId: 'never-enrolled',
    protocol: 'RTSP',
    rowId: 999
  })
  assert.equal(unenrolled.parentIotDeviceId, '')
  assert.deepEqual(unenrolled.subDevices, [])
})

test('createSubDeviceIndexCache deduplicates concurrent fetches, honors TTL, invalidates and isolates tenant scope', async () => {
  let clock = 1000
  let scope = 'tenant-A'
  let calls = 0
  const cache = createSubDeviceIndexCache({
    fetcher: async () => {
      calls++
      await new Promise(resolve => setTimeout(resolve, 10))
      return {
        nodes: [
          { deviceId: `parent-${scope}-${calls}` },
          { deviceId: `child-${calls}`, parentDeviceId: `parent-${scope}-${calls}` }
        ]
      }
    },
    getScopeKey: () => scope,
    ttlMs: 5000,
    now: () => clock
  })

  const [a, b] = await Promise.all([cache.fetch(), cache.fetch()])
  assert.equal(calls, 1)
  assert.equal(a, b)
  assert.equal(findSubDevicesForRow(a, { deviceId: 'parent-tenant-A-1' }).subDevices.length, 1)

  const cachedHit = await cache.fetch()
  assert.equal(calls, 1)
  assert.equal(cachedHit, a)

  clock += 6000
  const expiredMiss = await cache.fetch()
  assert.equal(calls, 2)
  assert.equal(findSubDevicesForRow(expiredMiss, { deviceId: 'parent-tenant-A-2' }).subDevices.length, 1)

  cache.invalidate()
  await cache.fetch()
  assert.equal(calls, 3)

  scope = 'tenant-B'
  const switched = await cache.fetch()
  assert.equal(calls, 4)
  assert.equal(findSubDevicesForRow(switched, { deviceId: 'parent-tenant-B-4' }).subDevices.length, 1)
})

test('createSubDeviceIndexCache returns empty index cleanly if fetcher throws', async () => {
  const cache = createSubDeviceIndexCache({
    fetcher: async () => {
      throw new Error('404 or network unavailable')
    }
  })
  const idx = await cache.fetch()
  assert.deepEqual(findSubDevicesForRow(idx, { deviceId: 'any' }), {
    parentIotDeviceId: '',
    subDevices: []
  })
})
