import { animate, each, grid } from '../primitives/core.js'
import { bench, cart, cord, disc, enamel, handTool, label, orange, panel, rail, round, rubber, sides, teal, wheel } from './tools.js'
import { crate } from './harvest.js'
import { person } from './people.js'
import { suitcase } from './vehicles.js'

function carton(k, x, y, z, w = 0.531, h = 0.343, d = 0.476, color = '#bc905b') {
  k.box(x, y + h / 2, z, w - 0.006, h - 0.004, d - 0.004, color)
  k.box(x, y + h / 2, z, w * 0.141, h - 0.002, d, '#d4ac71')
  k.box(x, y + h - 0.001, z, 0.003, 0.002, d, '#987b53')
  label(k, x - w * 0.279, y + h * 0.61, z + d / 2, w * 0.273, h * 0.338)
}

function conveyor(k, length, x, z, h, belt = false) {
  bench(k, x, z, length, 0.71, h - 0.073, rubber)
  if (belt) k.box(x, h - 0.042, z, length, 0.084, 0.713, '#3c4446')
  else each(Math.floor(length / 0.073), (_, f) => disc(k, x + f * length, h - 0.035, z, 0.035, 0.682, 'metal'))
  for (const s of sides) {
    k.box(x, h - 0.089, z + s * 0.364, length, 0.156, 0.045, belt ? orange : 'steel')
    each(14, (_, f) => disc(k, x + f * length, h - 0.059, z + s * 0.391, 0.015, 0.015, 'metal', 'z', 6))
  }
}

function tote(k, x, y, z, i) {
  const color = i % 2 ? '#a1c5c5' : enamel
  round(k, x, y + 0.141, z, 0.588, 0.278, 0.447, 0.024, color)
  round(k, x, y + 0.294, z, 0.611, 0.042, 0.467, 0.014, '#366f84')
  k.box(x, y + 0.217, z + 0.218, 0.146, 0.043, 0.023, rubber)
  for (const s of sides) k.box(x + s * 0.198, y + 0.268, z + 0.234, 0.044, 0.073, 0.018, 'metal')
  label(k, x - 0.154, y + 0.119, z + 0.226, 0.165, 0.086)
}

function inbound(k, action) {
  const bonded = action === 'seal', cold = action === 'coldChain'
  for (const x of k.ctx.onSite ? [] : [-2.49, 0.88, 4.25]) {
    k.box(x, 1.379, -3.672, 3.358, 2.758, 0.418, cold ? enamel : 'corrugated')
    k.box(x, 1.204, -3.44, 2.673, 2.408, 0.156, cold ? '#c8dddd' : '#46545c')
    for (const s of sides) {
      k.box(x + 1.391 * s, 1.226, -3.32, 0.192, 2.452, 0.274, rubber)
      k.box(x + 1.378 * s, 0.297, -3.162, 0.139, 0.528, 0.08, 'hazard')
    }
    each(7, (_, v) => k.box(x, v * 2.348 + 1.202, -3.356, 2.663, 0.017, 0.029, 'steel'))
  }
  if (!k.ctx.onSite) k.box(0, 0.008, -1.998, 18, 0.01, 0.092, '#e8ad32')
  if (bonded) {
    conveyor(k, 3.333, 1.562, -0.079, 0.737)
    for (const x of [0.352, 1.587, 2.694]) {
      round(k, x, 1.071, -0.043, 0.813, 0.661, 0.531, 0.052, '#536966')
      k.box(x, 1.268, -0.042, 0.822, 0.024, 0.543, 'metal')
      for (const s of sides) {
        k.box(x + s * 0.354, 1.073, -0.039, 0.056, 0.673, 0.547, rubber)
        k.box(x + s * 0.223, 1.223, 0.226, 0.062, 0.178, 0.024, 'metal')
        disc(k, x + s * 0.223, 1.209, 0.24, 0.017, 0.011, rubber)
      }
      k.box(x - 0.218, 1.19, 0.252, 0.171, 0.056, 0.014, orange)
      label(k, x - 0.154, 1.047, 0.226, 0.223, 0.113)
    }
  } else {
    const x = 0.531
    for (const s of [-1, 0, 1]) k.box(x, 0.069, s * 0.339 - 0.172, 1.284, 0.138, 0.102, 'timber')
    each(8, (_, u) => k.box(x + u * 1.27, 0.155, -0.172, 0.139, 0.034, 0.972, 'timber'))
    grid(2, 2, 1.23, 0.943, (xx, zz) => each(3, i => {
      if (cold) tote(k, x + xx, 0.173 + i * 0.316, zz - 0.172, i)
      else carton(k, x + xx, 0.172 + i * 0.34, zz - 0.172, 0.607, 0.34, 0.462)
    }))
    for (const xx of [1.563, 1.962]) k.box(xx, 0.088, -0.313, 0.149, 0.08, 1.163, '#e4a323')
    round(k, 1.763, 0.186, 0.353, 0.511, 0.336, 0.251, 0.037, '#e4a323')
    k.rod([1.763, 0.313, 0.354], [1.724, 1.174, 0.465], 0.041, 'steel')
    k.ring(1.724, 1.176, 0.464, 0.181, 0.122, 0.024, rubber).rotation.x = Math.PI / 2
  }
  return { x: -0.676, hand: handTool(k, [-0.156, 0.993, 0.377], 'scanner', 0.031), gaze: 0.541,
    target: bonded ? [0.206, 1.153, 0.234] : [0.154, 0.99, 0.239], distance: cold ? 1.454 : 1.061,
    angle: [-0.523, 0.359, 1], view: [-0.292, 0.298, 1], center: [0.123, 0.855, 0] }
}

