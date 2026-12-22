import { DETAIL_BASE_FIELDS } from '../../utils/deviceDetailView.mjs'

export const DEFAULT_EDITOR_VIEW_KEYS = ['detail', 'telemetry', 'shadow']

export const ALL_EDITOR_VIEW_KEYS = ['detail', 'telemetry', 'shadow', 'control', 'alarms', 'av']

export const FALLBACK_DETAIL_BASE_FIELDS = DETAIL_BASE_FIELDS

export const DETAIL_FULL_SPAN_BASE_KEYS = new Set(['lastHeartbeatTime', 'capabilities', 'location'])

function cloneJson(value) {
  return JSON.parse(JSON.stringify(value))
}

export function resolveBaseFieldDefs(baseFieldDefs) {
  if (Array.isArray(baseFieldDefs) && baseFieldDefs.length > 0) {
    const seen = new Set()
    const list = []
    for (const item of baseFieldDefs) {
      const key = String(item?.key || '').trim()
      if (!key || seen.has(key)) continue
      seen.add(key)
      list.push({ key, label: String(item?.label || key) })
    }
    if (list.length > 0) return list
  }
  return FALLBACK_DETAIL_BASE_FIELDS.map(item => ({ ...item }))
}

export function createEmptyTsl() {
  return { properties: [], events: [], services: [] }
}

export function cloneTslSnapshot(rawTsl) {
  if (!rawTsl || typeof rawTsl !== 'object' || Array.isArray(rawTsl)) {
    return createEmptyTsl()
  }
  return cloneJson(rawTsl)
}

export function normalizeDefaultViewKeys(rawKeys) {
  if (!Array.isArray(rawKeys)) {
    return [...DEFAULT_EDITOR_VIEW_KEYS]
  }
  const validSet = new Set(ALL_EDITOR_VIEW_KEYS)
  const seen = new Set()
  const result = []
  for (const item of rawKeys) {
    const key = String(item || '').trim()
    if (!key || !validSet.has(key) || seen.has(key)) continue
    seen.add(key)
    result.push(key)
  }
  return result
}

export function normalizeBaseFieldKeys(rawKeys, baseFieldDefs) {
  const defs = resolveBaseFieldDefs(baseFieldDefs)
  const selectedSet = new Set(
    Array.isArray(rawKeys)
      ? rawKeys.map(item => String(item || '').trim()).filter(Boolean)
      : []
  )
  return defs.filter(def => selectedSet.has(def.key)).map(def => def.key)
}

export function normalizeDetailConfig(rawDetail, properties = [], baseFieldDefs, options = {}) {
  if (!rawDetail || typeof rawDetail !== 'object' || Array.isArray(rawDetail)) {
    return undefined
  }
  const { orderPropertiesByTsl = false } = options
  const baseFields = normalizeBaseFieldKeys(rawDetail.baseFields, baseFieldDefs)
  const propList = Array.isArray(properties) ? properties : []
  const validPropIds = new Set(
    propList.map(prop => String(prop?.identifier || '').trim()).filter(Boolean)
  )
  const rawPropIds = Array.isArray(rawDetail.properties)
    ? rawDetail.properties.map(item => String(item || '').trim()).filter(Boolean)
    : []

  let normalizedProperties = []
  if (orderPropertiesByTsl) {
    const selectedSet = new Set(rawPropIds)
    const seen = new Set()
    for (const prop of propList) {
      const id = String(prop?.identifier || '').trim()
      if (!id || seen.has(id) || !selectedSet.has(id)) continue
      seen.add(id)
      normalizedProperties.push(id)
    }
  } else {
    const seen = new Set()
    for (const id of rawPropIds) {
      if (!validPropIds.has(id) || seen.has(id)) continue
      seen.add(id)
      normalizedProperties.push(id)
    }
  }

  return {
    baseFields,
    properties: normalizedProperties
  }
}

export function normalizeViewConfig(rawViewConfig, properties = [], baseFieldDefs) {
  if (!rawViewConfig || typeof rawViewConfig !== 'object' || Array.isArray(rawViewConfig)) {
    return undefined
  }
  const defaultViewKeys = normalizeDefaultViewKeys(rawViewConfig.defaultViewKeys)
  const detail = normalizeDetailConfig(rawViewConfig.detail, properties, baseFieldDefs)
  return detail ? { defaultViewKeys, detail } : { defaultViewKeys }
}

