import { formatReportedValue, isReportedValueMissing } from './deviceDetailView.mjs'
import { vlsReportedValue } from './vlsReportedValue.mjs'

export const STATUS_BASE_FIELD_KEYS = Object.freeze([
  'online',
  'onlineDuration',
  'bootTime',
  'lastHeartbeatTime',
  'location'
])

export const STATIC_BASE_FIELD_KEYS = Object.freeze([
  'deviceName',
  'deviceId',
  'deviceModel',
  'ipAddr',
  'firmwareVersion',
  'capabilities'
])

const STATUS_KEY_SET = new Set(STATUS_BASE_FIELD_KEYS)

function defaultTranslate(text) {
  return text
}

function parseTimestamp(value) {
  if (value == null || value === '') return NaN
  if (value instanceof Date) return value.getTime()
  if (typeof value === 'number') return Number.isFinite(value) ? value : NaN
  const normalized = String(value).trim().replace(' ', 'T')
  if (!normalized) return NaN
  const ts = new Date(normalized).getTime()
  return Number.isFinite(ts) ? ts : NaN
}

function pad2(n) {
  return String(Math.floor(Math.abs(n))).padStart(2, '0')
}

function formatShortDateTime(ts) {
  const d = new Date(ts)
  if (Number.isNaN(d.getTime())) return ''
  return `${pad2(d.getMonth() + 1)}/${pad2(d.getDate())} ${pad2(d.getHours())}:${pad2(d.getMinutes())}`
}

function formatDateOnly(ts) {
  const d = new Date(ts)
  if (Number.isNaN(d.getTime())) return ''
  return `${d.getFullYear()}/${pad2(d.getMonth() + 1)}/${pad2(d.getDate())}`
}

function formatTimeOnly(ts) {
  const d = new Date(ts)
  if (Number.isNaN(d.getTime())) return ''
  return `${pad2(d.getHours())}:${pad2(d.getMinutes())}:${pad2(d.getSeconds())}`
}

function parseJsonObject(raw) {
  if (!raw) return null
  if (typeof raw === 'object' && !Array.isArray(raw)) return raw
  if (typeof raw !== 'string') return null
  const trimmed = raw.trim()
  if (!trimmed) return null
  try {
    const parsed = JSON.parse(trimmed)
    return parsed && typeof parsed === 'object' && !Array.isArray(parsed) ? parsed : null
  } catch {
    return null
  }
}

export function partitionDetailBaseFields(baseFields = []) {
  const list = Array.isArray(baseFields) ? baseFields : []
  const statusFields = []
  const staticFields = []
  for (const field of list) {
    if (!field || !field.key) continue
    if (STATUS_KEY_SET.has(field.key)) {
      statusFields.push(field)
    } else {
      staticFields.push(field)
    }
  }
  return { statusFields, staticFields }
}

export function formatDurationFromSeconds(totalSeconds, translate = defaultTranslate) {
  const t = typeof translate === 'function' ? translate : defaultTranslate
  const sec = Math.floor(Number(totalSeconds))
  if (!Number.isFinite(sec) || sec < 0) return t('未上报')
  const days = Math.floor(sec / 86400)
  const hours = Math.floor((sec % 86400) / 3600)
  const minutes = Math.floor((sec % 3600) / 60)
  const remSec = sec % 60
  if (days > 0) {
    return `${days} ${t('天')} ${hours} ${t('小时')} ${minutes} ${t('分')}`
  }
  if (hours > 0) {
    return `${hours} ${t('小时')} ${minutes} ${t('分')} ${remSec} ${t('秒')}`
  }
  if (minutes > 0) {
    return `${minutes} ${t('分')} ${remSec} ${t('秒')}`
  }
  return `${remSec} ${t('秒')}`
}

