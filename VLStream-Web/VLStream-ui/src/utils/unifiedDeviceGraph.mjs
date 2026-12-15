// Pure graph merge, filtering, chain highlighting, and 4-layer DAG layout helpers
// shared by VideoSquareTopology and unit tests (Phase B).

const HUB_CATALOG = {
  GB28181: { id: 'hub:GB28181', label: 'GB28181 国标信令域', protocol: 'GB28181', tone: 'video' },
  RTSP: { id: 'hub:RTSP', label: 'RTSP 流媒体接入', protocol: 'RTSP', tone: 'video' },
  ONVIF: { id: 'hub:ONVIF', label: 'ONVIF 局域发现网', protocol: 'ONVIF', tone: 'video' },
  ISUP: { id: 'hub:ISUP', label: 'ISUP / EHome 网关', protocol: 'ISUP', tone: 'video' },
  VLSTREAM: { id: 'hub:VLSTREAM', label: 'VLStream MQTT v3.0 总线', protocol: 'VLS_MQTT_V3', tone: 'iot' },
  INDUSTRIAL: { id: 'hub:INDUSTRIAL', label: 'TCP / Modbus / SNMP / CoAP 工业网关', protocol: 'TCP_RAW', tone: 'gateway' },
  HTTP: { id: 'hub:HTTP', label: 'HTTP / Webhook 生态接入', protocol: 'HTTP_JSON', tone: 'iot' },
  CUSTOM: { id: 'hub:CUSTOM', label: '自定义协议接入域', protocol: 'CUSTOM', tone: 'video' }
}

function parseJsonSafe(raw) {
  if (!raw) return null
  if (typeof raw === 'object') return raw
  try {
    return JSON.parse(String(raw))
  } catch {
    return null
  }
}

export function normalizeOnline(rawStatus, legacyBool) {
  if (typeof legacyBool === 'boolean') return legacyBool ? 'ONLINE' : 'OFFLINE'
  const val = String(rawStatus || '').trim().toUpperCase()
  if (val === 'ONLINE' || val === 'ON' || val === '1' || val === 'TRUE') return 'ONLINE'
  if (val === 'OFFLINE' || val === 'OFF' || val === '0' || val === 'FALSE') return 'OFFLINE'
  return 'UNKNOWN'
}

export function resolveProtocolBucket(protocolType, isVideoDevice) {
  const p = String(protocolType || '').trim().toUpperCase()
  if (p.includes('GB') || p.includes('28181') || p === 'WVP') return 'GB28181'
  if (p.includes('RTSP')) return 'RTSP'
  if (p.includes('ONVIF')) return 'ONVIF'
  if (p.includes('ISUP') || p.includes('EHOME')) return 'ISUP'
  if (p.includes('MODBUS') || p.includes('TCP') || p.includes('COAP') || p === 'SNMP' || p === 'SERIAL') return 'INDUSTRIAL'
  if (p.includes('HTTP')) return 'HTTP'
  if (p.includes('CUSTOM')) return 'CUSTOM'
  if (p.includes('MQTT') || p.includes('VLS')) return 'VLSTREAM'
  return isVideoDevice ? 'CUSTOM' : 'VLSTREAM'
}

function resolveCategoryLabel(category, isVideoDevice, nodeType) {
  const c = String(category || '').trim().toUpperCase()
  if (c && c !== 'OTHER') return c
  if (isVideoDevice) return 'VIDEO'
  if (String(nodeType || '').toUpperCase() === 'GATEWAY') return 'GATEWAY'
  if (String(nodeType || '').toUpperCase() === 'SUB_DEVICE') return 'OTHER'
  return 'OTHER'
}

function buildVideoMatchKeys(video) {
  const keys = []
  const candidates = [
    video?.deviceId,
    video?.rawDeviceId,
    video?.gbId,
    video?.streamId,
    video?.id != null ? String(video.id) : '',
    video?.protocol && video?.id != null ? `${String(video.protocol).toLowerCase()}-${video.id}` : ''
  ]
  for (const c of candidates) {
    const k = String(c || '').trim()
    if (k && !keys.includes(k)) keys.push(k)
  }
  return keys
}

