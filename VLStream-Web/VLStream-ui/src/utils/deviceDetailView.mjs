import { vlsReportedValue } from './vlsReportedValue.mjs'

export const DETAIL_BASE_FIELDS = Object.freeze([
  Object.freeze({ key: 'deviceName', label: '设备名称' }),
  Object.freeze({ key: 'deviceId', label: '设备 ID' }),
  Object.freeze({ key: 'deviceModel', label: '设备型号' }),
  Object.freeze({ key: 'online', label: '在线状态' }),
  Object.freeze({ key: 'ipAddr', label: 'IP 地址' }),
  Object.freeze({ key: 'firmwareVersion', label: 'RootFS 版本' }),
  Object.freeze({ key: 'bootTime', label: '开机时间' }),
  Object.freeze({ key: 'onlineDuration', label: '在线时长' }),
  Object.freeze({ key: 'lastHeartbeatTime', label: '最后心跳' }),
  Object.freeze({ key: 'capabilities', label: '设备能力' }),
  Object.freeze({ key: 'location', label: '位置坐标' })
])

const LONG_TEXT_THRESHOLD = 48

const RESERVED_SPEC_KEYS = new Set([
  'unit',
  'unitName',
  'min',
  'max',
  'step',
  'length',
  'size',
  'precision',
  'scale',
  'type',
  'dataType',
  'item',
  'items',
  'enum',
  'enums',
  'values',
  'options',
  'mapping',
  'map',
  'trueLabel',
  'falseLabel',
  'trueText',
  'falseText'
])

const ENUM_CONTAINER_KEYS = ['enumMap', 'enum', 'enums', 'values', 'options', 'mapping', 'map', 'items']

function parseSpecs(raw) {
  if (raw == null) return {}
  if (typeof raw === 'string') {
    const trimmed = raw.trim()
    if (!trimmed) return {}
    try {
      const parsed = JSON.parse(trimmed)
      return parsed && typeof parsed === 'object' ? parsed : {}
    } catch {
      return {}
    }
  }
  return typeof raw === 'object' ? raw : {}
}

function resolvePropMeta(prop) {
  if (!prop || typeof prop !== 'object') {
    return { dataType: '', specs: {} }
  }
  if (prop.dataType && typeof prop.dataType === 'object') {
    const dataType = String(prop.dataType.type || prop.dataType.dataType || '').trim().toLowerCase()
    const specs = parseSpecs(prop.dataType.specs ?? prop.specs)
    return { dataType, specs }
  }
  const dataType = String(prop.dataType || prop.type || '').trim().toLowerCase()
  const specs = parseSpecs(prop.specs)
  return { dataType, specs }
}

function extractEntryLabel(mapped) {
  if (typeof mapped === 'string' || typeof mapped === 'number') {
    const text = String(mapped).trim()
    return text || null
  }
  if (mapped && typeof mapped === 'object') {
    const candidate = mapped.label ?? mapped.name ?? mapped.text ?? mapped.title
    if (typeof candidate === 'string' || typeof candidate === 'number') {
      const text = String(candidate).trim()
      return text || null
    }
  }
  return null
}

function lookupInContainer(container, candidates) {
  if (!container || typeof container !== 'object') return null
  if (Array.isArray(container)) {
    for (const entry of container) {
      if (!entry || typeof entry !== 'object') continue
      const key = entry.value ?? entry.key ?? entry.code ?? entry.id
      if (key === undefined || key === null) continue
      if (!candidates.includes(String(key))) continue
      const label = extractEntryLabel(entry)
      if (label !== null) return label
    }
    return null
  }
  for (const candidate of candidates) {
    if (!Object.prototype.hasOwnProperty.call(container, candidate)) continue
    const label = extractEntryLabel(container[candidate])
    if (label !== null) return label
  }
  return null
}

function resolveBooleanState(value) {
  if (value === true || value === 1 || value === 'true' || value === '1') return true
  if (value === false || value === 0 || value === 'false' || value === '0') return false
  return null
}