export function formatRelativeHeartbeat(timestamp, now = Date.now(), translate = defaultTranslate) {
  const t = typeof translate === 'function' ? translate : defaultTranslate
  const ts = parseTimestamp(timestamp)
  if (!Number.isFinite(ts) || ts <= 0) return ''
  const diffSec = Math.floor((now - ts) / 1000)
  if (diffSec < 0) return t('刚刚')
  if (diffSec < 15) return t('刚刚')
  if (diffSec < 60) return `${diffSec} ${t('秒前')}`
  if (diffSec < 3600) return `${Math.floor(diffSec / 60)} ${t('分钟前')}`
  if (diffSec < 86400) return `${Math.floor(diffSec / 3600)} ${t('小时前')}`
  return `${Math.floor(diffSec / 86400)} ${t('天前')}`
}

export function resolveDeviceBootStatus(wvpDevice, shadowReported = null, now = Date.now(), translate = defaultTranslate) {
  const t = typeof translate === 'function' ? translate : defaultTranslate
  const telemetry = parseJsonObject(wvpDevice?.telemetryJson)
  const rawBootTime = telemetry?.bootTime
  if (typeof rawBootTime === 'number' && Number.isFinite(rawBootTime) && rawBootTime > 0 && rawBootTime <= now) {
    const durationSec = Math.floor((now - rawBootTime) / 1000)
    return {
      available: true,
      isEstimated: false,
      bootTimeMs: rawBootTime,
      bootTimeLabel: formatShortDateTime(rawBootTime),
      durationText: formatDurationFromSeconds(durationSec, t),
      source: 'telemetry'
    }
  }

  const rawIndex = wvpDevice?.heartbeatIndex
  const index = typeof rawIndex === 'number' || typeof rawIndex === 'string' ? Number(rawIndex) : NaN
  const reportedAtTs = parseTimestamp(wvpDevice?.lastReportedAt)
  if (Number.isSafeInteger(index) && index >= 1 && Number.isFinite(reportedAtTs) && reportedAtTs > 0 && reportedAtTs <= now) {
    // Heartbeat cadence is approximately 60s; explicitly label this as estimated rather than firmware bootTime.
    const estimatedMs = reportedAtTs - (index - 1) * 60000
    if (Number.isFinite(estimatedMs) && estimatedMs > 0 && estimatedMs <= now) {
      const durationSec = Math.floor((now - estimatedMs) / 1000)
      return {
        available: true,
        isEstimated: true,
        bootTimeMs: estimatedMs,
        bootTimeLabel: formatShortDateTime(estimatedMs),
        durationText: `${t('约')} ${formatDurationFromSeconds(durationSec, t)}`,
        source: 'heartbeat_estimate'
      }
    }
  }

  const reportedUptime = shadowReported?.uptime_sec ?? telemetry?.uptime
  if (reportedUptime !== undefined && reportedUptime !== null && reportedUptime !== '') {
    const num = Number(reportedUptime)
    if (Number.isFinite(num) && num >= 0) {
      return {
        available: true,
        isEstimated: false,
        bootTimeMs: null,
        bootTimeLabel: '',
        durationText: formatDurationFromSeconds(num, t),
        source: 'shadow_uptime'
      }
    }
  }

  return {
    available: false,
    isEstimated: false,
    bootTimeMs: null,
    bootTimeLabel: '',
    durationText: t('未上报'),
    source: 'none'
  }
}

function normalizeOnlineState(wvpDevice, iotDevice) {
  if (typeof wvpDevice?.online === 'boolean') {
    return wvpDevice.online ? 'ONLINE' : 'OFFLINE'
  }
  const raw = String(iotDevice?.onlineStatus || '').trim().toUpperCase()
  if (raw === 'ONLINE') return 'ONLINE'
  if (raw === 'OFFLINE') return 'OFFLINE'
  return 'UNKNOWN'
}

