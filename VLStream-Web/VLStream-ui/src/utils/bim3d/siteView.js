import * as THREE from 'three'

// Frame the visible architecture, never the horizon, roads, device markers or picking volumes.
// Store the silhouette in camera coordinates so a resize only needs to refit the two axes.
export function measureOverview(site) {
  const overview = site.recipe?.camera?.overview
  const direction = overview
    ? new THREE.Vector3(...overview.pos).sub(new THREE.Vector3(...overview.target)).normalize()
    : new THREE.Vector3(1, 1, 1).normalize()
  // Low ceilings and slim volumes need a shallower view to show the working
  // faces of benches, racks and wall units. Respect authored camera overrides.
  if (overview?.fit && site.recipe.mode === 'cutaway') {
    direction.y *= site.recipe.entities.some(e => e.params.baseY < 0) ? 1 : 0.81
    direction.normalize()
  }
  const rotation = new THREE.Matrix4().lookAt(direction, new THREE.Vector3(), THREE.Object3D.DEFAULT_UP)
  const view = rotation.clone().transpose(), transform = new THREE.Matrix4()
  const point = new THREE.Vector3(), box = new THREE.Box3(), bounds = []
  for (const model of site.models || []) model.traverseVisible(node => {
    if (!node.isMesh || node.material?.visible === false) return
    transform.multiplyMatrices(view, node.matrixWorld)
    // A single batched mesh can span an entire park. Its empty bounding-box
    // corners make the camera pull back too far, especially for wind turbines.
    const vertices = node.geometry.attributes.position
    if (!vertices) return
    const instance = new THREE.Matrix4(), local = new THREE.Matrix4()
    const count = node.isInstancedMesh ? node.count : 1
    for (let i = 0; i < count; i++) {
      if (node.isInstancedMesh) {
        node.getMatrixAt(i, instance)
        local.multiplyMatrices(transform, instance)
      } else local.copy(transform)
      const projected = new THREE.Box3()
      for (let j = 0; j < vertices.count; j++) {
        projected.expandByPoint(point.fromBufferAttribute(vertices, j).applyMatrix4(local))
      }
      if (projected.isEmpty()) continue
      box.union(projected)
      bounds.push(projected)
    }
  })
  const center = box.getCenter(new THREE.Vector3())
  return (aspect, fov, thumbnail = false) => {
    const tangent = Math.tan(THREE.MathUtils.degToRad(fov / 2))
    const sx = tangent * aspect * (thumbnail ? 0.95 : 0.91)
    const sy = tangent * (thumbnail ? 0.85 : 0.8)
    let right = -Infinity, left = -Infinity, top = -Infinity, bottom = -Infinity
    for (const { min, max } of bounds) {
      right = Math.max(right, max.x + sx * max.z)
      left = Math.max(left, -min.x + sx * max.z)
      top = Math.max(top, max.y + sy * max.z)
      bottom = Math.max(bottom, -min.y + sy * max.z)
    }
    if (!bounds.length) return { position: direction.clone().multiplyScalar(180), target: new THREE.Vector3() }
    const distance = Math.max((right + left) / (2 * sx), (top + bottom) / (2 * sy), center.z + 20)
    // Leave the toolbar clear on the live canvas and the caption clear on the card.
    const offset = (thumbnail ? -0.046 : 0.075) * (distance - box.max.z) * tangent
    point.set((right - left) / 2, (top - bottom) / 2 + offset, center.z)
    const target = point.clone().applyMatrix4(rotation)
    return { target, position: target.clone().addScaledVector(direction, distance - center.z) }
  }
}