function buildLookupCandidates(value, boolMode) {
  if (boolMode) {
    const boolState = resolveBooleanState(value)
    if (boolState === true) {
      return value === 1 || value === '1' ? ['1', 'true'] : ['true', '1']
    }
    if (boolState === false) {
      return value === 0 || value === '0' ? ['0', 'false'] : ['false', '0']
    }
  }
  if (typeof value === 'boolean') {
    return value ? ['true', '1'] : ['false', '0']
  }
  return [String(value)]
}

function resolveMappedLabel(specs, value, { allowDirectSpecs = false, boolMode = false } = {}) {
  if (!specs || typeof specs !== 'object') return null
  if (boolMode && !Array.isArray(specs)) {
    const boolState = resolveBooleanState(value)
    if (boolState === true) {
      const label = extractEntryLabel(specs.trueLabel ?? specs.trueText)
      if (label !== null) return label
    } else if (boolState === false) {
      const label = extractEntryLabel(specs.falseLabel ?? specs.falseText)
      if (label !== null) return label
    }
  }

  const candidates = buildLookupCandidates(value, boolMode)
  if (Array.isArray(specs)) {
    return lookupInContainer(specs, candidates)
  }

  for (const key of ENUM_CONTAINER_KEYS) {
    if (!Object.prototype.hasOwnProperty.call(specs, key)) continue
    const matched = lookupInContainer(specs[key], candidates)
    if (matched !== null) return matched
  }

  if (allowDirectSpecs) {
    for (const candidate of candidates) {
      if (RESERVED_SPEC_KEYS.has(candidate)) continue
      if (!Object.prototype.hasOwnProperty.call(specs, candidate)) continue
      const matched = extractEntryLabel(specs[candidate])
      if (matched !== null) return matched
    }
  }

  return null
}

function appendUnit(text, unit) {
  if (!unit) return text
  if (text.endsWith(unit)) return text
  return /^[%°℃℉‰]/.test(unit) ? `${text}${unit}` : `${text} ${unit}`
}

function stringifyStructuredValue(value) {
  try {
    const serialized = JSON.stringify(value)
    return serialized === undefined ? String(value) : serialized
  } catch {
    return String(value)
  }
}

export function isReportedValueMissing(value) {
  if (value === undefined || value === null) return true
  if (typeof value === 'string' && value.trim() === '') return true
  if (typeof value === 'number' && Number.isNaN(value)) return true
  return false
}

export function isStructuredReportedValue(value) {
  return value !== null && typeof value === 'object' && !(value instanceof Date)
}

export function formatReportedValue(prop, value, options = {}) {
  const translate = typeof options.translate === 'function' ? options.translate : text => text
  const missingText = options.missingText ?? '未上报'

  if (isReportedValueMissing(value)) {
    return translate(missingText)
  }

  if (value instanceof Date) {
    return Number.isNaN(value.getTime()) ? translate(missingText) : value.toISOString()
  }

  if (typeof value === 'object') {
    return stringifyStructuredValue(value)
  }

  const { dataType, specs } = resolvePropMeta(prop)
  const isBool = dataType === 'bool' || dataType === 'boolean' || typeof value === 'boolean'
  const isEnum = dataType === 'enum'

  if (isBool) {
    const mapped = resolveMappedLabel(specs, value, { allowDirectSpecs: true, boolMode: true })
    if (mapped !== null) return mapped
    const boolState = resolveBooleanState(value)
    if (boolState !== null) return translate(boolState ? '是' : '否')
    return String(value)
  }

  const mapped = resolveMappedLabel(specs, value, { allowDirectSpecs: isEnum, boolMode: false })
  if (mapped !== null) {
    return mapped
  }

  const rawUnit = (!Array.isArray(specs) ? specs?.unit : undefined) ?? prop?.unit ?? ''
  const unit = typeof rawUnit === 'string' ? rawUnit.trim() : ''

  if (typeof value === 'number') {
    if (!Number.isFinite(value)) return String(value)
    const numText = Object.is(value, -0) ? '0' : String(value)
    return isEnum ? numText : appendUnit(numText, unit)
  }

  const text = String(value)
  return isEnum ? text : appendUnit(text, unit)
}

export function hasConfiguredDetailView(payload) {
  const view = payload?.view
  return Boolean(view && typeof view === 'object' && Array.isArray(view.baseFields) && Array.isArray(view.properties))
}