export function normalizeUnifiedDevices({ videoDevices = [], iotGraph = null } = {}) {
  const rawIotNodes = Array.isArray(iotGraph?.nodes) ? iotGraph.nodes : []
  const byDeviceId = new Map()
  const videoKeyToIotId = new Map()

  for (const item of rawIotNodes) {
    if (!item || !item.deviceId) continue
    const extRef = parseJsonSafe(item.externalAdapterRef || item.externalAdapterRefJson)
    const isVideo = Boolean(item.isVideoDevice || extRef?.wvpProtocol || String(item.category || '').toUpperCase() === 'VIDEO')
    const onlineStatus = normalizeOnline(item.onlineStatus)
    const nodeType = String(item.nodeType || 'DIRECT').toUpperCase()
    const category = resolveCategoryLabel(item.category, isVideo, nodeType)
    const normalized = {
      id: String(item.deviceId),
      deviceId: String(item.deviceId),
      deviceName: item.deviceName || String(item.deviceId),
      productId: item.productId || '',
      productKey: item.productKey || '',
      productName: item.productName || '',
      protocolType: item.protocolType || extRef?.wvpProtocol || 'VLS_MQTT_V3',
      protocolBucket: resolveProtocolBucket(item.protocolType || extRef?.wvpProtocol, isVideo),
      nodeType,
      parentDeviceId: item.parentDeviceId || item.parentGatewayDeviceId || null,
      onlineStatus,
      isVideoDevice: isVideo,
      category,
      depth: Number(item.depth) || (item.parentDeviceId ? 2 : 1),
      shadowReported: parseJsonSafe(item.shadowReported) || {},
      address: item.address || '',
      longitude: item.longitude ?? null,
      latitude: item.latitude ?? null,
      subDeviceCount: Number(item.subDeviceCount) || 0,
      externalAdapterRef: extRef,
      videoDevice: null
    }
    byDeviceId.set(normalized.deviceId, normalized)
    if (extRef?.wvpRowId != null && String(extRef.wvpRowId).trim()) {
      videoKeyToIotId.set(String(extRef.wvpRowId).trim(), normalized.deviceId)
      if (extRef.wvpProtocol) {
        videoKeyToIotId.set(`${String(extRef.wvpProtocol).toLowerCase()}-${String(extRef.wvpRowId).trim()}`, normalized.deviceId)
      }
    }
    videoKeyToIotId.set(normalized.deviceId, normalized.deviceId)
  }

  for (const v of Array.isArray(videoDevices) ? videoDevices : []) {
    if (!v) continue
    const matchKeys = buildVideoMatchKeys(v)
    let matchedNode = null
    for (const key of matchKeys) {
      const iotId = videoKeyToIotId.get(key)
      if (iotId && byDeviceId.has(iotId)) {
        matchedNode = byDeviceId.get(iotId)
        break
      }
      if (byDeviceId.has(key)) {
        matchedNode = byDeviceId.get(key)
        break
      }
    }

    const vOnline = normalizeOnline(v.status, typeof v.online === 'boolean' ? v.online : undefined)
    const vProto = v.protocolType || v.protocol || v.sourceType || 'CUSTOM'
    if (matchedNode) {
      matchedNode.isVideoDevice = true
      matchedNode.category = 'VIDEO'
      matchedNode.videoDevice = v
      matchedNode.deviceName = matchedNode.deviceName || v.deviceName || v.name || matchedNode.deviceId
      if (matchedNode.onlineStatus === 'UNKNOWN' && vOnline !== 'UNKNOWN') {
        matchedNode.onlineStatus = vOnline
      }
      if (!matchedNode.address && v.address) matchedNode.address = v.address
      if (matchedNode.longitude == null && v.longitude != null) matchedNode.longitude = v.longitude
      if (matchedNode.latitude == null && v.latitude != null) matchedNode.latitude = v.latitude
    } else {
      const fallbackId = String(v.deviceId || v.id || `cam-${byDeviceId.size + 1}`)
      byDeviceId.set(fallbackId, {
        id: fallbackId,
        deviceId: fallbackId,
        deviceName: v.deviceName || v.name || fallbackId,
        productId: v.productId || '',
        productKey: v.productKey || 'VIDEO-CHANNEL',
        productName: v.productName || `${vProto} 视频通道`,
        protocolType: vProto,
        protocolBucket: resolveProtocolBucket(vProto, true),
        nodeType: 'DIRECT',
        parentDeviceId: null,
        onlineStatus: vOnline,
        isVideoDevice: true,
        category: 'VIDEO',
        depth: 1,
        shadowReported: {},
        address: v.address || '',
        longitude: v.longitude ?? null,
        latitude: v.latitude ?? null,
        subDeviceCount: 0,
        externalAdapterRef: null,
        videoDevice: v
      })
    }
  }

  const nodes = Array.from(byDeviceId.values())
  const nodeMap = new Map(nodes.map(n => [n.deviceId, n]))
  const childrenCountMap = new Map()
  const edges = []

  for (const n of nodes) {
    if (n.parentDeviceId && nodeMap.has(n.parentDeviceId)) {
      const parent = nodeMap.get(n.parentDeviceId)
      childrenCountMap.set(parent.deviceId, (childrenCountMap.get(parent.deviceId) || 0) + 1)
      edges.push({
        id: `${parent.deviceId}->${n.deviceId}`,
        from: parent.deviceId,
        to: n.deviceId,
        relation: 'PARENT_CHILD',
        online: parent.onlineStatus === 'ONLINE' && n.onlineStatus === 'ONLINE'
      })
    }
  }

  // Recompute depth safely from parent pointers up to 3
  function resolveDepth(n, seen = new Set()) {
    if (!n.parentDeviceId || !nodeMap.has(n.parentDeviceId) || seen.has(n.deviceId)) return 1
    seen.add(n.deviceId)
    return Math.min(3, resolveDepth(nodeMap.get(n.parentDeviceId), seen) + 1)
  }

  let online = 0
  let offline = 0
  let videoCount = 0
  let iotMainCount = 0
  let subDeviceCount = 0

  for (const n of nodes) {
    n.depth = resolveDepth(n)
    n.subDeviceCount = Math.max(n.subDeviceCount || 0, childrenCountMap.get(n.deviceId) || 0)
    if (n.onlineStatus === 'ONLINE') online++
    else if (n.onlineStatus === 'OFFLINE') offline++
    if (n.isVideoDevice) videoCount++
    if (n.parentDeviceId && nodeMap.has(n.parentDeviceId)) subDeviceCount++
    else if (!n.isVideoDevice) iotMainCount++
  }

  return {
    summary: {
      total: nodes.length,
      online,
      offline,
      videoCount,
      iotMainCount,
      subDeviceCount
    },
    nodes,
    edges
  }
}

