import test from 'node:test'
import assert from 'node:assert/strict'
import { PROTOCOL_OPTIONS, formatGatewayProtocol, formatGatewayStatus, formatProtocol } from '../src/utils/proLabels.js'
import { resolveProtocolBucket } from '../src/utils/unifiedDeviceGraph.mjs'
import { templateCapabilities, templatePageParams } from '../src/utils/iotTemplateLibrary.mjs'
import {
  canKeepCommunity, canWriteGateway, gatewayError, gatewayForm, gatewayPayload, mappingError, needsConfiguration,
  parsePoints, pointError, readCodecText, simulationSample, writablePoints, writeOptions
} from '../src/utils/iotGateway.mjs'

const props = [
  { identifier: 'charge', dataType: 'INT', accessMode: 'r' },
  { identifier: 'contact', dataType: 'BOOL', accessMode: 'rw' },
  { identifier: 'level', dataType: 'DOUBLE', accessMode: 'rw' }
]

test('codec upload accepts UTF-8 rules only and rejects renamed binaries and native references', async () => {
  const file = (name, text) => ({ name, size: text.length, arrayBuffer: async () => new TextEncoder().encode(text) })
  for (const name of ['driver.DLL', 'native.so.txt', 'x.dylib', 'x.EXE', 'other.bin']) {
    assert.equal(await readCodecText(file(name, 'rule')), null)
  }
  for (const text of ['MZ\x00\x00', '\x7fELF', 'driver.dylib', 'a'.repeat(16385)]) {
    assert.equal(await readCodecText(file('rule.json', text)), null)
  }
  assert.equal(await readCodecText(file('rule.lua', 'return 1')), 'return 1')
})

test('product, gateway and graph labels distinguish polling and listening', () => {
  for (const protocol of ['SNMP', 'MODBUS_TCP', 'MODBUS_RTU']) {
    assert.equal(formatProtocol(protocol), PROTOCOL_OPTIONS.find(p => p.value === protocol).label)
    assert.equal(resolveProtocolBucket(protocol), 'INDUSTRIAL')
  }
  assert.equal(formatGatewayProtocol('SNMP'), 'SNMP (UDP)')
  assert.equal(formatGatewayStatus('RUNNING', 'CLIENT_POLL'), '轮询中')
  assert.equal(formatGatewayStatus('RUNNING'), '监听中')
})

test('template search sends all active filters and resets page for a new query', () => {
  const filters = { keyword: '  Alpha UPS  ', category: 'UPS', protocolType: 'SNMP' }
  assert.deepEqual(templatePageParams(filters, 5), { ...filters, source: 'PLAZA', keyword: 'Alpha UPS', pageNum: 5, pageSize: 12 })
  assert.equal(templatePageParams(filters).pageNum, 1)
  assert.equal(templatePageParams({ ...filters, mappedOnly: true }).mappedOnly, true)
  assert.equal(JSON.stringify(templatePageParams({ keyword: '   ', category: '', protocolType: '' })), '{"source":"PLAZA","pageNum":1,"pageSize":12}')
  assert.deepEqual(templatePageParams(filters, 2, 'SUB_DEVICE'), {
    ...filters,
    source: 'PLAZA',
    keyword: 'Alpha UPS',
    nodeScope: 'SUB_DEVICE',
    pageNum: 2,
    pageSize: 12
  })
  assert.equal(templatePageParams({ keyword: '', category: '', protocolType: '' }, 1, 'MAIN').nodeScope, 'MAIN')
})

test('capabilities require real point sets or parsers, not protocol labels', () => {
  assert.deepEqual(templateCapabilities({ protocolType: 'SNMP', endpointCount: 1 }), [])
  assert.deepEqual(templateCapabilities({ hasModbus: true, hasSnmp: true, codecCount: 1 }), ['寄存器映射', 'OID 映射', '解析规则'])
})

const oid = '1.3.6.1.2.1.33.1.2.4.0'
const snmp = {
  id: 'endpoint', revision: 5, name: 'UPS', protocolType: 'SNMP', host: '192.0.2.1', port: 161, deviceId: 'dev',
  hasSnmpCommunity: true, registerMappingJson: JSON.stringify([{ identifier: 'charge', oid, dataType: 'INT' }])
}

test('polling defaults do not target localhost or enable unbound clones', () => {
  for (const protocol of ['SNMP', 'MODBUS_TCP', 'MODBUS_RTU']) {
    const form = gatewayForm(protocol)
    assert.equal(form.transportMode, 'CLIENT_POLL')
    assert.equal(form.host, '')
    assert.equal(form.deviceId, '')
    assert.equal(form.port, protocol === 'SNMP' ? 161 : 502)
    assert.ok(needsConfiguration(form))
  }
  assert.equal(gatewayForm('TCP').transportMode, 'SERVER')
  assert.equal(gatewayForm('SNMP').snmpVersion, 'v2c')
  assert.equal(needsConfiguration(snmp), false)
  assert.ok(needsConfiguration({ ...snmp, hasSnmpCommunity: false }))
})

