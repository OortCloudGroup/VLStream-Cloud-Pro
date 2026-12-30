import { each, grid, TAU } from './core.js'
import { occupant } from './occupants.js'
import { vehicle } from './props.js'

function lane(k, w, z, direction = 1) {
  const run = k.part('lane markings', 0, 0.536, z)
  if (direction < 0) run.parent.rotation.y = Math.PI
  for (const side of [-1, 1]) run.box(0, 0, side * 3.36, w, 0.033, 0.19, 'gas')
  each(Math.max(1, Math.round(w / 29)), (_, f) => {
    const x = f * w
    run.box(x, 0, 0, 4, 0.04, 0.42, 'marking')
    for (const side of [-1, 1]) run.box(x + 1.49, 0, side * 0.61, 1.83, 0.04, 0.44, 'marking').rotation.y = side * 0.79
  })
}

function barrier(kit, x, z, sign) {
  const k = kit.part('entry barrier', x, 0.53, z)
  k.parent.rotation.y = sign * Math.PI / 2
  k.box(-3.1, 0.18, 0, 1.8, 0.35, 7.4, 'hazard')
  k.box(-3.1, 1.38, 0, 1.21, 2.36, 1.34, 'gas')
  k.cyl(-3.1, 2.68, 0, 0.28, 0.28, 0.33, 'beaconGreen')
  k.box(-0.25, 2.29, 0.65, 5.74, 0.28, 0.27, 'ivory')
  each(6, (_, f) => k.box(-0.25 + f * 5.32, 2.29, 0.65, 0.43, 0.31, 0.29, 'fire'))
  k.box(-3.04, 1.89, -2.24, 0.24, 3.28, 0.24, 'metal')
  k.box(-3.04, 3.46, -2.24, 0.64, 0.53, 1.12, 'ivory').rotation.x = 0.23
  k.box(-3.04, 3.34, -1.68, 0.48, 0.34, 0.13, 'dark')
}

function refuge({ w, d, h, blastDoors }, kit) {
  kit.box(0, 0.41, 0, w * 0.97, 0.18, d * 0.95, 'granite')
  const rear = -d * 0.46
  kit.box(0, h * 0.28, rear, w * 0.96, 0.55 * h, 2.1, 'concrete')
  kit.box(0, h * 0.55, rear, w * 0.96, 0.28, 2.3, 'plinth')
  each(blastDoors, (_, f) => {
    const gate = kit.part('reinforced doors', f * w * 0.89, 0.53, rear + 1.14)
    const width = Math.min(8, w / blastDoors * 0.29)
    gate.box(0, h * 0.29, 0, width * 2.5, 0.6 * h, 0.88, 'plinth')
    gate.box(0, 0.61 * h, 0.5, width * 2.45, 0.64, 0.38, 'hazard')
    gate.box(0, 0.72 * h, 0, 3.2, 0.86, 0.4, 'beaconGreen')
    gate.box(0, 0.013, 4.8, width * 2.25, 0.06, 5.5, 'hazard')
    for (const s of [-1, 1]) {
      const leaf = gate.part('steel leaf', s * width * 0.52, 0, 0.7)
      leaf.box(0, h * 0.26, 0, width, 0.52 * h, 0.76, 'steel')
      each(4, (_, pos) => leaf.box(pos * width, h * 0.26, 0.38, 0.21, 0.51 * h, 0.35, 'plinth'))
      for (const y of [1.35, 3.16]) leaf.box(0, y, 0.52, width, 0.24, 0.28, 'metal')
      leaf.ring(-s * 1.75, 2.1, 1.1, 0.87, 0.87, 0.115, 'fire').rotation.x = Math.PI / 2
      leaf.box(-s * 1.75, 2.1, 1.1, 1.75, 0.17, 0.18, 'fire')
      leaf.box(-s * 1.75, 2.1, 1.1, 0.17, 1.75, 0.18, 'fire')
      leaf.cyl(-s * 1.75, 2.1, 0.8, 0.27, 0.27, 0.93, 'metal').rotation.x = Math.PI / 2
    }
    occupant(gate, -1.15, 0.05, 3.75, 2.76, 1.65, 'technician')
  })
  // Keep the centre aisle clear for the high-level ventilation corridor.
  for (const side of [-1, 1]) {
    kit.box(0, 0.516, side * d * 0.128, w * 0.95, 0.023, 1.54, '#46867a')
    each(4, (_, f) => {
      const x = f * w * 0.9
      kit.box(x, 3, side * d * 0.164, 1.61, 5.31, 1.61, 'concrete')
      kit.box(x, 1.83, side * d * 0.164, 1.65, 0.98, 1.65, 'hazard')
      kit.box(x, 5.7, side * d * 0.164, 5.2, 0.21, 0.48, 'lamp')
      const store = kit.part('emergency supplies', x, 0.51, side * d * 0.269)
      store.box(0, 0.032, 0, w * 0.19, 0.053, 9.1, 'plinth')
      each(3, (i, q) => {
        store.box(q * w * 0.18, 0.96, 0, 6.93, 1.8, 4, i === 2 ? 'steel' : '#628776')
        for (const s of [-1,1]) store.box(q * w * 0.18 + s * 1.82, 0.96, 0, 0.28, 1.88, 4.04, 'trim')
      })
    })
    each(3, (_, f) => kit.box(f * w * 0.89, 0.54, side * d * 0.174, 0.26, 0.08, d * 0.18, 'gas'))
  }
  lane(kit, w * 0.94, d * 0.387)
}

