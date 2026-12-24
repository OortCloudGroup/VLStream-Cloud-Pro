import { deploymentStatus, deploymentTag } from './modelDispatchBatch.mjs'

export const DEPLOYMENT_STEPS = [
  { key: 'sent', label: '已下发指令' },
  { key: 'received', label: '设备已接收' },
  { key: 'downloading', label: '下载模型' },
  { key: 'installing', label: '校验与安装' },
  { key: 'done', label: '部署完成' }
]

export const DEPLOYMENT_RESULT_TTL_MS = Object.freeze({
  SUCCESS: 5 * 60 * 1000,
  FAILED: 30 * 60 * 1000,
  UNKNOWN: 30 * 60 * 1000
})
export const DISMISSED_DEPLOY_STORAGE_KEY = 'vls:dismissed-model-deploy-cards'

const DISMISSED_RETENTION_MS = 30 * 24 * 60 * 60 * 1000
const DISMISSED_MAX_ENTRIES = 200
const ACTIVE_STATES = new Set(['QUEUED', 'CHECKING', 'CREATED', 'PENDING', 'PUBLISHED', 'RECEIVED', 'DOWNLOADING', 'DOWNLOADED', 'VERIFYING', 'DEPLOYING'])

function taskTimestamp(value) {
  if (value == null || value === '') return 0
  if (typeof value === 'string' && /^\d+$/.test(value.trim())) return Number(value.trim())
  const parsed = new Date(typeof value === 'string' ? value.replace(' ', 'T') : value).getTime()
  return Number.isFinite(parsed) ? parsed : 0
}

function defaultStorage() {
  try { return globalThis?.localStorage || null } catch { return null }
}

function readDismissedMap(storage, now) {
  if (!storage || typeof storage.getItem !== 'function') return {}
  try {
    const raw = storage.getItem(DISMISSED_DEPLOY_STORAGE_KEY)
    if (!raw) return {}
    const parsed = JSON.parse(raw)
    if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) return {}
    const result = {}
    for (const [key, ts] of Object.entries(parsed)) {
      if (key && typeof ts === 'number' && Number.isFinite(ts) && (now - ts) <= DISMISSED_RETENTION_MS) {
        result[key] = ts
      }
    }
    return result
  } catch { return {} }
}

export function deploymentCardDismissKey(deviceId, deployment, tenantId = '') {
  const tenant = String(tenantId || 'default').trim() || 'default'
  const dev = String(deviceId || '').trim()
  const taskKey = String(deployment?.requestId || deployment?.updatedAt || deployment?.createdAt || deployment?.modelName || '').trim()
  return !dev || !taskKey ? '' : `${tenant}::${dev}::${taskKey}`
}

export function readDismissedDeploymentKeys(storage = defaultStorage(), now = Date.now()) {
  return new Set(Object.keys(readDismissedMap(storage, now)))
}

export function persistDismissedDeploymentKey(key, storage = defaultStorage(), now = Date.now()) {
  if (!key) return readDismissedDeploymentKeys(storage, now)
  const map = readDismissedMap(storage, now)
  map[key] = now
  const prunedEntries = Object.entries(map)
    .sort((a, b) => b[1] - a[1])
    .slice(0, DISMISSED_MAX_ENTRIES)
  const pruned = Object.fromEntries(prunedEntries)
  if (storage && typeof storage.setItem === 'function') {
    try { storage.setItem(DISMISSED_DEPLOY_STORAGE_KEY, JSON.stringify(pruned)) } catch { /* Ignore storage quota/access errors; still return in-memory key. */ }
  }
  return new Set(Object.keys(pruned))
}

export function isDeploymentCardFresh(deployment, now = Date.now()) {
  if (!deployment) return false
  if (deployment.active) return true
  const state = String(deployment.state || 'UNKNOWN').toUpperCase()
  const ttl = DEPLOYMENT_RESULT_TTL_MS[state] ?? DEPLOYMENT_RESULT_TTL_MS.UNKNOWN
  const baseTs = taskTimestamp(deployment.updatedAt || deployment.createdAt)
  const expiresAtMs = Number(deployment.expiresAtMs) > 0 ? Number(deployment.expiresAtMs) : 0
  const refTs = state === 'UNKNOWN' && expiresAtMs > 0 ? Math.max(baseTs, expiresAtMs) : baseTs
  if (refTs <= 0) return false
  return (now - refTs) <= ttl
}

function isExpired(task, now) {
  return Number(task?.downloadExpiresAt) > 0 && Number(task.downloadExpiresAt) * 1000 <= now
}

