import { readSnapshot, summarizeRules } from './smartRules.mjs'
import { vlsReportedValue } from '../../utils/vlsReportedValue.mjs'

const text = value => typeof value === 'string' || Number.isSafeInteger(value) ? String(value).trim() : ''

function supportsInference(value) {
  try {
    const capabilities = typeof value === 'string' ? JSON.parse(value) : value
    return Array.isArray(capabilities) && capabilities.includes('aiInfer')
  } catch {
    return false
  }
}

function onlineCameras(devices) {
  const online = new Map()
  for (const device of devices) {
    const deviceId = text(device.deviceId)
    if (device.status !== 1 || !deviceId || online.has(deviceId)) continue
    const snapshot = vlsReportedValue(device, null, 'deployed_models')
    const reported = !!device.modelReportRevision && Array.isArray(snapshot)
    const models = snapshot ?? []
    if (!reported && !supportsInference(device.capabilitiesJson) && !models.some(model => text(model?.modelId))) continue
    const { id, deviceName, lastHeartbeatTime } = device
    online.set(deviceId, { camera: { id, online: true, deviceId, deviceName, lastHeartbeatTime }, models, reported })
  }
  return [...online.values()]
}

function rank(inventories) {
  const groups = new Map()
  const cameras = new Set()
  for (const { camera, models } of inventories) {
    for (const model of models) {
      const id = text(model?.modelId)
      const modelStatus = text(model?.status).toLowerCase()
      if (!id || !['running', 'disabled'].includes(modelStatus)) continue
      const name = text(model.modelName)
      if (!groups.has(id)) groups.set(id, { id, name, devices: new Map() })
      const group = groups.get(id)
      if (!group.name) group.name = name
      // A duplicate heartbeat entry must not count the same camera in both columns.
      if (group.devices.get(camera.deviceId)?.modelStatus === 'running') continue
      group.devices.set(camera.deviceId, { ...camera, modelStatus })
      if (modelStatus === 'running') cameras.add(camera.deviceId)
    }
  }

  const models = Array.from(groups.values(), group => {
    const devices = [...group.devices.values()]
    const runningCount = devices.filter(device => device.modelStatus === 'running').length
    return { ...group, devices, runningCount, disabledCount: devices.length - runningCount }
  }).sort((a, b) => b.runningCount - a.runningCount || b.disabledCount - a.disabledCount
    || a.name.localeCompare(b.name, 'zh-CN') || a.id.localeCompare(b.id))
  const runningModelCount = models.filter(model => model.runningCount > 0).length
  return {
    onlineCount: inventories.length,
    cameraCount: cameras.size,
    runningModelCount,
    disabledModelCount: models.length - runningModelCount,
    models
  }
}

export function rankRunningModels(devices) {
  return rank(onlineCameras(devices))
}

// A confirmed Smart directory, including an empty one, replaces the legacy display for that camera.
export async function refreshServiceCards(devices, query, publish, signal) {
  const current = []
  const legacy = []
  for (const device of devices) {
    if (device.status !== 1) continue
    const snapshot = readSnapshot(device.smartRulesJson)
    if (snapshot) current.push({ ...device, smartRulesJson: snapshot })
    else legacy.push(device)
  }
  const rules = summarizeRules(current)
  const cards = rules.models.map(model => ({
    ...model, key: 'rule:' + model.id, smart: true,
    disabledCount: model.devices.filter(d => d.current && d.card.runtimeState === 'disabled').length
  }))
  await refreshRunningModels(legacy, query, weights => {
    const models = [...cards, ...weights.models.map(model => ({ ...model, key: 'weight:' + model.id }))]
      .sort((a, b) => b.runningCount - a.runningCount || b.disabledCount - a.disabledCount
        || a.name.localeCompare(b.name, 'zh-CN') || a.key.localeCompare(b.key))
    publish({
      models, unconfirmed: weights.unconfirmed,
      onlineCount: rules.onlineCount + weights.onlineCount,
      cameraCount: rules.cameraCount + weights.cameraCount,
      runningModelCount: rules.runningModelCount + weights.runningModelCount,
      disabledModelCount: models.filter(model => model.disabledCount === model.devices.length).length
    })
  }, signal)
}

// Only legacy cameras need modelQuery, since their heartbeats can omit built-in models. Match the device detail view's modelQuery
// precedence, including its protection against an empty reply on older firmware.
export async function refreshRunningModels(devices, query, publish, signal) {
  const inventories = onlineCameras(devices)
  const pending = inventories.filter(item => !item.reported)
  let next = 0
  let unconfirmed = 0
  let lastUpdate = Date.now()
  if (signal.aborted) return
  publish(rank(inventories))
  async function worker() {
    while (!signal.aborted && next < pending.length) {
      const item = pending[next++]
      try {
        const { data } = await query(item.camera.deviceId, { silentError: true, signal })
        if (Array.isArray(data) && (data.length || !item.models.length)) {
          item.models = data
        } else {
          unconfirmed++
        }
      } catch {
        unconfirmed++
      }
      if (!signal.aborted && Date.now() - lastUpdate >= 500) {
        lastUpdate = Date.now()
        publish(rank(inventories))
      }
    }
  }
  await Promise.all(Array.from({ length: Math.min(4, pending.length) }, worker))
  if (!signal.aborted) publish({ ...rank(inventories), unconfirmed })
}
