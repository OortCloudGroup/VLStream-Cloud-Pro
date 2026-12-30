import * as THREE from 'three'
import { CSS2DObject } from 'three/addons/renderers/CSS2DRenderer.js'
import { planToWorld, worldToPlan } from './bimCoordinates.mjs'
import { resolveDeviceVisualMeta } from '../unifiedDeviceGraph.mjs'

const icons = {
  video: 'M3 7h12v10H3z M15 10l6-3v10l-6-3z',
  gateway: 'M3 14h18v6H3z M6 14V6m12 8V6M6 17h2m3 0h2',
  sensor: 'M10 13.5V6a2 2 0 0 1 4 0v7.5a3.5 3.5 0 1 1-4 0z M17 7h2 M17 10h2',
  switch: 'M12 3v8 M7.4 6.6a7 7 0 1 0 9.2 0',
  elevator: 'M4 4h16v16H4z M9 10l3-3 3 3 M9 14l3 3 3-3',
  sub: 'M7 7h10v10H7z M10 4v3 M14 4v3 M10 17v3 M14 17v3 M4 10h3 M4 14h3 M17 10h3 M17 14h3',
}
function deviceButton(role, iconKind, text, caption, color, selected) {
  const button = document.createElement('button')
  button.type = 'button'
  button.className = role === 'cluster'
    ? `b3-pin b3-cluster${selected ? ' is-selected' : ''}`
    : `b3-pin b3-${role} b3-icon-${iconKind}${selected ? ' is-selected' : ''}`
  button.style.setProperty('--pin-color', color)
  button.title = caption
  button.setAttribute('aria-label', caption)
  if (text) button.textContent = text
  else {
    const svg = document.createElementNS('http://www.w3.org/2000/svg', 'svg')
    svg.setAttribute('viewBox', '0 0 24 24')
    const path = document.createElementNS(svg.namespaceURI, 'path')
    path.setAttribute('d', icons[iconKind] || icons[role] || icons.sub)
    svg.append(path)
    button.append(svg)
  }
  return button
}

const offlineColor = '#94a3b8'
const white = new THREE.Color('#ffffff')
const pinColors = { video: '#22d3ee', gateway: '#f59e0b', sub: '#bf82ff', cluster: '#34d399' }

function beamGeometry() {
  const geometry = new THREE.CylinderGeometry(0.35, 1.45, 1, 16, 12, true).translate(0, 0.5, 0)
  const coords = geometry.attributes.position, rgba = []
  for (let index = 0; index < coords.count; index++) {
    rgba.push(1, 1, 1, 1 - THREE.MathUtils.smoothstep(coords.getY(index), 0.18, 1))
  }
  return geometry.setAttribute('color', new THREE.Float32BufferAttribute(rgba, 4))
}

function linkGeometry(curve, online) {
  const sides = 6, segments = online ? 40 : 2 * THREE.MathUtils.clamp(Math.round(curve.getLength() / 5), 3, 100)
  const tube = new THREE.TubeGeometry(curve, segments, online ? 0.21 : 0.16, sides, false)
  if (!online) {
    const indices = tube.index.array, kept = [], stride = sides * 6
    for (let start = 0; start < indices.length; start += 2 * stride) kept.push(...indices.subarray(start, start + stride))
    tube.setIndex(kept)
  }
  return tube
}

