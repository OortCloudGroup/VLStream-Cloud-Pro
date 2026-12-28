const labels = new Map(Object.entries({
  disabled: '未启用', armed: '运行中', outside_schedule: '布防时段外',
  waiting_time: '等待设备时间', waiting_model: '等待推理结果', waiting_video: '等待视频',
  waiting_reference: '等待参考画面', warming: '参考预热中', low_texture: '参考纹理不足',
  waiting_audio: '等待音频', audio_warming: '音频预热中', audio_disabled: '音频未开启',
  audio_muted: '音频静音', audio_testing: '音频测试中', invalid_model_classes: '绑定类别不兼容',
  reference_invalid: '参考失效', audio_unavailable: '音频不可用', audio_error: '音频服务异常',
  capture_error: '采集故障', not_configured: '未配置', unsupported: '不支持',
  partial_running: '部分运行', waiting: '等待执行条件', error: '故障'
}))

export function ruleState(item, current = true) {
  if (!current) return '未知'
  if (!labels.has(item.runtimeState)) return '未知状态（' + item.runtimeState + '）'
  if (item.runtimeState === 'waiting' && item.status === 'stopped') return '已暂停'
  return labels.get(item.runtimeState)
}

export function readSnapshot(value) {
  try {
    const payload = typeof value === 'string' ? JSON.parse(value) : value
    return payload?.contentType === 'smartRules' && Array.isArray(payload.models) ? payload : null
  } catch { return null }
}

export function summarizeRules(devices, history = false) {
  const groups = new Map()
  const seen = new Set()
  let onlineCount = 0, reported = 0, cameraCount = 0, instanceCount = 0, stale = 0
  for (const camera of devices) {
    const online = camera.status === 1
    if ((!online && !history) || !camera.deviceId || seen.has(camera.deviceId)) continue
    seen.add(camera.deviceId)
    const snapshot = readSnapshot(camera.smartRulesJson)
    if (online) onlineCount++
    if (!snapshot) continue
    if (online) reported++
    const current = online && camera.smartRulesCurrent === true
    if (online && !current) stale++
    let active = false
    for (const card of snapshot.models) {
      const id = card.modelId
      if (!groups.has(id)) groups.set(id, { id, name: card.modelName, devices: [], runningCount: 0,
        running: 0, enabled: 0, total: 0, states: new Set() })
      const group = groups.get(id)
      const state = online ? ruleState(card, current) : '离线'
      const running = current && card.supported && ['armed', 'partial_running'].includes(card.runtimeState)
        && card.status === 'running' && card.runningCount > 0
      if (running) {
        group.runningCount++
        group.running += card.runningCount
        active = true
      }
      if (current) group.enabled += card.enabledCount
      group.total += card.rules.length
      if (online) instanceCount += card.rules.length
      group.states.add(state)
      group.devices.push({ ...camera, online, card, state, current })
    }
    if (active) cameraCount++
  }
  const formatGroupLabel = group => {
    if (group.states.size === 1) return [...group.states][0]
    if (group.runningCount) return '部分运行'
    const states = [...group.states]
    if (states.some(s => s === '故障' || s === '音频服务异常' || s === '采集故障')) return '存在异常'
    if (states.every(s => s === '离线' || s === '未知')) return '离线/未知'
    if (states.every(s => s === '未启用' || s === '已暂停' || s === '未配置' || s === '离线' || s === '未知')) return '未运行'
    return '待就绪'
  }
  const models = [...groups.values()].map(group => ({
    ...group,
    label: formatGroupLabel(group)
  })).sort((a, b) => b.runningCount - a.runningCount || b.devices.length - a.devices.length
    || a.name.localeCompare(b.name, 'zh-CN') || a.id.localeCompare(b.id))
  return { models, onlineCount, reported, stale, instanceCount, cameraCount,
    runningModelCount: models.filter(item => item.runningCount).length }
}
