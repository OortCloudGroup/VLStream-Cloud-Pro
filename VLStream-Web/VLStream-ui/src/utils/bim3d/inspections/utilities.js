import { animate, each } from '../primitives/core.js'
import { circle, cord, disc, flange, halfPi, handTool, louver, orange, panel, rail, round, rubber, sides, toolbox } from './tools.js'
import { pv, tufts, windRotor } from './nature.js'

export function dial(k, x, y, z, r = 0.12, caseColor = 'steel') {
  disc(k, x, y, z, r, 0.068, caseColor, 'z', 48)
  disc(k, x, y, z + 0.035, r * 0.918, 0.006, '#e6e6da', 'z', 48)
  each(41, i => {
    const angle = (i / 40 - 0.5) * 4.63
    const long = i % 5 === 0
    const d = r * (long ? 0.715 : 0.773)
    const scale = k.box(x + Math.sin(angle) * d, y + Math.cos(angle) * d, z + 0.04,
      r * (long ? 0.029 : 0.014), r * (long ? 0.253 : 0.128), 0.003, i > 34 ? 'fire' : rubber)
    scale.rotation.z = -angle
  })
  const needle = k.moving('gauge needle', x, y, z + 0.044)
  needle.box(0, 0.251 * r, 0, 0.043 * r, 0.956 * r, 0.005, '#b63226')
  disc(needle, 0, 0, 0.004, 0.085 * r, 0.01, 'dark')
  animate(k.ctx, 'indicator', (_, t) => { needle.parent.rotation.z = 0.56 + 0.031 * Math.sin(2.6 * t + x) })
}

export function handwheel(k, x, y, z, r, color) {
  const ring = k.ring(x, y, z, r, r, 0.014, color)
  ring.rotation.x = halfPi
  circle(5, (c, s) => k.rod([x, y, z - 0.02], [x + c * r, y + s * r, z], 0.009, color))
  disc(k, x, y, z, 0.034, 0.081, 'metal', 'z', 6)
}

function pipework(k, action) {
  const gas = action === 'regulator', reflux = action === 'reflux', source = action === 'gauge'
  const color = gas ? '#daa229' : reflux ? '#4a8077' : source ? 'metal' : '#4f8399'
  const rows = gas ? 2 : action === 'manifold' ? 3 : 1
  for (const x of [0.16, 1.362, 2.614]) {
    k.box(x, 0.368, -0.57, 0.146, 0.736, 0.146, 'steel')
    k.box(x, 0.066, -0.57, 0.356, 0.132, 0.451, 'concrete')
    k.box(x, 0.639, -0.569, 0.196, 0.075, 1.36, 'steel')
  }
  for (let i = 0; i < rows; i++) {
    const z = -i * 0.497 - 0.081, y = 0.832 + i * 0.16
    disc(k, 1.65, y, z, 0.146, 3.45, color, 'x', 32)
    for (const x of [0.069, 0.737, 1.314, 2.411]) flange(k, x, y, z, 0.204, 'x', 12)
    disc(k, 0.339 + i * 0.519, y + 0.209, z, 0.033, 0.464, 'metal', 'y')
    disc(k, 0.339 + i * 0.519, y + 0.224, z, 0.067, 0.076, color, 'y', 6)
    dial(k, 0.339 + i * 0.519, y + 0.509, z + 0.027, i ? 0.114 : 0.159)
  }
  k.oval(1.015, 0.85, -0.079, 0.223, 0.191, 0.234, color)
  disc(k, 1.014, 1.074, -0.084, 0.099, 0.397, 'metal', 'y')
  if (gas) {
    disc(k, 1.014, 1.231, -0.084, 0.243, 0.178, '#426e52', 'y')
    flange(k, 1.014, 1.244, -0.084, 0.275, 'y', 12)
    cord(k, [[1.016, 1.201, 0.136], [0.832, 1.149, 0.234], [0.629, 0.843, 0.233], [0.448, 0.846, 0.061]], 0.013, '#a78550')
  } else {
    disc(k, 1.014, 1.203, 0.052, 0.036, 0.336, 'steel')
    handwheel(k, 1.014, 1.203, 0.231, 0.164, source ? '#365ea0' : '#c74e32')
  }
  if (reflux) {
    disc(k, 1.731, 1.136, -1.733, 0.642, 2.64, 'metal', 'x', 36)
    for (const x of [0.392, 3.052]) k.oval(x, 1.136, -1.733, 0.236, 0.643, 0.643, 'metal')
    for (const x of [0.637, 2.82]) k.box(x, 0.312, -1.73, 0.27, 0.624, 1.307, 'concrete')
  }
  return { x: -0.545, point: source, hand: source ? [0.202, 1.325, 0.032] : handTool(k, [-0.076, 1.184, 0.221], gas ? 'meter' : 'tablet'),
    support: [-0.019, 1.037, -0.089], gaze: 0.316, center: [0.404, 1.113, 0], angle: [-0.425, 0.246, 1],
    target: gas ? [0.881, 1.174, 0] : [0.384, 1.237, -0.013], distance: gas ? 2.024 : rows > 1 ? 1.75 : 1.145 }
}

