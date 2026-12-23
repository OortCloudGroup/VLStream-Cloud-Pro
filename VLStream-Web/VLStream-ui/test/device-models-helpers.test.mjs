import { test } from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import {
  buildCameraImportFeedback,
  canApplyAsyncDraftBackfill,
  createLatestRequestGuard,
  parseCameraCandidatesResponse,
  resolveCameraImportProtocol,
  runBatchDeleteProducts,
  runWithKeyLock,
  summarizeCameraImportReceipt
} from '../src/utils/deviceModelsHelpers.mjs'

test('createLatestRequestGuard invalidates stale responses on rapid switches and closes', () => {
  const guard = createLatestRequestGuard()
  const first = guard.next()
  assert.equal(guard.isLatest(first), true)

  const second = guard.next()
  assert.equal(guard.isLatest(first), false)
  assert.equal(guard.isLatest(second), true)

  guard.invalidate()
  assert.equal(guard.isLatest(second), false)
})

test('resolveCameraImportProtocol avoids hardcoding ALL while preserving cross-protocol selections', () => {
  assert.equal(
    resolveCameraImportProtocol([{ deviceId: 'c1', protocol: 'GB28181' }], 'GB28181'),
    'GB28181'
  )
  assert.equal(
    resolveCameraImportProtocol([{ deviceId: 'c1', protocol: 'rtsp' }], 'ALL'),
    'RTSP'
  )
  assert.equal(
    resolveCameraImportProtocol(
      [{ deviceId: 'c1', protocol: 'GB28181' }, { deviceId: 'c2', protocol: 'RTSP' }],
      'RTSP'
    ),
    'ALL'
  )
  assert.equal(
    resolveCameraImportProtocol([{ deviceId: 'c1', protocol: 'GB28181' }], 'RTSP'),
    'GB28181'
  )
  assert.equal(
    resolveCameraImportProtocol([{ deviceId: 'c1' }], 'ONVIF'),
    'ONVIF'
  )
  assert.equal(
    resolveCameraImportProtocol(
      [{ deviceId: 'c1', protocol: 'GB28181' }, { deviceId: 'c2' }],
      'RTSP'
    ),
    'ALL'
  )
})

test('parseCameraCandidatesResponse preserves backend warnings and normalizes binding ownership', () => {
  const parsed = parseCameraCandidatesResponse(
    {
      items: [
        { deviceId: 'cam-1', deviceName: '东门', boundProductId: 'prod-1', boundProductName: '主模型' },
        { deviceId: 'cam-2', deviceName: '西门', enrolled: true, productId: 'prod-2', productName: '旧模型' },
        { deviceId: 'cam-3', deviceName: '北门', enrolled: false }
      ],
      warnings: [
        'GB28181 查询超时',
        { protocol: 'ONVIF', message: '未配置网关' },
        'GB28181 查询超时'
      ]
    },
    'prod-1'
  )

  assert.equal(parsed.items.length, 3)
  assert.equal(parsed.items[0].alreadyInTarget, true)
  assert.equal(parsed.items[0].enrolled, true)
  assert.equal(parsed.items[1].alreadyInTarget, false)
  assert.equal(parsed.items[1].enrolled, true)
  assert.equal(parsed.items[1].currentProductName, '旧模型')
  assert.equal(parsed.items[2].alreadyInTarget, false)
  assert.equal(parsed.items[2].enrolled, false)
  assert.deepEqual(parsed.warnings, ['GB28181 查询超时', 'ONVIF: 未配置网关'])
})

test('summarizeCameraImportReceipt reports clean success only when all requested cameras succeed without warnings or ownership mismatch', () => {
  const receipt = summarizeCameraImportReceipt(
    { synced: 2, created: 1, updated: 1, reassigned: 1, productId: 'prod-1', productName: '目标模型' },
    {
      requestedDeviceIds: ['cam-1', 'cam-2'],
      targetProductId: 'prod-1',
      targetProductName: '目标模型',
      migratingDeviceIds: ['cam-2']
    }
  )

  assert.equal(receipt.outcome, 'success')
  assert.equal(receipt.imported, 2)
  assert.equal(receipt.ownershipMismatches.length, 0)
  const feedback = buildCameraImportFeedback(receipt)
  assert.equal(feedback.type, 'success')
  assert.equal(feedback.toastMessage, '已导入: 2 · 新增: 1 · 迁移: 1')
})

