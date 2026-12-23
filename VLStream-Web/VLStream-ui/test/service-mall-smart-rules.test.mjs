import test from 'node:test'
import assert from 'node:assert/strict'
import { ruleState, summarizeRules } from '../src/views/ServiceMall/smartRules.mjs'

const flow = { modelId: 'flow', modelName: '进出', supported: true, status: 'running',
  runtimeState: 'partial_running', runningCount: 1, enabledCount: 2,
  rules: [{ ruleId: 'one', runtimeState: 'armed' }, { ruleId: 'two', runtimeState: 'waiting_video' }] }
const empty = { modelId: 'face', modelName: '人脸', runtimeState: 'not_configured',
  status: 'disabled', rules: [], enabledCount: 0, runningCount: 0 }
const camera = (deviceId, models) => ({ deviceId, status: 1, smartRulesCurrent: true,
  smartRulesJson: JSON.stringify({ contentType: 'smartRules', models }) })

test('Smart cards count distinct cameras and preserve every instance and empty card', () => {
  const a = camera('a', [empty, flow])
  const result = summarizeRules([a, a, camera('b', [flow])])
  assert.equal(result.onlineCount, 2)
  assert.equal(result.instanceCount, 4)
  assert.equal(result.runningModelCount, 1)
  assert.equal(result.cameraCount, 2)
  const [first, second] = result.models
  assert.deepEqual([first.label, first.runningCount, first.running, first.enabled], ['部分运行', 2, 2, 4])
  assert.deepEqual(first.devices[0].card.rules, flow.rules)
  assert.equal(second.label, '未配置')
})

test('offline or unconfirmed snapshots never show live activity', () => {
  const offline = { ...camera('off', [flow]), status: 0 }
  assert.equal(summarizeRules([offline]).models.length, 0)
  const stale = { ...camera('stale', [flow]), smartRulesCurrent: false }
  const result = summarizeRules([offline, stale], true)
  assert.equal(result.cameraCount, 0)
  assert.equal(result.models[0].running, 0)
  assert.deepEqual(result.models[0].devices.map(d => d.state), ['离线', '未知'])
})

test('weight lists are isolated, empty Smart snapshots count as reported', () => {
  const result = summarizeRules([{ deviceId: 'x', status: 1, modelsJson: [flow] }, camera('y', [])])
  assert.equal(result.reported, 1)
  assert.equal(result.models.length, 0)
})

test('unknown states are visible and never imply running', () => {
  const result = summarizeRules([camera('x', [{ ...flow, runtimeState: 'new_state' }])])
  assert.equal(result.models[0].label, '未知状态（new_state）')
  assert.equal(result.runningModelCount, 0)
  assert.equal(ruleState({ runtimeState: 'outside_schedule' }), '布防时段外')
  assert.equal(ruleState({ runtimeState: 'audio_error' }), '音频服务异常')
})