export function deploymentStageInfo(rawState, reason = '') {
  const state = String(rawState || 'UNKNOWN').toUpperCase()
  switch (state) {
    case 'CREATED':
    case 'QUEUED':
    case 'CHECKING':
    case 'PENDING':
    case 'PUBLISHED':
      return { state, stageIndex: 0, percent: 18, label: '已下发指令', detailText: '指令已发送给设备，等待设备响应', tone: 'running', isActive: true, isTerminal: false }
    case 'RECEIVED':
      return { state, stageIndex: 1, percent: 36, label: '设备已接收', detailText: '设备已接收部署指令，准备下载模型与类别文件', tone: 'running', isActive: true, isTerminal: false }
    case 'DOWNLOADING':
      return { state, stageIndex: 2, percent: 58, label: '正在下载', detailText: '设备正在下载模型和类别文件，请勿重复下发', tone: 'running', isActive: true, isTerminal: false }
    case 'DOWNLOADED':
      return { state, stageIndex: 3, percent: 72, label: '校验与安装中', detailText: '模型文件已下载完成，设备正在本地校验并安装激活（通常需 1 分钟左右）', tone: 'running', isActive: true, isTerminal: false }
    case 'VERIFYING':
      return { state, stageIndex: 3, percent: 82, label: '正在校验', detailText: '设备正在校验模型与类别文件哈希', tone: 'running', isActive: true, isTerminal: false }
    case 'DEPLOYING':
      return { state, stageIndex: 3, percent: 90, label: '正在安装激活', detailText: '设备正在安装并激活推理模型，请耐心等待，切勿重复操作', tone: 'running', isActive: true, isTerminal: false }
    case 'SUCCESS':
      return { state, stageIndex: 4, percent: 100, label: '部署成功', detailText: '模型和类别文件已部署并生效', tone: 'success', isActive: false, isTerminal: true }
    case 'FAILED':
      return { state, stageIndex: 4, percent: 100, label: '下发失败', detailText: reason || '设备返回部署失败', tone: 'danger', isActive: false, isTerminal: true }
    default:
      return { state: 'UNKNOWN', stageIndex: 3, percent: 75, label: '结果未确认', detailText: reason || '等待结果确认，请刷新核实原任务，避免重复提交', tone: 'warning', isActive: false, isTerminal: false }
  }
}

// Dispatch progress and the device's running-model inventory are separate facts.
export function deviceDeploymentRows(tasks, deviceId, now = Date.now()) {
  return (Array.isArray(tasks) ? tasks : []).filter(task => String(task.deviceId) === String(deviceId)
    && ACTIVE_STATES.has(String(task.dispatchStatus || '').toUpperCase())
    && !isExpired(task, now)).map(task => {
    const state = String(task.dispatchStatus || '').toUpperCase()
    const item = { state }
    const stage = deploymentStageInfo(state, task.failureReason || '')
    return {
      requestId: task.requestId,
      modelName: task.fileName || task.trainingId || task.algorithmId || '-',
      label: deploymentStatus(item),
      type: deploymentTag(item),
      reason: task.failureReason || '',
      state,
      stageIndex: stage.stageIndex,
      percent: stage.percent,
      detailText: stage.detailText,
      updatedAt: task.lastReplyAt || task.deployedAt || task.createTime || null
    }
  })
}

export function hasInFlightDeployment(tasks, deviceId, now = Date.now()) {
  return (Array.isArray(tasks) ? tasks : []).some(task => {
    if (String(task?.deviceId) !== String(deviceId)) return false
    const state = String(task.dispatchStatus || '').toUpperCase()
    return state !== 'SUCCESS' && state !== 'FAILED' && !isExpired(task, now)
  })
}

export function deviceLatestDeployment(tasks, deviceId, now = Date.now()) {
  const matched = (Array.isArray(tasks) ? tasks : []).filter(task => String(task?.deviceId) === String(deviceId))
  if (!matched.length) return null
  const sortNewest = (a, b) => (taskTimestamp(b.lastReplyAt || b.deployedAt || b.createTime) - taskTimestamp(a.lastReplyAt || a.deployedAt || a.createTime))
  const sorted = [...matched].sort(sortNewest)
  const inFlight = sorted.find(task => {
    const state = String(task.dispatchStatus || '').toUpperCase()
    return state !== 'SUCCESS' && state !== 'FAILED' && !isExpired(task, now)
  })
  const picked = inFlight || sorted[0]
  const rawState = String(picked.dispatchStatus || 'UNKNOWN').toUpperCase()
  const expiredUnfinished = !inFlight && rawState !== 'SUCCESS' && rawState !== 'FAILED' && isExpired(picked, now)
  const effectiveState = expiredUnfinished ? 'UNKNOWN' : rawState
  const reason = expiredUnfinished
    ? '下载有效期已过，设备最终结果未确认，请刷新模型列表核实'
    : (picked.failureReason || '')
  const stage = deploymentStageInfo(effectiveState, reason)
  return {
    active: Boolean(inFlight),
    requestId: picked.requestId,
    modelName: picked.fileName || picked.trainingId || picked.algorithmId || '-',
    ...stage,
    reason,
    expiresAtMs: Number(picked.downloadExpiresAt) > 0 ? Number(picked.downloadExpiresAt) * 1000 : 0,
    updatedAt: picked.lastReplyAt || picked.deployedAt || picked.createTime || null,
    createdAt: picked.createTime || null
  }
}
