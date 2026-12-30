import { animate, each, grid } from '../primitives/core.js'
import { bench, circle, cone, cord, disc, enamel, flange, halfPi, handTool, louver, orange, panel, round, rubber, sides, toolbox, wheel } from './tools.js'
import { dial, handwheel } from './utilities.js'

function coupler(k) {
  for (const z of [-1.242, 0.021]) {
    for (const x of [0, 1.829, 3.658]) {
      disc(k, x, 1.836, z, 0.035, 3.672, 'metal', 'y')
      k.box(x, 0.022, z, 0.218, 0.044, 0.218, 'steel')
      for (const y of [0.227, 1.164, 2.38, 3.412]) {
        disc(k, x, y, z, 0.056, 0.113, '#958875', 'y')
        disc(k, x, y, z + 0.078, 0.053, 0.097, '#827f71', 'x')
        for (const s of sides) {
          disc(k, x + s * 0.071, y + 0.022, z + 0.046, 0.014, 0.117, 'metal')
          disc(k, x + s * 0.071, y + 0.022, z + 0.113, 0.025, 0.027, '#817c69', 'z', 6)
        }
      }
    }
    for (const y of [0.227, 1.164, 2.38, 3.412]) disc(k, 1.823, y, z + 0.077, 0.033, 4.069, 'metal', 'x')
    k.rod([0, 0.214, z - 0.07], [1.829, 2.39, z - 0.07], 0.029, 'steel')
  }
  for (const y of [0.296, 2.447]) each(5, (_, u) => k.box(1.842, y, -0.564 + u * 1.419, 3.92, 0.065, 0.278, 'timber'))
  k.box(1.791, 1.948, -1.455, 4.044, 3.896, 0.02, '#3a8375')
  toolbox(k, -1.291, -0.117)
  const tool = k.moving('spanner', -0.073, 1.187, 0.168)
  disc(tool, 0, 0, 0, 0.034, 0.061, 'metal')
  tool.rod([0, 0, 0.024], [-0.286, 0, 0.024], 0.014, 'metal')
  tool.rod([-0.161, 0, 0.024], [-0.304, 0, 0.024], 0.02, orange)
  animate(k.ctx, 'coupler check', (_, t) => { tool.parent.rotation.z = 0.35 * Math.sin(t * 2.06) })
  return { hand: () => [-0.073 - 0.233 * Math.cos(tool.parent.rotation.z), 1.187 - 0.233 * Math.sin(tool.parent.rotation.z), 0.193],
    target: [-0.037, 1.175, 0.069], distance: 0.618, view: [-0.533, 0.256, 1] }
}

function survey(k, action) {
  if (action === 'settlement') {
    k.box(0.459, 0.765, -0.147, 1.28, 1.53, 0.31, 'concrete')
    k.box(0.28, 1.116, 0.048, 0.619, 0.517, 0.091, 'metal')
    for (const x of [0.044, 0.512]) for (const h of [0.937, 1.299]) disc(k, x, h, 0.103, 0.023, 0.041, 'steel', 'z', 6)
    dial(k, 0.237, 1.179, 0.113, 0.132)
    k.rod([0.237, 1.044, 0.135], [0.237, 0.823, 0.135], 0.021, 'metal')
    k.box(0.237, 0.808, 0.1, 0.27, 0.033, 0.173, orange)
    cord(k, [[0.17, 1.061, 0.103], [0.079, 0.738, 0.086], [0.136, 0.052, 0.038]], 0.011)
    return { hand: handTool(k, [-0.246, 1.06, 0.361], 'tablet'), target: [0.26, 1.101, 0.136],
      distance: 0.859, view: [-0.767, 0.617, 1] }
  }
  circle(3, (a, b) => {
    const leg = (d, h) => [-0.12 + a * d, h, b * d]
    k.rod(leg(0.51, 0), leg(0.198, 0.921), 0.026, 'steel')
    k.rod(leg(0.343, 0.528), leg(0.074, 1.332), 0.041, '#e3a034', true)
    disc(k, ...leg(0.333, 0.557), 0.057, 0.067, rubber, 'y')
  })
  const mast = k.part('total station', -0.12, 1.342, 0)
  disc(mast, 0, 0, 0, 0.137, 0.071, rubber, 'y')
  round(mast, 0, 0.106, 0, 0.199, 0.144, 0.237, 0.022, '#e3ad32')
  for (const s of sides) mast.box(0, 0.222, s * 0.096, 0.151, 0.218, 0.056, '#e3ad32')
  disc(mast, 0, 0.243, 0, 0.076, 0.237, rubber, 'x')
  disc(mast, 0.124, 0.243, 0, 0.064, 0.017, '#346577', 'x')
  disc(mast, -0.143, 0.243, 0, 0.037, 0.085, 'steel', 'x')
  panel(mast, 0, 0.098, 0.114, 0.181, 0.131).parent.rotation.x = -0.398
  mast.box(0, 0.362, 0, 0.054, 0.037, 0.234, rubber)
  return { x: -0.665, z: 0.024, yaw: 1.633, lean: 0.281, gaze: 0.019, hand: [-0.147, 1.421, 0.132],
    target: [-0.15, 1.535, 0], distance: 0.899, angle: [0.573, 0.235, 1], view: [0.41, 0.406, 1] }
}