export function motor(k, x, y, z, scale = 1, color = '#346687') {
  const unit = k.part('motor', x, y, z)
  unit.parent.scale.setScalar(scale)
  disc(unit, 0, 0, 0, 0.226, 0.633, color, 'x', 36)
  circle(28, (c, s, i, a) => {
    unit.box(0, c * 0.237, s * 0.237, 0.557, 0.039, 0.008, color).rotation.x = a
  })
  round(unit, 0.032, 0.272, 0, 0.283, 0.142, 0.263, 0.026, color)
  disc(unit, -0.264, 0, 0, 0.245, 0.158, 'steel', 'x')
  for (const i of sides) unit.box(i * 0.186, -0.236, 0, 0.075, 0.074, 0.453, color)
  flange(unit, 0.334, 0, 0, 0.239, 'x', 10)
  const shaft = unit.moving('shaft', 0.504, 0, 0)
  disc(shaft, 0, 0, 0, 0.073, 0.39, 'metal', 'x')
  disc(shaft, 0, 0, 0, 0.119, 0.142, rubber, 'x')
  circle(8, (c, s) => disc(shaft, 0, c * 0.109, s * 0.109, 0.016, 0.157, 'metal', 'x', 8))
  animate(k.ctx, 'drive shaft', (_, t) => { shaft.parent.rotation.x = t * 2.17 })
  return unit
}