function resolveLocationDisplay(wvpDevice, iotDevice, translate) {
  const t = typeof translate === 'function' ? translate : defaultTranslate
  const lon = typeof wvpDevice?.longitude === 'number' && Number.isFinite(wvpDevice.longitude)
    ? wvpDevice.longitude
    : (typeof iotDevice?.longitude === 'number' && Number.isFinite(iotDevice.longitude) ? iotDevice.longitude : null)
  const lat = typeof wvpDevice?.latitude === 'number' && Number.isFinite(wvpDevice.latitude)
    ? wvpDevice.latitude
    : (typeof iotDevice?.latitude === 'number' && Number.isFinite(iotDevice.latitude) ? iotDevice.latitude : null)

  if (lon !== null && lat !== null && Math.abs(lon) <= 180 && Math.abs(lat) <= 90) {
    const lonDir = lon >= 0 ? 'E' : 'W'
    const latDir = lat >= 0 ? 'N' : 'S'
    const fmt = n => Number(Math.abs(n).toFixed(4))
    return {
      value: `${fmt(lon)}°${lonDir}, ${fmt(lat)}°${latDir}`,
      subtext: iotDevice?.address ? `${iotDevice.address} · WGS84` : t('WGS84 经纬度'),
      isEmpty: false
    }
  }

  const address = String(iotDevice?.address || wvpDevice?.address || '').trim()
  if (address) {
    return {
      value: address,
      subtext: t('安装位置（无经纬度）'),
      isEmpty: false
    }
  }

  return {
    value: t('未上报'),
    subtext: t('待上报位置或坐标'),
    isEmpty: true
  }
}

export function resolveRuntimeStatusTiles({
  wvpDevice = null,
  iotDevice = null,
  product = null,
  shadow = null,
  protocolLabel = '',
  roleLabel = '',
  now = Date.now(),
  translate = defaultTranslate,
  visibleStatusKeys = null
} = {}) {
  const t = typeof translate === 'function' ? translate : defaultTranslate
  const allowedKeys = Array.isArray(visibleStatusKeys) ? new Set(visibleStatusKeys) : null
  const onlineState = normalizeOnlineState(wvpDevice, iotDevice)
  const reported = shadow?.reported && typeof shadow.reported === 'object' ? shadow.reported : null
  const protoText = String(protocolLabel || product?.protocolType || '').trim()
  const subRole = String(roleLabel || '').trim()

  const onlineValue = onlineState === 'ONLINE' ? t('在线') : (onlineState === 'OFFLINE' ? t('离线') : t('未知'))
  const onlineTone = onlineState === 'ONLINE' ? 'is-online' : (onlineState === 'OFFLINE' ? 'is-offline' : 'is-unknown')
  const onlineSubParts = []
  if (protoText) onlineSubParts.push(protoText)
  onlineSubParts.push(onlineState === 'ONLINE' ? t('已连入') : (onlineState === 'OFFLINE' ? t('当前离线') : (subRole || t('待上报'))))

  let durationValue = t('未上报')
  let durationSub = t('由设备连接状态统计')
  let durationEmpty = true
  if (onlineState === 'OFFLINE') {
    durationValue = t('离线')
    durationSub = t('设备当前未在线')
    durationEmpty = true
  } else {
    const startTs = parseTimestamp(wvpDevice?.lastOnlineTime)
    if (onlineState === 'ONLINE' && Number.isFinite(startTs) && startTs > 0 && startTs <= now) {
      durationValue = formatDurationFromSeconds((now - startTs) / 1000, t)
      durationSub = t('本次连续在线')
      durationEmpty = false
    } else if (onlineState === 'ONLINE') {
      durationValue = t('在线中')
      durationSub = t('暂未记录上线起点')
      durationEmpty = false
    }
  }

  const boot = resolveDeviceBootStatus(wvpDevice, reported, now, t)
  let bootSub = t('由设备遥测上报')
  if (boot.available) {
    if (boot.isEstimated && boot.bootTimeLabel) {
      bootSub = `${t('开机于')} ${boot.bootTimeLabel}（${t('估算')}）`
    } else if (boot.bootTimeLabel) {
      bootSub = `${t('开机于')} ${boot.bootTimeLabel}`
    } else {
      bootSub = t('来自设备运行时长上报')
    }
  }

  const heartbeatRaw = wvpDevice?.lastHeartbeatTime || iotDevice?.lastHeartbeatAt
  const heartbeatTs = parseTimestamp(heartbeatRaw)
  const hasHeartbeat = Number.isFinite(heartbeatTs) && heartbeatTs > 0
  const hbRelative = hasHeartbeat ? formatRelativeHeartbeat(heartbeatTs, now, t) : ''
  const hbSub = hasHeartbeat
    ? [formatDateOnly(heartbeatTs), hbRelative].filter(Boolean).join(' · ')
    : t('尚未收到心跳')

  const loc = resolveLocationDisplay(wvpDevice, iotDevice, t)

  const tiles = [
    {
      key: 'online',
      label: t('在线状态'),
      value: onlineValue,
      subtext: onlineSubParts.join(' · '),
      tone: onlineTone,
      showDot: true,
      isEmpty: false
    },
    {
      key: 'onlineDuration',
      label: t('在线时长'),
      value: durationValue,
      subtext: durationSub,
      tone: durationEmpty ? 'is-muted' : 'is-default',
      isEmpty: durationEmpty,
      tabular: true
    },
    {
      key: 'bootTime',
      label: t('开机时长'),
      value: boot.durationText,
      subtext: bootSub,
      tone: boot.available ? 'is-default' : 'is-muted',
      isEmpty: !boot.available,
      tabular: true
    },
    {
      key: 'lastHeartbeatTime',
      label: t('最后心跳'),
      value: hasHeartbeat ? formatTimeOnly(heartbeatTs) : t('未上报'),
      subtext: hbSub,
      tone: hasHeartbeat ? 'is-default' : 'is-muted',
      isEmpty: !hasHeartbeat,
      tabular: true
    },
    {
      key: 'location',
      label: t('位置坐标'),
      value: loc.value,
      subtext: loc.subtext,
      tone: loc.isEmpty ? 'is-muted' : 'is-default',
      isEmpty: loc.isEmpty,
      tabular: false
    }
  ]

  if (!allowedKeys) return tiles
  return tiles.filter(tile => allowedKeys.has(tile.key))
}

