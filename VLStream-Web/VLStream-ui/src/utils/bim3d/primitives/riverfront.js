import * as THREE from 'three'
import { each, TAU } from './core.js'
import { occupant } from './occupants.js'
import { plantReeds } from '../vegetation.js'

const sides = [-1, 1]
const deckLevel = 2.4
const embankmentHeight = p => Math.max(deckLevel + 0.29, Math.min(6.7, p.h * 0.305))

// These two stations feature long horizontal elements. Placing the fittings in
// metres avoids stretching a lifebuoy into an ellipse when the bank gets wider.
function guard(k, x, y, z, length, across = false, height = 1.5) {
  if (length <= 0) return
  const edge = k.part('safety rail', x, y, z)
  if (across) edge.parent.rotation.y = Math.PI / 2
  const n = Math.ceil(length / 3)
  for (const h of [0.53, 1]) edge.box(0, height * h, 0, length, 0.091, 0.12, 'rim')
  each(n + 1, i => edge.box((i / n - 0.5) * length, height / 2, 0, 0.124, height, 0.12, 'metal'))
  edge.box(0, 0.094, 0, length, 0.19, 0.17, 'plinth')
}

function rescuePost(k, x, y, z, big) {
  const ring = k.part('rescue point', x, y, z)
  if (big) ring.parent.scale.setScalar(1.28)
  ring.box(0, 1.76, 0, 0.213, 3.52, 0.24, 'metal')
  ring.box(0, 2.04, 0, 2.51, 2.54, 0.36, '#13767e')
  ring.box(0, 3.41, 0.21, 2.78, 0.14, 0.93, 'ivory')
  ring.box(0, 3.22, 0.56, 2.12, 0.09, 0.21, 'lamp')
  ring.ring(0, 2, 0.45, 0.91, 0.91, 0.242, 'quayOrange').rotation.x = Math.PI / 2
  each(4, i => {
    const a = i * TAU / 4 + TAU / 8
    ring.cyl(Math.sin(a) * 0.91, 2 + Math.cos(a) * 0.91, 0.45, 0.251, 0.251, 0.33, 'ivory', 12).rotation.z = Math.PI / 2 - a
  })
  for (const r of [0.352, 0.422, 0.492]) ring.ring(0, 2, 0.29, r, r, 0.049, '#ddc293').rotation.x = Math.PI / 2
}

function light(k, x, y, z, height, solar = false) {
  k.cyl(x, y + height / 2, z, 0.127, 0.185, height, 'steel')
  k.cyl(x, y + 0.47, z, 0.284, 0.312, 0.98, 'plinth')
  k.box(x, y + height, z + 1, 0.19, 0.18, 2.1, 'metal')
  k.box(x, y + height - 0.11, z + 2, 1.05, 0.24, 1.71, 'lamp')
  if (solar) {
    k.box(x, y + height + 0.11, z - 0.27, 0.89, 0.79, 0.21, 'metal')
    k.box(x, y + height + 0.85, z - 0.48, 2.33, 0.15, 2.11, 'solarPanel').rotation.x = 0.44
  }
  k.mesh(new THREE.PlaneGeometry(20, 15).rotateX(-Math.PI / 2), 'streetPool', x, y + 0.09, z + 3)
}