function pump(k, action) {
  const large = action === 'discharge'
  k.box(0.968, 0.092, -0.041, 2.352, 0.184, 1.01, 'concrete')
  k.box(0.968, 0.217, -0.041, 2.174, 0.066, 0.822, 'steel')
  const hue = large ? '#336c5d' : '#295984'
  motor(k, 0.359, 0.578, 0, 1.213, hue)
  disc(k, 1.31, 0.576, 0, 0.379, 0.415, hue)
  flange(k, 1.31, 0.576, 0.195, 0.388, 'z', 12)
  const r = large ? 0.236 : 0.147
  if (large && k.ctx.onSite) {
    // Enter the pump hall below the catwalk and seat the flange against
    // the facade. The full-height inspection room has a different run.
    cord(k, [[1.31, 0.596, 0], [1.417, 1.052, 0], [1.49, 1.354, -0.134],
      [1.525, 1.349, -0.456], [1.528, 0.807, -0.88], [1.528, 0.746, -1.387]], r, hue)
    flange(k, 1.528, 0.744, -1.206, 0.354)
    k.box(1.528, 0.29, -0.941, 0.343, 0.58, 0.207, 'steel')
    k.box(1.528, 0.037, -0.941, 0.538, 0.074, 0.432, 'metal')
    k.box(-0.569, 0.174, -1.068, 0.427, 0.348, 0.312, 'steel')
    k.box(-0.569, 0.187, -0.906, 0.376, 0.262, 0.031, 'metal')
    cord(k, [[-0.56, 0.044, -0.612], [-0.626, 0.06, -0.726], [-0.644, 0.141, -0.963]], 0.021)
  } else {
    cord(k, [[1.31, 0.596, 0], [1.43, 1.153, 0], [1.55, 1.592, -0.086], [1.624, 1.654, -0.542], [1.62, 1.654, -3.17]], r, hue)
  }
  flange(k, 1.41, 1.084, 0, r * 1.42, 'y')
  disc(k, 1.006, 1.091, -0.01, 0.024, 0.648, 'metal', 'y')
  dial(k, 1.006, 1.411, 0, 0.113)
  cord(k, [[0.385, 0.924, -0.146], [0.358, 0.908, -0.406], [0.118, 0.246, -0.61], [-0.56, 0.044, -0.612]], 0.021)
  toolbox(k, -1.296, 0.421)
  return { pose: 'kneel', x: -0.682, hand: handTool(k, [-0.126, 0.697, 0.197], 'meter'), support: [-0.311, 0.534, -0.139],
    lean: 0.319, gaze: 0.479, target: large ? [1.337, 1.078, 0] : [0.913, 0.596, 0.047], distance: large ? 1.388 : 1.187,
    center: [0.382, 0.879, 0], view: [-0.175, 0.299, 1] }
}

function grille(k, x, y, z, horizontal) {
  const guard = k.part('safety grille', x, y, z)
  if (horizontal) guard.parent.rotation.x = -halfPi
  for (let j = 1; j <= 9; j++) {
    const r = 0.057 * j
    guard.ring(0, 0, 0, r, r, 0.005, 'metal').rotation.x = halfPi
  }
  circle(10, (c, s) => guard.rod([0, 0, 0.012], [0.571 * c, 0.571 * s, 0.012], 0.006, 'steel'))
  disc(guard, 0, 0, 0.024, 0.076, 0.023, 'steel')
  circle(8, (c, s) => disc(guard, c * 0.557, s * 0.557, 0.014, 0.014, 0.023, 'metal', 'z', 6))
}

function chiller(k) {
  for (const z of [-0.272, -3.619]) {
    for (let i = 0; i < 3; i++) {
      const x = i * 1.469 + 0.631
      round(k, x, 0.524, z, 1.435, 0.854, 1.365, 0.028, '#82999e')
      k.box(x, 0.078, z, 1.39, 0.128, 1.246, 'steel')
      louver(k, x, 0.536, z + 0.692, 1.295, 0.622, 18)
      for (const s of sides) k.box(x + s * 0.514, 0.538, z + 0.728, 0.024, 0.729, 0.036, 'metal')
      k.box(x, 0.91, z, 1.453, 0.076, 1.382, 'metal')
      disc(k, x, 0.963, z, 0.594, 0.071, rubber, 'y', 48)
      k.fan(x, 1.003, z, 0.526, 'y', 'chiller')
      grille(k, x, 1.086, z, true)
    }
  }
  for (const y of [0.21, 0.439]) {
    disc(k, 1.384, y, -1.253, 0.094, 5.426, 'metal', 'x')
    for (const x of [-0.964, 0.016, 0.95, 1.863, 2.821]) flange(k, x, y, -1.253, 0.139, 'x')
  }
  return { x: -0.52, z: 0.328, hand: handTool(k, [0.011, 1.213, 0.321], 'meter'), gaze: 0.44, lean: 0.297,
    support: [0.012, 1.002, 0.053], center: [0.35, 0.968, -0.122], view: [0.51, 0.536, 1],
    target: [0.49, 1.064, -0.182], distance: 2.074, angle: [-0.127, 1.474, 1] }
}