function normalizeDataType(prop) {
  if (!prop || typeof prop !== 'object') return ''
  if (prop.dataType && typeof prop.dataType === 'object') {
    return String(prop.dataType.type || prop.dataType.dataType || '').trim().toUpperCase()
  }
  return String(prop.dataType || prop.type || '').trim().toUpperCase()
}

export function isNumericDataType(prop) {
  const dt = normalizeDataType(prop)
  return ['INT', 'INTEGER', 'LONG', 'FLOAT', 'DOUBLE', 'NUMERIC', 'NUMBER'].includes(dt)
}

export function buildLivePropertyRows({
  properties = [],
  reported = null,
  desired = null,
  delta = null,
  wvpDevice = null,
  translate = defaultTranslate
} = {}) {
  const t = typeof translate === 'function' ? translate : defaultTranslate
  const list = Array.isArray(properties) ? properties : []
  const reportedObj = reported && typeof reported === 'object' && !Array.isArray(reported) ? reported : {}
  const desiredObj = desired && typeof desired === 'object' && !Array.isArray(desired) ? desired : {}
  const deltaObj = delta && typeof delta === 'object' && !Array.isArray(delta) ? delta : {}

  const rows = []
  const seen = new Set()
  for (const prop of list) {
    const identifier = String(prop?.identifier || '').trim()
    if (!identifier || seen.has(identifier)) continue
    seen.add(identifier)
    const rawValue = vlsReportedValue(wvpDevice, reportedObj, identifier)
    const missing = isReportedValueMissing(rawValue)
    const hasDesired = Object.prototype.hasOwnProperty.call(desiredObj, identifier) && desiredObj[identifier] !== undefined
    const hasDelta = Object.prototype.hasOwnProperty.call(deltaObj, identifier)
    const valueText = formatReportedValue(prop, rawValue, { translate: t })
    const desiredText = hasDesired ? formatReportedValue(prop, desiredObj[identifier], { translate: t }) : ''
    const isWritable = String(prop?.accessMode || 'r').trim().toLowerCase() === 'rw'
    rows.push({
      identifier,
      name: String(prop?.name || identifier).trim() || identifier,
      dataType: normalizeDataType(prop),
      accessMode: isWritable ? 'rw' : 'r',
      isWritable,
      isNumeric: isNumericDataType(prop),
      unit: String(prop?.specs?.unit || '').trim(),
      prop,
      rawValue,
      valueText,
      missing,
      hasDesired,
      desiredValue: hasDesired ? desiredObj[identifier] : undefined,
      desiredText,
      hasDelta,
      deltaValue: hasDelta ? deltaObj[identifier] : undefined
    })
  }
  return rows
}