function rebar(k) {
  bench(k, 1.473, -0.046, 3.292, 0.769, 0.755, 'timber')
  const bar = '#776353'
  for (const y of [0.791, 1.113]) {
    for (const z of [-0.349, -0.171, 0.007, 0.185]) {
      disc(k, 1.455, y, z, 0.015, 3.406, bar, 'x', 12)
      each(41, i => {
        const x = -0.212 + i * 0.014
        k.rod([x, y - 0.014, z + 0.007], [x + 0.0068, y + 0.011, z + 0.012], 0.0038, '#a1907b')
        k.rod([x + 0.0068, y + 0.011, z + 0.012], [x + 0.01, y + 0.011, z - 0.011], 0.0038, '#a1907b')
      })
    }
  }
  each(16, i => {
    const x = -0.098 + i * 0.208
    for (const h of [0.763, 1.142]) disc(k, x, h, -0.081, 0.013, 0.584, bar)
    for (const z of [-0.374, 0.211]) disc(k, x, 0.954, z, 0.013, 0.404, bar, 'y')
    if (i < 8) {
      for (const s of sides) k.ring(x, 1.128, 0.183, 0.046, 0.027, 0.003, rubber).rotation.set(1.513, 0.322, s * 0.812)
      k.rod([x, 1.148, 0.177], [x + 0.017, 1.202, 0.19], 0.006, 'steel')
    }
  })
  grid(7, 9, 0.783, 0.577, (z, h) => disc(k, 0, h + 0.36, z - 2.41, 0.034, 7.63, bar, 'x', 9))
  const hook = k.moving('tying hook', -0.083, 1.189, 0.192)
  hook.rod([0, 0, 0], [-0.117, 0.092, 0.036], 0.008, 'metal')
  hook.rod([-0.115, 0.091, 0.036], [-0.215, 0.14, 0.063], 0.02, orange)
  animate(k.ctx, 'wire tie', (_, t) => { hook.parent.rotation.y = Math.sin(t * 3.412) * 0.508 })
  return { x: -0.728, hand: () => [-0.083 - 0.157 * Math.cos(hook.parent.rotation.y), 1.297, 0.241 + 0.157 * Math.sin(hook.parent.rotation.y)],
    gaze: 0.458, lean: 0.245, target: [-0.004, 1.118, 0.152], distance: 0.726, angle: [0.538, 0.777, 1], view: [-0.779, 0.417, 1] }
}

function footing(k) {
  k.box(0.364, 0.143, -0.143, 0.989, 0.286, 0.966, 'concrete')
  k.box(0.364, 0.317, -0.143, 0.836, 0.062, 0.774, '#456078')
  k.box(0.364, 2.569, -0.143, 0.484, 4.46, 0.035, '#335269')
  for (const s of sides) {
    k.box(0.364 + 0.225 * s, 2.569, -0.143, 0.036, 4.46, 0.475, '#496983')
    for (const t of [-1, 0, 1]) {
      const x = 0.364 + 0.337 * s, z = -0.143 + t * 0.281
      disc(k, x, 0.399, z, 0.026, 0.148, '#6b777d', 'y')
      disc(k, x, 0.365, z, 0.058, 0.023, 'metal', 'y')
      disc(k, x, 0.402, z, 0.049, 0.053, 'steel', 'y', 6)
      each(6, i => k.ring(x, 0.433 + i * 0.006, z, 0.025, 0.025, 0.0029, 'metal'))
    }
  }
  toolbox(k, -1.252, -0.029)
  return { x: -0.681, hand: handTool(k, [-0.158, 0.411, 0.219], 'torch', 0.031),
    gaze: 0.672, lean: 0.525, pose: 'kneel', center: [0, 0.648, 0], range: 3.428,
    target: [0.067, 0.394, 0.098], angle: [-0.787, 0.629, 1], distance: 0.683 }
}