test('summarizeCameraImportReceipt flags partial failure, backend warnings, and receipt ownership mismatches', () => {
  const partial = summarizeCameraImportReceipt(
    {
      synced: 1,
      created: 1,
      failed: 1,
      errors: [{ deviceId: 'cam-2', reason: '设备离线无法同步' }],
      warnings: ['ISUP 协议服务响应超时']
    },
    {
      requestedDeviceIds: ['cam-1', 'cam-2'],
      targetProductId: 'prod-1',
      targetProductName: '目标模型'
    }
  )
  assert.equal(partial.outcome, 'warning')
  assert.equal(partial.imported, 1)
  assert.equal(partial.failed, 1)
  const partialFeedback = buildCameraImportFeedback(partial)
  assert.equal(partialFeedback.type, 'warning')
  assert.ok(partialFeedback.details.includes('cam-2: 设备离线无法同步'))
  assert.ok(partialFeedback.details.includes('ISUP 协议服务响应超时'))

  const perItemOwnerMismatch = summarizeCameraImportReceipt(
    {
      synced: 2,
      created: 1,
      updated: 1,
      items: [
        { deviceId: 'cam-1', deviceName: '一号机', productId: 'prod-1', productName: '目标模型', action: 'CREATED' },
        { deviceId: 'cam-2', deviceName: '二号机', productId: 'prod-other', productName: '安防旧模型', action: 'UPDATED' }
      ]
    },
    {
      requestedDeviceIds: ['cam-1', 'cam-2'],
      targetProductId: 'prod-1',
      targetProductName: '目标模型'
    }
  )
  assert.equal(perItemOwnerMismatch.outcome, 'warning')
  assert.equal(perItemOwnerMismatch.imported, 1)
  assert.equal(perItemOwnerMismatch.ownershipMismatches.length, 1)
  assert.equal(perItemOwnerMismatch.ownershipMismatches[0].ownerProductName, '安防旧模型')
  const ownerFeedback = buildCameraImportFeedback(perItemOwnerMismatch)
  assert.ok(ownerFeedback.details.some(line => line.includes('安防旧模型')))

  const skippedWithOwner = summarizeCameraImportReceipt(
    {
      synced: 1,
      created: 1,
      skipped: 1,
      skippedDevices: [
        { deviceId: 'cam-2', deviceName: '二号机', currentProductId: 'prod-other', currentProductName: '其他模型A', reason: '未开启迁移' }
      ]
    },
    {
      requestedDeviceIds: ['cam-1', 'cam-2'],
      targetProductId: 'prod-1',
      targetProductName: '目标模型'
    }
  )
  assert.equal(skippedWithOwner.outcome, 'warning')
  assert.equal(skippedWithOwner.imported, 1)
  assert.equal(skippedWithOwner.skipped, 1)
  assert.equal(skippedWithOwner.ownershipMismatches.length, 1)

  const topLevelMismatch = summarizeCameraImportReceipt(
    { synced: 2, created: 2, productId: 'prod-default', productName: '默认视频模型' },
    {
      requestedDeviceIds: ['cam-1', 'cam-2'],
      targetProductId: 'prod-1',
      targetProductName: '目标模型'
    }
  )
  assert.equal(topLevelMismatch.outcome, 'error')
  assert.equal(topLevelMismatch.imported, 0)
  assert.equal(topLevelMismatch.topLevelOwnerMismatch, true)

  const unreassigned = summarizeCameraImportReceipt(
    { synced: 2, created: 1, updated: 1, reassigned: 0 },
    {
      requestedDeviceIds: ['cam-1', 'cam-2'],
      targetProductId: 'prod-1',
      targetProductName: '目标模型',
      migratingDeviceIds: ['cam-2']
    }
  )
  assert.equal(unreassigned.outcome, 'warning')
  assert.equal(unreassigned.unreassignedCount, 1)
  assert.equal(unreassigned.imported, 1)

  const allFailed = summarizeCameraImportReceipt(
    { synced: 0, created: 0, failed: 2 },
    {
      requestedDeviceIds: ['cam-1', 'cam-2'],
      targetProductId: 'prod-1',
      targetProductName: '目标模型'
    }
  )
  assert.equal(allFailed.outcome, 'error')
  assert.equal(allFailed.imported, 0)
})

test('runBatchDeleteProducts continues past models with devices and reports partial outcomes', async () => {
  const attempted = []
  const rows = [
    { product: { id: 'p-1', name: '空模型A' }, deviceCount: 0 },
    { product: { id: 'p-2', name: '带设备模型B' }, deviceCount: 3 },
    { product: { id: 'p-3', name: '空模型C' }, deviceCount: 0 }
  ]

  const result = await runBatchDeleteProducts(rows, async (id) => {
    attempted.push(id)
    if (id === 'p-2') {
      const err = new Error('该模型下仍存在设备')
      err.response = { data: { msg: '该模型下仍存在设备，无法删除' } }
      throw err
    }
  })

  assert.deepEqual(attempted, ['p-1', 'p-2', 'p-3'])
  assert.equal(result.total, 3)
  assert.deepEqual(result.succeeded.map(item => item.id), ['p-1', 'p-3'])
  assert.equal(result.failed.length, 1)
  assert.equal(result.failed[0].id, 'p-2')
  assert.equal(result.failed[0].reason, '该模型下仍存在设备，无法删除')
  assert.equal(result.succeededIds.has('p-1'), true)
  assert.equal(result.succeededIds.has('p-2'), false)
  assert.equal(result.succeededIds.has('p-3'), true)
})