export function buildShadowComparisonRows({
  properties = [],
  reported = null,
  desired = null,
  delta = null,
  wvpDevice = null,
  translate = defaultTranslate
} = {}) {
  const t = typeof translate === 'function' ? translate : defaultTranslate
  const reportedObj = reported && typeof reported === 'object' && !Array.isArray(reported) ? reported : {}
  const desiredObj = desired && typeof desired === 'object' && !Array.isArray(desired) ? desired : {}
  const deltaObj = delta && typeof delta === 'object' && !Array.isArray(delta) ? delta : {}

  const propMap = new Map()
  const orderedIds = []
  const seen = new Set()
  for (const prop of (Array.isArray(properties) ? properties : [])) {
    const id = String(prop?.identifier || '').trim()
    if (!id || seen.has(id)) continue
    seen.add(id)
    propMap.set(id, prop)
    orderedIds.push(id)
  }
  for (const key of Object.keys(reportedObj)) {
    if (!seen.has(key)) {
      seen.add(key)
      orderedIds.push(key)
    }
  }
  for (const key of Object.keys(desiredObj)) {
    if (!seen.has(key)) {
      seen.add(key)
      orderedIds.push(key)
    }
  }

  return orderedIds.map((identifier) => {
    const prop = propMap.get(identifier) || { identifier, name: identifier }
    const rawReported = vlsReportedValue(wvpDevice, reportedObj, identifier)
    const missingReported = isReportedValueMissing(rawReported)
    const hasDesired = Object.prototype.hasOwnProperty.call(desiredObj, identifier) && desiredObj[identifier] !== undefined
    const hasDelta = Object.prototype.hasOwnProperty.call(deltaObj, identifier)
    const syncState = hasDelta ? 'pending' : (missingReported && !hasDesired ? 'unreported' : 'synced')
    return {
      identifier,
      name: String(prop?.name || identifier).trim() || identifier,
      reportedText: missingReported ? t('未上报') : formatReportedValue(prop, rawReported, { translate: t }),
      desiredText: hasDesired ? formatReportedValue(prop, desiredObj[identifier], { translate: t }) : '—',
      missingReported,
      hasDesired,
      hasDelta,
      syncState
    }
  })
}

export function filterPropertyRows(rows = [], { keyword = '', accessFilter = 'all' } = {}) {
  const kw = String(keyword || '').trim().toLowerCase()
  const mode = String(accessFilter || 'all').trim().toLowerCase()
  return (Array.isArray(rows) ? rows : []).filter((row) => {
    if (mode === 'rw' && !row.isWritable) return false
    if (mode === 'r' && row.isWritable) return false
    if (!kw) return true
    const name = String(row.name || '').toLowerCase()
    const id = String(row.identifier || '').toLowerCase()
    return name.includes(kw) || id.includes(kw)
  })
}

export function mapLegacyDetailSectionToTab(section) {
  const key = String(section || '').trim().toLowerCase()
  if (key === 'property' || key === 'telemetry') return 'properties'
  if (key === 'service' || key === 'control') return 'control'
  if (key === 'shadow') return 'shadow'
  return 'overview'
}
