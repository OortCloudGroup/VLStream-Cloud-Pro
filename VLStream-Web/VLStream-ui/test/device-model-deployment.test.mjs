import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import {
  DEPLOYMENT_RESULT_TTL_MS,
  DEPLOYMENT_STEPS,
  DISMISSED_DEPLOY_STORAGE_KEY,
  deploymentCardDismissKey,
  deploymentStageInfo,
  deviceDeploymentRows,
  deviceLatestDeployment,
  hasInFlightDeployment,
  isDeploymentCardFresh,
  persistDismissedDeploymentKey,
  readDismissedDeploymentKeys
} from '../src/utils/deviceModelDeployment.mjs'
import { deploymentStatus, deploymentTag } from '../src/utils/modelDispatchBatch.mjs'

test('device reports distinguish a disabled model from a stopped or running model', async () => {
  const source = readFileSync(new URL('../src/utils/deviceStateDisplay.js', import.meta.url), 'utf8')
    .replace("import { currentLocale, translatePhrase } from '@/i18n'", 'const translatePhrase = value => value')
  const { modelStatusText } = await import('data:text/javascript,' + encodeURIComponent(source))
  assert.equal(modelStatusText('disabled'), '已停用')
  assert.equal(modelStatusText('DISABLED'), '已停用')
  assert.equal(modelStatusText('running'), '运行中')
  assert.equal(modelStatusText('stopped'), '已停止')
  assert.equal(modelStatusText('custom'), 'custom')
  assert.equal(modelStatusText(null), '未上报')
})

test('device deployment status is scoped to the selected device and expires to unknown', () => {
  const now = 1_800_000_000_000
  const rows = deviceDeploymentRows([
    { requestId:'pending', deviceId:17, fileName:'model-a', dispatchStatus:'PUBLISHED', downloadExpiresAt:Math.floor(now / 1000) + 60 },
    { requestId:'expired', deviceId:'17', trainingId:'training-b', dispatchStatus:'DOWNLOADED', downloadExpiresAt:Math.floor(now / 1000) - 1 },
    { requestId:'other-device', deviceId:18, fileName:'model-c', dispatchStatus:'SUCCESS' }
  ], '17', now)

  assert.equal(rows.length, 1)
  assert.equal(rows[0].requestId, 'pending')
  assert.equal(rows[0].modelName, 'model-a')
  assert.equal(rows[0].label, deploymentStatus({ state:'PUBLISHED' }))
  assert.equal(rows[0].type, deploymentTag({ state:'PUBLISHED' }))
  assert.equal(rows[0].stageIndex, 0)
  assert.equal(rows.some(row => row.requestId === 'expired'), false)
})

test('deploymentStageInfo maps all progress and terminal states to clear steps and tones', () => {
  assert.equal(DEPLOYMENT_STEPS.length, 5)
  assert.equal(deploymentStageInfo('RECEIVED').stageIndex, 1)
  assert.equal(deploymentStageInfo('DOWNLOADING').stageIndex, 2)
  assert.equal(deploymentStageInfo('DOWNLOADED').stageIndex, 3)
  assert.equal(deploymentStageInfo('DOWNLOADED').label, '校验与安装中')
  assert.equal(deploymentStageInfo('DOWNLOADED').tone, 'running')
  assert.equal(deploymentStageInfo('DEPLOYING').stageIndex, 3)
  assert.equal(deploymentStageInfo('SUCCESS').tone, 'success')
  assert.equal(deploymentStageInfo('SUCCESS').isActive, false)
  assert.equal(deploymentStageInfo('FAILED', '磁盘空间不足').detailText, '磁盘空间不足')
  assert.equal(deploymentStageInfo('UNKNOWN').tone, 'warning')
})

test('hasInFlightDeployment and deviceLatestDeployment prefer active tasks and retain terminal results', () => {
  const now = 1_800_000_000_000
  const sec = Math.floor(now / 1000)
  assert.equal(hasInFlightDeployment([
    { requestId:'active', deviceId:'CAM-1', fileName:'helmet.om', dispatchStatus:'DEPLOYING', downloadExpiresAt:sec + 60 }
  ], 'CAM-1', now), true)
  assert.equal(hasInFlightDeployment([
    { requestId:'expired', deviceId:'CAM-1', fileName:'helmet.om', dispatchStatus:'DOWNLOADING', downloadExpiresAt:sec - 5 }
  ], 'CAM-1', now), false)

  const active = deviceLatestDeployment([
    { requestId:'done', deviceId:'CAM-1', fileName:'old.om', dispatchStatus:'FAILED', createTime:now + 5000, lastReplyAt:now + 5000 },
    { requestId:'active', deviceId:'CAM-1', fileName:'new.om', dispatchStatus:'DOWNLOADING', createTime:now, lastReplyAt:now, downloadExpiresAt:sec + 60 }
  ], 'CAM-1', now)
  assert.equal(active.active, true)
  assert.equal(active.requestId, 'active')
  assert.equal(active.label, '正在下载')

  const finished = deviceLatestDeployment([
    { requestId:'done', deviceId:'CAM-1', fileName:'helmet.om', dispatchStatus:'FAILED', failureReason:'校验失败', createTime:now, lastReplyAt:now }
  ], 'CAM-1', now)
  assert.equal(finished.active, false)
  assert.equal(finished.state, 'FAILED')
  assert.equal(finished.detailText, '校验失败')

  const expired = deviceLatestDeployment([
    { requestId:'old-pending', deviceId:'CAM-1', fileName:'helmet.om', dispatchStatus:'DOWNLOADED', downloadExpiresAt:sec - 10, createTime:now }
  ], 'CAM-1', now)
  assert.equal(expired.active, false)
  assert.equal(expired.state, 'UNKNOWN')
  assert.equal(expired.tone, 'warning')
  assert.equal(expired.expiresAtMs, (sec - 10) * 1000)
})

