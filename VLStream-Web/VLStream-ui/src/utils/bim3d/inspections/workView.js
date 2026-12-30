import * as THREE from 'three'

// Protect the actual feet, head, hands and implement, including on a rotated
// or resized floor. Both labels and the wheel use this same screen rectangle.
export function projectWork(work, camera, width, height) {
  if (!work?.operator || !width || !height) return
  for (let node = work.root; node; node = node.parent) if (!node.visible) return
  const focus = work.focus.clone().applyMatrix4(work.root.matrixWorld)
  const depth = -focus.clone().applyMatrix4(camera.matrixWorldInverse).z
  if (depth <= camera.near || depth >= camera.far) return
  const pixels = work.scale * height * camera.projectionMatrix.elements[5] / (2 * depth)
  const v = new THREE.Vector3()
  let left = Infinity, right = -Infinity, top = Infinity, bottom = -Infinity
  function include(point) {
    v.copy(point).project(camera)
    if (Math.abs(v.z) > 1) return
    const x = (1 + v.x) * width / 2, y = (1 - v.y) * height / 2
    left = Math.min(left, x); right = Math.max(right, x)
    top = Math.min(top, y); bottom = Math.max(bottom, y)
  }
  include(focus)
  include(v.setFromMatrixPosition(work.operator.matrixWorld))
  include(v.set(0, work.shot ? 1.73 : 3.2, 0).applyMatrix4(work.operator.matrixWorld))
  include(v.fromArray(work.shot?.target ?? [-3.25, -0.13, 6.2]).applyMatrix4(work.root.matrixWorld))
  const pad = Math.max(10, pixels * 0.51)
  if (left - pad > width || top - pad > height || right + pad < 0 || bottom + pad < 0) return
  return { work, focus, depth, pixels, left: left - pad, right: right + pad, top: top - pad, bottom: bottom + pad }
}

export function projectActivities(work, camera, width, height) {
  if (!work) return []
  const areas = []
  for (const activity of [work, ...(work.others ?? [])]) {
    const area = projectWork(activity, camera, width, height)
    if (area) areas.push(area)
  }
  return areas
}

// A normal orbit dolly stops at the centre of the park. For an off-centre
// worker use their actual depth, gradually centring them without changing
// the viewing direction. The same wheel motion in reverse restores the view.
export function createWorkDolly(camera, controls) {
  let path
  const reset = () => { path = null }
  function move(areas, x, y, delta, overStation = false) {
    if (path && Math.hypot(x - path.x, y - path.y) > 32) reset()
    const area = path ? areas.find(a => path.work === a.work)
      : overStation ? areas[0]
      : areas.find(a => x >= a.left - 23 && x <= a.right + 23 && y >= a.top - 23 && y <= a.bottom + 23)
    if (!area || !delta) { reset(); return false }
    const { focus, depth } = area
    if (!path) {
      // At arm's length the native cursor zoom can target an individual
      // instrument or crab instead of pulling back to the centre of the crew.
      if (delta > 0 || (!overStation && area.pixels > 92)) return false
      const forward = camera.getWorldDirection(new THREE.Vector3())
      const lateral = focus.clone().sub(camera.position).addScaledVector(forward, -depth)
      path = { x, y, work: area.work, forward, lateral, depth, target: controls.target.clone(), eye: camera.position.clone() }
    }
    const distance = Math.max(controls.minDistance, depth * Math.exp(THREE.MathUtils.clamp(delta * 0.0018, -1.45, 1.45)))
    const fraction = distance / path.depth
    if (fraction >= 1 - 1e-8) {
      camera.position.copy(path.eye)
      controls.target.copy(path.target)
      reset()
    } else {
      controls.target.copy(focus).addScaledVector(path.lateral, -fraction * fraction)
      camera.position.copy(controls.target).addScaledVector(path.forward, -distance)
    }
    return true
  }
  return { move, reset }
}
