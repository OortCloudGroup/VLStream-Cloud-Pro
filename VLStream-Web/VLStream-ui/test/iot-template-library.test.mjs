import test from 'node:test'
import assert from 'node:assert/strict'
import { templatePageParams, plazaCodecFields } from '../src/utils/iotTemplateLibrary.mjs'

test('source and scope stay independent when paging saved templates', () => {
  for (const scope of ['MAIN', 'SUB_DEVICE']) {
    assert.equal(templatePageParams({}, 1, scope).source, 'PLAZA')
    const params = templatePageParams({ source: 'TENANT', mappedOnly: true }, 3, scope)
    assert.equal(params.source, 'TENANT')
    assert.equal(params.nodeScope, scope)
    assert.equal(params.pageNum, 3)
    assert.equal(params.mappedOnly, true)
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
