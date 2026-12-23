const NUMERIC_DATA_TYPES = new Set([
  'INT', 'INT32', 'INT64', 'LONG', 'FLOAT', 'FLOAT32', 'DOUBLE', 'FLOAT64', 'NUMERIC'
])

/**
 * Pure helper for P1-21: analyze where a property or service identifier is referenced
 * before renaming or deleting it.
 */
export function analyzeIdentifierReferences({
  kind = 'property',
  identifier = '',
  triggers = [],
  schedules = [],
  routes = [],
  codecs = [],
  gateways = [],
  viewConfig = null
} = {}) {
  const id = String(identifier || '').trim()
  const refs = { triggers: [], schedules: [], routes: [], codecs: [], gateways: [], viewConfig: [] }
  if (!id) return { total: 0, refs }

  if (kind === 'service') {
    for (const t of triggers || []) {
      if (t?.linkageEnabled && t.linkageServiceIdentifier === id) refs.triggers.push(t)
    }
    for (const s of schedules || []) {
      if (s?.serviceIdentifier === id) refs.schedules.push(s)
    }
    for (const c of codecs || []) {
      if (String(c?.scriptContent || '').includes(id)) refs.codecs.push(c)
    }
  } else {
    for (const t of triggers || []) {
      if (t?.identifier === id) refs.triggers.push(t)
    }
    for (const r of routes || []) {
      if (!r?.configJson) continue
      try {
        const cfg = typeof r.configJson === 'string' ? JSON.parse(r.configJson) : r.configJson
        if (Array.isArray(cfg?.fieldMappings) && cfg.fieldMappings.some(m => m?.sourceField === id)) {
          refs.routes.push(r)
        }
      } catch { /* ignore malformed route json */ }
    }
    for (const c of codecs || []) {
      const mapping = String(c?.mappingJson || '')
      const script = String(c?.scriptContent || '')
      if (mapping.includes(`"${id}"`) || script.includes(id)) refs.codecs.push(c)
    }
    for (const g of gateways || []) {
      if (String(g?.registerMappingJson || '').includes(`"${id}"`)) refs.gateways.push(g)
    }
    if (Array.isArray(viewConfig?.detail?.properties) && viewConfig.detail.properties.includes(id)) {
      refs.viewConfig.push(id)
    }
  }

  const total = refs.triggers.length + refs.schedules.length + refs.routes.length
    + refs.codecs.length + refs.gateways.length + refs.viewConfig.length
  return { total, refs }
}

/**
 * Pure helper for P1-24: compute structured added / modified / removed diff between
 * the current TSL and an AI-generated candidate TSL before the user confirms draft write.
 */
export function computeTslDiff(currentTsl = {}, candidateTsl = {}) {
  const diffSection = (key) => {
    const curArr = Array.isArray(currentTsl?.[key]) ? currentTsl[key] : []
    const nextArr = Array.isArray(candidateTsl?.[key]) ? candidateTsl[key] : []
    const curMap = new Map(curArr.map(item => [item?.identifier, item]))
    const nextMap = new Map(nextArr.map(item => [item?.identifier, item]))
    const added = []
    const modified = []
    const removed = []
    for (const [id, item] of nextMap.entries()) {
      if (!id) continue
      if (!curMap.has(id)) {
        added.push(item)
      } else if (JSON.stringify(curMap.get(id)) !== JSON.stringify(item)) {
        modified.push({ before: curMap.get(id), after: item })
      }
    }
    for (const [id, item] of curMap.entries()) {
      if (id && !nextMap.has(id)) removed.push(item)
    }
    return { added, modified, removed }
  }
  const properties = diffSection('properties')
  const events = diffSection('events')
  const services = diffSection('services')
  const totalChanges = ['properties', 'events', 'services'].reduce((sum, k) => {
    const s = { properties, events, services }[k]
    return sum + s.added.length + s.modified.length + s.removed.length
  }, 0)
  return { properties, events, services, totalChanges }
}

/**
 * Pure helper for P1-36: generate dry-run field alias mapping from actual model properties
 * instead of hardcoding temperature / humidity.
 */
export function buildDefaultDryRunMapping(properties = []) {
  const list = Array.isArray(properties) ? properties : []
  const mapping = {}
  for (const prop of list) {
    const id = String(prop?.identifier || '').trim()
    if (id) mapping[id] = id
  }
  return mapping
}

/**
 * Pure helper for P1-48: determine valid trigger operators and input kind for a TSL dataType.
 */
export function resolveTriggerOperatorsForType(dataType = 'DOUBLE') {
  const dt = String(dataType || 'DOUBLE').trim().toUpperCase()
  if (NUMERIC_DATA_TYPES.has(dt)) {
    return {
      inputKind: 'number',
      operators: [
        { value: 'GT', label: '大于 (>)' },
        { value: 'GTE', label: '大于等于 (>=)' },
        { value: 'LT', label: '小于 (<)' },
        { value: 'LTE', label: '小于等于 (<=)' },
        { value: 'EQ', label: '等于 (=)' },
        { value: 'NEQ', label: '不等于 (!=)' },
        { value: 'OUT_OF_RANGE', label: '超出范围 (>上限 或 <下限)' }
      ]
    }
  }
  if (dt === 'BOOL' || dt === 'BOOLEAN') {
    return {
      inputKind: 'bool',
      operators: [
        { value: 'EQ', label: '等于 (=)' },
        { value: 'NEQ', label: '不等于 (!=)' }
      ]
    }
  }
  if (dt === 'ENUM') {
    return {
      inputKind: 'enum',
      operators: [
        { value: 'EQ', label: '等于 (=)' },
        { value: 'NEQ', label: '不等于 (!=)' }
      ]
    }
  }
  return {
    inputKind: 'text',
    operators: [
      { value: 'EQ', label: '等于 (=)' },
      { value: 'NEQ', label: '不等于 (!=)' },
      { value: 'CONTAINS', label: '包含文本' },
      { value: 'NOT_CONTAINS', label: '不包含文本' }
    ]
  }
}