function rollers(k) {
  conveyor(k, 7.421, 3.53, 0, 0.831)
  rail(k, -0.374, -0.812, 2.592, orange)
  const packages = k.moving('outbound parcels')
  each(5, i => carton(packages, 0.24 + i * 1.448, 0.832, 0, 0.622, 0.421, 0.552))
  animate(k.ctx, 'index parcel', (_, t) => {
    packages.parent.position.x = (1 + Math.cos(t * 1.436)) * 0.382
  })
  for (const x of [-2.792, 1.274]) {
    grid(4, 2, 3.58, 4.2, (xx, yy) => {
      const h = 2.321 + yy
      k.box(x + xx, h, -2.835, 1.789, 0.127, 1.246, orange)
      for (const j of sides) carton(k, x + xx + j * 0.391, h + 0.065, -2.685, 0.729, 0.788, 0.965)
    })
    for (const s of sides) k.box(x + s * 1.81, 2.337, -2.311, 0.101, 4.674, 0.127, '#2c577d')
  }
  return { x: -0.682, hand: handTool(k, [-0.146, 1.048, 0.339], 'scanner'),
    target: [0.492, 0.967, 0.081], distance: 1.861, angle: [-0.754, 0.554, 1], view: [-0.757, 0.323, 1] }
}

function holdLoader(k) {
  const x = 1.73
  disc(k, 0.468, 2.333, -5.453, 1.783, 20, enamel, 'x', 56)
  k.box(0, 2.252, -3.672, 19.99, 0.104, 0.024, '#335272')
  k.box(0, 2.164, -3.68, 19.99, 0.037, 0.028, '#309aab')
  each(24, (_, f) => {
    const px = f * 15.4
    if (Math.abs(px - x) < 1.18) return
    k.oval(px, 2.691, -3.717, 0.132, 0.189, 0.049, 'steel')
    k.oval(px, 2.691, -3.7, 0.109, 0.16, 0.047, '#2d4354')
  })
  const hatch = k.part('hold threshold', x, 1.473, -3.615)
  round(hatch, 0, 0.681, -0.061, 2.12, 1.5, 0.14, 0.062, 'steel')
  round(hatch, 0, 0.681, 0.011, 1.995, 1.38, 0.067, 0.032, '#18252b')
  hatch.box(0, 1.29, 0.05, 0.85, 0.031, 0.045, 'lamp')
  const door = hatch.part('lifted hatch', 0, 1.416, 0)
  door.parent.rotation.x = -0.248
  round(door, 0, 0, 0.697, 2.068, 0.079, 1.392, 0.039, enamel)
  each(5, (_, f) => door.box(f * 1.93, -0.055, 0.695, 0.052, 0.052, 1.32, 'steel'))
  for (const s of sides) {
    hatch.rod([s, 0.64, 0.04], [s, 1.64, 1.035], 0.022, 'metal')
    const ax = -3.28 + s * 0.23
    wheel(k, ax, 0.374, -4.69, 0.374, 'x')
    k.rod([ax, 0.369, -4.69], [ax + 0.28, 1.76, -5.152], 0.081, 'steel')
  }
  const incline = k.part('inclined conveyor', x, 0.773, -0.328)
  incline.parent.rotation.x = 0.213
  incline.box(0, -0.052, -1.656, 0.786, 0.104, 3.358, rubber)
  each(12, i => incline.box(0, 0.002, -i * 0.281, 0.778, 0.007, 0.024, '#5d676a'))
  for (const s of sides) {
    incline.box(s * 0.422, -0.019, -1.653, 0.064, 0.194, 3.378, orange)
    for (const z of [-0.52, -2.59]) {
      wheel(k, x + s * 0.442, 0.159, z - 0.328, 0.159, 'x')
      k.rod([x + s * 0.32, 0.16, z - 0.328], [x + s * 0.32, 0.706 - 0.21 * z, z - 0.328], 0.041, 'steel')
      incline.rod([s * 0.42, 0, z], [s * 0.42, 0.267, z], 0.017, 'metal')
    }
    incline.rod([s * 0.42, 0.267, -2.59], [s * 0.42, 0.267, -0.52], 0.017, 'metal')
  }
  const lift = incline.moving('luggage lift')
  suitcase(lift, 0, 0.142, 0.339, '#618480').parent.rotation.x = -Math.PI / 2
  animate(k.ctx, 'loading hold', (_, t) => { lift.parent.position.z = -0.462 - (t * 0.41 % 2.94) })
}

