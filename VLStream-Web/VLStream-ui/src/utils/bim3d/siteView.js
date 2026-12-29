import * as THREE from 'three'

// Frame the visible architecture, never the horizon, roads, device markers or picking volumes.
// Store the silhouette in camera coordinates so a resize only needs to refit the two axes.
export function measureOverview(site) {
  const overview = site.recipe?.camera?.overview
  const direction = overview
    ? new THREE.Vector3(...overview.pos).sub(new THREE.Vector3(...overview.target)).normalize()
    : new THREE.Vector3(1, 1, 1).normalize()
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
    const sy = tangent * 0.8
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
    const offset = (thumbnail ? -0.065 : 0.075) * (distance - box.max.z) * tangent
    point.set((right - left) / 2, (top - bottom) / 2 + offset, center.z)
    const target = point.clone().applyMatrix4(rotation)
    return { target, position: target.clone().addScaledVector(direction, distance - center.z) }
  }
}

// Leave device markers fixed at their anchors. Move only the building captions
// when two storeys, a rooftop installation or a cluster share screen space.
export function placeCaptions(tags, markers, camera, width, height) {
  const slots = [], point = new THREE.Vector3()
  function project(object) {
    if (object.element.style.display === 'none') return false
    point.setFromMatrixPosition(object.matrixWorld).project(camera)
    if (Math.abs(point.z) > 1 || Math.abs(point.x) > 1 || Math.abs(point.y) > 1) return false
    point.x = (1 + point.x) * width / 2
    point.y = (1 - point.y) * height / 2
    return true
  }
  for (const { label } of markers) {
    if (project(label)) slots.push({ x: point.x, y: point.y - 12, half: 18 })
  }
  const visible = []
  for (const tag of tags) {
    if (project(tag)) visible.push({ tag, x: point.x, y: point.y })
  }
  // A lower storey must not take the roof's place when both captions
  // compete with a nearby device marker.
  visible.sort((a, b) => a.y - b.y)
  for (const { tag, x, y } of visible) {
    const half = tag.userData.halfWidth
    let shift = 0
    for (const dy of [0, 30, -30, 60, -60, 90, -90, 120, -120]) {
      if (y + dy < 14 || y + dy > height - 14) continue
      if (slots.every(slot => Math.abs(slot.y - y - dy) >= 28 || Math.abs(slot.x - x) > half + slot.half + 5)) {
        shift = dy
        break
      }
    }
    slots.push({ x, y: y + shift, half })
    tag.element.style.translate = shift ? '0 ' + shift + 'px' : ''
  }
}

// Poses are relative to the waterline, not fixed map coordinates. Preserve
// the width of the action on a narrow canvas next to the video panel.
export function pondPose(station, preset, aspect) {
  const macro = preset === 'pond-crabs'
  const position = macro ? new THREE.Vector3(-3.68, 1.99, 8.94) : new THREE.Vector3(-12.36, 6.01, 8.32)
  const target = macro ? new THREE.Vector3(-3.25, -0.13, 6.53) : new THREE.Vector3(-2.06, 1.68, 4.3)
  position.sub(target).multiplyScalar(Math.max(1, (macro ? 1.35 : 1.08) / aspect)).add(target)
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