function exhaust(k) {
  for (let i = 0; i < 3; i++) {
    const x = i * 1.812 + 0.819
    round(k, x, 0.901, -0.596, 1.782, 1.72, 0.935, 0.041, 'metal')
    k.fan(x, 1.055, -0.129, 0.526, 'z', 'airflow')
    grille(k, x, 1.055, -0.036, false)
    louver(k, x, 0.251, -0.119, 1.548, 0.252, 6)
    disc(k, x, 2.615, -0.65, 0.366, 1.741, 'metal', 'y')
    for (const y of [2.11, 2.48, 3.37]) k.ring(x, y, -0.65, 0.374, 0.374, 0.025, 'steel')
    k.cyl(x, 3.51, -0.65, 0.126, 0.519, 0.137, 'metal', 32)
    for (const s of sides) {
      k.rod([x + s * 0.693, 1.396, -0.123], [x + s * 0.693, 1.911, 0.43], 0.014, 'steel')
      k.box(x + s * 0.695, 1.68, -0.097, 0.109, 0.116, 0.16, rubber)
    }
    k.box(x, 1.918, 0.572, 1.542, 0.044, 1.389, 'steel').rotation.x = -0.31
  }
  return { x: -0.517, z: 0.314, hand: handTool(k, [0.032, 1.062, 0.324], 'meter'), gaze: 0.354,
    center: [0.403, 1.074, 0.052], target: [0.8, 1.098, 0.009], distance: 2.471, angle: [-0.434, 0.237, 1] }
}

function exchanger(k) {
  const metal = '#a3b5ba'
  for (const x of [0.023, 1.351]) {
    round(k, x, 0.943, 0, 0.132, 1.807, 0.983, 0.037, '#345d72')
    k.box(x, 0.057, 0, 0.211, 0.114, 1.101, 'metal')
  }
  each(39, (_, u) => k.box(0.686 + u * 1.235, 0.986, 0, 0.022, 1.52, 0.845, metal))
  for (const s of sides) for (const y of [0.263, 0.778, 1.21, 1.708]) {
    disc(k, 0.686, y, s * 0.484, 0.026, 1.738, 'steel', 'x')
    for (const x of [-0.086, 1.447]) disc(k, x, y, s * 0.484, 0.049, 0.074, 'metal', 'x', 6)
  }
  for (const y of [0.43, 1.474]) {
    disc(k, 2.53, y, 0.165, 0.159, 2.312, 'metal', 'x')
    disc(k, 1.99, y, 0.165, 0.165, 0.135, y > 1 ? 'fire' : 'cobalt', 'x')
    flange(k, 1.68, y, 0.165, 0.232, 'x')
  }
  dial(k, 0.094, 1.306, 0.538)
  return { hand: handTool(k, [-0.081, 1.178, 0.499], 'torch'), z: 0.471, center: [0.413, 1, 0.238],
    target: [0.449, 1.265, 0.421], distance: 1.797, angle: [-0.821, 0.452, 1] }
}

function solar(k, action) {
  const roof = action === 'array'
  if (roof && !k.ctx.onSite) rail(k, 0, -2.416, 11, '#e2ba41')
  each(6, i => {
    const x = 0.619 + i * 1.199
    pv(k, x, 0.861, -0.345, 1.186, 2.236, 0.364, i <= 1)
    for (const s of sides) {
      const h = 0.82 - s * 0.28
      k.box(x, 0.087, -0.353 + s * 0.713, 0.598, 0.174, 0.261, 'concrete')
      k.box(x, h / 2, -0.353 + s * 0.713, 0.049, h, 0.051, 'metal')
    }
    k.box(x, 0.808, -0.348, 0.053, 0.048, 2.11, 'steel').rotation.x = 0.364
  })
  cord(k, [[0.315, 0.663, 0.021], [0.563, 0.333, 0.122], [1.113, 0.304, 0.411], [1.562, 0.68, 0.061]], 0.013)
  toolbox(k, -1.241, -0.57, orange)
  return { x: -0.548, pose: roof ? 'kneel' : 'stand', hand: handTool(k, [-0.06, roof ? 0.924 : 1.171, 0.286], 'meter', 0.054),
    support: [0.013, 0.911, -0.417], gaze: 0.69, lean: roof ? 0.26 : 0.406, target: [0.303, 0.794, -0.084],
    distance: 1.346, center: [0.266, roof ? 0.667 : 0.888, 0], view: [-0.216, 0.446, 1], angle: [-0.453, 1.007, 0.697] }
}