function cases(k, action) {
  const hotel = action === 'luggage'
  if (hotel) {
    const brass = '#ba904e'
    cart(k, 0.593, 0, 1.552, 0.784, 0.254, '#733a34', 1)
    for (const z of [-0.227, 0.227]) cord(k, [[-0.139, 0.246, z], [-0.139, 1.315, z],
      [0.087, 1.618, z], [0.612, 1.77, z], [1.154, 1.594, z], [1.294, 1.312, z], [1.294, 0.246, z]], 0.029, brass)
    disc(k, 0.613, 1.77, 0, 0.026, 0.466, brass)
    k.oval(0.613, 1.82, 0, 0.078, 0.078, 0.078, brass)
    for (const z of [-0.118, 0.167]) {
      suitcase(k, 0.59, 0.256, z, z > 0 ? '#7e4a30' : '#bf9f5c')
      suitcase(k, 1.045, 0.256, z, '#665545')
    }
    suitcase(k, 0.026, 0.256, 0.209, '#303b45', true)
    return { x: -0.649, hand: [-0.018, 1.292, 0.174], support: [-0.147, 1.189, -0.219],
      target: [0.421, 0.736, 0], distance: 1.921, angle: [-0.56, 0.244, 1] }
  }
  conveyor(k, 2.42, 0.941, 0.036, 0.807, true)
  cart(k, -1.58, -0.957, 1.882, 1.131, 0.484, 'steel', 1)
  for (const x of [-2.214, -1.746, -1.258]) suitcase(k, x, 0.489, -0.736, '#3c5a74')
  const bag = k.moving('transfer', 0.088, 0.944, 0.032)
  suitcase(bag, 0, 0, 0.339, '#244a6d').parent.rotation.x = -Math.PI / 2
  animate(k.ctx, 'guide luggage', (_, t) => { bag.parent.position.x = 0.045 + Math.sin(t * 1.461) * 0.141 })
  holdLoader(k)
  return { x: -0.548, z: 0.155, lean: 0.435, gaze: 0.731, hand: () => [bag.parent.position.x - 0.103, 1.101, 0.214],
    support: () => [bag.parent.position.x - 0.173, 1.092, -0.127], target: [0.151, 0.984, 0.099], distance: 1.406,
    angle: [0.283, 1.063, 1], view: [-0.151, 0.256, 1], center: [0.468, 1.041, -0.248], range: 4.53 }
}