function barricade(k, x = 0.747, z = 0.034) {
  for (const s of sides) {
    const xx = x + s * 0.806
    k.box(xx, 0.041, z, 0.16, 0.082, 0.716, rubber)
    k.box(xx, 0.504, z, 0.057, 0.978, 0.079, 'steel')
    disc(k, xx, 1.047, z, 0.076, 0.067, 'beaconAmber', 'y')
  }
  for (const h of [0.453, 0.852]) {
    k.box(x, h, z, 1.872, 0.224, 0.052, enamel)
    each(7, (_, f) => k.box(x + f * 1.759, h, z + 0.028, 0.113, 0.211, 0.006, '#cd4f39').rotation.z = -0.473)
  }
}

function road(k, action) {
  for (const x of [-2.26, 1.584, 2.774]) cone(k, x, -1.072)
  if (action === 'manhole') {
    const plate = k.part('manhole', 0.158, 0.022, 0.129)
    disc(plate, 0, 0, 0, 0.451, 0.039, 'steel', 'y', 48)
    disc(plate, 0, 0.019, 0, 0.395, 0.017, '#3e494e', 'y', 48)
    for (const r of [0.107, 0.143, 0.338, 0.385]) plate.ring(0, 0.032, 0, r, r, 0.006, rubber)
    circle(32, (a, b, i, t) => {
      plate.box(a * 0.241, 0.032, b * 0.241, 0.171, 0.011, 0.018, '#596468').rotation.y = 0.201 - t
      if (i % 4 === 0) disc(plate, a * 0.358, 0.036, b * 0.358, 0.016, 0.028, 'metal', 'y', 6)
    })
    k.rod([-0.181, 0.352, 0.256], [-0.141, 0.054, 0.312], 0.015, 'metal')
    k.rod([-0.173, 0.252, 0.272], [-0.192, 0.405, 0.244], 0.026, orange)
    return { pose: 'kneel', lean: 0.813, gaze: 1.057, hand: [-0.186, 0.346, 0.247],
      target: [0.123, 0.05, 0.126], distance: 1.311, angle: [-0.294, 1.539, 1], center: [0, 0.465, 0], range: 2.977, view: [0.271, 0.857, 1] }
  }
  barricade(k)
  barricade(k, -2.619, -0.363)
  for (const z of [-1.661, -2.64]) k.box(2.988, 0.953, z, 3.51, 1.906, 0.064, '#497b74')
  return { x: -0.67, lean: 0.356, gaze: 0.588, hand: [-0.162, 0.943, 0.052], target: [0.115, 0.89, 0.042], distance: 1.406 }
}

function bin(k) {
  const body = (x, color) => {
    const unit = k.part('refuse container', x, 0, 0)
    round(unit, 0, 0.523, 0, 0.552, 0.821, 0.612, 0.061, color)
    round(unit, 0, 0.959, 0, 0.596, 0.071, 0.651, 0.029, color)
    round(unit, 0, 0.99, 0, 0.407, 0.031, 0.312, 0.014, color)
    unit.box(0, 0.698, 0.308, 0.246, 0.122, 0.009, enamel)
    for (const s of sides) {
      wheel(unit, -0.19, 0.112, 0.278 * s, 0.112)
      unit.rod([-0.36, 0.964, 0.192 * s], [-0.244, 0.964, 0.192 * s], 0.02, rubber)
      unit.box(s * 0.176, 0.517, 0.302, 0.025, 0.573, 0.036, color)
    }
    disc(unit, -0.356, 0.964, 0, 0.021, 0.432, 'steel')
  }
  body(0.238, '#298368')
  body(1.02, '#386d9b')
  body(1.798, '#53606e')
  round(k, 1.186, 1.309, -2.455, 4.018, 2.621, 1.912, 0.091, '#678e90')
  k.box(1.032, 1.394, -1.476, 2.52, 1.731, 0.079, 'rackGrille')
  k.box(1.032, 0.59, -1.427, 2.511, 0.106, 0.021, 'hazard')
  return { x: -0.726, lean: 0.412, gaze: 0.52, hand: [-0.123, 0.969, 0.182], support: [-0.119, 0.967, -0.185],
    target: [0.577, 0.803, 0], angle: [-0.896, 0.494, 1], distance: 1.982, view: [-0.453, 0.313, 1] }
}

