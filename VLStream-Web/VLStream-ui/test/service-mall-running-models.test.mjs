import test from 'node:test'
import assert from 'node:assert/strict'
import { rankRunningModels, refreshRunningModels, refreshServiceCards } from '../src/views/ServiceMall/runningModels.mjs'

const camera = (deviceId, modelsJson, status = 1) => ({ deviceId, deviceName: 'Camera ' + deviceId, modelsJson, status })
const running = (modelId, modelName) => ({ modelId, modelName, status: 'running' })

test('rank by distinct online cameras and count a multi-model camera only once in the total', () => {
  const first = running('2096927699258966018', 'Helmet')
  const second = running('2096927699258966019', 'Helmet')
  const a = camera('a', JSON.stringify([first, first, second]))
  const b = camera('b', [{ ...second, status: 'RUNNING', version: '2' }])
  const { models, cameraCount, onlineCount } = rankRunningModels([a, b, b, camera('offline', [first], 0)])
  assert.equal(cameraCount, 2)
  assert.equal(onlineCount, 2)
  assert.deepEqual(models.map(m => [m.id, m.devices.map(d => d.deviceId)]), [
    [second.modelId, ['a', 'b']], [first.modelId, ['a']]
  ])
})

test('exclude other statuses, unidentifiable and malformed entries without losing valid cameras', () => {
  const inactive = ['loaded', 'stopped', 'failed', 'unknown', undefined]
    .map(status => ({ modelId: '1', status }))
  const result = rankRunningModels([
    camera('one', inactive), camera('two', '{bad'), camera('three', null),
    camera('', [running('a')]), camera('four', [null, running('', 'Missing ID')]),
    { ...camera('five', []), capabilitiesJson: '["video","aiInfer"]' },
    { ...camera('six', []), capabilitiesJson: ['video'] }
  ])
  assert.deepEqual(result, { onlineCount: 2, cameraCount: 0, runningModelCount: 0, disabledModelCount: 0, models: [] })
})

test('rank by running count first, show disabled cameras separately and count mixed models once', () => {
  const disabled = modelId => ({ modelId, status: 'DISABLED' })
  const result = rankRunningModels([
    camera('a', [running('first'), disabled('mixed'), running('mixed'), disabled('mixed'), disabled('last')]),
    camera('b', [running('first'), disabled('mixed'), disabled('last')]),
    camera('c', [disabled('last'), disabled('last')]),
    camera('offline', [running('last'), disabled('first')], 0)
  ])
  assert.equal(result.runningModelCount, 2)
  assert.equal(result.disabledModelCount, 1)
  assert.equal(result.cameraCount, 2)
  assert.deepEqual(result.models.map(m => [m.id, m.runningCount, m.disabledCount]), [
    ['first', 2, 0], ['mixed', 1, 1], ['last', 0, 3]
  ])
  assert.deepEqual(result.models[1].devices.map(d => [d.deviceId, d.modelStatus]), [['a', 'running'], ['b', 'disabled']])
})

test('disabled-only inventories remain visible without inflating running totals', () => {
  const stopped = { modelId: 'face', status: 'disabled' }
  const result = rankRunningModels([camera('a', [stopped, { ...stopped, modelId: 'other' }]), camera('b', [stopped])])
  assert.equal(result.cameraCount, 0)
  assert.equal(result.runningModelCount, 0)
  assert.equal(result.disabledModelCount, 2)
  assert.deepEqual(result.models.map(m => [m.id, m.disabledCount]), [['face', 2], ['other', 1]])
})

test('resolve missing names from other reports and break ties consistently', () => {
  const a = camera('a', [running('2'), running('1', 'Alpha')])
  const b = camera('b', [running('1', 'Alpha'), running('2', 'Beta')])
  for (const list of [[a, b], [b, a]]) {
    assert.deepEqual(rankRunningModels(list).models.map(m => m.name), ['Alpha', 'Beta'])
  }
})

test('a cleared snapshot drops the model on refresh', () => {
  const device = camera('a', [running('1')])
  assert.equal(rankRunningModels([device]).cameraCount, 1)
  device.modelsJson = '[]'
  assert.equal(rankRunningModels([device]).models.length, 0)
})