export function riversideWalk(k, p) {
  k.parent.scale.setScalar(1)
  const { w, d } = p, top = embankmentHeight(p), height = top - deckLevel
  const front = d / 2, path = -d * 0.29
  const walk = Math.max(7, d * 0.28)
  const steps = Math.ceil(height / 0.245)
  const run = (d - walk - 5.2) / steps
  const heightStep = height / steps
  const ledge = -front + walk
  k.box(0, top / 2 - 1.12, -front + walk / 2, w, top + 2, walk, 'damConcrete')
  k.box(0, top - 0.201, -front + walk / 2, w, 0.401, walk, 'granite')
  // Planting between the promenade and a series of short landings.
  for (const side of sides) {
    const x = side * w * 0.286
    k.box(x, top + 0.3, -front + 1.76, w * 0.31, 0.63, 3.21, 'trim')
    k.box(x, top + 0.66, -front + 1.76, w * 0.306, 0.15, 2.76, 'soil')
    each(Math.ceil(w * 0.11), (i, f) => {
      const plant = k.mesh(new THREE.IcosahedronGeometry(1, 1), i % 2 ? '#73904e' : '#6c8942',
        x + f * w * 0.305, top + 0.79, -front + 1.77)
      plant.scale.set(1.87, 0.43 + Math.sin(34 * i) * 0.25, 1.24)
    })
    k.box(x, top + 0.48, -front + 3.69, w * 0.3, 0.274, 1.22, 'timber')
    guard(k, x, top, ledge, w * 0.31)
  }
  // Keep an open landing opposite the sampling bridge.
  each(steps, i => {
    const z = ledge + (i + 0.5) * run, y = top - heightStep * (i + 1)
    k.box(0, y / 2 - 1.27, z, w - 0.13, y + 2.54, run + 0.01, 'concrete')
    k.box(0, y - 0.01, z, w, 0.048, run, 'granite')
    if (i % 4 === 1) {
      for (const side of sides) {
        const x = side * w * 0.302
        k.box(x, y + 0.286, z, w * 0.278, 0.571, run * 0.98, 'plinth')
        k.box(x, y + 0.642, z + run * 0.23, w * 0.28, 0.13, run * 0.54, 'timber')
        k.box(x, y + 0.486, z + run * 0.504, w * 0.268, 0.063, 0.041, 'lamp')
        each(Math.ceil(w * 0.16), (j, f) => {
          const tuft = k.mesh(new THREE.IcosahedronGeometry(1, 1), j % 4 ? '#658044' : '#97a457',
            x + f * w * 0.277, y + 0.656, z - 0.211 * run)
          tuft.scale.set(1.28, 0.38 + 0.16 * Math.sin(i * 2.2 + j * 5), run * 0.349)
        })
      }
    }
    if (i % 2 === 1) k.box(0, y - 0.12, z + run / 2, w * 0.185, 0.08, 0.058, 'lamp')
  })
  k.box(0, deckLevel - 2.52, front - 2.61, w, 5, 5.27, 'damConcrete')
  k.box(0, deckLevel - 0.129, front - 2.61, w, 0.257, 5.27, 'dockBoards')
  const gap = p.bridgeX == null ? 0 : Math.min(5.45, w * 0.13)
  const mid = THREE.MathUtils.clamp(p.bridgeX ?? 0, -w / 2 + gap, w / 2 - gap)
  for (const side of sides) {
    const len = w / 2 - gap / 2 - side * mid
    guard(k, mid + side * (gap + len) / 2, deckLevel, front - 0.29, len)
    const x = side * w * 0.101
    for (const t of [0, 0.5, 1]) k.box(x, top - height * t + 0.77, ledge + t * run * steps, 0.19, 1.54, 0.19, 'metal')
    k.rod([x, top + 1.51, ledge], [x, deckLevel + 1.51, ledge + run * steps], 0.095, 'metal')
  }
  const sections = Math.max(2, Math.round(w / 27))
  each(sections, (i, f) => {
    const x = f * w
    light(k, x, top, path - 0.84, p.h * 0.54, true)
    if (i % 2 === 0 || sections < 3) rescuePost(k, x + 3.22, top, ledge - 1.42, true)
    k.box(x, deckLevel - 0.6, front + 0.28, 0.81, 2.8, 0.67, 'ink')
    if (i % 2 && Math.abs(x - mid) > 7) rescuePost(k, x, deckLevel, front - 2.44)
  })
  occupant(k, w * 0.167, top, ledge - 1.82, -1.03, 1.51, 'technician')
  occupant(k, -w * 0.24, deckLevel, front - 1.87, 0.91, 1.48, 'visitor', 1)
}

