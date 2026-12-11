/**
 * Pure sub-device lookup index and concurrency-deduplicated cache builder.
 * Intentionally free of Vite aliases, Vue, and DOM globals so Node unit tests
 * can import and verify it directly.
 */

export function parseExternalRef(raw) {
  if (!raw) return {}
  if (typeof raw === 'object' && !Array.isArray(raw)) return raw
  if (typeof raw !== 'string') return {}
  try {
    const parsed = JSON.parse(raw)
    return parsed && typeof parsed === 'object' && !Array.isArray(parsed) ? parsed : {}
  } catch {
    return {}
  }
}

function registerAlias(aliasToParentId, key, parentDeviceId) {
  const cleanKey = String(key || '').trim()
  if (!cleanKey || aliasToParentId.has(cleanKey)) return
  aliasToParentId.set(cleanKey, parentDeviceId)
}

export function buildSubDeviceIndex(graph) {
  const nodes = Array.isArray(graph?.nodes) ? graph.nodes : []
  const nodesById = new Map()
  const childrenByParentId = new Map()
  const aliasToParentId = new Map()

  for (const node of nodes) {
    const deviceId = String(node?.deviceId || '').trim()
    if (!deviceId) continue
    nodesById.set(deviceId, node)
    registerAlias(aliasToParentId, deviceId, deviceId)

    const extRef = parseExternalRef(node.externalAdapterRef || node.externalAdapterRefJson)
    const extProto = String(extRef.wvpProtocol || '').trim()
    const extRowId = extRef.wvpRowId != null ? String(extRef.wvpRowId).trim() : ''
    const extDevId = String(extRef.deviceId || '').trim()

    if (extDevId) {
      registerAlias(aliasToParentId, extDevId, deviceId)
    }
    if (extProto && extRowId) {
      registerAlias(aliasToParentId, `${extProto.toUpperCase()}:${extRowId}`, deviceId)
      registerAlias(aliasToParentId, `${extProto.toLowerCase()}-${extRowId}`, deviceId)
    }
  }

  for (const node of nodes) {
    const deviceId = String(node?.deviceId || '').trim()
    const parentId = String(node?.parentDeviceId || node?.parentGatewayDeviceId || '').trim()
    if (!deviceId || !parentId || parentId === deviceId) continue
    let bucket = childrenByParentId.get(parentId)
    if (!bucket) {
      bucket = []
      childrenByParentId.set(parentId, bucket)
    }
    bucket.push(node)
  }

  return { nodesById, childrenByParentId, aliasToParentId }
}

export function findSubDevicesForRow(index, { deviceId = '', protocol = '', rowId = '' } = {}) {
  if (!index || !(index.aliasToParentId instanceof Map) || !(index.childrenByParentId instanceof Map)) {
    return { parentIotDeviceId: '', subDevices: [] }
  }

  const cleanDevId = String(deviceId || '').trim()
  const cleanProto = String(protocol || '').trim()
  const cleanRowId = rowId !== null && rowId !== undefined ? String(rowId).trim() : ''

  const candidates = []
  if (cleanDevId) candidates.push(cleanDevId)
  if (cleanProto && cleanRowId) {
    candidates.push(`${cleanProto.toUpperCase()}:${cleanRowId}`)
    candidates.push(`${cleanProto.toLowerCase()}-${cleanRowId}`)
  }

  let parentIotDeviceId = ''
  for (const key of candidates) {
    const matched = index.aliasToParentId.get(key)
    if (matched) {
      parentIotDeviceId = matched
      break
    }
  }

  if (!parentIotDeviceId) {
    return { parentIotDeviceId: '', subDevices: [] }
  }

  const subDevices = index.childrenByParentId.get(parentIotDeviceId) || []
  return {
    parentIotDeviceId,
    subDevices: subDevices.slice()
  }
}

export function createSubDeviceIndexCache({
  fetcher,
  getScopeKey = () => '',
  ttlMs = 15000,
  now = () => Date.now()
} = {}) {
  const state = {
    scopeKey: '',
    expiresAt: 0,
    index: null,
    inFlight: null
  }

  function reset() {
    state.scopeKey = ''
    state.expiresAt = 0
    state.index = null
    state.inFlight = null
  }

  async function fetch({ force = false } = {}) {
    const requestScope = String(getScopeKey() || '')
    if (!force && state.index && state.scopeKey === requestScope && now() < state.expiresAt) {
      return state.index
    }
    if (!force && state.inFlight && state.scopeKey === requestScope) {
      return state.inFlight
    }

    if (state.scopeKey !== requestScope) {
      state.index = null
      state.expiresAt = 0
      state.inFlight = null
    }
    state.scopeKey = requestScope

    const pending = (async () => {
      try {
        const graph = await fetcher()
        const nextIndex = buildSubDeviceIndex(graph)
        if (String(getScopeKey() || '') === requestScope) {
          state.index = nextIndex
          state.expiresAt = now() + ttlMs
        }
        return nextIndex
      } catch {
        return buildSubDeviceIndex({ nodes: [] })
      } finally {
        if (state.inFlight === pending) {
          state.inFlight = null
        }
      }
    })()

    state.inFlight = pending
    return pending
  }

  return {
    fetch,
    invalidate: reset
  }
}