function fireEngineBay({ w, d, h, bays }, k) {
  const width = w * 0.94 / bays
  k.box(0, 0.41, 0, w * 0.97, 0.18, d * 0.95, 'concrete')
  k.box(0, h * 0.4, -d * 0.465, w * 0.96, h * 0.8, 1.47, 'fire')
  k.box(0, h * 0.82, -d * 0.465, w * 0.977, 0.46, 2.12, 'trim')
  each(bays, (i, f) => {
    const x = f * w * 0.94
    const bay = k.part('rescue engine bay', x, 0.51, 0)
    bay.box(0, 0.013, 0.5, width * 0.82, 0.09, d * 0.76, 'plinth')
    bay.box(0, 0.052, d * 0.34, width * 0.78, 0.085, 2.21, 'hazard')
    bay.box(0, 3.86, -d * 0.443, width * 0.77, 7.7, 1.21, 'rackGrille')
    bay.box(0, h * 0.69, -d * 0.441, width * 0.54, 0.32, 1.42, 'lamp')
    for (const side of [-1, 1]) {
      bay.box(side * width * 0.38, 0.087, 0.5, 0.32, 0.09, d * 0.75, 'gas')
      bay.box(side * width * 0.458, 3.63, 0, 0.66, 7.16, 1.5, 'fire')
      bay.box(side * width * 0.458, 1.7, 0, 0.74, 1.19, 1.57, 'hazard')
    }
    if (i % 3 !== 2) {
      const engine = bay.part('parked engine', 0, 0.075, 0)
      engine.parent.scale.setScalar(1.86)
      engine.parent.rotation.y = -Math.PI / 2
      vehicle(engine, 'fireTrucks')
    } else {
      grid(3, 2, width * 0.62, d * 0.51, (px, pz) => {
        bay.cyl(px, 0.79, pz, 2.2, 2.21, 1.45, 'ivory')
        bay.cyl(px, 1.55, pz, 0.94, 0.94, 0.12, 'fire')
      })
      occupant(bay, 0, 0.12, 9, 2.41, 1.64, 'technician')
    }
  })
}

