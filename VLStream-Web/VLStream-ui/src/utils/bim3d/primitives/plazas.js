import { each, TAU } from './core.js'
import { occupant } from './occupants.js'

// Ground-floor details are owned by the selected building. They disappear
// with it, share its rotation, and never introduce a second pickable model.
function promenade(k, w, d, y) {
  k.box(0, y - 0.16, 0, w, 0.32, d, 'granite')
  const bays = Math.max(2, Math.round(w / 8))
  each(bays, (i, f) => {
    k.box(f * w, y + 0.01, 0, 0.29, 0.024, d, 'plinth')
    if (i % 2) k.box(f * w, y + 0.027, 0, 0.12, 0.024, d - 2, 'lamp')
  })
  for (const side of [-1, 1]) {
    k.box(0, y + 0.012, side * (d / 2 - 1.25), w, 0.04, 0.63, 'plinth')
    k.box(0, y + 0.024, side * (d / 2 - 1.96), w, 0.04, 0.18, 'plinth')
  }
}

function garden(k, x, y, z, width, depth) {
  const island = k.part('raised border', x, y, z)
  const rx = width / 2, rz = depth / 2
  island.cyl(0, 0.22, 0, rx, rx, 0.44, 'plinth', 32).scale.z = rz / rx
  island.cyl(0, 0.47, 0, rx + 0.14, rx + 0.14, 0.14, 'timber', 32).scale.z = rz / rx
  island.cyl(0, 0.6, 0, rx - 0.57, rx - 0.65, 0.18, 'leaf', 32).scale.z = rz / rx
  each(15, i => {
    const angle = i * TAU / 15
    const cx = Math.cos(angle) * rx * 0.64, cz = Math.sin(angle) * rz * 0.63
    island.oval(cx, 0.8, cz, rx * 0.27, 0.49 + 0.16 * Math.cos(5 * i), rz * 0.27, i % 4 ? 'leaf' : 'leafLight')
    if (i % 3 === 0) island.oval(cx, 1.18, cz, 0.74, 0.27, 0.48, i % 2 ? '#b77464' : '#dec178')
  })
  island.ring(0, 0.35, 0, rx + 0.05, rz + 0.05, 0.086, 'lamp')
}

// Timber blades are separated so that their shadows follow the time of day.
function pergola(k, x, y, z, length, depth) {
  const shelter = k.part('shade walk', x, y, z)
  for (const side of [-1, 1]) {
    each(5, (_, f) => shelter.box(f * length * 1.12, 1.65, side * depth * 0.39, 0.21, 3.3, 0.25, 'metal'))
    shelter.box(0, 3.29, side * depth * 0.39, length, 0.32, 0.22, 'timber')
    shelter.box(0, 3.11, side * depth * 0.39, length - 0.6, 0.06, 0.14, 'lamp')
    shelter.box(side * length * 0.23, 0.42, 0, length * 0.38, 0.17, 0.74, 'timber')
    shelter.box(side * length * 0.23, 0.19, 0, length * 0.35, 0.38, 0.53, 'plinth')
  }
  each(Math.ceil(length / 0.55), (_, f) => {
    shelter.box(f * length, 3.55, 0, 0.33, 0.21, depth, 'timber').rotation.z = 0.25
  })
}

function walkers(k, w, y, d) {
  for (const [i, x, z, yaw] of [[1, 0.03, 0.11, 2.81], [2, 0.04, 0.12, 3.22], [3, -0.09, -0.18, -0.33],
    [0, -0.12, -0.14, 0.2], [4, 0.18, -0.08, -1.25], [5, 0.11, -0.03, 1.77]]) {
    occupant(k, w * x, y, d * z, yaw, i === 0 ? 0.91 : 1, 'visitor', i)
  }
}

export function courtGarden(k, w, d, offset, covered) {
  const court = k.part('pedestrian court', 0, 0.24, offset)
  promenade(court, w, d, 0)
  for (const s of [-1, 1]) {
    garden(court, w * s * 0.28, 0, -d * 0.18, w * 0.32, d * 0.3)
    if (!covered) pergola(court, w * s * 0.28, 0, d * 0.23, w * 0.31, Math.min(d * 0.17, 6))
    else garden(court, w * s * 0.28, 0, d * 0.2, w * 0.32, d * 0.24)
  }
  walkers(court, w, 0, d)
}