function turbine(k) {
  if (!k.ctx.onSite) windRotor(k, 1.703, -6.81, 4.28)
  tufts(k, 0.2, 0, 0.88, 13, 3.1, 0.245)
  for (const s of sides) {
    tufts(k, s * 1.77, 0, -0.21, 14, 1.38, 0.573)
    tufts(k, s * 2.47, 0, -1.08, 16, 2.15, 0.454)
  }
  if (!k.ctx.onSite) {
    k.box(0, 0.012, -6.86, 22, 0.028, 1.28, 'concrete')
    disc(k, 1.703, 0.06, -6.81, 0.645, 0.127, 'concrete', 'y')
  }
  const optics = k.moving('binoculars', -0.522, 1.624, 0.101)
  for (const s of sides) {
    disc(optics, s * 0.043, 0, 0, 0.038, 0.143, rubber)
    disc(optics, s * 0.043, 0, 0.074, 0.032, 0.014, '#244a6c')
  }
  optics.box(0, 0, 0, 0.104, 0.036, 0.086, rubber)
  optics.parent.rotation.set(-0.296, 2.79, 0, 'YXZ')
  animate(k.ctx, 'wind observation', (_, t) => { optics.parent.rotation.y = 2.79 + 0.036 * Math.sin(t) })
  return { x: -0.607, z: 0.331, yaw: 2.791, lean: 0, gaze: -0.224, hand: [-0.433, 1.61, 0.118], support: [-0.578, 1.61, 0.069],
    center: [0.111, 1.336, 0], view: [-0.021, -0.113, 1], range: 5.164,
    target: [1.7, 4.28, -6.431], angle: [0.415, -0.106, 1], distance: 6.964 }
}

