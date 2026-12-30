export const channelIds = [1, 2, 3, 4, 5, 6, 7]
export const statuses = {
  ok: '正常', fault: '故障', uncalibrated: '未校准', no_sample: '缺测', offline: '离线',
  stale: '已过期', invalid: '无方向', baseline: '建立基线', gap: '观测中断', reset: '计数重置'
}

// The shadow tab keeps raw values. Live readings need their own freshness and null handling.
export function genericProperties(properties, profile) {
  if (!profile?.observations) return properties
  return properties.filter(p => !/^(mic[1-7]_(status|dbfs|dba)|sampled_at|doa_(sampled_at|angle|sector|valid))$/.test(p.identifier))
}

export function sampleState(sample, online, now, timeout) {
  if (!online) return 'offline'
  if (!sample || !Number.isFinite(sample.sampledMs)) return 'no_sample'
  if (now - sample.sampledMs > timeout * 1000) return 'stale'
  if (sample.observed === false) return sample.reason || 'no_sample'
  if (sample.doa_valid === false) return 'invalid'
  return 'ok'
}

export function levels(sample, state = 'ok') {
  return channelIds.map(channel => {
    const row = sample?.channels?.find(item => item.channel === channel)
    const status = state === 'ok' ? (row?.status || 'no_sample') : state
    return {
      channel, status,
      dbfs: ['ok', 'uncalibrated'].includes(status) && Number.isFinite(row?.rms_dbfs) ? row.rms_dbfs : null,
      dba: status === 'ok' && Number.isFinite(row?.laeq_dba) ? row.laeq_dba : null
    }
  })
}

export function trend(samples, channel, metric) {
  const points = [...samples].sort((a, b) => a.sampledMs - b.sampledMs)
  const segments = []
  let last = null
  for (const sample of points) {
    const y = levels(sample)[channel - 1]?.[metric]
    if (!Number.isFinite(y)) {
      last = null
      continue
    }
    if (!last || sample.sampledMs - last.sampledMs > 1.5 * sample.window_ms) segments.push([])
    segments.at(-1).push({ x: sample.sampledMs, y })
    last = sample
  }
  return segments
}

export function polar(degrees, radius) {
  const r = degrees * Math.PI / 180
  return [100 + radius * Math.sin(r), 100 - radius * Math.cos(r)]
}

export function sectorPath(start, end) {
  const arc = (end - start + 360) % 360
  return `M100 100 L${polar(start, 72)} A72 72 0 ${arc > 180 ? 1 : 0} 1 ${polar(end, 72)} Z`
}

export function angleText(row) {
  if (!row?.doa_valid) return ''
  if (row.sector) return `${row.sector.name} · ${row.relative_start}°–${row.relative_end}°`
  return Number.isFinite(row.relative_angle) ? `${row.relative_angle}°` : ''
}

export function withoutRestrictedCameras(devices, restricted) {
  return devices.filter(device => !restricted.has(String(device.deviceId)) && !device.sources?.some(source =>
    String(source.protocol).toUpperCase() === 'VLSTREAM'
    && (restricted.has('row#' + source.rowId) || restricted.has(String(source.deviceId)))))
}

// One row ID may be used simultaneously by unrelated protocols. Restrict VLStream only.
export function mediaRowKey({ url = '', data, method = 'get' }) {
  const path = url.split('?')[0]
  const match = path.match(/^\/vlstream\/device\/([^/]+)\/(?:square-)?(?:preview|streams)\/?$/)
    || path.match(/^\/video\/cloud-ai\/sources\/VLSTREAM\/([^/]+)\/?$/i)
  if (match) return 'row#' + decodeURIComponent(match[1])
  if (method.toLowerCase() === 'post' && /^\/video\/cloud-ai\/(grants|previews)\/?$/.test(path)
      && String(data?.protocol).toUpperCase() === 'VLSTREAM') return 'row#' + data.deviceRowId
  return ''
}