test('live inventory adds built-ins, replaces stale models and retains the WVP row ID for playback', async () => {
  const parking = running('parking')
  const device = { ...camera('cam-a', [parking, running('old')]), id: 73 }
  const calls = []
  const updates = []
  await refreshRunningModels([device, device, camera('offline', [parking], 0), camera('video', [])],
    async id => {
      calls.push(id)
      return { data: [parking, running('builtin'), { modelId: 'face', status: 'disabled' }] }
    }, value => updates.push(value), new AbortController().signal)
  assert.deepEqual(calls, ['cam-a'])
  const result = updates.at(-1)
  assert.equal(result.unconfirmed, 0)
  assert.equal(result.cameraCount, 1)
  assert.deepEqual(result.models.map(m => m.id), ['builtin', 'parking', 'face'])
  assert.equal(result.models[2].devices[0].modelStatus, 'disabled')
  const row = result.models[0].devices[0]
  assert.equal(row.id, 73)
  assert.equal(row.online, true)
  assert.equal(row.deviceId, 'cam-a')
})

test('timeouts, malformed responses and conflicting empty replies keep only the affected heartbeats', async () => {
  const devices = ['timeout', 'invalid', 'empty', 'ok'].map(id => camera(id, [running('old')]))
  devices.push({ ...camera('no-models', []), capabilitiesJson: ['aiInfer'] })
  let result
  await refreshRunningModels(devices, async id => {
    if (id === 'timeout') throw new Error('timeout')
    if (id === 'invalid') return { data: null }
    return { data: id === 'ok' || id === 'no-models' ? [running('new')] : [] }
  }, value => { result = value }, new AbortController().signal)
  assert.equal(result.unconfirmed, 3)
  assert.deepEqual(result.models.map(m => [m.id, m.devices.length]), [['old', 3], ['new', 2]])
})

test('leaving the page cancels pending work and ignores late replies', async () => {
  const controller = new AbortController()
  const devices = Array.from({ length: 10 }, (_, i) => camera(String(i), [running('old')]))
  let calls = 0
  const updates = []
  const task = refreshRunningModels(devices, async () => {
    calls++
    return { data: [running('new')] }
  }, result => updates.push(result), controller.signal)
  controller.abort()
  await task
  assert.equal(calls, 4)
  assert.equal(updates.length, 1)
  assert.equal(updates[0].models[0].id, 'old')
})

test('full reports including empty inventories take precedence, only legacy cameras need queries', async () => {
  const calls = []
  let result
  await refreshRunningModels([
    { ...camera('new', JSON.stringify([running('car'), running('person'), { modelId: 'face', status: 'disabled' }])), modelReportRevision: '10' },
    { ...camera('cleared', '[]'), modelReportRevision: '12', capabilitiesJson: ['aiInfer'] },
    camera('legacy', [running('car')])
  ], async id => {
    calls.push(id)
    return { data: [running('person')] }
  }, value => { result = value }, new AbortController().signal)
  assert.deepEqual(calls, ['legacy'])
  assert.equal(result.onlineCount, 3)
  assert.deepEqual(result.models.map(m => [m.id, m.runningCount, m.disabledCount]),
    [['person', 2, 0], ['car', 1, 0], ['face', 0, 1]])
})

test('one grid prefers Smart inventories per camera and keeps legacy cameras and IDs distinct', async () => {
  const old = camera('old', [running('flow')])
  const smart = (id, models) => ({
    ...camera(id, [running('weight')]), smartRulesCurrent: true,
    smartRulesJson: JSON.stringify({ contentType: 'smartRules', models })
  })
  const card = { ...running('flow', 'Flow'), supported: true, runtimeState: 'partial_running',
    enabledCount: 2, runningCount: 1, rules: [{}, {}] }
  const calls = []
  let result
  await refreshServiceCards([smart('new', [card]), smart('empty', []), old, camera('off', [running('flow')], 0)],
    async id => { calls.push(id); return { data: [running('flow', 'Flow')] } },
    value => { result = value }, new AbortController().signal)
  assert.deepEqual(calls, ['old'])
  assert.equal(result.onlineCount, 3)
  assert.equal(result.cameraCount, 2)
  assert.deepEqual(result.models.map(m => m.key), ['rule:flow', 'weight:flow'])
  assert.equal(result.models[0].devices[0].card.rules.length, 2)
})