export function waterCourt(k, { w, d, sunken, baseY = 0, workBay }) {
  const r = Math.min(w, d) * 0.35
  for (const side of [-1, 1]) {
    const space = w / 2 - r * 1.3
    if (space > 8 && !(workBay && side * workBay.x > 0)) {
      const x = side * (w / 2 - space / 2)
      for (const end of [-1, 1]) garden(k, x, 0.3, end * d * 0.29, space * 0.75, d * 0.23)
      if (!sunken) pergola(k, x, 0.3, 0, space * 0.87, 4)
      occupant(k, x, 0.3, 2.94, side * 1.24, 1, 'visitor', 2 + side)
    }
    // Retaining walls and stepped access along the short ends of a sunken court.
    if (!sunken || baseY >= -0.3) continue
    const rise = -baseY - 0.3, count = Math.ceil(rise / 0.17)
    k.box(0, 0.3 + rise / 2, side * (d / 2 - 0.31), w, rise, 0.68, 'concrete')
    k.box(side * (w / 2 - 0.25), 0.3 + rise / 2, 0, 0.52, rise, d, 'concrete')
    k.box(0, 0.4 + rise, side * (d / 2 - 0.31), w, 0.2, 0.96, 'ivory')
    const run = Math.min(count * 0.36, w * 0.17)
    each(count, i => {
      const x = side * (w / 2 - run + (i + 0.5) * run / count)
      const h = rise * (i + 1) / count
      k.box(x, 0.3 + h / 2, 0, run / count + 0.01, h, 10, 'tile')
      if (!(i % 4)) k.box(x, 0.34 + h, 0, 0.12, 0.05, 9.7, 'lamp')
    })
    for (const z of [-5, 5]) {
      k.rod([side * (w / 2 - run), 1.28, z], [side * w / 2, 1.28 + rise, z], 0.065, 'metal')
      each(5, (_, f) => {
        const h = rise * (f + 0.5)
        k.cyl(side * (w / 2 - run * (0.5 - f)), 0.78 + h, z, 0.05, 0.05, 1.1, 'metal')
      })
    }
  }
}

export function openSquare(p, k) {
  if (!p.first) return
  const { w, d, entityId = '' } = p
  if (p.variant === 'stairs') {
    const count = Math.ceil(p.h / 0.17)
    each(count, i => {
      const h = (i + 1) * p.h / count
      k.box(0, h / 2, d * (0.5 - (i + 0.5) / count), w, h, d / count + 0.01, 'granite')
    })
    for (const sign of [-1, 1]) for (const offset of [0.22, 0.47]) {
      const x = sign * w * offset
      k.rod([x, 1.05, d / 2], [x, 1.05 + p.h, -d / 2], 0.087, 'metal')
      each(12, (_, f) => k.cyl(x, 0.55 + p.h * (0.5 - f), f * d, 0.061, 0.061, 1.12, 'metal'))
    }
    return
  }
  if (entityId.startsWith('gov-public-08-')) {
    // Fire training lanes stay empty of furniture.
    k.box(0, 0, 0, w, 0.3, d, 'asphalt')
    each(5, (_, f) => k.box(0, 0.16, f * d, w - 3, 0.04, 0.18, 'marking'))
    for (const s of [-1, 1]) {
      k.box(w * 0.37 * s, 0.16, 0, 0.37, 0.045, d * 0.8, 'gas')
      each(6, (_, f) => {
        const x = f * w * 0.74, z = s * d * 0.29
        k.cyl(x, 0.54, z, 0.064, 0.31, 0.78, 'orange', 8)
        k.cyl(x, 0.55, z, 0.17, 0.224, 0.16, 'ivory', 8)
      })
      occupant(k, s * 7, 0.16, s * 4, 1.57 * s, 1, 'technician', 1)
    }
    return
  }
  const dining = p.parasols || entityId.startsWith('smart-campus-06-')
  promenade(k, w, d, 0.16)
  for (const s of [-1, 1]) {
    if (dining) {
      const walk = k.part('edge trellis', s * (w / 2 - 4), 0.16, 0)
      walk.parent.rotation.y = Math.PI / 2
      pergola(walk, 0, 0, 0, d * 0.77, 4.8)
      occupant(k, s * (w / 2 - 7), 0.16, 0, 1.57 * s, 1, 'chef')
    } else {
      garden(k, w * s * 0.33, 0.16, -d * 0.14, w * 0.24, d * 0.37)
      pergola(k, w * s * 0.33, 0.16, d * 0.25, w * 0.23, 4.8)
    }
  }
  if (dining) return
  each(p.flagpoles || 0, (_, f) => {
    const x = f * w * 0.76, z = d * 0.39
    k.cyl(x, 0.42, z, 0.7, 0.96, 0.69, 'concrete')
    k.cyl(x, 5, z, 0.07, 0.17, 10, 'metal')
    k.surface(14, 2, (u, v) => [x + u * 3.72, 7.48 + v * 2.21 - u * 0.5, z + 0.32 * Math.sin(u * TAU * 1.4)], 'fire')
  })
  if (entityId.startsWith('gov-public-05-')) {
    k.cyl(0, 0.84, 0, 5.4, 5.8, 1.62, 'plinth', 32)
    for (const angle of [-0.75, 0.79]) {
      const loop = k.part('sculpture', 0, 6.05, 0)
      loop.parent.rotation.set(1.2, angle, 0.21)
      loop.ring(0, 0, 0, 2.28, 5.24, 0.46, 'metal')
    }
  }
  walkers(k, w, 0.16, d)
}