function transformerBank(k, x) {
  const finish = '#657872'
  k.box(x, 2.049, -0.655, 2.292, 0.087, 1.337, finish)
  each(14, (_, f) => disc(k, x + f * 2.23, 2.103, -0.036, 0.019, 0.028, 'steel', 'y', 6))
  // Two flanged radiator banks with a clear aisle for the inspection port.
  for (const s of sides) {
    const cx = x + s * 0.512
    each(11, (_, u) => {
      round(k, cx + u * 0.804, 1.084, 0.112, 0.043, 1.394, 0.451, 0.017, '#687d79')
      for (const y of [0.385, 1.783]) k.box(cx + u * 0.804, y, 0.116, 0.03, 0.112, 0.192, finish)
    })
    for (const h of [0.355, 1.813]) {
      disc(k, cx, h, 0.119, 0.056, 0.916, finish, 'x')
      for (const side of sides) {
        flange(k, cx + side * 0.433, h, 0.119, 0.079, 'x')
        disc(k, cx + side * 0.352, h, -0.015, 0.039, 0.266, finish)
      }
    }
    k.box(cx, 1.136, 0.347, 0.851, 0.032, 0.021, 'metal')
    for (const end of sides) disc(k, cx + end * 0.361, 1.136, 0.362, 0.012, 0.014, 'steel', 'z', 6)
  }
  disc(k, x, 1.379, 0.089, 0.064, 0.351, finish)
  dial(k, x, 1.379, 0.284, 0.099)
  for (const ix of [-0.61, 0, 0.61]) {
    disc(k, x + ix, 2.51, -0.62, 0.054, 1.02, '#765144', 'y')
    each(8, i => k.cyl(x + ix, 2.188 + i * 0.097, -0.62, 0.086, 0.126, 0.047, '#764739'))
    flange(k, x + ix, 2.108, -0.62, 0.142, 'y')
    disc(k, x + ix, 2.997, -0.62, 0.081, 0.082, 'metal', 'y')
    cord(k, [[x + ix, 3, -0.621], [x + ix, 3.398, -0.847], [x + ix * 1.87, 3.813, -1.992], [x + ix * 2, 5.14, -3.961]], 0.019)
  }
  k.truss([-3.11, 5.161, -3.96], [3.26, 5.161, -3.96], 0.318, 11, 'metal', 0.036)
  for (const p of [-2.946, 3.067]) k.box(p, 2.56, -3.96, 0.108, 5.123, 0.193, 'metal')
  rail(k, 0.72, 0.641, 3.981, '#dfab44', 0.871)
  const plaque = k.part('electrical hazard', 1.59, 0.834, 0.686)
  plaque.box(0, 0, 0, 0.354, 0.261, 0.019, rubber)
  plaque.box(0, 0, 0.011, 0.331, 0.239, 0.009, '#efb836')
  const bolt = [[0.022, 0.088, 0.019], [-0.047, -0.008, 0.019], [0.033, 0.016, 0.019], [-0.026, -0.091, 0.019]]
  each(3, j => plaque.rod(bolt[j], bolt[j + 1], 0.013, rubber))
}

function electrical(k, action) {
  const transformer = action === 'thermal', battery = action === 'battery'
  const x = 0.886, color = transformer ? '#72837c' : '#c9d3d4'
  k.box(x, 0.089, -0.721, 2.564, 0.178, 1.633, 'concrete')
  round(k, x, 1.116, -0.663, 2.17, 1.887, 1.191, 0.047, color)
  if (transformer) {
    transformerBank(k, x)
    return { x: -0.671, z: 1.134, hand: handTool(k, [-0.134, 1.218, 1.234], 'tablet', 0.016), support: [-0.126, 1.263, 1.075],
      target: [0.445, 1.31, 0.651], angle: [-0.49, 0.311, 1], distance: 2.125,
      center: [0.374, 1.41, 0.571], view: [-0.256, 0.227, 1], range: 5.262 }
  } else {
    for (const i of sides) {
      k.box(x + i * 0.528, 1.11, -0.035, 1.027, 1.832, 0.072, 'ivory')
      louver(k, x + i * 0.528, 0.593, 0.013, 0.838, 0.471)
      if (battery) k.fan(x + i * 0.528, 1.412, 0.075, 0.332, 'z', 'storage cooling')
      else panel(k, x + i * 0.528, 1.417, 0.043, 0.57, 0.348)
      k.box(x + i * 0.076, 1.087, 0.045, 0.031, 0.182, 0.028, rubber)
    }
    if (!battery && !k.ctx.onSite) windRotor(k, -5, -9.7, 5.27)
  }
  const z = 0.324
  return { x: -0.671, z, hand: handTool(k, [-0.134, 1.218, z + 0.15], battery ? 'meter' : 'tablet'), support: [-0.186, 1.19, z - 0.09],
    target: [0.424, battery ? 1.391 : 1.21, 0.099], angle: [-0.36, 0.302, 1], distance: 1.86,
    center: [0.37, 1.086, z * 0.51], view: [0.069, 0.31, 1], range: 4.71 }
}

export const utilityActivities = {
  gauge: pipework, manifold: pipework, reflux: pipework, regulator: pipework, pump, discharge: pump, fan: chiller,
  exhaust, plates: exchanger, array: solar, solar, turbine, battery: electrical, converter: electrical, thermal: electrical,
}