export function spiralGarage({ w, d, h, turns = 4, stands = [] }, kit) {
  const cx = w * 0.27, rx = w * 0.215, rz = d * 0.46
  const floor = h / turns, deckX = -w * 0.22, deckW = w * 0.53
  const paint = ['ivory', '#3d6686', '#9a4950', 'ivory', 'ink', '#677c8f']
  for (let level = 0; level <= turns; level++) {
    const y = floor * level
    const deck = kit.part('parking floor', deckX, y, 0)
    deck.box(0, 0.22, 0, deckW, 0.44, d * 0.9, 'concrete')
    deck.box(0, 0.452, 0, deckW - 1.5, 0.024, d * 0.872, 'asphalt')
    for (const s of [-1, 1]) {
      const end = s * d * 0.445
      const entry = !level && s === 1, len = entry ? deckW * 0.756 : deckW
      const offset = (len - deckW) / 2
      deck.box(offset, 0.756, end, len, 0.89, 0.75, '#abbbbc')
      deck.box(offset, 1.249, end, len, 0.121, 0.806, 'cobalt')
      deck.box(offset, 1.456, end, len, 0.122, 0.369, 'metal')
      each(7, (_, f) => deck.box(offset + f * len, 0.997, end, 0.243, 1.08, 0.288, 'steel'))
      if (entry) {
        const px = deckW * 0.354
        deck.box(px, 0.104, end + 3.27, deckW * 0.214, 0.313, 7.343, 'asphalt').rotation.x = 0.059
        deck.box(px, floor - 0.581, end, deckW * 0.251, 0.803, 1.81, 'cobalt')
        for (const side of [-1, 1]) {
          deck.box(px + side * 4.23, floor - 0.426, end + 0.931, 4.32, 0.3, 0.153, 'lamp')
          deck.box(px + side * 7.69, 0.676, end + 1.71, 0.456, 1.173, 5.22, 'hazard')
        }
      }
      if (level === turns) continue
      each(5, (i, f) => {
        const x = f * deckW * 1.18
        if (entry && i === 3) return
        deck.box(x, floor / 2, end * 0.962, 1.146, floor, 1.083, 'metal')
        deck.box(x, 1.161, end * 0.962, 1.166, 1.118, 1.101, 'hazard')
        deck.box(x, floor - 0.095, end * 0.769, 8.7, 0.107, 0.514, 'lamp')
      })
    }
    deck.box(-deckW / 2, 0.863, 0, 0.748, 1.251, d * 0.896, 'metal')
    for (const sign of [-1, 1]) {
      const rear = deck.part('end row', 0, 0, sign * d * 0.36)
      each(10, (i, f) => {
        const x = f * deckW * 0.907
        rear.box(x - 3.25, 0.484, 0, 0.16, 0.027, 8.18, 'marking')
        if ((i + 3 * level + sign + 1) % 4 > 1 || (!level && sign === 1 && i > 6)) return
        const car = rear.part('vehicle', x, 0.469, 0)
        car.parent.rotation.y = sign * Math.PI / 2
        car.parent.scale.setScalar(1.46)
        vehicle(car, 'cars', paint[(i + 2 * level + sign + 1) % paint.length])
      })
    }
    for (const [i, p] of stands.entries()) {
      const stall = deck.part('bay', p.x - deckX, 0.477, p.z)
      for (const s of [-1, 1]) stall.box(s * 3.009, 0.012, 0, 0.171, 0.028, 8.42, 'marking')
      stall.box(0, 0.014, -4.135, 6.18, 0.039, 0.167, 'marking')
      if (!level || ((level * 5 + i) % 3 === 0)) continue
      const car = stall.part('vehicle')
      car.parent.rotation.y = -Math.PI / 2
      car.parent.scale.setScalar(1.45)
      vehicle(car, 'cars', paint[(level + i) % paint.length])
    }
    lane(deck, deckW - 3, 2.5, level % 2 ? -1 : 1)
    kit.box(w * 0.072, y + 0.226, 0, w * 0.062, 0.419, 12, 'concrete')
    kit.box(w * 0.072, y + 0.444, 0, w * 0.062, 0.029, 10.61, 'asphalt')
  }
  const point = (u, v) => [
    cx - rx * (0.6 + v * 0.4) * Math.cos(u * TAU * turns),
    0.459 + u * h,
    rz * (0.6 + v * 0.4) * Math.sin(u * TAU * turns),
  ]
  kit.surface(turns * 48, 1, point, 'asphalt')
  kit.surface(turns * 48, 1, (u, v) => point(u, 0.48 + 0.029 * v), 'gas')
  for (const side of [0, 1]) {
    const edge = (u, h) => {
      const [x, y, z] = point(u, side)
      return [x, y + h, z]
    }
    for (let i = 0; i < turns; i++) {
      const at = t => (i + (side ? 0.028 + t * 0.944 : t)) / turns
      kit.surface(48, 1, (t, v) => edge(at(t), -0.52 + 1.77 * v), 'concrete')
      kit.surface(48, 1, (t, v) => edge(at(t), 1.25 + 0.24 * v), 'cobalt')
      if (side) each(12, (j, f) => {
        const u = at(f + 0.5)
        kit.rod(edge(u, 1.493), edge(u + 0.029 / turns, 1.493), 0.098, j % 2 ? 'lamp' : 'ivory')
      })
    }
  }
  each(12, (_, f) => {
    const a = f * TAU
    kit.cyl(cx + rx * 0.611 * Math.cos(a), h / 2, rz * 0.611 * Math.sin(a), 0.67, 0.711, h, 'metal', 12)
  })
  kit.box(cx, h * 0.536, 0, w * 0.114, h * 1.072, d * 0.212, 'glassRoof')
  kit.box(cx, h * 1.075, 0, w * 0.12, 0.74, d * 0.216, 'metal')
}

