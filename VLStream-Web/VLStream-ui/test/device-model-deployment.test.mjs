import test from 'node:test'
import assert from 'node:assert/strict'
import { DEPLOYMENT_STEPS, deploymentStageInfo, deviceDeploymentRows, deviceLatestDeployment, hasInFlightDeployment } from '../src/utils/deviceModelDeployment.mjs'
import { deploymentStatus, deploymentTag } from '../src/utils/modelDispatchBatch.mjs'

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
})