function protection(k, action) {
  const hose = action === 'hose'
  if (hose) {
    round(k, 0.233, 1.578, -3.44, 7.854, 2.721, 2.339, 0.154, '#c64335')
    for (const x of [-2.307, 2.234]) wheel(k, x, 0.456, -2.355, 0.456)
    for (const x of [-1.649, 0.047, 1.742]) louver(k, x, 1.777, -2.241, 1.507, 1.552, 19)
    bench(k, 0.67, 0, 1.862, 0.833, 0.75)
    for (const x of [0.309, 1.062]) {
      disc(k, x, 1.072, -0.062, 0.322, 0.208, '#b63725')
      each(19, i => k.ring(x, 1.072, 0.046, 0.034 + i * 0.0155, 0.034 + i * 0.0155, 0.0066, '#df5c39').rotation.x = halfPi)
      k.box(x - 0.108, 0.77, 0.067, 0.22, 0.032, 0.329, '#b53728')
      disc(k, x - 0.307, 0.844, 0.218, 0.083, 0.214, 'metal', 'y')
      flange(k, x - 0.307, 0.923, 0.218, 0.118, 'y', 4)
      disc(k, x - 0.307, 0.953, 0.218, 0.069, 0.006, '#273a3c', 'y')
    }
    return { hand: [-0.03, 0.936, 0.192], x: -0.557, lean: 0.423, support: [0.021, 1.153, -0.109],
      target: [0.089, 0.934, 0.153], distance: 0.847, angle: [-0.278, 0.801, 1] }
  }
  for (const s of sides) {
    wheel(k, 0.231, 0.163, 0.241 * s, 0.163)
    k.rod([0.231, 0.166, s * 0.224], [-0.056, 1.119, s * 0.224], 0.028, 'steel')
  }
  disc(k, -0.056, 1.119, 0, 0.026, 0.481, rubber)
  disc(k, 0.232, 0.561, 0, 0.217, 0.543, '#cf3c27', 'y', 36)
  for (const h of [0.291, 0.823]) k.oval(0.232, h, 0, 0.216, 0.108, 0.216, '#cf3c27')
  k.box(0.233, 0.601, 0.217, 0.127, 0.216, 0.006, enamel)
  disc(k, 0.232, 0.953, 0, 0.044, 0.144, 'metal', 'y')
  handwheel(k, 0.228, 1.036, 0, 0.081, 'fire')
  dial(k, 0.231, 0.954, 0.073, 0.046)
  cord(k, [[0.23, 0.981, 0], [0.481, 0.96, 0], [0.672, 0.278, 0.063], [0.473, 0.137, 0.043], [0.427, 0.682, 0.097]], 0.026)
  k.box(1.61, 1.233, -1.838, 3.784, 2.466, 0.091, '#c77143')
  barricade(k, 1.772, -1.169)
  return { x: -0.65, hand: [-0.061, 1.117, 0.146], gaze: 0.556,
    target: [0.258, 0.921, 0.051], distance: 0.927, view: [0.69, 0.295, 1] }
}

function enclosure(k, action) {
  const tunnel = action === 'tunnelLight'
  if (tunnel) {
    k.box(0, 1.811, -0.693, 21, 3.622, 0.234, 'tile')
    for (const h of [0.831, 2.46]) k.box(0, h, -0.543, 19, 0.084, 0.072, '#cc8b29')
    each(7, (_, f) => {
      const x = f * 17 + 0.186
      round(k, x, 1.699, -0.478, 1.036, 0.315, 0.127, 0.033, 'steel')
      each(3, (_, u) => {
        round(k, x + u * 0.938, 1.702, -0.395, 0.291, 0.25, 0.061, 0.026, rubber)
        grid(4, 5, 0.241, 0.192, (a, b) => disc(k, x + u * 0.938 + a, 1.692 + b, -0.354, 0.019, 0.024, 'lamp', 'z', 12))
      })
      if (Math.abs(f) > 0.05) cone(k, x, 0.942)
    })
    toolbox(k, -1.311, 0.161)
    return { yaw: 2.312, gaze: -0.192, lean: 0.031, hand: handTool(k, [-0.322, 1.465, -0.109], 'meter', 0.023),
      target: [0.033, 1.698, -0.368], distance: 1.28, view: [1.183, 0.122, 1] }
  }
  for (const x of [0.364, 2.271]) {
    round(k, x, 1.332, -0.519, 1.897, 2.663, 0.323, 0.04, '#52726e')
    for (const h of [0.36, 1.057, 1.761, 2.462]) {
      k.box(x, h, -0.328, 1.697, 0.092, 0.107, '#3e5859')
      flange(k, x + 0.736, h, -0.268, 0.077)
    }
    for (const s of sides) k.box(x + 0.692 * s, 1.34, -0.302, 0.114, 2.427, 0.141, '#456466')
    disc(k, x - 0.303, 1.287, -0.173, 0.073, 0.413, 'steel')
    handwheel(k, x - 0.303, 1.287, 0.054, 0.266, '#d99a42')
  }
  return { x: -0.663, hand: handTool(k, [-0.292, 1.127, 0.26], 'torch'), gaze: 0.237,
    target: [0.058, 1.243, 0], distance: 1.253, angle: [0.732, 0.334, 1] }
}
export const safetyActivities = {
  coupler, survey, settlement: survey, rebar, footing, manhole: road, barricade: road, bin,
  extinguisher: protection, hose: protection, hatch: enclosure, tunnelLight: enclosure,
}
