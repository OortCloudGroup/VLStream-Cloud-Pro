import * as THREE from 'three'
import { animate, batch, Kit } from '../primitives/core.js'
import { occupant } from '../primitives/occupants.js'
import { buildActivity } from './activities.js'
import { cone, sides, toolbox } from './tools.js'

// Small open bays at the face of closed buildings. The open side looks
// towards the work, and the rear wall keys the section into the facade.
function entrance(k, kind) {
  const room = kind !== 'lobby'
  const depth = room ? 3.9 : 2.72
  const width = room ? 5.8 : 4.54
  const back = 1.4 - depth
  k.box(0, -0.082, 1.4 - depth / 2, width, 0.164, depth, room ? 'tile' : 'granite')
  k.box(0, -0.062, 1.51, width * 0.91, 0.082, 0.23, 'plinth')
  if (room) {
    k.box(0, 1.32, back, width, 2.64, 0.097, 'ivory')
    k.box(0, 1.41, back + 0.05, width, 0.152, 0.03, '#287e88')
    k.box(0, 2.61, back + 0.06, width, 0.14, 0.58, 'ink')
    k.box(0, 2.54, back + 0.13, width * 0.93, 0.05, 0.09, 'lamp')
  }
  for (const side of sides) {
    const x = side * (width / 2 - 0.056)
    k.box(x, 1.29, back, 0.114, 2.58, 0.189, 'steel')
    k.box(x, 0.19, back + depth / 2, 0.087, 0.38, depth, 'plinth')
    k.box(x, 0.77, back + depth * 0.34, 0.055, 0.79, depth * 0.68, 'guardGlass')
    k.box(x, 1.181, back + depth * 0.34, 0.065, 0.037, depth * 0.68, 'steel')
  }
}

// The waterline is intentionally open on the right: nets, probes and feed
// reach beyond the edge of the boards rather than passing through a floor.
function landing(k, kind) {
  const bridge = kind === 'bridge', wood = kind === 'pier'
  const width = bridge ? 2.52 : 2.18
  const depth = bridge ? 2.33 : 3.91
  const cx = bridge ? -0.14 : -width / 2
  k.box(cx, -0.068, 0, width, 0.136, depth, wood ? 'dockBoards' : 'rackGrille')
  for (const a of sides) {
    const x = cx + a * (width / 2 - 0.09)
    k.box(x, -0.155, 0, 0.109, 0.12, depth, 'steel')
    for (const b of sides) {
      k.cyl(x, -0.653, (depth / 2 - 0.111) * b, 0.078, 0.091, 1.25, wood ? 'wood' : 'steel', 10)
    }
  }
  if (bridge) {
    k.box(1.91, -0.065, -0.33, 3.26, 0.128, 1.48, 'steel')
  }
}

