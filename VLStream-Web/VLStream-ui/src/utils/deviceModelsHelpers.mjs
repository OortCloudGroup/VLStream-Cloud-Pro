/**
 * Pure state, request-ordering, camera-import receipt, and batch-delete helpers
 * for DeviceModels.vue. Intentionally free of Vue, Element Plus, and DOM globals
 * so Node unit tests can import and verify every edge case directly.
 */

export const SUPPORTED_CAMERA_PROTOCOLS = new Set([
  'VLSTREAM',
  'GB28181',
  'RTSP',
  'ONVIF',
  'ISUP',
  'EHOME',
  'CUSTOM'
])

function toTrimmedString(value) {
  if (value === null || value === undefined) return ''
  return String(value).trim()
}

function readOptionalNonNegativeInt(...values) {
  for (const value of values) {
    if (value === null || value === undefined || value === '') continue
    const num = Number(value)
    if (Number.isFinite(num) && num >= 0) return Math.floor(num)
  }
  return null
}

function isPlainObject(value) {
  return Boolean(value) && typeof value === 'object' && !Array.isArray(value)
}

export function createLatestRequestGuard() {
  let latestToken = 0
  return {
    next() {
      latestToken += 1
      return latestToken
    },
    invalidate() {
      latestToken += 1
      return latestToken
    },
    isLatest(token) {
      return token === latestToken
    },
    current() {
      return latestToken
    }
  }
}

export async function runWithKeyLock(lockMap, key, task) {
  const cleanKey = toTrimmedString(key)
  if (!cleanKey || lockMap[cleanKey]) {
    return { skipped: true, value: undefined }
  }
  lockMap[cleanKey] = true
  try {
    const value = await task()
    return { skipped: false, value }
  } finally {
    delete lockMap[cleanKey]
  }
}

export function canApplyAsyncDraftBackfill({
  isLatestRequest = false,
  isDialogVisible = false,
  isUnmounted = false,
  requestSessionId = 0,
  currentSessionId = 0,
  initialName = '',
  currentName = '',
  initialDescription = '',
  currentDescription = ''
} = {}) {
  if (!isLatestRequest || !isDialogVisible || isUnmounted) return false
  if (requestSessionId !== currentSessionId) return false
  if (toTrimmedString(initialName) !== toTrimmedString(currentName)) return false
  if (String(initialDescription ?? '') !== String(currentDescription ?? '')) return false
  return true
}

export function normalizeCameraProtocol(value) {
  const code = toTrimmedString(value).toUpperCase()
  if (!code || code === 'ALL') return 'ALL'
  return SUPPORTED_CAMERA_PROTOCOLS.has(code) ? code : ''
}

export function resolveCameraImportProtocol(selectedRows = [], filterProtocol = 'ALL') {
  const fallback = normalizeCameraProtocol(filterProtocol) || 'ALL'
  const rows = Array.isArray(selectedRows) ? selectedRows : []
  if (!rows.length) return fallback

  const rowProtocols = new Set()
  let hasUnknownProtocol = false
  for (const row of rows) {
    const normalized = normalizeCameraProtocol(row?.protocol)
    if (!normalized || normalized === 'ALL') {
      hasUnknownProtocol = true
    } else {
      rowProtocols.add(normalized)
    }
  }

  if (rowProtocols.size > 1) return 'ALL'
  if (rowProtocols.size === 1 && !hasUnknownProtocol) {
    return [...rowProtocols][0]
  }
  if (rowProtocols.size === 1 && hasUnknownProtocol) {
    const onlyProto = [...rowProtocols][0]
    return fallback === onlyProto ? onlyProto : 'ALL'
  }
  return fallback
}

export function formatDiagnosticEntry(entry) {
  if (entry === null || entry === undefined) return ''
  if (typeof entry === 'string') return entry.trim()
  if (typeof entry !== 'object') return String(entry).trim()

  const prefix = toTrimmedString(entry.deviceName || entry.name || entry.deviceId || entry.protocol)
  const detail = toTrimmedString(entry.message || entry.msg || entry.reason || entry.warning || entry.error)
  if (prefix && detail) {
    return detail.includes(prefix) ? detail : `${prefix}: ${detail}`
  }
  return detail || prefix
}

export function normalizeWarningMessages(...sources) {
  const seen = new Set()
  const result = []
  const push = (text) => {
    const clean = toTrimmedString(text)
    if (!clean || seen.has(clean)) return
    seen.add(clean)
    result.push(clean)
  }
  for (const src of sources) {
    if (!src) continue
    if (Array.isArray(src)) {
      for (const item of src) push(formatDiagnosticEntry(item))
    } else {
      push(formatDiagnosticEntry(src))
    }
  }
  return result
}

