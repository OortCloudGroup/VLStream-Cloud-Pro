import * as THREE from 'three'
import { animate, batch, disposeGeometry, Kit } from '../primitives/core.js'
import { syncWaterTheme } from '../waterSystem.js'
import { pondPose } from '../siteView.js'
import { getInspection } from './catalog.mjs'
import { interior, isInterior } from './interiors.js'
import { exterior } from './outdoors.js'
import { activities, buildActivity } from './activities.js'

const rural = new Set(['barn', 'coop', 'greenhouse', 'hatchery', 'orchard', 'solarPond', 'tea', 'lake',
  'wind', 'river', 'dam', 'solar', 'silo', 'sluice', 'filters', 'screen', 'treatment', 'tanks', 'substation'])

// A cylindrical far field sits *behind* the geometry. Rotate the camera and
// the landscape stays on the horizon. Only the section requests these maps.
function horizon(k, place) {
  const wild = rural.has(place), radius = wild ? 31 : 17, h = Math.PI * radius / 6
  const geometry = new THREE.CylinderGeometry(radius, radius, h, 80, 1, true)
  const uv = geometry.attributes.uv
  for (let i = 0; i < uv.count; i++) uv.setX(i, 4 * uv.getX(i) + 0.37)
  const far = k.mesh(geometry, wild ? 'fieldView' : 'gardenView', 0, h * (wild ? 0.17 : 0.33), 0)
  far.userData.keep = true
  far.castShadow = far.receiveShadow = false
  far.renderOrder = -15
}

// Keep the lens within the work area. On tall viewports widening the field
// of view avoids retreating through the canopy, ceiling or wall behind it.
const minimumFrameAspect = 1.07
export function inspectionZoom(aspect) {
  return THREE.MathUtils.clamp(aspect / minimumFrameAspect, 0.48, 1)
}

export function inspectionPose(root, shot, mode, aspect) {
  const close = mode === 'detail'
  const target = new THREE.Vector3(...(close ? shot.target : shot.center ?? [0, 1, 0]))
  const from = new THREE.Vector3(...(close ? shot.angle ?? [0.23, 0.46, 1] : shot.view ?? [0.32, 0.29, 1]))
  const range = close ? shot.distance : shot.range ?? 4.28
  const distance = range * Math.max(1, (close ? 1.28 : 1.17) / Math.max(minimumFrameAspect, aspect))
  const position = from.setLength(distance).add(target)
  return { position: root.localToWorld(position), target: root.localToWorld(target) }
}

// The operator is already working in the overview. Only the alternate
// metre-scale surroundings of the two preset cameras are built on demand.
export function buildInspection(entry, context, anchor) {
  const root = new THREE.Group()
  root.name = 'inspection:' + entry.entityId
  if (anchor) {
    anchor.getWorldPosition(root.position)
    anchor.getWorldQuaternion(root.quaternion)
  }
  const indoor = isInterior(entry.place)
  const animators = [], waters = []
  const ctx = { ...context, action: entry.action, waterScale: 4.6, addAnimator: fn => animators.push(fn) }
  const k = new Kit(ctx, root)
  function dispose() {
    disposeGeometry(root)
    animators.length = waters.length = 0
  }
  try {
    horizon(k, entry.action === 'ring' ? 'park' : entry.place)
    if (indoor) interior(k, entry.place, entry.action)
    else exterior(k, entry.place, entry.action)
    const { shot } = buildActivity(k, entry)
    const key = new THREE.PointLight('#ffead0', 0, 9, 2)
    key.position.set(-0.8, 3.35, 1.53)
    root.add(key)
    animate(ctx, 'work light', () => {
      key.intensity = ctx.themeId === 'night' ? 22 : indoor ? 7 : 0
    })
    batch(root, ctx, false)
    root.traverse(node => { if (node.isWater) waters.push(node) })
    root.updateMatrixWorld(true)
    const pose = (mode, aspect) => inspectionPose(root, shot, mode, aspect)
    function paint(theme, sunDir) {
      ctx.themeId = theme
      for (const water of waters) syncWaterTheme(water, theme, sunDir)
    }
    function update(dt, elapsed, camera) {
      for (const animate of animators) animate(dt, elapsed, camera)
    }
    return { root, pose, indoor, paint, update, animators, dispose }
  } catch (error) {
    dispose()
    throw error
  }
}

export function locateInspection(site) {
  const entry = getInspection(site.recipe.id)
  if (!entry || ('work' in site && !site.work)) return null
  const model = site.models.find(m => m.userData.entityId === entry.entityId && m.userData.pickable)
  if (!model) return null
  if (entry.action === 'pond') {
    const anchor = model.userData.pondStation
    if (!anchor) return null
    return { entry, anchor, marker: [-1.77, 6, 2],
      pose: (mode, aspect) => pondPose(anchor, mode === 'detail' ? 'pond-crabs' : 'pond-work', aspect) }
  }
  if (!activities[entry.action]) return null
  const { work } = site
  const marker = work ? work.focus.toArray() : [0, 0, 0]
  let section
  return {
    entry, marker, anchor: work?.root ?? model,
    open(scene) {
      if (!section) {
        section = buildInspection(entry, site.ctx, work?.root ?? model)
        scene.add(section.root)
      }
      section.root.visible = true
      site.root.visible = false
      return section
    },
    close() {
      if (section) section.root.visible = false
      site.root.visible = true
    },
    pose: (mode, aspect) => section.pose(mode, aspect),
    dispose: () => section?.dispose(),
  }
}