export function parkingGarage(p, k) {
  const { w, d, h, stalls = 20, variant } = p
  if (variant === 'shelter') return refuge(p, k)
  if (p.bays && k.ctx.industryId === 'gov-public') return fireEngineBay(p, k)
  const surface = variant === 'surface'
  k.box(0, 0.41, 0, w * 0.97, 0.18, d * 0.95, surface ? 'asphalt' : 'plinth')
  if (surface && p.stands?.length) {
    for (const { x, z } of p.stands) {
      k.box(x, 0.521, z, 9.2, 0.042, 5.9, '#445863')
      for (const s of [-1, 1]) k.box(x, 0.553, z + s * 2.87, 9.2, 0.035, 0.21, 'marking')
      k.box(x - 4.32, 0.6, z, 0.24, 0.2, 5.8, 'gas')
    }
    const lines = [...new Set(p.stands.map(b => b.z))].sort((a,b) => a - b)
    lines.slice(1).forEach((z, i) => lane(k, w * 0.92, (z + lines[i]) / 2, i % 2 ? -1 : 1))
    return
  }
  // Match the dimensions of the parked cars to the painted stalls and
  // leave a full drive aisle between each pair of rows.
  const cols = Math.ceil(Math.sqrt(stalls * w / d * 2.16)), rows = Math.ceil(stalls / cols)
  const bw = w * 0.87 / cols, bd = d * 0.85 / rows
  const depth = bd * 0.64, stripe = Math.min(0.28, bw * 0.034)
  const scale = Math.min(bw / 4.43, depth / 6.12, surface ? 1.58 : 2.4)
  const paint = ['ivory', 'steel', '#723a3e', 'ivory', 'cobalt', '#669293', 'ink']
  grid(rows, cols, bw * cols, bd * rows, (x, z, row, col) => {
    const index = row * cols + col, ev = !surface && col < 3
    if (index >= stalls) return
    const bay = k.part('marked stall', x, 0.514, z - bd * 0.16)
    bay.box(0, 0, 0, bw - stripe, 0.027, depth, ev ? '#26776e' : '#505e69')
    for (const s of [-1, 1]) bay.box(s * bw * 0.49, 0.029, 0, stripe, 0.042, depth, 'marking')
    bay.box(0, 0.03, -depth * 0.49, bw, 0.045, stripe, 'marking')
    bay.box(0, 0.15, -depth * 0.4, bw * 0.59, 0.31, 0.39, 'hazard')
    if ((row * 13 + col * 11) % 7 < 5) {
      const car = bay.part('parked', 0, 0.064, -depth * 0.017)
      car.parent.rotation.y = index % 5 === 0 ? Math.PI / 2 : -Math.PI / 2
      car.parent.scale.setScalar(scale)
      vehicle(car, 'cars', paint[(row * 3 + col * 5) % paint.length])
    }
    if (ev) {
      bay.box(0, 1.91, -depth * 0.46, 1.26, 3.82, 0.83, 'ivory')
      bay.box(0, 2.36, -depth * 0.46 + 0.46, 1, 0.83, 0.15, 'display')
      bay.box(0, 3.99, -depth * 0.46, 1.18, 0.18, 0.76, 'beaconGreen')
    }
    if (!surface && col % 4 === 0) {
      const sx = -bw / 2, sz = -depth * 0.32
      bay.box(sx, h * 0.295, sz, 1.36, h * 0.59, 1.36, 'concrete')
      bay.box(sx, 1.6, sz, 1.41, 1.1, 1.41, 'hazard')
      bay.box(sx, 3.9, sz, 1.47, 1.72, 1.47, row % 2 ? 'cobalt' : '#258a7d')
      bay.box(sx, h * 0.6, sz, 5.76, 0.21, 0.48, 'lamp')
    }
    if (!col) lane(k, w * 0.83, z + bd * 0.334, row % 2 ? 1 : -1)
  })
  for (const side of [-1, 1]) {
    k.box(side * w * 0.46, 0.537, 0, w * 0.036, 0.055, d * 0.91, '#518883')
    each(10, (_, f) => k.box(side * w * 0.46, 0.583, f * 15 + d * 0.21, w * 0.036, 0.056, 0.68, 'marking'))
  }
  if (!surface) {
    barrier(k, w * 0.44, d * 0.21, 1)
    barrier(k, -w * 0.44, -d * 0.06, -1)
    occupant(k, w * 0.46, 0.59, d * 0.12, 1.2, 1.54, 'technician')
    k.box(0, h * 0.44, -d * 0.477, w * 0.93, 1.36, 1.72, 'rackGrille')
    k.box(0, h * 0.44, -d * 0.457, w * 0.92, 0.35, 0.35, 'fire')
  }
}