export function resolveDeviceDetailView(payload, options = {}) {
  if (!hasConfiguredDetailView(payload)) {
    return {
      configured: false,
      productId: payload?.productId ?? null,
      version: payload?.version ?? null,
      baseFields: [...DETAIL_BASE_FIELDS],
      properties: []
    }
  }

  const view = payload.view
  const selectedBaseSet = new Set(
    view.baseFields.filter(key => typeof key === 'string' && key.trim() !== '').map(key => key.trim())
  )
  const baseFields = DETAIL_BASE_FIELDS.filter(field => selectedBaseSet.has(field.key))

  const propList = Array.isArray(payload.properties) ? payload.properties : []
  const propMap = new Map()
  for (const prop of propList) {
    if (prop && typeof prop === 'object' && typeof prop.identifier === 'string' && prop.identifier.trim()) {
      propMap.set(prop.identifier.trim(), prop)
    }
  }

  const reported = payload.reported && typeof payload.reported === 'object' && !Array.isArray(payload.reported)
    ? payload.reported
    : null

  const seenIdentifiers = new Set()
  const properties = []
  for (const rawId of view.properties) {
    if (typeof rawId !== 'string') continue
    const identifier = rawId.trim()
    if (!identifier || seenIdentifiers.has(identifier)) continue
    seenIdentifiers.add(identifier)

    const prop = propMap.get(identifier) || { identifier, name: identifier }
    const rawValue = vlsReportedValue(options.device, reported, identifier)
    const missing = isReportedValueMissing(rawValue)
    const isStructured = !missing && isStructuredReportedValue(rawValue)
    const text = formatReportedValue(prop, rawValue, options)
    const isLong = !missing && (text.length > LONG_TEXT_THRESHOLD || text.includes('\n'))

    properties.push({
      identifier,
      label: (typeof prop.name === 'string' && prop.name.trim()) ? prop.name.trim() : identifier,
      prop,
      rawValue,
      text,
      missing,
      isStructured,
      isLong
    })
  }

  return {
    configured: true,
    productId: payload.productId ?? null,
    version: payload.version ?? null,
    baseFields,
    properties
  }
}

export function createDeviceDetailViewController({ fetchDetailView, onChange } = {}) {
  let activeSession = 0
  let activeDeviceId = ''
  let activeRequest = 0
  let inFlight = false
  let committedDeviceId = ''
  let committedPayload = null

  function emit() {
    onChange?.({ deviceId: committedDeviceId, payload: committedPayload })
  }

  function reset() {
    activeSession += 1
    activeDeviceId = ''
    activeRequest += 1
    inFlight = false
    committedDeviceId = ''
    committedPayload = null
    emit()
  }

  function open(deviceId) {
    const normalizedId = String(deviceId || '').trim()
    activeSession += 1
    activeDeviceId = normalizedId
    activeRequest += 1
    inFlight = false
    committedDeviceId = normalizedId
    committedPayload = null
    emit()
    return activeSession
  }

  async function load(deviceId, { force = false, isActive } = {}) {
    const normalizedId = String(deviceId || '').trim()
    if (!normalizedId || normalizedId !== activeDeviceId) return false
    if (!force && inFlight) return false

    const session = activeSession
    const requestId = ++activeRequest
    inFlight = true

    const stillValid = () => (
      session === activeSession
      && requestId === activeRequest
      && normalizedId === activeDeviceId
      && (typeof isActive !== 'function' || Boolean(isActive()))
    )

    try {
      const result = await fetchDetailView(normalizedId)
      if (!stillValid()) return false
      if (result === null || typeof result !== 'object') return false
      if (Object.prototype.hasOwnProperty.call(result, 'code') && result.code !== 200 && result.code !== 0) {
        return false
      }
      const payload = Object.prototype.hasOwnProperty.call(result, 'data') ? result.data : result
      if (payload !== null && payload !== undefined && typeof payload !== 'object') return false
      committedDeviceId = normalizedId
      committedPayload = payload ?? {}
      emit()
      return true
    } catch {
      return false
    } finally {
      if (session === activeSession && requestId === activeRequest) {
        inFlight = false
      }
    }
  }

  function getState() {
    return { deviceId: committedDeviceId, payload: committedPayload }
  }

  return { open, load, reset, getState }
}
