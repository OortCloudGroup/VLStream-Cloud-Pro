import test from 'node:test'
import assert from 'node:assert/strict'
import {
  PROTOCOL_OPTIONS,
  formatProtocol,
  mapCanonicalToSidebarProtocol,
  mapSidebarProtocolToCanonical,
  normalizeProtocolValue
} from '../src/utils/proLabels.js'

test('PROTOCOL_OPTIONS uses canonical runtime protocols and excludes fake SERIAL', () => {
  const values = PROTOCOL_OPTIONS.map(o => o.value)
  assert.ok(values.includes('MODBUS_TCP'))
  assert.ok(values.includes('MODBUS_RTU'))
  assert.ok(values.includes('UDP'))
  assert.ok(values.includes('COAP'))
  assert.ok(values.includes('TCP_JSON'))
  assert.ok(!values.includes('SERIAL'))
  assert.ok(!values.includes('MODBUS'))
  assert.ok(!values.includes('TCP_RAW'))
})

test('normalizeProtocolValue preserves VLS_MQTT_V2 without silent migration', () => {
  assert.equal(normalizeProtocolValue('VLS_MQTT_V2'), 'VLS_MQTT_V2')
  assert.equal(normalizeProtocolValue('TCP_RAW'), 'TCP')
  assert.equal(formatProtocol('VLS_MQTT_V2'), 'VLStream MQTT (v2.2 兼容)')
})

test('sidebar protocol keys round-trip cleanly with canonical protocol codes', () => {
  assert.equal(mapSidebarProtocolToCanonical('mb_tcp'), 'MODBUS_TCP')
  assert.equal(mapSidebarProtocolToCanonical('mb_rtu'), 'MODBUS_RTU')
  assert.equal(mapSidebarProtocolToCanonical('udp'), 'UDP')
  assert.equal(mapSidebarProtocolToCanonical('coap'), 'COAP')
  assert.equal(mapSidebarProtocolToCanonical('http'), 'HTTP_JSON')
  assert.equal(mapCanonicalToSidebarProtocol('MODBUS_TCP'), 'mb_tcp')
  assert.equal(mapCanonicalToSidebarProtocol('MODBUS_RTU'), 'mb_rtu')
  assert.equal(mapCanonicalToSidebarProtocol('TCP_RAW'), 'tcp')
  assert.equal(mapCanonicalToSidebarProtocol('VLS_MQTT_V2'), 'mqtt')
})