function boxes(k, action) {
  const mail = action === 'mail', w = mail ? 0.322 : 0.561, h = mail ? 0.186 : 0.392
  const wall = k.part('cubbies', mail ? 0.762 : 0.033, 1.153, mail ? -1.838 : -0.441)
  const cols = 10, rows = mail ? 7 : 5
  wall.box(w / 2, 0, -0.531, cols * w, rows * h, 0.092, '#292d33')
  each(rows, (i, f) => each(cols, j => {
    const x = (j - 4) * w, y = f * rows * h
    wall.box(x - w / 2, y, -0.24, 0.017, h, 0.501, 'steel')
    wall.box(x, y - h / 2, -0.24, w, 0.017, 0.501, 'steel')
    const door = wall.part('door', x + w / 2, y, 0.02)
    if (!mail && i === 2 && j === 4) door.parent.rotation.y = 1.806
    door.box(-w / 2, 0, 0, w - 0.017, h - 0.017, 0.029, mail ? 'timber' : (j + i) % 3 ? '#5e999b' : '#b3cfca')
    disc(door, -w * 0.878, 0, 0.024, 0.019, 0.024, '#b0985c')
    door.box(-w / 2, 0.045, 0.015, w * 0.561, 0.018, 0.006, rubber)
  }))
  const baseHeight = 1.153 - rows * h / 2
  wall.box(w / 2, -1.153 + baseHeight / 2, -0.21, cols * w, baseHeight, 0.49, 'steel')
  if (mail) {
    bench(k, 0.108, -0.405, 0.623, 2.338, 1.043, 'timber')
    panel(k, 0.165, 1.241, -0.473, 0.33, 0.251).parent.rotation.y = -1.27
    disc(k, 0.19, 1.128, -0.476, 0.029, 0.171, 'steel', 'y')
    person(k, 'visitor', { x: 0.763, z: 0.071, yaw: -1.286, hand: [0.174, 1.215, 0.191], phase: 1.42 })
    return { x: -0.677, hand: handTool(k, [-0.026, 1.214, 0.198], 'card', 0.026), gaze: 0.273,
      target: [0.068, 1.193, 0.125], angle: [-0.28, 0.51, 1], distance: 0.835 }
  }
  const parcel = k.moving('insert parcel', -0.01, 0.995, -0.331)
  carton(parcel, 0, 0, 0, 0.352, 0.238, 0.274)
  animate(k.ctx, 'post', (_, t) => { parcel.parent.position.z = -0.331 + Math.sin(t * 1.531) * 0.129 })
  return { x: -0.449, z: 0.105, yaw: 2.382, hand: () => [-0.021, 1.093, parcel.parent.position.z + 0.148],
    target: [0.04, 1.149, -0.283], angle: [-0.119, 0.414, 1], distance: 1.208, view: [0.425, 0.153, 1] }
}

