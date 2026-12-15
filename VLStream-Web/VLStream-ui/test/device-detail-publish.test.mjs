import test from 'node:test'
import assert from 'node:assert/strict'
import {
  applyDetailViewConfig, toggleEditorDefaultViewKey, resolveEffectiveDetailSelection,
  reconcileViewConfigOnPropertyRename, reconcileViewConfigOnPropertyDelete, mergeAiGeneratedTsl,
  buildSchemaViewExportPayload, normalizeTslDocument, resolveModelStatus
} from '../src/views/VideoAggregation/deviceModelViewConfig.mjs'
import { DETAIL_BASE_FIELDS, resolveDeviceDetailView } from '../src/utils/deviceDetailView.mjs'

const source = {
  properties: [{ identifier: 'cpu_usage', name: 'CPU 使用率', dataType: 'INT', specs: { unit: '%' } }],
  events: [], services: []
}

test('old models retain full base fields, explicitly clearing all survives export', () => {
  const legacy = resolveEffectiveDetailSelection(source)
  assert.deepEqual(legacy.baseFields, DETAIL_BASE_FIELDS.map(item => item.key))
  const draft = applyDetailViewConfig(source, { baseFields: [], properties: [] })
  const moved = toggleEditorDefaultViewKey(draft, 'detail').tsl
  const exported = buildSchemaViewExportPayload({ card: { key: 'detail' }, tsl: moved })
  const loaded = normalizeTslDocument(JSON.parse(JSON.stringify(exported.tsl)))
  assert.deepEqual(loaded.viewConfig.detail, { baseFields: [], properties: [] })
  assert.equal(loaded.viewConfig.defaultViewKeys.includes('detail'), false)
  assert.equal(source.viewConfig, undefined)
  assert.equal(exported.detailView.fixedManagementRow, true)
})

test('editor selection feeds the published view without exposing unrelated reported values', () => {
  const draft = applyDetailViewConfig(source, {
    baseFields: ['online', 'deviceName', 'unknown'],
    properties: ['cpu_usage', 'cpu_usage', 'unknown']
  })
  const displayed = resolveDeviceDetailView({
    view: draft.viewConfig.detail, properties: draft.properties, reported: { mem_usage: 18 }
  }, { device: { telemetryJson: '{"cpu":38}' } })
  assert.deepEqual(displayed.baseFields.map(field => field.key), ['deviceName', 'online'])
  assert.deepEqual(displayed.properties.map(field => field.text), ['38%'])
  assert.equal(resolveModelStatus({ state: 'DRAFT', version: 2 }, { publishedVersion: 1 }).state, 'DRAFT')
})

test('renaming, deleting and regenerating properties maintain only valid references', () => {
  const draft = applyDetailViewConfig(source, { baseFields: ['online'], properties: ['cpu_usage'] })
  draft.properties[0].identifier = 'load'
  const renamed = reconcileViewConfigOnPropertyRename(draft, 'cpu_usage', 'load')
  assert.deepEqual(renamed.viewConfig.detail.properties, ['load'])
  const removed = reconcileViewConfigOnPropertyDelete(renamed, ['load'])
  assert.deepEqual(removed.viewConfig.detail.properties, [])
  const regenerated = mergeAiGeneratedTsl(source, renamed.viewConfig)
  assert.deepEqual(regenerated.viewConfig.detail, { baseFields: ['online'], properties: [] })
})