export function telemetryPier(k, p) {
  k.parent.scale.setScalar(1)
  const { w, d, h } = p
  const width = Math.min(w * 0.52, 16.5), length = Math.min(13.82, d * 0.35)
  const nose = length / 2, edge = width / 2, back = p.landingZ ?? -d / 2
  const distance = -nose - back, z = back + distance / 2
  const level = deckLevel
  const landing = k.part('instrument platform', 0, level, 0)
  landing.box(0, -0.48, 0, width, 0.81, length, 'steel')
  landing.box(0, -0.11, 0, width, 0.22, length, 'dockBoards')
  landing.box(0, -0.51, z, 4.88, 0.87, distance + 0.15, 'metal')
  landing.box(0, -0.085, z, 4.94, 0.17, distance + 0.12, 'dockBoards')
  for (const s of sides) {
    guard(landing, s * (edge - 0.23), 0, 0, length - 0.19, true)
    guard(landing, s * 2.34, 0, z, distance, true)
    guard(landing, s * (edge + 2.28) / 2, 0, -nose + 0.11, edge - 2.28)
    landing.box(s * 2.31, 0.124, z, 0.29, 0.21, distance, 'gas')
    const n = Math.max(2, Math.ceil(distance / 8))
    each(n, i => {
      landing.cyl(s * 1.97, -3.96, back + (i + 0.3) / n * distance, 0.31, 0.38, 7.3, 'steel')
      landing.box(s * 2.33, 1.51, back + (i + 0.3) / n * distance, 0.31, 0.24, 0.74, 'lamp')
    })
    for (const t of sides) {
      landing.cyl(s * (edge - 0.95), -4.08, t * (nose - 0.81), 0.45, 0.59, 7.69, 'damConcrete')
      landing.box(s * (edge - 0.52), -0.5, t * (nose - 0.81), 1.07, 0.63, 1.43, 'hazard')
      landing.rod([s * (edge - 0.95), -2.8, t * (nose - 0.81)], [s * (edge - 3.16), -0.66, t * (nose - 0.81)], 0.13, 'metal')
    }
  }
  guard(landing, -1.19, 0, nose - 0.16, width - 2.73)
  rescuePost(landing, -edge + 1.87, 0, nose - 0.73)
  const pole = landing.part('telemetry mast', -0.97, 0, -0.92)
  const height = Math.min(h * 0.65, 22)
  pole.box(0, 0.157, 0, 1.89, 0.31, 1.73, 'concrete')
  pole.cyl(0, height / 2, 0, 0.18, 0.39, height, 'metal')
  for (const y of [0.38, 0.74, height * 0.36, height * 0.63, height * 0.89]) pole.cyl(0, y, 0, 0.49, 0.5, 0.25, 'steel')
  for (const s of sides) {
    pole.rod([0, height - 1.95, 0], [s * 3.36, height, 0], 0.11, 'metal')
    pole.box(s * 2.39, height, 0, 4.77, 0.3, 4.8, 'trim').rotation.x = 0.36
    pole.box(s * 2.39, height + 0.134, 0.081, 4.51, 0.11, 4.6, 'solarPanel').rotation.x = 0.36
  }
  pole.cyl(0, height + 2.74, -1.1, 0.075, 0.105, 6.56, 'metal')
  pole.box(0, height + 1.43, -1.11, 0.46, 1.48, 0.51, 'ivory')
  pole.cyl(0, height + 6.1, -1.1, 0.16, 0.21, 0.39, 'beaconRed')
  const arm = height * 0.634
  pole.rod([0, arm, 0], [6.45, arm, nose + 2.47], 0.207, 'metal')
  pole.rod([0, arm - 2.78, 0], [4.12, arm, (nose + 2.47) * 0.639], 0.14, 'steel')
  pole.cyl(6.45, arm - 0.21, nose + 2.47, 0.62, 0.67, 0.68, 'ivory')
  pole.cyl(6.45, arm - 0.58, nose + 2.47, 0.45, 0.45, 0.17, 'ink')
  const box = landing.part('weatherproof enclosure', edge - 1.73, 0, -nose * 0.61)
  box.box(0, 1.81, 0, 2.67, 3.62, 1.8, 'metal')
  box.box(0, 1.89, 0.98, 2.51, 3.29, 0.18, 'ivory')
  box.box(0, 3.78, 0, 3, 0.28, 2.24, 'trim')
  box.box(0.91, 2.19, 1.12, 0.16, 0.68, 0.11, 'dark')
  each(6, i => box.box(-0.21, 0.57 + i * 0.128, 1.09, 1.71, 0.07, 0.1, 'plinth'))
  const scale = Math.min(h * 0.427, 13.28), gauge = k.part('graduated staff', 3.34, 0, nose + 1.12)
  gauge.cyl(0, scale / 2 - 2, 0, 0.68, 0.77, scale + 4, 'steel')
  each(12, i => {
    const y = scale / 12 * (i + 0.5)
    gauge.box(0, y, 0.71, 2.04, scale / 12, 0.19, i % 2 ? 'ivory' : 'fire')
    each(4, j => gauge.box(-0.96 + (j ? 0.287 : 0.619), y - scale / 24 + (j + 0.5) * scale / 48, 0.837,
      j ? 0.574 : 1.238, 0.064, 0.069, i % 2 ? 'ink' : 'ivory'))
  })
  gauge.box(0, scale + 0.187, 0.37, 2.39, 0.381, 1.53, 'beaconAmber')
  for (const r of [1.33, 2.46, 3.19]) gauge.ring(0, 0.077, 0, r, r * 0.955, 0.047, 'netRipple')
  occupant(landing, edge - 1.86, 0.03, -nose * 0.61 + 2, Math.PI, 1.37, 'technician')
  light(landing, -edge + 0.64, 0, -nose + 0.76, 5.31)
}

