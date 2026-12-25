// 4-Stage Parametric BIM Auto-Placement & Anti-Overlap Clustering Engine (Phase C).
import { clampPlanPoint, worldToPlan } from './bim3d/bimCoordinates.mjs'

function projectSlotForView(slot) {
  if (slot.x != null && slot.y != null) return { x: slot.x, y: slot.y }
  const projected = worldToPlan(slot.wx ?? 0, slot.wz ?? 0)
  return { x: slot.x ?? projected.x, y: slot.y ?? projected.y }
}

function scoreSlot(device, slot, slotUseCount) {
  let score = 0
  const hay = `${device.deviceName || ''} ${device.address || ''} ${device.productName || ''} ${device.deviceId || ''}`.toLowerCase()
  for (const kw of slot.keywords || []) {
    if (kw && hay.includes(String(kw).toLowerCase())) score += 10
  }
  const cat = String(device.category || 'OTHER').toUpperCase()
  if ((slot.categories || []).includes(cat)) score += 6
  if (device.isVideoDevice && (slot.categories || []).includes('VIDEO')) score += 4
  score -= (slotUseCount.get(slot.slotId) || 0) * 3
  return score
}

function deterministicOffset(index) {
  if (index === 0) return { dx: 0, dy: 0 }
  const angle = index * 2.39996 // golden angle spiral
  const radius = Math.min(26, 8 + Math.floor(index / 2) * 5)
  return {
    dx: Math.round(Math.cos(angle) * radius * 10) / 10,
    dy: Math.round(Math.sin(angle) * radius * 10) / 10
  }
}