export function normalizeTslDocument(rawTsl, baseFieldDefs) {
  const base = rawTsl && typeof rawTsl === 'object' && !Array.isArray(rawTsl)
    ? cloneJson(rawTsl)
    : {}
  const properties = Array.isArray(base.properties) ? base.properties : []
  const events = Array.isArray(base.events) ? base.events : []
  const services = Array.isArray(base.services) ? base.services : []
  const viewConfig = normalizeViewConfig(base.viewConfig, properties, baseFieldDefs)
  const next = {
    ...base,
    properties,
    events,
    services
  }
  if (viewConfig) {
    next.viewConfig = viewConfig
  } else {
    delete next.viewConfig
  }
  return next
}

export function getEditorDefaultViewKeys(viewConfig) {
  return normalizeDefaultViewKeys(viewConfig?.defaultViewKeys)
}

export function resolveEffectiveDetailSelection(tsl, baseFieldDefs) {
  const defs = resolveBaseFieldDefs(baseFieldDefs)
  const detail = normalizeDetailConfig(tsl?.viewConfig?.detail, tsl?.properties || [], defs)
  if (!detail) {
    return {
      configured: false,
      baseFields: defs.map(def => def.key),
      properties: []
    }
  }
  return {
    configured: true,
    baseFields: detail.baseFields,
    properties: detail.properties
  }
}

export function applyDetailViewConfig(tsl, selection, baseFieldDefs) {
  const next = normalizeTslDocument(tsl, baseFieldDefs)
  const defaultViewKeys = getEditorDefaultViewKeys(next.viewConfig)
  const detail = normalizeDetailConfig(
    {
      baseFields: Array.isArray(selection?.baseFields) ? selection.baseFields : [],
      properties: Array.isArray(selection?.properties) ? selection.properties : []
    },
    next.properties,
    baseFieldDefs,
    { orderPropertiesByTsl: true }
  )
  next.viewConfig = {
    defaultViewKeys,
    detail: detail || { baseFields: [], properties: [] }
  }
  return next
}

export function setEditorDefaultViewKeys(tsl, nextKeys, baseFieldDefs) {
  const next = normalizeTslDocument(tsl, baseFieldDefs)
  const defaultViewKeys = normalizeDefaultViewKeys(nextKeys)
  next.viewConfig = next.viewConfig?.detail
    ? { defaultViewKeys, detail: next.viewConfig.detail }
    : { defaultViewKeys }
  return next
}

export function toggleEditorDefaultViewKey(tsl, key, baseFieldDefs) {
  const normalizedKey = String(key || '').trim()
  const current = getEditorDefaultViewKeys(tsl?.viewConfig)
  const exists = current.includes(normalizedKey)
  const nextKeys = exists
    ? current.filter(item => item !== normalizedKey)
    : [...current, normalizedKey]
  const nextTsl = setEditorDefaultViewKeys(tsl, nextKeys, baseFieldDefs)
  return {
    tsl: nextTsl,
    defaultViewKeys: nextTsl.viewConfig.defaultViewKeys,
    added: !exists
  }
}

export function reconcileViewConfigOnPropertyRename(tsl, oldIdentifier, newIdentifier, baseFieldDefs) {
  const oldId = String(oldIdentifier || '').trim()
  const newId = String(newIdentifier || '').trim()
  if (!tsl?.viewConfig?.detail || !oldId || !newId || oldId === newId) {
    return normalizeTslDocument(tsl, baseFieldDefs)
  }
  const cloned = cloneTslSnapshot(tsl)
  const rawProps = Array.isArray(cloned.viewConfig?.detail?.properties)
    ? cloned.viewConfig.detail.properties
    : []
  const replaced = []
  const seen = new Set()
  for (const id of rawProps) {
    const candidate = String(id || '').trim() === oldId ? newId : String(id || '').trim()
    if (!candidate || seen.has(candidate)) continue
    seen.add(candidate)
    replaced.push(candidate)
  }
  cloned.viewConfig = {
    ...cloned.viewConfig,
    detail: {
      baseFields: Array.isArray(cloned.viewConfig?.detail?.baseFields)
        ? cloned.viewConfig.detail.baseFields
        : [],
      properties: replaced
    }
  }
  return normalizeTslDocument(cloned, baseFieldDefs)
}