export function parseCameraCandidatesResponse(data, targetProductId = '') {
  const targetId = toTrimmedString(targetProductId)
  const rawItems = Array.isArray(data?.items)
    ? data.items
    : (Array.isArray(data) ? data : [])

  const items = rawItems
    .filter(item => isPlainObject(item))
    .map((item) => {
      const currentProductId = toTrimmedString(
        item.currentProductId ?? item.boundProductId ?? item.ownerProductId
        ?? (item.enrolled ? item.productId : '')
      )
      const currentProductKey = toTrimmedString(
        item.currentProductKey ?? item.boundProductKey ?? item.ownerProductKey
        ?? (item.enrolled ? item.productKey : '')
      )
      const currentProductName = toTrimmedString(
        item.currentProductName ?? item.boundProductName ?? item.ownerProductName
        ?? (item.enrolled ? item.productName : '')
      )
      const alreadyInTarget = Boolean(
        item.alreadyInTarget
        || (targetId && currentProductId && currentProductId === targetId)
      )
      const enrolled = Boolean(
        item.enrolled || alreadyInTarget || currentProductId || currentProductKey || currentProductName
      )
      return {
        ...item,
        currentProductId,
        currentProductKey,
        currentProductName,
        alreadyInTarget,
        enrolled
      }
    })

  const warnings = normalizeWarningMessages(data?.warnings, data?.warning)
  return { items, warnings }
}

const FAILED_STATUSES = new Set(['FAILED', 'ERROR', 'REJECTED'])
const SKIPPED_STATUSES = new Set(['SKIPPED', 'CONFLICT', 'NOT_FOUND', 'MISSING', 'UNMATCHED', 'ALREADY_BOUND', 'IGNORED'])