export function placeDevicesOnBimTemplate({
  template,
  devices = [],
  overrides = {},
  activeFloorIndex = null,
  clusterDistance = 28,
  expandedClusterId = null
} = {}) {
  const allSlots = Array.isArray(template?.slots) ? template.slots : []
  const list = Array.isArray(devices) ? devices : []
  if (!allSlots.length) {
    return { pins: [], clusters: [], subLinks: [], totalDevices: list.length, placedCount: 0 }
  }

  const floorFilterActive = activeFloorIndex !== null && activeFloorIndex !== undefined && activeFloorIndex >= 0
  const candidateSlots = floorFilterActive
    ? allSlots.filter(s => s.floorIndex === Number(activeFloorIndex))
    : allSlots
  const usableSlots = candidateSlots.length ? candidateSlots : allSlots

  const slotUseCount = new Map()
  const rawPins = []

  // Sort main devices before sub-devices so children can anchor near parents when appropriate
  const ordered = [...list].sort((a, b) => (a.parentDeviceId ? 1 : 0) - (b.parentDeviceId ? 1 : 0))
  const placedMap = new Map()

  for (let i = 0; i < ordered.length; i++) {
    const dev = ordered[i]
    if (!dev || !dev.deviceId) continue
    const override = overrides?.[dev.deviceId]

    if (override && Number.isFinite(Number(override.x)) && Number.isFinite(Number(override.y))) {
      const floorIdx = Number.isInteger(Number(override.floorIndex)) ? Number(override.floorIndex) : 0
      if (!floorFilterActive || floorIdx === Number(activeFloorIndex)) {
        const pin = {
          deviceId: dev.deviceId,
          deviceName: dev.deviceName || dev.deviceId,
          category: dev.category || (dev.isVideoDevice ? 'VIDEO' : 'OTHER'),
          isVideoDevice: Boolean(dev.isVideoDevice),
          nodeType: dev.nodeType || 'DIRECT',
          parentDeviceId: dev.parentDeviceId || null,
          onlineStatus: dev.onlineStatus || 'UNKNOWN',
          shadowReported: dev.shadowReported || {},
          protocolType: dev.protocolType || '',
          productId: dev.productId || '',
          productKey: dev.productKey || '',
          productName: dev.productName || '',
          externalAdapterRef: dev.externalAdapterRef || null,
          videoDevice: dev.videoDevice || null,
          playableVideo: Boolean(dev.playableVideo ?? dev.videoDevice),
          floorIndex: floorIdx,
          zoneLabel: override.zoneLabel || '自定义点位',
          ...clampPlanPoint(Number(override.x), Number(override.y)),
          placementMode: 'OVERRIDE'
        }
        rawPins.push(pin)
        placedMap.set(pin.deviceId, pin)
        continue
      }
    }

    // Semantic match (or parent co-location for sub-devices when no keyword overrides it)
    let bestSlot = null
    let bestScore = -Infinity
    for (const s of usableSlots) {
      const sc = scoreSlot(dev, s, slotUseCount)
      if (sc > bestScore) {
        bestScore = sc
        bestSlot = s
      }
    }

    // Fallback: deterministic round-robin if no slot stood out positively
    const chosenSlot = bestScore > 0 ? bestSlot : usableSlots[i % usableSlots.length]
    const usedIdx = slotUseCount.get(chosenSlot.slotId) || 0
    slotUseCount.set(chosenSlot.slotId, usedIdx + 1)

    const proj = projectSlotForView(chosenSlot)
    const jitter = deterministicOffset(usedIdx)
    const pin = {
      deviceId: dev.deviceId,
      deviceName: dev.deviceName || dev.deviceId,
      category: dev.category || (dev.isVideoDevice ? 'VIDEO' : 'OTHER'),
      isVideoDevice: Boolean(dev.isVideoDevice),
      nodeType: dev.nodeType || 'DIRECT',
      parentDeviceId: dev.parentDeviceId || null,
      onlineStatus: dev.onlineStatus || 'UNKNOWN',
      shadowReported: dev.shadowReported || {},
      protocolType: dev.protocolType || '',
      productId: dev.productId || '',
      productKey: dev.productKey || '',
      productName: dev.productName || '',
      externalAdapterRef: dev.externalAdapterRef || null,
      videoDevice: dev.videoDevice || null,
      playableVideo: Boolean(dev.playableVideo ?? dev.videoDevice),
      floorIndex: chosenSlot.floorIndex,
      zoneLabel: chosenSlot.zoneLabel,
      ...clampPlanPoint(proj.x + jitter.dx, proj.y + jitter.dy),
      placementMode: bestScore >= 6 ? 'SEMANTIC' : 'AUTO_COVERAGE'
    }

    // On full overview when floorFilterActive is true and user overrides weren't set,
    // all usableSlots match activeFloorIndex so every device stays visible.
    rawPins.push(pin)
    placedMap.set(pin.deviceId, pin)
  }

  // Build parent-child BIM overlay links
  const subLinks = []
  for (const pin of rawPins) {
    if (pin.parentDeviceId && placedMap.has(pin.parentDeviceId)) {
      const parentPin = placedMap.get(pin.parentDeviceId)
      subLinks.push({
        id: `${parentPin.deviceId}->${pin.deviceId}`,
        fromX: parentPin.x,
        fromY: parentPin.y,
        toX: pin.x,
        toY: pin.y,
        online: parentPin.onlineStatus === 'ONLINE' && pin.onlineStatus === 'ONLINE'
      })
    }
  }

  // Spatial clustering to prevent overlapping labels on dense models
  const clusters = []
  const radiusSq = clusterDistance > 0 ? clusterDistance * clusterDistance : 0
  for (const pin of rawPins) {
    let targetCluster = null
    if (radiusSq > 0) {
      for (const c of clusters) {
        const dx = c.x - pin.x
        const dy = c.y - pin.y
        if (dx * dx + dy * dy <= radiusSq) {
          targetCluster = c
          break
        }
      }
    }
    if (!targetCluster) {
      clusters.push({
        clusterId: `cls-${pin.deviceId}`,
        x: pin.x,
        y: pin.y,
        pins: [pin],
        expanded: expandedClusterId === `cls-${pin.deviceId}`
      })
    } else {
      targetCluster.pins.push(pin)
      const count = targetCluster.pins.length
      targetCluster.x = Math.round((targetCluster.pins.reduce((s, p) => s + p.x, 0) / count) * 10) / 10
      targetCluster.y = Math.round((targetCluster.pins.reduce((s, p) => s + p.y, 0) / count) * 10) / 10
      targetCluster.expanded = expandedClusterId === targetCluster.clusterId
    }
  }

  for (const c of clusters) {
    c.count = c.pins.length
    c.onlineCount = c.pins.filter(p => p.onlineStatus === 'ONLINE').length
    c.hasVideo = c.pins.some(p => Boolean(p.playableVideo || p.videoDevice))
  }

  return {
    pins: rawPins,
    clusters,
    subLinks,
    totalDevices: list.length,
    placedCount: rawPins.length
  }
}