export function filterAndHighlightUnifiedGraph(graph, {
  category = 'ALL',
  onlineStatus = 'ALL',
  keyword = '',
  collapsedIds = []
} = {}) {
  const allNodes = Array.isArray(graph?.nodes) ? graph.nodes : []
  const nodeMap = new Map(allNodes.map(n => [n.deviceId, n]))
  const childrenMap = new Map()
  for (const n of allNodes) {
    if (n.parentDeviceId && nodeMap.has(n.parentDeviceId)) {
      if (!childrenMap.has(n.parentDeviceId)) childrenMap.set(n.parentDeviceId, [])
      childrenMap.get(n.parentDeviceId).push(n.deviceId)
    }
  }

  const collapsedSet = new Set(collapsedIds || [])
  const hiddenByCollapse = new Set()
  function markSubtreeHidden(parentId) {
    for (const childId of childrenMap.get(parentId) || []) {
      if (!hiddenByCollapse.has(childId)) {
        hiddenByCollapse.add(childId)
        markSubtreeHidden(childId)
      }
    }
  }
  for (const cid of collapsedSet) {
    markSubtreeHidden(cid)
  }

  const cat = String(category || 'ALL').toUpperCase()
  const online = String(onlineStatus || 'ALL').toUpperCase()
  const kw = String(keyword || '').trim().toLowerCase()

  function matchesBaseFilter(n) {
    if (online !== 'ALL' && n.onlineStatus !== online) return false
    if (cat === 'VIDEO') return Boolean(n.isVideoDevice)
    if (cat === 'IOT_MAIN') return !n.isVideoDevice && !n.parentDeviceId
    if (cat === 'SUB_DEVICE') return Boolean(n.parentDeviceId) || n.nodeType === 'SUB_DEVICE'
    if (cat !== 'ALL') return String(n.category || '').toUpperCase() === cat
    return true
  }

  const keptIds = new Set()
  const directFilterMatches = new Set()
  for (const n of allNodes) {
    if (matchesBaseFilter(n)) {
      directFilterMatches.add(n.deviceId)
      // Include ancestors so filtered sub-devices remain anchored to their main device
      let cur = n
      const guard = new Set()
      while (cur && !guard.has(cur.deviceId)) {
        guard.add(cur.deviceId)
        if (!hiddenByCollapse.has(cur.deviceId)) {
          keptIds.add(cur.deviceId)
        }
        cur = cur.parentDeviceId ? nodeMap.get(cur.parentDeviceId) : null
      }
    }
  }

  const visibleNodes = allNodes.filter(n => keptIds.has(n.deviceId))
  const visibleEdges = (graph?.edges || []).filter(e => keptIds.has(e.from) && keptIds.has(e.to))

  const matchedIds = new Set()
  const highlightedIds = new Set()
  if (kw) {
    for (const n of visibleNodes) {
      const hay = `${n.deviceName} ${n.deviceId} ${n.productKey} ${n.productName} ${n.protocolType} ${n.address}`.toLowerCase()
      if (hay.includes(kw)) {
        matchedIds.add(n.deviceId)
        highlightedIds.add(n.deviceId)
        // Highlight upstream ancestors
        let up = n.parentDeviceId ? nodeMap.get(n.parentDeviceId) : null
        const guard = new Set()
        while (up && keptIds.has(up.deviceId) && !guard.has(up.deviceId)) {
          guard.add(up.deviceId)
          highlightedIds.add(up.deviceId)
          up = up.parentDeviceId ? nodeMap.get(up.parentDeviceId) : null
        }
        // Highlight downstream descendants
        const q = [...(childrenMap.get(n.deviceId) || [])]
        const visitedDown = new Set([n.deviceId])
        while (q.length) {
          const cid = q.shift()
          if (visitedDown.has(cid) || !keptIds.has(cid)) continue
          visitedDown.add(cid)
          highlightedIds.add(cid)
          for (const gc of childrenMap.get(cid) || []) q.push(gc)
        }
      }
    }
  }

  return {
    nodes: visibleNodes,
    edges: visibleEdges,
    directFilterMatches,
    matchedIds,
    highlightedIds,
    collapsedSet
  }
}