// Device anchors remain in world space. If a badge lands over a worker,
// displace just its text to the closest edge of the working area.
export function placeCaptions(tags, markers, camera, width, height, areas = [], toolbarInset = 0) {
  const slots = [], point = new THREE.Vector3()
  const top = Math.min(height * 0.4, toolbarInset || (height > 365 ? 84 : 16))
  const clear = (x, y, half) => areas.every(a => x - half > a.right || x + half < a.left ||
    y - 17 > a.bottom || y + 17 < a.top)
  function project(object) {
    if (object.element.style.display === 'none') return false
    point.setFromMatrixPosition(object.matrixWorld).project(camera)
    if (Math.abs(point.z) > 1 || Math.abs(point.x) > 1 || Math.abs(point.y) > 1) return false
    point.x = (1 + point.x) * width / 2
    point.y = (1 - point.y) * height / 2
    return true
  }
  for (const { label } of markers) {
    if (!project(label)) continue
    const { x } = point, y = point.y - 12
    let dx = 0, dy = 0
    if (y < top || !clear(x, y, 18)) {
      const options = areas.flatMap(area => [[0, area.top - 20 - y], [0, area.bottom + 20 - y],
        [area.left - 22 - x, 0], [area.right + 22 - x, 0]])
      if (y < top) options.push([0, top - y], [0, top + 28 - y], [0, top + 56 - y])
      options.sort(([a, b], [c, d]) => Math.abs(a + b) - Math.abs(c + d))
      const offset = options.find(([u, v]) => x + u > 20 && x + u < width - 20 && y + v >= top && y + v < height - 15 &&
        clear(x + u, y + v, 18) && slots.every(slot => Math.abs(slot.y - y - v) >= 26 || Math.abs(slot.x - x - u) >= 38))
      if (offset) [dx, dy] = offset
    }
    if (dx || dy || label.element.style.translate) {
      label.element.style.translate = dx || dy ? Math.round(dx) + 'px ' + Math.round(dy) + 'px' : ''
    }
    slots.push({ x: x + dx, y: y + dy, half: 18 })
  }
  const visible = []
  for (const tag of tags) {
    if (project(tag)) visible.push({ tag, x: point.x, y: point.y })
  }
  // A lower storey must not take the roof's place when both captions
  // compete with a nearby device marker.
  visible.sort((a, b) => (b.tag.renderOrder - a.tag.renderOrder) || a.y - b.y)
  for (const { tag, x, y } of visible) {
    const half = tag.userData.halfWidth
    const px = width > half * 2 + 12 ? THREE.MathUtils.clamp(x, half + 6, width - half - 6) : x
    let shift = THREE.MathUtils.clamp(y, top, Math.max(top, height - 17)) - y
    const offsets = tag.userData.cutaway ? [-18, -48, 12, -78, 42, 72, 102, 132]
      : [0, -30, 30, -60, 60, -90, 90, -120, 120]
    const area = areas[0]
    if (area && tag.userData.station) offsets.unshift(area.top - 22 - y, area.bottom + 22 - y)
    for (const dy of offsets) {
      if (y + dy < top || y + dy > height - 17 || !clear(px, y + dy, half)) continue
      if (slots.every(slot => Math.abs(slot.y - y - dy) >= 29 || Math.abs(slot.x - px) > half + slot.half + 5)) {
        shift = dy
        break
      }
    }
    const hide = !clear(px, y + shift, half) || (tag.userData.station && area?.pixels > height * 0.12)
    tag.element.style.visibility = hide ? 'hidden' : ''
    if (hide) continue
    slots.push({ x: px, y: y + shift, half })
    tag.element.style.translate = shift || px !== x ? Math.round(px - x) + 'px ' + Math.round(shift) + 'px' : ''
  }
}

// Poses are relative to the waterline, not fixed map coordinates. Preserve
// the width of the action on a narrow canvas next to the video panel.
export function pondPose(station, preset, aspect) {
  const macro = preset === 'pond-crabs'
  // The crew and pier scale as one. The crabs and their water depth do not.
  const scale = station.getWorldScale(new THREE.Vector3()).x
  const position = macro ? new THREE.Vector3(-0.43, 2.12, 2.41).divideScalar(scale) : new THREE.Vector3(-10.3, 4.33, 4.02)
  const target = macro ? new THREE.Vector3(-3.25, -0.13 / scale, 6.2 + 0.32 / scale) : new THREE.Vector3(-2.06, 1.76, 3.71)
  position.multiplyScalar(Math.max(1, (macro ? 1.35 : 1.08) / aspect)).add(target)
  return { position: station.localToWorld(position), target: station.localToWorld(target) }
}

export function lightDirection(palette, out = new THREE.Vector3()) {
  return out.setFromSphericalCoords(1, THREE.MathUtils.degToRad(90 - palette.sunElevation), THREE.MathUtils.degToRad(-52))
}

export function configureSun(sun, resolution) {
  sun.castShadow = true
  sun.shadow.mapSize.set(resolution, resolution)
  sun.shadow.normalBias = 0.12
  sun.shadow.bias = -0.00018
  sun.shadow.radius = 2.2
  Object.assign(sun.shadow.camera, { left: -241, right: 241, top: 315, bottom: -166, near: 1, far: 930 })
  sun.shadow.camera.updateProjectionMatrix()
}

export function applyLighting(scene, renderer, hemi, sun, palette, indoor) {
  hemi.color.set(indoor ? '#fff7ee' : '#d5e7ff')
  hemi.groundColor.set(indoor ? '#d8dbdf' : '#8695aa')
  hemi.intensity = indoor ? 1.05 : palette.hemiIntensity
  sun.color.set(indoor ? '#fff6e6' : palette.sunColor)
  sun.intensity = indoor ? 1.9 : palette.sunIntensity
  scene.environmentIntensity = indoor ? 0.48 : palette.envIntensity * 0.42
  renderer.toneMappingExposure = indoor ? 1.05 : palette.exposure
}