function produce(k, action) {
  const stall = action === 'stalls', pantry = action === 'coldStore'
  if (pantry) {
    for (const x of [-0.048, 2.599]) for (const z of [-0.389, 0.286]) k.box(x, 1.191, z, 0.046, 2.382, 0.046, 'metal')
    each(4, i => {
      const y = 0.244 + 0.435 * i
      k.box(1.265, y, -0.059, 2.71, 0.05, 0.786, 'steel')
      each(4, j => {
        if (i === 2 || j % 2) tote(k, j * 0.646 + 0.292, y + 0.025, -0.065, i)
        else crate(k, j * 0.646 + 0.292, y + 0.025, -0.065, 0.6, 0.511, 0.22, teal, i === 1 ? 'greens' : 'tomatoes')
      })
    })
    return { x: -0.638, hand: handTool(k, [-0.144, 1.152, 0.398], 'scanner'),
      target: [0.289, 1.056, 0.167], distance: 1.435, angle: [-0.423, 0.244, 1] }
  }
  if (stall) {
    person(k, 'vendor', { x: 0.848, z: -0.676, yaw: -0.993, lean: 0.19, hand: [0.624, 1.075, -0.207] })
    bench(k, 0.942, 0, 2.083, 0.818, 0.763, 'timber')
    k.box(0.942, 0.012, 0.687, 6.39, 0.012, 0.06, 'marking')
    const depth = k.ctx.onSite ? 1.17 : 2.611
    each(11, (i, f) => k.box(f * 4.714, 2.447, -1.66 + depth / 2, 0.426, 0.052, depth, i % 2 ? '#d29146' : '#e7d8b3').rotation.x = 0.228)
    for (const s of sides) disc(k, s * 2.173, 1.315, -1.38, 0.037, 2.63, 'metal', 'y')
  } else {
    conveyor(k, 4.233, 1.985, -0.004, 0.763)
    for (const x of [-2.38, 0.752, 3.884]) {
      k.box(x, 1.648, -3.283, 3.131, 3.291, 0.119, 'corrugated')
      round(k, x, 1.206, -3.158, 2.379, 2.412, 0.141, 0.063, '#bfcece')
      k.box(x, 2.426, -3.134, 2.867, 0.111, 0.158, 'steel')
    }
  }
  const bins = stall ? ['apples', 'tomatoes', 'greens'] : ['greens', 'tomatoes', 'greens', 'apples', 'tomatoes']
  bins.forEach((kind, i) => crate(k, 0.246 + i * 0.642, 0.764, 0, 0.601, 0.526, 0.235, stall ? 'timber' : '#326e55', kind))
  return { x: -0.582, lean: 0.341, gaze: 0.793, hand: stall ? handTool(k, [-0.138, 1.083, 0.31], 'tablet') :
    t => [0.066 + 0.07 * Math.sin(t * 1.612), 1.06, 0.114], support: stall ? null : [-0.045, 0.962, -0.178],
    target: stall ? [0.625, 0.946, 0.146] : [0.271, 1.012, 0.013], distance: stall ? 2.744 : 1.213,
    angle: [0.523, stall ? 0.552 : 0.91, 1], view: [-0.31, 0.284, 1] }
}

function drum(k) {
  const row = (x, z) => {
    k.box(x, 0.099, z, 1.505, 0.198, 1.423, '#dea940')
    k.box(x, 0.194, z, 1.424, 0.02, 1.391, 'rackGrille')
    grid(2, 2, 1.343, 1.343, (u, v) => {
      const xx = x + u, zz = z + v, r = 0.307
      disc(k, xx, 0.662, zz, r, 0.917, '#30597c', 'y', 40)
      for (const y of [0.229, 0.538, 0.789, 1.109]) k.ring(xx, y, zz, r, r, 0.014, '#254665')
      disc(k, xx + 0.142, 1.135, zz, 0.042, 0.03, 'metal', 'y')
      label(k, xx, 0.951, zz + r, 0.209, 0.11)
      k.box(xx - 0.171, 0.633, zz + 0.257, 0.112, 0.102, 0.011, orange).rotation.set(0, -0.572, 0.786)
    })
  }
  row(0.612, -0.302)
  row(2.259, -0.302)
  row(0.612, -2.662)
  return { x: -0.645, lean: 0.305, hand: handTool(k, [-0.116, 0.929, 0.434], 'scanner'), gaze: 0.655,
    target: [0.241, 0.923, 0.271], angle: [-0.295, 0.633, 1], distance: 1.118 }
}

export const logisticsActivities = {
  pallet: inbound, seal: inbound, coldChain: inbound, rollers, baggage: cases, luggage: cases, parcels: boxes, mail: boxes,
  vegetables: produce, coldStore: produce, stalls: produce, drum,
}