function cubicPath(x1, y1, x2, y2) {
  const dx = Math.max(36, (x2 - x1) * 0.48)
  return `M ${x1} ${y1} C ${x1 + dx} ${y1}, ${x2 - dx} ${y2}, ${x2} ${y2}`
}

export function layoutUnifiedTopology(filteredGraph, {
  nodeWidth = 228,
  nodeHeight = 68,
  hubWidth = 204,
  hubHeight = 62,
  coreWidth = 196,
  coreHeight = 76,
  colGap = 92,
  rowGap = 22
} = {}) {
  const nodes = Array.isArray(filteredGraph?.nodes) ? filteredGraph.nodes : []
  const nodeMap = new Map(nodes.map(n => [n.deviceId, n]))
  const highlightedIds = filteredGraph?.highlightedIds || new Set()
  const matchedIds = filteredGraph?.matchedIds || new Set()
  const collapsedSet = filteredGraph?.collapsedSet || new Set()

  const childrenMap = new Map()
  const roots = []
  for (const n of nodes) {
    if (n.parentDeviceId && nodeMap.has(n.parentDeviceId)) {
      if (!childrenMap.has(n.parentDeviceId)) childrenMap.set(n.parentDeviceId, [])
      childrenMap.get(n.parentDeviceId).push(n)
    } else {
      roots.push(n)
    }
  }

  // Group roots by protocol hub
  const hubGroups = new Map()
  for (const root of roots) {
    const bucket = root.protocolBucket || resolveProtocolBucket(root.protocolType, root.isVideoDevice)
    if (!hubGroups.has(bucket)) hubGroups.set(bucket, [])
    hubGroups.get(bucket).push(root)
  }

  const colX = {
    core: 36,
    hub: 36 + coreWidth + colGap,
    main: 36 + coreWidth + colGap + hubWidth + colGap,
    sub1: 36 + coreWidth + colGap + hubWidth + colGap + nodeWidth + colGap,
    sub2: 36 + coreWidth + colGap + hubWidth + colGap + (nodeWidth + colGap) * 2
  }

  function countLeafRows(deviceId, seen = new Set()) {
    if (seen.has(deviceId)) return 1
    seen.add(deviceId)
    const kids = childrenMap.get(deviceId) || []
    if (!kids.length) return 1
    return kids.reduce((acc, k) => acc + countLeafRows(k.deviceId, seen), 0)
  }

  const laidNodes = []
  const laidEdges = []
  const rowStep = nodeHeight + rowGap
  let cursorY = 42
  let maxDepthCol = 2

  const hubBuckets = Array.from(hubGroups.keys())
  if (!hubBuckets.length) {
    laidNodes.push({
      id: 'vlstream-core',
      kind: 'core',
      deviceId: 'vlstream-core',
      deviceName: 'VLStream Pro Core',
      subtitle: '统一物联与视联网融合引擎',
      onlineStatus: 'ONLINE',
      x: colX.core,
      y: 120,
      width: coreWidth,
      height: coreHeight,
      layer: 0,
      highlighted: false,
      matched: false
    })
    return {
      width: 680,
      height: 320,
      nodes: laidNodes,
      edges: laidEdges,
      columns: ['平台核心', '协议接入域', '联网主设备', '一级子设备']
    }
  }

  function placeSubtree(dev, depthCol, topY) {
    maxDepthCol = Math.max(maxDepthCol, depthCol)
    const rows = countLeafRows(dev.deviceId)
    const blockHeight = Math.max(nodeHeight, rows * rowStep - rowGap)
    const centerY = topY + (blockHeight - nodeHeight) / 2
    const x = depthCol <= 2 ? colX.main : (depthCol === 3 ? colX.sub1 : colX.sub2)
    const isHighlighted = highlightedIds.size > 0 && highlightedIds.has(dev.deviceId)
    const isMatched = matchedIds.size > 0 && matchedIds.has(dev.deviceId)

    const placed = {
      ...dev,
      kind: 'device',
      x,
      y: Math.round(centerY),
      width: nodeWidth,
      height: nodeHeight,
      layer: depthCol,
      collapsed: collapsedSet.has(dev.deviceId),
      highlighted: isHighlighted,
      matched: isMatched
    }
    laidNodes.push(placed)

    let childCursorY = topY
    const kids = childrenMap.get(dev.deviceId) || []
    for (const child of kids) {
      const childRows = countLeafRows(child.deviceId)
      const childPlaced = placeSubtree(child, Math.min(4, depthCol + 1), childCursorY)
      const edgeHighlighted = highlightedIds.size > 0 && highlightedIds.has(dev.deviceId) && highlightedIds.has(child.deviceId)
      laidEdges.push({
        id: `${dev.deviceId}->${child.deviceId}`,
        from: dev.deviceId,
        to: child.deviceId,
        relation: 'PARENT_CHILD',
        online: dev.onlineStatus === 'ONLINE' && child.onlineStatus === 'ONLINE',
        highlighted: edgeHighlighted,
        path: cubicPath(placed.x + placed.width, placed.y + placed.height / 2, childPlaced.x, childPlaced.y + childPlaced.height / 2)
      })
      childCursorY += childRows * rowStep
    }
    return placed
  }

  const hubPlacedList = []
  for (const bucket of hubBuckets) {
    const meta = HUB_CATALOG[bucket] || HUB_CATALOG.CUSTOM
    const groupRoots = hubGroups.get(bucket)
    const groupStartY = cursorY
    const placedGroupRoots = []

    for (const root of groupRoots) {
      const rows = countLeafRows(root.deviceId)
      const rootPlaced = placeSubtree(root, 2, cursorY)
      placedGroupRoots.push(rootPlaced)
      cursorY += rows * rowStep
    }

    const groupEndY = cursorY - rowGap
    const hubCenterY = groupStartY + Math.max(0, (groupEndY - groupStartY - hubHeight) / 2)
    const hubHighlighted = placedGroupRoots.some(r => r.highlighted)
    const hubNode = {
      id: meta.id,
      kind: 'hub',
      deviceId: meta.id,
      deviceName: meta.label,
      subtitle: `${groupRoots.length} 台主设备接入`,
      protocolType: meta.protocol,
      tone: meta.tone,
      onlineStatus: placedGroupRoots.some(r => r.onlineStatus === 'ONLINE') ? 'ONLINE' : 'OFFLINE',
      x: colX.hub,
      y: Math.round(hubCenterY),
      width: hubWidth,
      height: hubHeight,
      layer: 1,
      highlighted: hubHighlighted,
      matched: false
    }
    laidNodes.push(hubNode)
    hubPlacedList.push(hubNode)

    for (const rp of placedGroupRoots) {
      laidEdges.push({
        id: `${hubNode.id}->${rp.deviceId}`,
        from: hubNode.id,
        to: rp.deviceId,
        relation: 'PROTOCOL_ACCESS',
        online: rp.onlineStatus === 'ONLINE',
        highlighted: highlightedIds.size > 0 && rp.highlighted,
        path: cubicPath(hubNode.x + hubNode.width, hubNode.y + hubNode.height / 2, rp.x, rp.y + rp.height / 2)
      })
    }
    cursorY += 18
  }

  const totalHeight = Math.max(360, cursorY + 24)
  const coreY = Math.round((totalHeight - coreHeight) / 2)
  const coreNode = {
    id: 'vlstream-core',
    kind: 'core',
    deviceId: 'vlstream-core',
    deviceName: 'VLStream Pro Core',
    subtitle: `${roots.length} 主设备 · ${nodes.length - roots.length} 子设备`,
    onlineStatus: 'ONLINE',
    x: colX.core,
    y: coreY,
    width: coreWidth,
    height: coreHeight,
    layer: 0,
    highlighted: highlightedIds.size > 0,
    matched: false
  }
  laidNodes.unshift(coreNode)

  for (const h of hubPlacedList) {
    laidEdges.push({
      id: `core->${h.id}`,
      from: coreNode.id,
      to: h.id,
      relation: 'CORE_BUS',
      online: h.onlineStatus === 'ONLINE',
      highlighted: highlightedIds.size > 0 && h.highlighted,
      path: cubicPath(coreNode.x + coreNode.width, coreNode.y + coreNode.height / 2, h.x, h.y + h.height / 2)
    })
  }

  const rightMostX = maxDepthCol >= 4 ? colX.sub2 + nodeWidth : (maxDepthCol === 3 ? colX.sub1 + nodeWidth : colX.main + nodeWidth)
  const columns = ['平台核心', '协议接入域', '联网 / 视频主设备']
  if (maxDepthCol >= 3) columns.push('一级子设备')
  if (maxDepthCol >= 4) columns.push('二级级联子设备')

  return {
    width: Math.max(960, rightMostX + 48),
    height: totalHeight,
    nodes: laidNodes,
    edges: laidEdges,
    columns
  }
}
