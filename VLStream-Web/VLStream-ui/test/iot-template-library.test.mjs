import test from 'node:test'
import assert from 'node:assert/strict'
import { templatePageParams, plazaCodecFields, templateCapabilities, referenceOnly, matchesPlazaKind, pointMapFields } from '../src/utils/iotTemplateLibrary.mjs'

test('only verified catalog capabilities get checks; tenant rules retain their own label', () => {
  const row = { codecCount: 2, templateCodecCount: 2, verifiedCodecCount: 0 }
  assert.deepEqual(templateCapabilities(row), [])
  assert.equal(referenceOnly(row), true)
  assert.equal(referenceOnly({ parserVerifyStatus: 'TEMPLATE' }), true)
  assert.equal(referenceOnly({ ...row, hasSnmp: true }), false)
  assert.deepEqual(templateCapabilities({ ...row, verifiedCodecCount: 1 }), ['已核实解析器'])
  assert.deepEqual(templateCapabilities({ templateSource: 'TENANT', codecCount: 1 }), ['解析规则'])
  assert.deepEqual(templateCapabilities({ codecCount: 1, parserVerifyStatus: 'CUSTOM' }), [])
})

test('maps cannot be scripts and only default acquisition settings are replaced', () => {
  for (const type of ['SNMP_OID', 'MODBUS_MAP']) assert.equal(matchesPlazaKind(type), false)
  assert.equal(matchesPlazaKind('SANDBOX_SCRIPT', 'SNMP'), false)
  const form = { port: 161, snmpVersion: 'v2c', pollIntervalSeconds: 60, host: 'site', snmpCommunity: 'local' }
  const pointMap = { register_mappings: [{ identifier: 'a' }], port: 8161, snmp_version: 'v1', slave_id: 4, poll_interval_seconds: 10, host: 'other' }
  const detail = { codecType: 'SNMP_OID', pointMap }
  assert.equal(pointMapFields(form, detail, 'MODBUS'), null)
  assert.deepEqual(pointMapFields(form, detail, 'SNMP'), { port: 8161, snmpVersion: 'v1', registerMappingJson: '[{"identifier":"a"}]' })
  assert.deepEqual(pointMapFields({ port: 8502, slaveId: 1 }, { ...detail, codecType: 'MODBUS_MAP' }, 'MODBUS'),
    { slaveId: 4, pollIntervalSeconds: 10, registerMappingJson: '[{"identifier":"a"}]' })
})

test('source, scope, and pageSize stay independent when paging saved templates', () => {
  for (const scope of ['MAIN', 'SUB_DEVICE']) {
    const defaults = templatePageParams({}, 1, scope)
    assert.equal(defaults.source, 'PLAZA')
    assert.equal(defaults.pageSize, 20)
    const params = templatePageParams({ source: 'TENANT', mappedOnly: true }, 3, scope, 50)
    assert.equal(params.source, 'TENANT')
    assert.equal(params.nodeScope, scope)
    assert.equal(params.pageNum, 3)
    assert.equal(params.pageSize, 50)
    assert.equal(params.mappedOnly, true)
    assert.equal(templatePageParams({}, 1, scope, 999).pageSize, 100)
  }
})

test('selecting a parser updates executable fields without replacing local identity', () => {
  const parser = { id: 'remote', uid: 'p', version: '1.0', name: 'Rule', codecType: 'TAG_RULE', scriptContent: '[D[1]]' }
  const form = { id: 'local', enabled: 0, mappingJson: 'old' }
  Object.assign(form, plazaCodecFields(parser))
  assert.deepEqual(form, { id: 'local', enabled: 0, name: 'Rule', codecType: 'TAG_RULE', direction: 'BOTH',
    scriptContent: '[D[1]]', mappingJson: '', sourceParserUid: 'p', sourceParserVersion: '1.0' })
  assert.equal(plazaCodecFields({ ...parser, direction: 'DOWN' }).direction, 'DOWN')
})