test('editing never restores a secret or posts runtime identifiers, changed destinations require re-entry', () => {
  const form = gatewayForm('SNMP', { ...snmp, snmpCommunity: 'should-not-copy', tenantId: 'other', status: 'RUNNING' })
  assert.ok(canKeepCommunity(form, snmp))
  assert.equal(form.snmpCommunity, '')
  assert.equal(gatewayError(form, snmp, props), '')
  const payload = gatewayPayload(form, 'product')
  assert.equal(payload.revision, 5)
  for (const key of ['snmpCommunity', 'tenantId', 'status', 'hasSnmpCommunity']) assert.ok(!(key in payload))
  for (const change of [{ host: '192.0.2.2' }, { port: 162 }, { id: 'other' }]) {
    assert.match(gatewayError({ ...form, ...change }, snmp, props), /团体名/)
  }
  form.host = '192.0.2.2'
  form.snmpCommunity = '******'
  assert.match(gatewayError(form, snmp, props), /团体名/)
  form.snmpCommunity = 'example'
  form.snmpVersion = 'v1'
  assert.equal(gatewayError(form, snmp, props), '')
  assert.equal(gatewayPayload(form, 'product').snmpCommunity, 'example')
  assert.ok(!('snmpCommunity' in gatewayPayload({ ...form, protocolType: 'MODBUS_TCP' }, 'product')))
  form.snmpVersion = 'v3'
  assert.match(gatewayError(form, snmp, props), /v2c/)
})

test('SNMP requires canonical OIDs, finite scale, known properties and unique identifiers', () => {
  const item = { identifier: 'charge', oid, dataType: 'INT', scale: 0.1, offset: -1 }
  assert.equal(pointError(item, true, props), '')
  for (const change of [{ oid: 'sysName.0' }, { oid: '1.40.7' }, { oid: '1.3.4294967296' }, { oid: '1..3' },
    { scale: Infinity }, { identifier: 'ghost' }, { enumMap: [] }, { community: 'not-allowed' }]) {
    assert.ok(pointError({ ...item, ...change }, true, props))
  }
  assert.match(mappingError({ ...snmp, registerMappingJson: JSON.stringify([item, item]) }, props), /#2.*重复/)
  assert.ok(mappingError({ ...snmp, registerMappingJson: '[null]' }, props))
  assert.ok(mappingError({ ...snmp, registerMappingJson: '[' }, props))
  assert.deepEqual(JSON.parse(simulationSample(snmp)), { [oid]: 1 })
})

test('Modbus supports FC01/02 BOOL and FC03/04 32-bit values, bits and all four orders', () => {
  for (const functionCode of [1, 2]) {
    const p = { identifier: 'contact', address: 0, functionCode }
    assert.equal(pointError(p, false, props), '')
    assert.ok(pointError({ ...p, bit: 0 }, false, props))
    assert.ok(pointError({ ...p, dataType: 'INT16' }, false, props))
    assert.equal(simulationSample({ registerMappingJson: JSON.stringify([p]) }), '0' + functionCode + ' 01 00')
  }
  for (const functionCode of [3, 4]) {
    const p = { identifier: 'level', functionCode, address: 65534, dataType: 'UINT32' }
    for (const byteOrder of ['ABCD', 'BADC', 'CDAB', 'DCBA']) assert.equal(pointError({ ...p, byteOrder }, false, props), '')
    assert.ok(pointError({ ...p, address: 65535 }, false, props))
    assert.ok(pointError({ ...p, bit: 32 }, false, props))
    assert.equal(pointError({ ...p, bit: 31 }, false, props), '')
    assert.equal(simulationSample({ registerMappingJson: JSON.stringify([p]) }), '0' + functionCode + ' 04 00 00 00 00')
  }
  const [legacy] = parsePoints('[{"identifier":"charge","address":"0","dataType":"int16","scale":"0.1"}]')
  assert.equal(pointError(legacy, false, props), '')
  assert.equal(legacy.address, 0)
})

test('writes require explicit matching permissions, writable properties, running gateway and published product', () => {
  const coil = { identifier: 'contact', address: 4, functionCode: 1, dataType: 'BOOL', writeFunctionCode: 5 }
  const register = { identifier: 'level', address: 2, functionCode: 3, dataType: 'UINT16', writeFunctionCode: 6 }
  const gw = { protocolType: 'MODBUS_TCP', status: 'RUNNING', slaveId: 1, deviceId: 'dev', registerMappingJson: JSON.stringify([coil, register]) }
  const product = { status: 'PUBLISHED' }
  const permissions = ['vls:iot:device:edit', 'vls:iot:product:edit']
  assert.equal(canWriteGateway(gw, product, permissions), true)
  assert.equal(canWriteGateway(gw, product, permissions.slice(1)), false)
  assert.equal(canWriteGateway(gw, { status: 'DRAFT' }, permissions), false)
  for (const change of [{ status: 'STOPPED' }, { slaveId: 0 }, { protocolType: 'SNMP' }, { deviceId: '' }]) {
    assert.equal(canWriteGateway({ ...gw, ...change }, product, ['*:*:*']), false)
  }
  assert.deepEqual(writablePoints(gw, props), [coil, register])
  assert.deepEqual(writeOptions(coil, props[1]), [5, 15])
  assert.deepEqual(writeOptions(register, props[2]), [6, 16])
  assert.deepEqual(writeOptions({ ...register, dataType: 'FLOAT32' }, props[2]), [16])
  assert.deepEqual(writeOptions(register, props[0]), [])
  for (const change of [{ bit: 0 }, { enumMap: { 1: 'on' } }, { functionCode: 4 }, { scale: 0 }]) {
    assert.ok(pointError({ ...register, ...change }, false, props))
  }
})