export function lineBank(k, recipe, body) {
  const river = body.kind === 'river', reeds = [], bank = []
  let seed = recipe.terrain.elevationSeed
  const rand = () => (seed = (Math.imul(seed, 1664525) + 1013904223) >>> 0) / 4294967296
  // River banks continue through the visible edges. Keep the monitoring
  // platform, discharge channels, safety buoys and spillways clear.
  const protectedAreas = recipe.entities.filter(e => e.type !== 'levee_promenade')
  const bankLength = river ? body.w : (body.w + body.d) * 1.615
  each(Math.min(420, Math.floor(bankLength)), (i, f) => {
    const x = body.x + (river ? f * body.w : Math.cos(f * TAU) * body.w / 2)
    const z = body.z + (river ? -body.d / 2 : Math.sin(f * TAU) * body.d / 2)
    if (protectedAreas.some(e => Math.abs(e.x - x) < e.params.w / 2 + 1 && Math.abs(e.z - z) < e.params.d / 2 + 1)) return
    if (!river && recipe.entities.some(e => e.type === 'park_pavilion_bridge' &&
      Math.abs((x - e.x) * Math.sin(e.rot || 0) + (z - e.z) * Math.cos(e.rot || 0)) < e.params.d * 0.48)) return
    const v = rand(), width = 0.59 + 0.59 * Math.sin(i * 0.081)
    bank.push([x, z, 0.73 + v + width])
    for (let n = 0; n < 1 + width * 2; n++) {
      const px = x - 1.21 + rand() * 2.27, pz = z + 1.49 + 2.25 * rand() * width
      if (rand() > 0.33) reeds.push([px, -0.16, pz, 1.25 + 1.36 * rand() * width])
    }
  })
  if (reeds.length) plantReeds(k.parent, k.mats, reeds)
  if (!bank.length) return
  const rocks = new THREE.InstancedMesh(new THREE.IcosahedronGeometry(1, 0), k.mats.rock, bank.length)
  const pose = new THREE.Object3D()
  bank.forEach(([x,z,r], i) => {
    pose.position.set(x, -0.246, z + rand() * 2.24 - 0.22)
    pose.scale.set(r * 1.47, r * 0.57, r * 1.23)
    pose.rotation.set(rand() * 0.51, i * 2.2, rand() * 0.36)
    pose.updateMatrix()
    rocks.setMatrixAt(i, pose.matrix)
    rocks.setColorAt(i, new THREE.Color().setScalar(0.54 + rand() * 0.57))
  })
  rocks.name = 'riprap'
  rocks.castShadow = rocks.receiveShadow = true
  k.parent.add(rocks)
}

// Carry the location through to both entities without storing extra business
// objects. Never stretch the bridge past a moved or rotated embankment.
export function pierConnection(entity, entities) {
  const pier = entities.find(e => e.type === 'water_gauge_station' && !e.params.flood)
  const walk = entities.find(e => e.type === 'levee_promenade')
  if (!pier || !walk || pier.rot || walk.rot || Math.abs(pier.x - walk.x) > walk.params.w / 2 - 4) return
  const landingZ = walk.z + walk.params.d / 2 - pier.z
  if (landingZ > -pier.params.d * 0.3 || landingZ < -pier.params.d * 1.28) return
  if (entity === pier || (pier.id && entity.id === pier.id)) return { landingZ }
  if (entity === walk || (walk.id && entity.id === walk.id)) return { bridgeX: pier.x - walk.x }
}