function foundation(k, kind, action) {
  if (!kind) return
  if (['lobby', 'room', 'booth'].includes(kind)) return entrance(k, kind)
  if (['pier', 'bridge', 'basin'].includes(kind)) return landing(k, kind)
  if (kind === 'charging' || kind === 'apron') {
    const bus = action === 'busCharge' || action === 'coach'
    const run = bus ? 13.1 : 9.5
    k.box(0, -0.096, -0.91, run, 0.192, 4.99, 'asphalt')
    for (const s of sides) {
      k.box(0, 0.004, -0.91 + s * 2.23, run - 0.28, 0.008, 0.064, 'marking')
      k.box(s * (run / 2 - 0.155), 0.004, -0.91, 0.062, 0.008, 4.52, 'marking')
    }
    if (kind === 'charging') {
      k.box(1.63, 0.007, -1.193, 5.348, 0.009, 2.42, '#317975')
      for (const x of [-2.66, -1.11]) k.cyl(x, 0.318, -0.29, 0.056, 0.064, 0.64, 'gas')
    }
  } else if (kind === 'bed' || kind === 'lawn' || kind === 'court') {
    const court = kind === 'court'
    k.box(0, -0.126, 0, 4.59, 0.252, court ? 2.46 : 4.37, court ? 'pitch' : 'grass')
    if (!court) k.box(-0.81, -0.027, 0, 1.13, 0.066, 4.46, 'paving')
  } else if (kind === 'crest') {
    k.box(1.58, -0.06, 0, 6.66, 0.128, 2.13, 'rackGrille')
    k.box(1.55, 0.012, 0.98, 6.58, 0.017, 0.091, 'gas')
    toolbox(k, -1.21, 0.51, '#b65e2c')
    occupant(k, -1.32, 0, -0.55, 1.84, 0.98, 'technician', 1)
  } else if (kind === 'channel') {
    k.box(0, -0.064, 0, 4.12, 0.128, 2.14, 'rackGrille')
  } else if (kind === 'walk') {
    if (action === 'walker') k.box(-0.795, -0.108, 0, 2.3, 0.216, 4.9, 'dockBoards')
    else if (action === 'boardwalk') k.box(-1.322, -0.107, -0.831, 2.28, 0.214, 4.47, 'dockBoards')
    else k.box(0, -0.109, 0, 4.44, 0.218, 2.16, 'dockBoards')
  } else if (kind === 'ramp') {
    k.box(0.25, -0.12, -0.42, 6.5, 0.24, 2.62, 'yard')
    k.box(0.25, 0.008, 0.82, 6.5, 0.016, 0.076, 'gas')
  } else if (kind === 'plant' || kind === 'works' || kind === 'solar') {
    const width = kind === 'solar' ? 9.1 : 6.13
    const center = kind === 'solar' ? 2.81 : 0.77
    // Fit the narrow first landing of the stepped riverside pump hall.
    const ledge = action === 'discharge'
    const depth = ledge ? 2.2 : 3.57
    const z = ledge ? -0.126 : -0.32
    k.box(center, -0.113, z, width, 0.226, depth, 'yard')
    if (kind === 'works') {
      for (const x of [-2.11, 3.52]) cone(k, x, 1.128)
    } else if (kind === 'plant') {
      for (const s of sides) k.box(center + s * 2.84, 0.004, z, 0.059, 0.008, depth - 0.38, 'gas')
    }
  }
}

export function mountActivity(context, models) {
  const p = context.workSite
  if (!p) return
  const { entry, host, scale } = p
  const model = models.find(m => m.userData.entityId === host.id && m.userData.pickable)
  if (!model) return
  if (entry.action === 'pond') {
    const root = model.userData.pondStation
    if (!root) return
    const pier = anchor => ({
      root: anchor, operator: anchor.parent.getObjectByName('pond keeper'),
      focus: new THREE.Vector3(-2.2, 1.8, 3.16), scale: anchor.parent.scale.x * 2,
    })
    const others = model.getObjectsByProperty('name', 'pond station').filter(node => node !== root).map(pier)
    return { ...pier(root), others }
  }

  // A child of the physical storey follows rotation, floor cuts and GLB
  // replacement. It never becomes a building, a roof or a device surface.
  const levels = model.userData.buildingData?.levels
  const level = levels?.findLast(l => l.bottom <= p.y + 0.05) ?? levels?.[0]
  const root = new THREE.Group()
  root.name = 'worksite:' + entry.action
  root.position.set(p.x, p.y - (level?.bottom ?? 0), p.z)
  root.rotation.y = p.yaw
  root.scale.setScalar(scale)
  const parent = level?.group ?? model
  parent.add(root)
  // Retire incidental background figures in the reserved bay. The crew
  // bringing tools, assisting a patient, etc. is built as a matched group.
  const center = root.getWorldPosition(new THREE.Vector3())
  const point = new THREE.Vector3()
  for (const other of models) other.traverse(node => {
    if (node.name === 'occupant' && node.getWorldPosition(point).distanceTo(center) < scale * 4.4) {
      node.visible = false
    }
  })
  const ctx = Object.assign(Object.create(context), {
    onSite: true, action: entry.action, quality: 'low', enableReflectiveWater: false, waterScale: 4.6,
  })
  const k = new Kit(ctx, root)
  foundation(k, p.base, entry.action)
  const { operator, shot } = buildActivity(k, entry)
  const focus = new THREE.Vector3(...(shot.center ?? [0, 0.98, 0]))
  const lamp = new THREE.PointLight('#ffe0b3', 0, 7.2 * scale)
  lamp.position.set(-0.96, 3.35, 1.92)
  root.add(lamp)
  const light = () => {
    lamp.intensity = ctx.themeId === 'night' ? 22 * scale * scale : 0
    lamp.visible = lamp.intensity > 0
  }
  light()
  animate(ctx, 'worksite lighting', light)
  batch(root, ctx, false)
  return { root, operator, focus, scale, shot }
}