test('canApplyAsyncDraftBackfill rejects closed, reopened, superseded, or user-edited drafts', () => {
  const base = {
    isLatestRequest: true,
    isDialogVisible: true,
    isUnmounted: false,
    requestSessionId: 2,
    currentSessionId: 2,
    initialName: '智能水表',
    currentName: '智能水表',
    initialDescription: '',
    currentDescription: ''
  }

  assert.equal(canApplyAsyncDraftBackfill(base), true)
  assert.equal(canApplyAsyncDraftBackfill({ ...base, isDialogVisible: false }), false)
  assert.equal(canApplyAsyncDraftBackfill({ ...base, currentSessionId: 3 }), false)
  assert.equal(canApplyAsyncDraftBackfill({ ...base, isLatestRequest: false }), false)
  assert.equal(canApplyAsyncDraftBackfill({ ...base, isUnmounted: true }), false)
  assert.equal(canApplyAsyncDraftBackfill({ ...base, currentName: '门禁控制器' }), false)
  assert.equal(canApplyAsyncDraftBackfill({ ...base, currentDescription: '手动输入说明' }), false)
})

test('runWithKeyLock deduplicates duplicate submissions per key and releases on failure', async () => {
  const locks = {}
  let calls = 0
  let releaseFirst

  const firstRun = runWithKeyLock(locks, 'prod-1', async () => {
    calls += 1
    await new Promise((resolve) => { releaseFirst = resolve })
    return 'done'
  })
  const duplicateRun = await runWithKeyLock(locks, 'prod-1', async () => {
    calls += 1
    return 'dup'
  })
  const otherKeyRun = await runWithKeyLock(locks, 'prod-2', async () => {
    calls += 1
    return 'other'
  })

  assert.equal(duplicateRun.skipped, true)
  assert.equal(otherKeyRun.skipped, false)
  assert.equal(otherKeyRun.value, 'other')

  releaseFirst()
  const finishedFirst = await firstRun
  assert.equal(finishedFirst.skipped, false)
  assert.equal(finishedFirst.value, 'done')
  assert.equal(calls, 2)
  assert.equal(locks['prod-1'], undefined)

  await assert.rejects(
    runWithKeyLock(locks, 'prod-3', async () => {
      throw new Error('boom')
    }),
    /boom/
  )
  assert.equal(locks['prod-3'], undefined)
})

test('DeviceModels.vue wires protocol resolution, sub-device index invalidation, and template save rule', () => {
  const source = readFileSync(
    new URL('../src/views/VideoAggregation/DeviceModels.vue', import.meta.url),
    'utf8'
  )

  assert.equal(/syncWvpCameras\s*\(\s*\{[^}]*protocol:\s*['"]ALL['"]/s.test(source), false)
  assert.ok(source.includes('protocol: submitProtocol'))
  assert.ok(source.includes('summarizeCameraImportReceipt'))
  assert.ok(source.includes('parseCameraCandidatesResponse'))
  assert.ok(source.includes('runBatchDeleteProducts'))
  assert.ok(source.includes('canApplyAsyncDraftBackfill'))

  const registerBlock = source.slice(
    source.indexOf('async function submitRegisterDevice'),
    source.indexOf('function onSelectCreatePhrase')
  )
  assert.ok(registerBlock.includes('invalidateSubDeviceIndex()'))

  const deleteDeviceBlock = source.slice(
    source.indexOf('async function handleDeleteDevice'),
    source.indexOf('onMounted(')
  )
  assert.ok(deleteDeviceBlock.includes('invalidateSubDeviceIndex()'))

  const saveTemplateBlock = source.slice(
    source.indexOf('async function handleSaveAsTemplate'),
    source.indexOf('function closeDrawerAndChildModals')
  )
  assert.ok(saveTemplateBlock.includes('savingTemplateIds'))
  assert.ok(saveTemplateBlock.includes('saveIotProductAsTemplate(productId, versionSource)'))
  assert.ok(saveTemplateBlock.includes("versionSource === 'DRAFT'"))

  // Top-level DeviceModels page must exclude SUB_DEVICE from create/filter/library entries.
  assert.ok(source.includes('node-scope="MAIN"'))
  assert.ok(source.includes("nodeScope: nodeTypeFilter.value ? undefined : 'MAIN'"))
  assert.equal(source.includes('value="SUB_DEVICE"'), false)
})