export function reconcileViewConfigOnPropertyDelete(tsl, removedIdentifiers, baseFieldDefs) {
  if (!tsl?.viewConfig?.detail) {
    return normalizeTslDocument(tsl, baseFieldDefs)
  }
  const removeSet = new Set(
    (Array.isArray(removedIdentifiers) ? removedIdentifiers : [removedIdentifiers])
      .map(id => String(id || '').trim())
      .filter(Boolean)
  )
  const cloned = cloneTslSnapshot(tsl)
  const currentProps = Array.isArray(cloned.viewConfig?.detail?.properties)
    ? cloned.viewConfig.detail.properties
    : []
  cloned.viewConfig = {
    ...cloned.viewConfig,
    detail: {
      baseFields: Array.isArray(cloned.viewConfig?.detail?.baseFields)
        ? cloned.viewConfig.detail.baseFields
        : [],
      properties: currentProps.filter(id => !removeSet.has(String(id || '').trim()))
    }
  }
  return normalizeTslDocument(cloned, baseFieldDefs)
}

export function mergeAiGeneratedTsl(generatedTsl, previousViewConfig, baseFieldDefs) {
  const merged = cloneTslSnapshot(generatedTsl)
  if (previousViewConfig && typeof previousViewConfig === 'object' && !Array.isArray(previousViewConfig)) {
    merged.viewConfig = cloneJson(previousViewConfig)
  }
  return normalizeTslDocument(merged, baseFieldDefs)
}

export function buildDetailPreviewModel({
  selectedBaseFields = [],
  selectedProperties = [],
  baseFieldDefs,
  properties = [],
  sampleDevice = null,
  product = null
} = {}) {
  const defs = resolveBaseFieldDefs(baseFieldDefs)
  const selectedBaseSet = new Set(normalizeBaseFieldKeys(selectedBaseFields, defs))

  const baseItems = defs
    .filter(def => selectedBaseSet.has(def.key))
    .map(def => {
      const span = DETAIL_FULL_SPAN_BASE_KEYS.has(def.key) ? 2 : 1
      let value = ''
      let translateValue = false
      if (def.key === 'deviceName') {
        value = String(sampleDevice?.deviceName || '').trim()
      } else if (def.key === 'deviceId') {
        value = String(sampleDevice?.deviceId || '').trim()
      } else if (def.key === 'deviceModel') {
        value = String(sampleDevice?.deviceModel || product?.name || '').trim()
      } else if (def.key === 'online') {
        if (typeof sampleDevice?.online === 'boolean') {
          value = sampleDevice.online ? '在线' : '离线'
          translateValue = true
        } else if (sampleDevice?.onlineStatus === 'ONLINE' || sampleDevice?.onlineStatus === 'OFFLINE') {
          value = sampleDevice.onlineStatus === 'ONLINE' ? '在线' : '离线'
          translateValue = true
        }
      } else if (def.key === 'ipAddr') {
        value = String(sampleDevice?.ipAddr || '').trim()
      } else if (def.key === 'firmwareVersion') {
        value = String(sampleDevice?.firmwareVersion || '').trim()
      } else if (def.key === 'lastHeartbeatTime') {
        value = String(sampleDevice?.lastHeartbeatTime || sampleDevice?.lastHeartbeatAt || '').trim()
      } else if (def.key === 'location') {
        const addr = String(sampleDevice?.address || '').trim()
        const lon = sampleDevice?.longitude
        const lat = sampleDevice?.latitude
        if (addr) value = addr
        else if (lon != null && lat != null && lon !== '' && lat !== '') value = `${lon}, ${lat}`
      }
      return {
        key: def.key,
        label: def.label,
        span,
        value,
        translateValue,
        isPlaceholder: !value
      }
    })

  const propList = Array.isArray(properties) ? properties : []
  const selectedPropSet = new Set(
    Array.isArray(selectedProperties)
      ? selectedProperties.map(id => String(id || '').trim()).filter(Boolean)
      : []
  )
  const seenProps = new Set()
  const propertyItems = []
  for (const prop of propList) {
    const identifier = String(prop?.identifier || '').trim()
    if (!identifier || seenProps.has(identifier) || !selectedPropSet.has(identifier)) continue
    seenProps.add(identifier)
    propertyItems.push({
      identifier,
      label: String(prop?.name || identifier).trim() || identifier,
      unit: String(prop?.specs?.unit || '').trim(),
      dataType: String(prop?.dataType || '').trim(),
      isPlaceholder: true
    })
  }

  return {
    baseItems,
    propertyItems,
    fixedManagementRow: true,
    hasNoConfigurableFields: baseItems.length === 0 && propertyItems.length === 0
  }
}