export function createPinLayer({ scene, controls, rayFor, surfaceAt, callbacks, pointerSurface }) {
  const root = new THREE.Group(), resources = new Set(), materials = new Map()
  const beam = beamGeometry(), ring = new THREE.RingGeometry(0.85, 1, 48).rotateX(-Math.PI / 2)
  const dot = new THREE.SphereGeometry(0.64, 10, 8)
  const up = new THREE.Vector3(0, 1, 0), hit = new THREE.Vector3()
  const endpoints = new Map(), markers = [], flows = []
  let data = {}, editing = false, drag = null, activeLevel = null, theme = 'night'
  scene.add(root)
  function paint(mat) {
    const { color, role, selected } = mat.userData
    const offline = color === offlineColor, night = theme === 'night'
    mat.color.set(color)
    if (!offline && night) mat.color.lerp(white, 0.1).multiplyScalar(selected ? 3 : 2.2)
    else if (!offline && theme === 'day' && color !== '#ffffff') mat.color.multiplyScalar(selected ? 1 : 0.72)
    else if (!offline && selected) mat.color.lerp(white, 0.16)
    mat.blending = night && !offline ? THREE.AdditiveBlending : THREE.NormalBlending
    mat.opacity = role === 'halo' ? 0.14 : role === 'beam' ? (selected ? 0.72 : 0.44) : 0.96
  }
  function material(color, role, selected = false) {
    const key = `${color}/${role}/${selected}`
    if (!materials.has(key)) {
      const mat = new THREE.MeshBasicMaterial({ transparent: true, depthWrite: false, fog: false,
        toneMapped: false, side: THREE.DoubleSide, vertexColors: role === 'beam' || role === 'halo' })
      mat.forceSinglePass = true
      mat.userData = { color, role, selected }
      paint(mat); materials.set(key, mat)
    }
    return materials.get(key)
  }
  function clear() {
    root.traverse(child => child.element?.remove())
    root.clear()
    resources.forEach(resource => resource.dispose())
    resources.clear()
    endpoints.clear()
    markers.length = flows.length = 0
  }
  function surface(wx, wz, floorIndex) { return surfaceAt(wx, wz, activeLevel ?? floorIndex, activeLevel == null) }
  function position(pin, offsetX = 0, offsetZ = 0) {
    const { wx, wz } = planToWorld(pin.x, pin.y)
    const x = wx + offsetX, z = wz + offsetZ
    return new THREE.Vector3(x, surface(x, z, pin.floorIndex).height + 0.68, z)
  }
  function beginDrag(event, pin, group) {
    if (!editing || drag || event.button !== 0) return
    event.preventDefault()
    const plane = new THREE.Plane(up, -group.position.y)
    const start = rayFor(event).ray.intersectPlane(plane, new THREE.Vector3())
    if (!start) return
    drag = { id: event.pointerId, pin, group, plane, start, origin: group.position.clone(),
      clientX: event.clientX, clientY: event.clientY, moved: false, button: event.currentTarget }
    drag.button.setPointerCapture(event.pointerId)
    controls.enabled = false
  }
  function move(event) {
    if (!drag || event.pointerId !== drag.id) return
    if (!drag.moved && Math.hypot(event.clientX - drag.clientX, event.clientY - drag.clientY) <= 4) return
    const ray = rayFor(event), target = pointerSurface?.(ray)
    if (target) hit.copy(target)
    else if (ray.ray.intersectPlane(drag.plane, hit)) hit.sub(drag.start).add(drag.origin)
    else return
    drag.moved = true
    const wx = THREE.MathUtils.clamp(hit.x, -190, 190), wz = THREE.MathUtils.clamp(hit.z, -114, 114)
    const { height, floorIndex } = surface(wx, wz, drag.pin.floorIndex)
    drag.group.position.set(wx, height + 0.68, wz)
    callbacks.onPinDrag?.(drag.pin.deviceId, { ...worldToPlan(wx, wz), floorIndex })
  }
  function finish(event) {
    if (!drag || (event && event.pointerId !== drag.id)) return
    const previous = drag
    drag = null
    if (previous.button.hasPointerCapture(previous.id)) previous.button.releasePointerCapture(previous.id)
    controls.enabled = true
    if (event?.type === 'pointerup' && !previous.moved) callbacks.onPinClick?.(previous.pin)
    draw()
  }
  function marker(pin, anchor, cluster) {
    const group = new THREE.Group()
    const visual = cluster ? null : resolveDeviceVisualMeta(pin)
    const role = cluster ? 'cluster' : visual.role
    const iconKind = cluster ? 'cluster' : visual.iconKind
    const offline = cluster ? cluster.pins.every(item => item.onlineStatus === 'OFFLINE') : pin.onlineStatus === 'OFFLINE'
    const color = offline ? offlineColor : pinColors[role]
    const selected = cluster ? cluster.pins.some(item => item.deviceId === data.selectedId) : pin.deviceId === data.selectedId
    const height = { sub: 8, gateway: 12, video: 11, cluster: 14 }[role] * (selected ? 1.7 : 1)
    const width = (cluster ? 0.68 : 0.55) * (selected ? 1.3 : 1)
    group.position.copy(anchor)
    root.add(group)
    const core = new THREE.Mesh(beam, material(color, 'beam', selected))
    const halo = new THREE.Mesh(beam, material(color, 'halo', selected))
    core.scale.set(width * 0.75, height, width * 0.75)
    halo.scale.set(width, height, width)
    const inner = new THREE.Mesh(ring, material(color, 'inner')), outer = new THREE.Mesh(ring, material(color, 'outer'))
    inner.scale.setScalar(2.9); outer.scale.setScalar(4.5)
    group.add(core, halo, inner, outer)
    if (selected) {
      const highlight = new THREE.Mesh(ring, material('#ffffff', 'selection'))
      highlight.scale.setScalar(5.9)
      group.add(highlight)
    }
    const button = deviceButton(role, iconKind, cluster ? `+${cluster.count}` : '', cluster ? `${cluster.count} 个设备` : pin.deviceName || pin.deviceId, color, selected)
    const label = new CSS2DObject(button)
    label.center.set(0.5, 1)
    label.position.y = height
    label.renderOrder = selected ? 4 : 2
    group.add(label)
    markers.push({ group, core, halo, inner, outer, offline, label })
    button.onclick = event => {
      if (cluster) callbacks.onClusterClick?.(cluster.clusterId)
      else if (!editing || event.detail === 0) callbacks.onPinClick?.(pin)
    }
    if (!cluster) {
      button.onpointerenter = () => { if (!drag) callbacks.onPinHover?.(pin) }
      button.onpointerleave = () => { if (!drag) callbacks.onPinHover?.(null) }
      button.onpointerdown = event => beginDrag(event, pin, group)
      button.onpointermove = move
      button.onpointerup = button.onpointercancel = button.onlostpointercapture = finish
    }
    return anchor.clone().addScaledVector(up, 3)
  }
  function draw() {
    if (drag) return
    clear()
    for (const cluster of data.clusters || []) {
      if (cluster.count < 2) continue
      if (!cluster.expanded && cluster.clusterId !== data.expandedClusterId) {
        const anchor = position({ ...cluster.pins[0], x: cluster.x, y: cluster.y })
        const end = marker(cluster.pins[0], anchor, cluster)
        cluster.pins.forEach(pin => endpoints.set(pin.deviceId, end))
      } else {
        const radius = Math.max(8, Math.min(36, cluster.count * 2.3))
        cluster.pins.forEach((pin, index) => {
          const angle = index * 2 * Math.PI / cluster.count
          const anchor = position({ ...pin, x: cluster.x, y: cluster.y }, radius * Math.cos(angle), radius * Math.sin(angle))
          endpoints.set(pin.deviceId, marker(pin, anchor))
        })
      }
    }
    for (const pin of data.pins || []) if (!endpoints.has(pin.deviceId)) endpoints.set(pin.deviceId, marker(pin, position(pin)))
    const children = new Map((data.pins || []).filter(pin => pin.parentDeviceId).map(pin => [`${pin.parentDeviceId}->${pin.deviceId}`, pin]))
    for (const link of data.subLinks || []) {
      const child = children.get(link.id)
      const start = endpoints.get(child?.parentDeviceId) ?? position({ x: link.fromX, y: link.fromY })
      const end = endpoints.get(child?.deviceId) ?? position({ x: link.toX, y: link.toY })
      if (start.equals(end)) continue
      const mid = start.clone().lerp(end, 0.5)
      mid.y += Math.max(9, start.distanceTo(end) * 0.26)
      const curve = new THREE.QuadraticBezierCurve3(start, mid, end)
      const geometry = linkGeometry(curve, link.online)
      root.add(new THREE.Mesh(geometry, material(link.online ? pinColors.video : offlineColor, 'link')))
      resources.add(geometry)
      if (link.online) {
        for (const phase of [0, 1 / 3, 2 / 3]) {
          const spark = new THREE.Mesh(dot, material('#cefff8', 'spark'))
          root.add(spark); flows.push({ spark, curve, phase })
        }
      }
    }
  }
  return {
    markers,
    setVisible(visible) { root.visible = visible },
    refresh: draw,
    setPins(next) { data = next || {}; draw() },
    reset() { data = {}; activeLevel = null; if (drag) finish(); else clear() },
    setLevel(level) { activeLevel = level; draw() },
    setEditMode(value) { editing = value; if (!value && drag) finish() },
    setTheme(id) { theme = id; materials.forEach(paint) },
    update(elapsed, camera, areas = [], width, height) {
      const breath = Math.sin(elapsed * 2.4)
      // World-space tubes become large opaque bars at inspection distance.
      // Fade links in close-up without moving a single device anchor.
      const linkAlpha = controls?.target
        ? THREE.MathUtils.smoothstep(camera.position.distanceTo(controls.target), 29, 115) : 1
      for (const mat of materials.values()) {
        if (mat.userData.role === 'link') mat.opacity = linkAlpha * (theme === 'day' ? 0.6 : 0.88)
        if (mat.userData.role === 'spark') mat.opacity = linkAlpha
      }
      for (const { group, core, halo, label, inner, outer, offline } of markers) {
        const scale = THREE.MathUtils.clamp(camera.position.distanceTo(group.position) / 370, 0.055, 1.6)
        group.scale.set(scale, Math.min(scale * 2.1, Math.sqrt(scale)), scale)
        // Keep the clickable badge and the ground ring. Suppress only the
        // vertical beam if it would slice through a face or instrument.
        let blocked = false
        if (areas.length && !editing) {
          hit.copy(group.position).project(camera)
          const x = (1 + hit.x) * width / 2, base = (1 - hit.y) * height / 2
          for (const area of areas) {
            if (x < area.left - 4 || x > area.right + 4 || base < area.top) continue
            hit.copy(group.position).addScaledVector(up, label.position.y * group.scale.y).project(camera)
            blocked = (1 - hit.y) * height / 2 <= area.bottom
            if (blocked) break
          }
        }
        core.visible = halo.visible = !blocked
        if (offline) continue
        inner.scale.setScalar(2.9 + 0.23 * breath); inner.material.opacity = 0.8 + 0.18 * breath
        outer.scale.setScalar(4.5 - 0.45 * breath); outer.material.opacity = 0.63 - 0.24 * breath
      }
      for (const { spark, curve, phase } of flows) curve.getPointAt((elapsed * 0.28 + phase) % 1, spark.position)
    },
    dispose() { if (drag) { drag = null; controls.enabled = true }; clear(); root.removeFromParent();
      for (const item of [beam, ring, dot, ...materials.values()]) item.dispose()
    },
  }
}