export function summarizeCameraImportReceipt(data = {}, options = {}) {
  const requestedIds = Array.from(
    new Set((Array.isArray(options.requestedDeviceIds) ? options.requestedDeviceIds : []).map(toTrimmedString).filter(Boolean))
  )
  const requestedCount = requestedIds.length
  const targetId = toTrimmedString(options.targetProductId)
  const targetName = toTrimmedString(options.targetProductName)
  const migratingIds = new Set(
    (Array.isArray(options.migratingDeviceIds) ? options.migratingDeviceIds : []).map(toTrimmedString).filter(Boolean)
  )

  const receiptProductId = toTrimmedString(
    data?.productId ?? data?.targetProductId ?? data?.assignedProductId ?? data?.ownerProductId ?? data?.product?.id
  )
  const receiptProductKey = toTrimmedString(
    data?.productKey ?? data?.targetProductKey ?? data?.assignedProductKey ?? data?.product?.productKey
  )
  const receiptProductName = toTrimmedString(
    data?.productName ?? data?.targetProductName ?? data?.assignedProductName ?? data?.ownerProductName ?? data?.product?.name
  )
  const receiptOwnerLabel = receiptProductName || receiptProductKey || receiptProductId
  const topLevelOwnerMismatch = Boolean(targetId && receiptProductId && receiptProductId !== targetId)

  const created = readOptionalNonNegativeInt(data?.created, data?.createdCount) ?? 0
  const updated = readOptionalNonNegativeInt(data?.updated, data?.updatedCount) ?? 0
  const rawReassigned = readOptionalNonNegativeInt(data?.reassigned, data?.reassignedCount)
  const reassigned = rawReassigned ?? 0
  const rawSynced = readOptionalNonNegativeInt(data?.synced, data?.syncedCount)
  const rawSkipped = readOptionalNonNegativeInt(data?.skipped, data?.skippedCount)
  const rawFailed = readOptionalNonNegativeInt(data?.failed, data?.failedCount)

  const warnings = normalizeWarningMessages(data?.warnings, data?.warning)
  const errors = normalizeWarningMessages(data?.errors, data?.error)
  const missingIds = Array.from(
    new Set([
      ...(Array.isArray(data?.missingDeviceIds) ? data.missingDeviceIds : []),
      ...(Array.isArray(data?.notFoundDeviceIds) ? data.notFoundDeviceIds : []),
      ...(Array.isArray(data?.unmatchedDeviceIds) ? data.unmatchedDeviceIds : [])
    ].map(toTrimmedString).filter(Boolean))
  )

  const primaryList = [
    data?.items,
    data?.devices,
    data?.results,
    data?.syncedDevices,
    data?.importedDevices
  ].find(list => Array.isArray(list) && list.length > 0) || null

  const skippedList = [
    ...(Array.isArray(data?.skippedItems) ? data.skippedItems : []),
    ...(Array.isArray(data?.skippedDevices) ? data.skippedDevices : []),
    ...(Array.isArray(data?.conflicts) ? data.conflicts : []),
    ...(Array.isArray(data?.conflictDevices) ? data.conflictDevices : []),
    ...(Array.isArray(data?.otherProductDevices) ? data.otherProductDevices : [])
  ]

  const failedList = [
    ...(Array.isArray(data?.failedItems) ? data.failedItems : []),
    ...(Array.isArray(data?.failedDevices) ? data.failedDevices : []),
    ...(Array.isArray(data?.failures) ? data.failures : [])
  ]

  const skippedDeviceSet = new Set(
    (Array.isArray(data?.skippedDeviceIds) ? data.skippedDeviceIds : []).map(toTrimmedString).filter(Boolean)
  )
  const failedDeviceSet = new Set(
    (Array.isArray(data?.failedDeviceIds) ? data.failedDeviceIds : []).map(toTrimmedString).filter(Boolean)
  )
  const succeededTargetDeviceSet = new Set()
  let succeededWithoutIdCount = 0

  const ownershipMismatchMap = new Map()
  const perDeviceFailureMessages = []
  const perDeviceSkipMessages = []

  const recordOwnershipMismatch = (mismatch) => {
    const key = mismatch.deviceId || `${mismatch.deviceName}|${mismatch.ownerProductId || mismatch.ownerProductName}`
    if (!key) return
    const existing = ownershipMismatchMap.get(key)
    if (existing) {
      if (mismatch.alreadyCounted) existing.alreadyCounted = true
      if (!existing.reason && mismatch.reason) existing.reason = mismatch.reason
      return
    }
    ownershipMismatchMap.set(key, mismatch)
    if (mismatch.deviceId) {
      succeededTargetDeviceSet.delete(mismatch.deviceId)
    }
  }

  const inspectEntry = (entry, defaultCategory = '') => {
    if (entry === null || entry === undefined) return
    if (typeof entry === 'string') {
      const clean = entry.trim()
      if (!clean) return
      if (defaultCategory === 'failed') perDeviceFailureMessages.push(clean)
      else if (defaultCategory === 'skipped') perDeviceSkipMessages.push(clean)
      return
    }
    if (!isPlainObject(entry)) return

    const deviceId = toTrimmedString(entry.deviceId ?? entry.id)
    const deviceName = toTrimmedString(entry.deviceName ?? entry.name ?? deviceId)
    const ownerProductId = toTrimmedString(
      entry.productId ?? entry.currentProductId ?? entry.boundProductId ?? entry.ownerProductId ?? entry.assignedProductId
    )
    const ownerProductKey = toTrimmedString(
      entry.productKey ?? entry.currentProductKey ?? entry.boundProductKey ?? entry.ownerProductKey
    )
    const ownerProductName = toTrimmedString(
      entry.productName ?? entry.currentProductName ?? entry.boundProductName ?? entry.ownerProductName ?? entry.assignedProductName
    )
    const ownerLabel = ownerProductName || ownerProductKey || ownerProductId
    const status = toTrimmedString(entry.status ?? entry.action ?? entry.result).toUpperCase()
    const reason = toTrimmedString(entry.reason ?? entry.message ?? entry.error ?? entry.msg)

    const isOwnerMismatch = Boolean(
      (targetId && ownerProductId && ownerProductId !== targetId)
      || (!ownerProductId && defaultCategory === 'skipped' && targetName && ownerProductName && ownerProductName !== targetName)
    )
    const isFailed = defaultCategory === 'failed' || entry.success === false || FAILED_STATUSES.has(status)
    const isSkipped = defaultCategory === 'skipped' || SKIPPED_STATUSES.has(status)

    if (isOwnerMismatch) {
      recordOwnershipMismatch({
        deviceId,
        deviceName,
        ownerProductId,
        ownerProductName: ownerLabel,
        reason,
        alreadyCounted: isFailed || isSkipped
      })
    }

    if (isFailed) {
      if (deviceId) {
        failedDeviceSet.add(deviceId)
        succeededTargetDeviceSet.delete(deviceId)
      }
      if (!isOwnerMismatch) {
        const line = formatDiagnosticEntry({ deviceName, deviceId, reason })
        if (line) perDeviceFailureMessages.push(line)
      }
      return
    }

    if (isSkipped) {
      if (deviceId) {
        skippedDeviceSet.add(deviceId)
        succeededTargetDeviceSet.delete(deviceId)
      }
      if (!isOwnerMismatch) {
        const line = formatDiagnosticEntry({ deviceName, deviceId, reason })
        if (line) perDeviceSkipMessages.push(line)
      }
      return
    }

    if (!isOwnerMismatch && !topLevelOwnerMismatch && defaultCategory === 'primary') {
      if (deviceId) succeededTargetDeviceSet.add(deviceId)
      else succeededWithoutIdCount += 1
    }
  }

  if (primaryList) {
    for (const entry of primaryList) inspectEntry(entry, 'primary')
  }
  for (const entry of skippedList) inspectEntry(entry, 'skipped')
  for (const entry of failedList) inspectEntry(entry, 'failed')

  const ownershipMap = [data?.deviceProductMap, data?.productBindings, data?.ownership].find(isPlainObject)
  if (ownershipMap) {
    for (const [devId, val] of Object.entries(ownershipMap)) {
      const cleanDevId = toTrimmedString(devId)
      if (!cleanDevId) continue
      const ownerId = isPlainObject(val) ? toTrimmedString(val.productId ?? val.id) : toTrimmedString(val)
      const ownerLabel = isPlainObject(val)
        ? toTrimmedString(val.productName ?? val.productKey ?? ownerId)
        : ownerId
      if (targetId && ownerId && ownerId !== targetId) {
        recordOwnershipMismatch({
          deviceId: cleanDevId,
          deviceName: cleanDevId,
          ownerProductId: ownerId,
          ownerProductName: ownerLabel,
          reason: '',
          alreadyCounted: failedDeviceSet.has(cleanDevId) || skippedDeviceSet.has(cleanDevId)
        })
      }
    }
  }

  const ownershipMismatches = [...ownershipMismatchMap.values()]
  const uncountedOwnerMismatchCount = ownershipMismatches.filter(item => !item.alreadyCounted).length
  const missingCount = missingIds.length
  const failed = Math.max(rawFailed ?? 0, failedDeviceSet.size, failedList.length)
  const skipped = Math.max(rawSkipped ?? 0, skippedDeviceSet.size, skippedList.length)

  const hasPerDevicePrimaryList = Boolean(primaryList)
  const unreassignedCount = (
    !hasPerDevicePrimaryList
    && !topLevelOwnerMismatch
    && migratingIds.size > 0
    && rawReassigned !== null
    && rawReassigned < migratingIds.size
    && (created + rawReassigned) < requestedCount
  )
    ? Math.min(
      migratingIds.size - rawReassigned,
      Math.max(0, requestedCount - created - rawReassigned - failed - skipped - missingCount - uncountedOwnerMismatchCount)
    )
    : 0

  let imported = 0
  if (topLevelOwnerMismatch) {
    imported = 0
  } else if (hasPerDevicePrimaryList) {
    imported = succeededTargetDeviceSet.size + succeededWithoutIdCount
  } else {
    const numericTotal = rawSynced !== null
      ? rawSynced
      : (created + Math.max(updated, reassigned))
    const cap = requestedCount > 0
      ? Math.max(0, requestedCount - failed - skipped - missingCount - uncountedOwnerMismatchCount - unreassignedCount)
      : Math.max(0, numericTotal - uncountedOwnerMismatchCount)
    imported = Math.max(0, Math.min(Math.max(0, numericTotal - uncountedOwnerMismatchCount), cap))
  }

  const allErrors = normalizeWarningMessages(errors, perDeviceFailureMessages)
  const skipMessages = normalizeWarningMessages(perDeviceSkipMessages)
  const unaccountedCount = requestedCount > 0
    ? Math.max(0, requestedCount - imported - failed - skipped - missingCount - uncountedOwnerMismatchCount - unreassignedCount)
    : 0

  const hasIssues = Boolean(
    topLevelOwnerMismatch
    || ownershipMismatches.length > 0
    || failed > 0
    || skipped > 0
    || missingCount > 0
    || unreassignedCount > 0
    || unaccountedCount > 0
    || warnings.length > 0
    || allErrors.length > 0
    || (requestedCount > 0 && imported < requestedCount)
  )

  let outcome = 'success'
  if (
    (requestedCount > 0 && imported === 0)
    || (topLevelOwnerMismatch && imported === 0)
    || (allErrors.length > 0 && imported === 0)
  ) {
    outcome = 'error'
  } else if (hasIssues) {
    outcome = 'warning'
  }

  return {
    outcome,
    requestedCount,
    imported,
    created,
    updated,
    reassigned,
    skipped,
    failed,
    missingCount,
    missingIds,
    unreassignedCount,
    unaccountedCount,
    targetProductId: targetId,
    targetProductName: targetName,
    receiptProductId,
    receiptProductName,
    receiptOwnerLabel,
    topLevelOwnerMismatch,
    ownershipMismatches,
    warnings,
    errors: allErrors,
    skipMessages,
    mutatedCount: created + updated + reassigned + imported
  }
}

