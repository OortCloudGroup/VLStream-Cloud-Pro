import test from 'node:test'
import assert from 'node:assert/strict'
import {
  analyzeIdentifierReferences,
  computeTslDiff,
  buildDefaultDryRunMapping,
  resolveTriggerOperatorsForType
} from '../src/utils/iotModelAuditHelpers.mjs'
import {
  getAllowedProtocolOptions,
  getProtocolDownlinkCapabilities
} from '../src/utils/proLabels.js'

test('analyzeIdentifierReferences finds property and service references across configs', () => {
  const propRes = analyzeIdentifierReferences({
    kind: 'property',
    identifier: 'voltage',
    triggers: [{ id: 't1', name: 'Low Voltage', identifier: 'voltage' }],
    routes: [{ id: 'r1', name: 'DB Sink', configJson: JSON.stringify({ fieldMappings: [{ sourceField: 'voltage', targetColumn: 'v' }] }) }],
    codecs: [{ id: 'c1', name: 'Lua Decoder', mappingJson: '{"voltage":"v"}', scriptContent: '' }],
    gateways: [{ id: 'g1', name: 'SNMP GW', registerMappingJson: '[{"identifier":"voltage","oid":"1.3.6.1"}]' }],
    viewConfig: { detail: { properties: ['voltage', 'temp'] } }
  })
  assert.equal(propRes.total, 5)
  assert.equal(propRes.refs.triggers.length, 1)
  assert.equal(propRes.refs.routes.length, 1)
  assert.equal(propRes.refs.codecs.length, 1)
  assert.equal(propRes.refs.gateways.length, 1)
  assert.equal(propRes.refs.viewConfig.length, 1)

  const svcRes = analyzeIdentifierReferences({
    kind: 'service',
    identifier: 'reboot',
    triggers: [{ id: 't2', linkageEnabled: 1, linkageServiceIdentifier: 'reboot' }],
    schedules: [{ id: 's1', serviceIdentifier: 'reboot' }],
    codecs: [{ id: 'c2', scriptContent: 'if cmd == "reboot" then return "AA" end' }]
  })
  assert.equal(svcRes.total, 3)
})

test('computeTslDiff accurately detects added, modified, and removed items', () => {
  const cur = {
    properties: [
      { identifier: 'temp', dataType: 'DOUBLE' },
      { identifier: 'old_flag', dataType: 'BOOL' }
    ],
    events: [],
    services: []
  }
  const next = {
    properties: [
      { identifier: 'temp', dataType: 'FLOAT' },
      { identifier: 'humidity', dataType: 'DOUBLE' }
    ],
    events: [{ identifier: 'overheat' }],
    services: []
  }
  const diff = computeTslDiff(cur, next)
  assert.equal(diff.properties.added.length, 1)
  assert.equal(diff.properties.modified.length, 1)
  assert.equal(diff.properties.removed.length, 1)
  assert.equal(diff.events.added.length, 1)
  assert.equal(diff.totalChanges, 4)
})

test('buildDefaultDryRunMapping uses actual model properties without hardcoded fields', () => {
  const mapping = buildDefaultDryRunMapping([
    { identifier: 'batteryVoltage' },
    { identifier: 'charge' }
  ])
  assert.deepEqual(mapping, { batteryVoltage: 'batteryVoltage', charge: 'charge' })
})

test('resolveTriggerOperatorsForType returns typed operators and input kinds', () => {
  assert.equal(resolveTriggerOperatorsForType('DOUBLE').inputKind, 'number')
  assert.equal(resolveTriggerOperatorsForType('BOOL').inputKind, 'bool')
  assert.deepEqual(resolveTriggerOperatorsForType('BOOL').operators.map(o => o.value), ['EQ', 'NEQ'])
  assert.equal(resolveTriggerOperatorsForType('ENUM').inputKind, 'enum')
  assert.equal(resolveTriggerOperatorsForType('STRING').inputKind, 'text')
  assert.ok(resolveTriggerOperatorsForType('STRING').operators.some(o => o.value === 'CONTAINS'))
})

test('getAllowedProtocolOptions and getProtocolDownlinkCapabilities enforce consistent rules', () => {
  const gwOptions = getAllowedProtocolOptions('GATEWAY').map(o => o.value)
  assert.ok(!gwOptions.includes('GB28181'))
  assert.ok(!gwOptions.includes('RTSP'))
  assert.ok(gwOptions.includes('VLS_MQTT_V3'))

  assert.equal(getProtocolDownlinkCapabilities('VLS_MQTT_V3').canInvokeService, true)
  assert.equal(getProtocolDownlinkCapabilities('MODBUS_TCP').canWriteProperty, true)
  assert.equal(getProtocolDownlinkCapabilities('MODBUS_TCP').canInvokeService, false)
  assert.equal(getProtocolDownlinkCapabilities('SNMP').canWriteProperty, false)
  assert.equal(getProtocolDownlinkCapabilities('HTTP_JSON').canWriteProperty, false)
})