test('isDeploymentCardFresh keeps active cards visible and hides stale terminal results', () => {
  const now = 1_800_000_000_000
  const sec = Math.floor(now / 1000)
  assert.equal(DEPLOYMENT_RESULT_TTL_MS.SUCCESS, 5 * 60 * 1000)
  assert.equal(DEPLOYMENT_RESULT_TTL_MS.FAILED, 30 * 60 * 1000)
  assert.equal(DEPLOYMENT_RESULT_TTL_MS.UNKNOWN, 30 * 60 * 1000)

  assert.equal(isDeploymentCardFresh({ active: true, state: 'DOWNLOADING', createdAt: now - 24 * 60 * 60 * 1000 }, now), true)
  assert.equal(isDeploymentCardFresh({ active: false, state: 'SUCCESS', updatedAt: now - (4 * 60 + 59) * 1000 }, now), true)
  assert.equal(isDeploymentCardFresh({ active: false, state: 'SUCCESS', updatedAt: now - (5 * 60 + 1) * 1000 }, now), false)
  assert.equal(isDeploymentCardFresh({ active: false, state: 'SUCCESS', updatedAt: String(now - 60 * 1000) }, now), true)
  assert.equal(isDeploymentCardFresh({ active: false, state: 'FAILED', updatedAt: now - (29 * 60 + 59) * 1000 }, now), true)
  assert.equal(isDeploymentCardFresh({ active: false, state: 'FAILED', updatedAt: now - (30 * 60 + 1) * 1000 }, now), false)

  const unknownCard = deviceLatestDeployment([
    { requestId: 'expired-dl', deviceId: 'CAM-1', fileName: 'helmet.om', dispatchStatus: 'DOWNLOADED', createTime: now - 35 * 60 * 1000, downloadExpiresAt: sec - 5 * 60 }
  ], 'CAM-1', now)
  assert.equal(unknownCard.state, 'UNKNOWN')
  assert.equal(isDeploymentCardFresh(unknownCard, unknownCard.expiresAtMs + (29 * 60 + 59) * 1000), true)
  assert.equal(isDeploymentCardFresh(unknownCard, unknownCard.expiresAtMs + (30 * 60 + 1) * 1000), false)
  assert.equal(isDeploymentCardFresh({ active: false, state: 'SUCCESS', updatedAt: null, createdAt: null }, now), false)
})

test('persistent dismissal helpers scope keys, tolerate storage errors, and prune old or excess entries', () => {
  const now = 1_800_000_000_000
  const data = new Map()
  const mockStorage = {
    getItem: key => (data.has(key) ? data.get(key) : null),
    setItem: (key, val) => { data.set(key, val) }
  }

  const keyA = deploymentCardDismissKey('CAM-1', { requestId: 'req-1' }, '000000')
  const keyB = deploymentCardDismissKey('CAM-1', { requestId: 'req-1' }, 'tenant-2')
  const keyC = deploymentCardDismissKey('CAM-2', { requestId: 'req-1' }, '000000')
  assert.notEqual(keyA, keyB)
  assert.notEqual(keyA, keyC)
  assert.equal(keyA, '000000::CAM-1::req-1')

  const saved = persistDismissedDeploymentKey(keyA, mockStorage, now)
  assert.equal(saved.has(keyA), true)
  assert.equal(readDismissedDeploymentKeys(mockStorage, now).has(keyA), true)
  assert.equal(readDismissedDeploymentKeys(mockStorage, now).has(keyB), false)

  const corruptStorage = {
    getItem: () => '{not-json',
    setItem: () => { throw new Error('quota') }
  }
  assert.equal(readDismissedDeploymentKeys(corruptStorage, now).size, 0)
  const fallback = persistDismissedDeploymentKey(keyA, corruptStorage, now)
  assert.equal(fallback.has(keyA), true)

  const staleEntries = {
    stale: now - 31 * 24 * 60 * 60 * 1000
  }
  for (let i = 0; i < 205; i++) staleEntries[`k-${i}`] = now - (205 - i) * 1000
  data.set(DISMISSED_DEPLOY_STORAGE_KEY, JSON.stringify(staleEntries))
  const afterPersist = persistDismissedDeploymentKey('newest-key', mockStorage, now)
  assert.equal(afterPersist.has('stale'), false)
  assert.equal(afterPersist.has('newest-key'), true)
  assert.equal(afterPersist.size, 200)
  const storedObj = JSON.parse(data.get(DISMISSED_DEPLOY_STORAGE_KEY))
  assert.equal(Object.keys(storedObj).length, 200)
  assert.equal('k-0' in storedObj, false)
  assert.equal('k-6' in storedObj, true)
})