export function buildCameraImportFeedback(receipt, t = s => s) {
  const summaryParts = [
    `${t('已导入')}: ${receipt.requestedCount > 0 && receipt.imported < receipt.requestedCount ? `${receipt.imported}/${receipt.requestedCount}` : receipt.imported}`,
    `${t('新增')}: ${receipt.created}`,
    `${t('迁移')}: ${receipt.reassigned}`
  ]
  if (receipt.updated > 0 && receipt.updated !== receipt.reassigned) {
    summaryParts.push(`${t('更新')}: ${receipt.updated}`)
  }
  if (receipt.skipped > 0) {
    summaryParts.push(`${t('跳过')}: ${receipt.skipped}`)
  }
  if (receipt.failed > 0) {
    summaryParts.push(`${t('失败')}: ${receipt.failed}`)
  }
  if (receipt.missingCount > 0) {
    summaryParts.push(`${t('未匹配')}: ${receipt.missingCount}`)
  }
  if (receipt.ownershipMismatches.length > 0) {
    summaryParts.push(`${t('归属异常')}: ${receipt.ownershipMismatches.length}`)
  }
  if (receipt.unreassignedCount > 0) {
    summaryParts.push(`${t('未迁移')}: ${receipt.unreassignedCount}`)
  }

  const details = []
  const pushDetail = (line) => {
    const clean = toTrimmedString(line)
    if (!clean || details.includes(clean)) return
    details.push(clean)
  }

  if (receipt.topLevelOwnerMismatch) {
    pushDetail(
      `${t('回执归属模型与当前模型不一致')}：${t('实际归属')}「${receipt.receiptOwnerLabel}」，${t('期望模型')}「${receipt.targetProductName || receipt.targetProductId}」`
    )
  }

  for (const mismatch of receipt.ownershipMismatches) {
    const label = mismatch.deviceName && mismatch.deviceId && mismatch.deviceName !== mismatch.deviceId
      ? `${mismatch.deviceName} (${mismatch.deviceId})`
      : (mismatch.deviceName || mismatch.deviceId)
    const suffix = mismatch.reason ? `（${mismatch.reason}）` : ''
    pushDetail(`${label} · ${t('当前归属')}：${mismatch.ownerProductName}${suffix}`)
  }

  if (receipt.unreassignedCount > 0) {
    pushDetail(`${t('所选待迁移设备中有')} ${receipt.unreassignedCount} ${t('台未完成模型迁移，请核对归属模型后重试')}`)
  }

  if (receipt.missingIds.length > 0) {
    pushDetail(`${t('以下设备未在视频源中匹配到')}：${receipt.missingIds.join('、')}`)
  }

  for (const line of receipt.errors) pushDetail(line)
  for (const line of receipt.warnings) pushDetail(line)
  for (const line of receipt.skipMessages) pushDetail(line)

  const summaryLine = summaryParts.join(' · ')
  if (receipt.outcome === 'success') {
    return {
      type: 'success',
      title: summaryLine,
      toastMessage: summaryLine,
      details: []
    }
  }

  const prefix = receipt.outcome === 'error'
    ? t('摄像机导入失败')
    : (receipt.requestedCount > 0 && receipt.imported < receipt.requestedCount
      ? t('部分摄像机导入未完成')
      : t('导入完成（含告警）'))
  const title = `${prefix} · ${summaryLine}`
  const toastMessage = details.length > 0 ? `${title} · ${details[0]}` : title

  return {
    type: receipt.outcome,
    title,
    toastMessage,
    details
  }
}

export async function runBatchDeleteProducts(rows = [], deleteProduct) {
  const targets = (Array.isArray(rows) ? rows : [])
    .map((row) => {
      const product = row?.product || row
      const id = toTrimmedString(product?.id)
      if (!id) return null
      return {
        id,
        name: toTrimmedString(product?.name || product?.productKey || id),
        deviceCount: Number(row?.deviceCount ?? product?.deviceCount ?? 0) || 0
      }
    })
    .filter(Boolean)

  const succeeded = []
  const failed = []

  for (const target of targets) {
    try {
      await deleteProduct(target.id, target)
      succeeded.push(target)
    } catch (err) {
      const reason = toTrimmedString(err?.response?.data?.msg || err?.data?.msg || err?.message)
      failed.push({ ...target, reason })
    }
  }

  return {
    total: targets.length,
    succeeded,
    failed,
    succeededIds: new Set(succeeded.map(item => item.id))
  }
}