export function resolveModelStatus(currentModel, product) {
  const rawState = String(currentModel?.state || '').trim().toUpperCase()
  const publishedVersion = Number(product?.publishedVersion || 0)
  const modelVersion = Number(currentModel?.version ?? currentModel?.modelVersion ?? publishedVersion ?? 0)

  if (rawState === 'PUBLISHED') {
    return {
      state: 'PUBLISHED',
      version: modelVersion > 0 ? modelVersion : publishedVersion,
      publishedVersion,
      tone: 'is-green'
    }
  }
  if (rawState === 'DRAFT') {
    return {
      state: 'DRAFT',
      version: modelVersion,
      publishedVersion,
      tone: publishedVersion > 0 ? 'is-amber' : 'is-gray'
    }
  }
  if (rawState) {
    return {
      state: rawState,
      version: modelVersion,
      publishedVersion,
      tone: 'is-gray'
    }
  }
  if (publishedVersion > 0) {
    return {
      state: 'PUBLISHED',
      version: publishedVersion,
      publishedVersion,
      tone: 'is-green'
    }
  }
  return {
    state: 'DRAFT',
    version: modelVersion,
    publishedVersion: 0,
    tone: 'is-gray'
  }
}

export function buildEditorSchemaViews({
  traitCodes = [],
  protocolType = '',
  tsl = null,
  baseFieldDefs
} = {}) {
  const defs = resolveBaseFieldDefs(baseFieldDefs)
  const effectiveDetail = resolveEffectiveDetailSelection(tsl, defs)
  const normalizedProto = String(protocolType || '').trim().toUpperCase()
  const isVlstream = normalizedProto === 'VLS_MQTT_V3' || normalizedProto === 'VLS_MQTT_V2'
  const traits = Array.isArray(traitCodes) ? traitCodes : []

  const list = [
    {
      key: 'detail',
      title: '设备详情总览',
      sub: '实时属性与基本信息',
      primaryActionCommand: 'configureDetail',
      primaryActionLabel: '配置显示字段',
      matchedPagePath: isVlstream ? '/vlstream/device' : '',
      matchedPageLabel: isVlstream ? '前往 VLStream 设备页' : '',
      detailSummary: {
        configured: effectiveDetail.configured,
        baseCount: effectiveDetail.baseFields.length,
        totalBaseCount: defs.length,
        propCount: effectiveDetail.properties.length
      }
    },
    {
      key: 'telemetry',
      title: '实时遥测曲线',
      sub: '时序采样趋势图',
      primaryActionCommand: 'openView',
      primaryActionLabel: '选择设备查看历史趋势'
    },
    {
      key: 'shadow',
      title: '影子状态监控',
      sub: '上报与期望值对比',
      primaryActionCommand: 'openView',
      primaryActionLabel: '查看状态表预览',
      target: { tab: 'shadow' }
    },
    {
      key: 'control',
      title: '控制面板视图',
      sub: '服务指令与可写属性',
      primaryActionCommand: 'openView',
      primaryActionLabel: '打开控制面板预览',
      target: { tab: 'control' }
    },
    {
      key: 'alarms',
      title: '告警触发视图',
      sub: '阈值触发器与记录',
      primaryActionCommand: 'openView',
      primaryActionLabel: '前往告警触发配置',
      target: { tab: 'biz', channel: 'record', stage: 'to', subTab: 'triggers' }
    }
  ]

  if (traits.includes('video_stream') || traits.includes('ptz_control')) {
    list.push({
      key: 'av',
      title: '音视频与云台视图',
      sub: '实时视频与云台控制',
      primaryActionCommand: 'openView',
      primaryActionLabel: '前往音视频通道配置',
      target: { tab: 'biz', channel: 'av', stage: 'from' }
    })
  }

  return list
}

export function buildSchemaViewExportPayload({
  card,
  product = {},
  currentModel = null,
  tsl = null,
  baseFieldDefs
} = {}) {
  const normalizedTsl = normalizeTslDocument(tsl, baseFieldDefs)
  const editorDefaultViewKeys = getEditorDefaultViewKeys(normalizedTsl.viewConfig)
  const status = resolveModelStatus(currentModel, product)
  const payload = {
    viewKey: card?.key || '',
    viewTitle: card?.title || '',
    productKey: product?.productKey || '',
    productName: product?.name || '',
    publishedVersion: Number(product?.publishedVersion || 0),
    modelState: status.state,
    editorDefaultViewKeys,
    viewConfig: normalizedTsl.viewConfig || { defaultViewKeys: editorDefaultViewKeys },
    tsl: normalizedTsl
  }
  if (card?.key === 'detail') {
    const resolved = resolveEffectiveDetailSelection(normalizedTsl, baseFieldDefs)
    payload.detailView = {
      configured: resolved.configured,
      baseFields: resolved.baseFields,
      properties: resolved.properties,
      fixedManagementRow: true
    }
  }
  return payload
}
