import { animate, each, grid } from '../primitives/core.js'
import { bench, cart, circle, contact, cord, disc, enamel, halfPi, handTool, keys, label, orange, panel, round, rubber, sides, teal, wheel } from './tools.js'
import { person } from './people.js'

const linen = '#8cc6bf'
function trolley(k, action) {
  const rescue = action === 'gurney'
  if (rescue) {
    const bed = k.moving('transfer cot')
    cart(bed, 0.754, 0, 1.767, 0.603, 0.761, 'metal', 1)
    contact(bed, 0.754, 0, 2.58, 1.25)
    for (const z of [-0.229, 0.229]) {
      for (const s of sides) {
        const x = 0.754 + s * 0.8455
        bed.rod([x, 0.149, z], [0.754 - s * 0.8455, 0.734, z], 0.024, orange)
        disc(bed, x, 0.149, z, 0.037, 0.151, '#4b5660')
        disc(bed, x, 0.149, z * 1.347, 0.021, 0.014, 'rim')
      }
      bed.rod([-0.09, 0.149, z], [1.599, 0.149, z], 0.017, 'metal')
      disc(bed, 0.744, 0.443, z, 0.062, 0.061, 'steel')
      cord(bed, [[0.234, 0.724, z * 1.405], [0.249, 0.978, z * 1.405], [0.689, 0.987, z * 1.405],
        [1.167, 0.967, z * 1.405], [1.184, 0.717, z * 1.405]], 0.018, 'metal')
    }
    round(bed, 0.749, 0.805, 0, 1.754, 0.141, 0.604, 0.052, '#cf6425')
    round(bed, 0.044, 0.898, 0, 0.333, 0.083, 0.403, 0.039, enamel)
    for (const x of [0.596, 1.211]) {
      round(bed, x, 0.814, 0, 0.071, 0.139, 0.623, 0.022, rubber)
      round(bed, x, 0.888, 0.147, 0.078, 0.023, 0.098, 0.007, '#38434b')
      bed.box(x, 0.9, 0.151, 0.059, 0.003, 0.031, 'fire')
    }
    animate(k.ctx, 'cot check', (_, t) => { bed.parent.position.x = Math.sin(t * 1.107) * 0.057 })
    round(k, 0.553, 1.532, -2.963, 5.954, 2.236, 1.916, 0.173, enamel)
    contact(k, 0.569, -2.739, 8.24, 3.92)
    for (const x of [-1.259, 2.143]) {
      disc(k, x, 0.403, -2.093, 0.46, 0.198, 'ink')
      wheel(k, x, 0.396, -2.01, 0.396)
      const arch = Array.from({ length: 13 }, (_, i) => [x + Math.cos(Math.PI * i / 12) * 0.456, 0.378 + Math.sin(Math.PI * i / 12) * 0.456, -1.984])
      cord(k, arch, 0.026, '#546270')
    }
    for (const x of [-0.571, 1.584]) {
      k.box(x, 1.69, -2, 0.013, 1.843, 0.023, '#48545d')
      round(k, x - 0.196, 1.468, -1.986, 0.213, 0.075, 0.052, 0.018, rubber)
    }
    k.box(0.52, 0.534, -1.996, 1.985, 0.069, 0.15, 'metal')
    for (const z of [-2.063, -3.837]) k.box(0.551, 2.516, z, 5.243, 0.061, 0.119, 'fire')
    each(13, (_, f) => k.box(0.53 + f * 5.2, 1.26, -1.994, 0.217, 0.068, 0.064, 'fire'))
    k.box(0.536, 1.063, -1.993, 5.837, 0.263, 0.057, 'fire')
    for (const x of [-1.453, 2.32]) round(k, x, 1.89, -2.033, 1.447, 0.684, 0.097, 0.042, '#364f5e')
    for (const [w, h] of [[0.476, 0.159], [0.159, 0.476]]) k.box(0.521, 1.882, -1.983, w, h, 0.052, teal)
    const grip = s => () => [-0.212 + bed.parent.position.x, 0.837, s * 0.169]
    return { x: -0.694, z: 0, lean: 0.351, gaze: 0.581, hand: grip(1), support: grip(-1),
      target: [0.467, 0.768, 0], distance: 1.725, view: [-0.206, 0.314, 1], center: [0.33, 0.938, 0] }
  }
  const unit = cart(k, 0.281, 0, 0.692, 0.579, 0.974, linen)
  for (let i = 0; i < 5; i++) {
    const y = 0.286 + i * 0.14
    round(unit, 0, y, 0, 0.611, 0.136, 0.531, 0.021, i % 2 ? '#bde0dc' : enamel)
    unit.box(0, y, 0.276, 0.21, 0.027, 0.05, teal)
  }
  disc(unit, 0.17, 1.161, -0.14, 0.028, 0.382, 'metal', 'y')
  panel(unit, 0.124, 1.368, -0.108, 0.45, 0.322, enamel).parent.rotation.y = -0.737
  keys(unit, 0.049, 0.982, 0.084, 11, 5, 0.024)
  return { x: -0.667, z: 0.034, yaw: 1.577, hand: [-0.152, 1.049, 0.191], support: [-0.152, 1.049, -0.176],
    target: [0.257, 0.982, 0.039], distance: 1.76, angle: [-0.479, 0.418, 1], view: [-0.315, 0.229, 1] }
}

function prep(k, action) {
  const imaging = action === 'scanner'
  const z = imaging ? 0.251 : -0.162
  round(k, 0.541, 0.48, z, 0.615, 0.918, 0.706, 0.087, enamel)
  round(k, 0.541, 0.871, z, 0.653, 0.167, 2.119, 0.073, '#547977')
  round(k, 0.541, 0.982, z, 0.667, 0.083, 2.109, 0.041, imaging ? enamel : linen)
  round(k, 0.541, 1.048, z - 0.637, 0.435, 0.054, 0.44, 0.023, '#c3e0dc')
  if (imaging) {
    for (const side of sides) k.box(0.541 + side * 0.781, 0.442, -1.13, 0.456, 0.884, 0.825, enamel)
    for (const zz of [-1.453, -1.121, -0.833]) {
      k.ring(0.541, 1.208, zz, 0.772, 0.772, 0.288, enamel).rotation.x = halfPi
    }
    for (const r of [0.531, 0.561, 0.951]) k.ring(0.541, 1.208, -0.655, r, r, 0.021, teal).rotation.x = halfPi
    for (const x of [-0.267, 1.364]) {
      panel(k, x, 1.187, -0.538, 0.203, 0.166)
      each(4, (_, f) => disc(k, x + f * 0.203, 1.036, -0.536, 0.019, 0.021, teal))
    }
    return { x: -0.703, yaw: 2.358, z: -0.028, hand: [-0.25, 1.056, -0.491],
      target: [0.523, 1.281, -0.759], distance: 2.839, angle: [0.378, 0.136, 1], view: [0.293, 0.287, 1] }
  }
  const lamp = k.part('theatre lamp', 0.183, 1.905, 0.136)
  lamp.parent.rotation.x = 0.743
  disc(lamp, 0, 0, 0, 0.211, 0.164, enamel)
  circle(6, (a, b) => {
    const x = 0.308 * a, y = 0.308 * b
    disc(lamp, x, y, 0, 0.168, 0.133, enamel)
    disc(lamp, x, y, 0.072, 0.139, 0.023, '#394b56')
    circle(9, (c, s) => disc(lamp, x + 0.091 * c, y + 0.091 * s, 0.098, 0.027, 0.031, 'lamp', 'z', 12))
    disc(lamp, x, y, 0.094, 0.042, 0.034, 'lamp')
  })
  disc(lamp, 0, 0, 0.213, 0.035, 0.28, teal)
  k.rod([0.183, 2.007, 0.028], [1.297, 2.689, -0.284], 0.051, enamel)
  disc(k, 1.297, 2.689, -0.284, 0.143, 0.169, enamel)
  disc(k, 1.297, 2.689, -0.191, 0.096, 0.023, teal)
  disc(k, 1.297, 2.689, -0.174, 0.058, 0.017, 'stainless')
  if (k.ctx.onSite) {
    // A mobile stand on the open floor. There is no ceiling in the cutaway.
    const stand = k.part('lamp carriage', 1.297, 0, -0.284)
    disc(stand, 0, 1.343, 0, 0.046, 2.653, 'stainless', 'y')
    disc(stand, 0, 0.785, 0, 0.069, 1.324, enamel, 'y')
    for (const h of [0.199, 1.409, 2.493]) disc(stand, 0, h, 0, 0.072, 0.052, teal, 'y')
    for (const s of sides) {
      stand.box(0, 0.131, 0.233 * s, 0.085, 0.052, 0.497, enamel)
      stand.box(0, 0.131, 0.45 * s, 0.555, 0.052, 0.062, enamel)
      for (const u of sides) {
        disc(stand, 0.237 * u, 0.105, 0.45 * s, 0.019, 0.076, 'metal', 'y')
        disc(stand, 0.237 * u, 0.041, 0.45 * s, 0.041, 0.034, rubber, 'x')
      }
    }
  } else {
    k.rod([1.297, 2.689, -0.284], [0, 3.66, 0], 0.056, 'metal')
  }
  cart(k, -1.428, -0.568, 0.813, 0.542, 0.846, 'metal')
  return { x: -0.436, z: 0.132, lean: 0.156, gaze: -0.221, hand: [0.179, 1.707, 0.361],
    target: [0.189, 1.87, 0.109], angle: [0.457, -0.264, 1], distance: 1.747, view: [0.7, 0.085, 1], center: [0.109, 1.231, 0], range: 4.553 }
}

function pharmacy(k) {
  bench(k, 0.818, 0, 1.93, 0.726, 0.938, enamel)
  k.box(0.821, 0.958, 0, 1.923, 0.04, 0.484, '#586f74')
  for (const s of sides) k.box(0.818, 0.96, s * 0.262, 1.93, 0.062, 0.041, 'metal')
  round(k, 2.183, 1.163, 0, 1.196, 2.322, 1.193, 0.051, enamel)
  k.box(1.584, 1.064, 0, 0.031, 0.448, 0.553, rubber)
  panel(k, 2.209, 1.457, 0.597, 0.653, 0.414)
  grid(8, 14, 5.526, 2.032, (x, y, i) => {
    k.box(x, y + 1.082, -1.914, 0.386, 0.249, 0.415, i % 2 ? '#cbe1e0' : enamel)
    k.box(x, y + 1.099, -1.693, 0.156, 0.028, 0.048, teal)
  })
  const packages = k.moving('sealed cartons')
  each(5, i => {
    const x = 0.133 + i * 0.349
    packages.box(x, 1.036, 0, 0.229, 0.116, 0.134, enamel)
    packages.box(x + 0.054, 1.036, 0, 0.026, 0.118, 0.137, i % 2 ? teal : '#5484b3')
    label(packages, x - 0.043, 1.029, 0.069, 0.098, 0.056)
  })
  animate(k.ctx, 'check cartons', (_, t) => { packages.parent.position.x = 0.147 * Math.cos(1.46 * t) })
  return { hand: handTool(k, [-0.187, 0.995, 0.194], 'scanner', 0.021),
    x: -0.67, gaze: 0.583, lean: 0.244, target: [0.107, 1.04, 0], distance: 0.903, view: [-0.336, 0.249, 1] }
}

function folder(k) {
  disc(k, 0, 0.461, -0.672, 0.956, 0.923, 'timber', 'y', 40)
  disc(k, 0, 0.926, -0.672, 1.006, 0.067, enamel, 'y', 40)
  disc(k, 0, 0.123, -0.672, 0.971, 0.104, teal, 'y', 40)
  const folder = k.moving('visitor folder', 0.01, 1.158, 0.401)
  folder.box(0, 0, 0, 0.387, 0.016, 0.254, '#559ab7')
  folder.box(0, 0, -0.123, 0.391, 0.021, 0.021, '#284e66')
  folder.box(0.096, 0.008, 0.062, 0.031, 0.009, 0.066, enamel)
  animate(k.ctx, 'hand over', (_, t) => { folder.parent.position.x = 0.051 * Math.cos(1.482 * t) })
  person(k, 'visitor', { x: 0.735, z: 0.438, yaw: -1.743, hand: () => [folder.parent.position.x + 0.185, 1.157, 0.33], phase: 2.309 })
  return { x: -0.695, z: 0.416, hand: () => [folder.parent.position.x - 0.178, 1.158, 0.492],
    target: [0, 1.173, 0.385], distance: 1.236, angle: [0.267, 0.852, 1], center: [0, 0.946, 0.444] }
}

function assisted(k, action) {
  const exercise = action === 'rehab'
  if (exercise) {
    for (const x of [0.28, 2.017]) {
      disc(k, x, 0.698, -0.659, 0.063, 1.396, teal, 'y')
      disc(k, x, 0.038, -0.659, 0.188, 0.076, rubber, 'y')
      disc(k, x, 1.211, -0.444, 0.056, 0.492, 'metal')
    }
    const handle = k.moving('rehabilitation wheel', 0.28, 1.211, -0.222)
    // The adjacent wheel shares the same installation but stays at rest.
    k.ring(2.017, 1.211, -0.222, 0.313, 0.313, 0.027, orange).rotation.x = halfPi
    circle(6, (c, s) => k.rod([2.017, 1.211, -0.222], [2.017 + 0.304*c, 1.211 + 0.304*s, -0.222], 0.014, 'metal'))
    disc(k, 2.017, 0.908, -0.151, 0.024, 0.204, rubber)
    handle.ring(0, 0, 0, 0.313, 0.313, 0.027, orange).rotation.x = halfPi
    circle(6, (c, s) => handle.rod([0, 0, 0], [0.304 * c, 0.304 * s, 0], 0.014, 'metal'))
    disc(handle, 0.302, 0, 0.072, 0.024, 0.204, rubber)
    animate(k.ctx, 'shoulder exercise', (_, t) => { handle.parent.rotation.z = Math.sin(1.195 * t) * 0.626 })
    const grip = () => [0.28 + 0.302 * Math.cos(handle.parent.rotation.z), 1.211 + 0.302 * Math.sin(handle.parent.rotation.z), -0.112]
    person(k, 'senior', { x: 0.344, yaw: Math.PI, z: 0.404, hand: grip, gaze: 0.417, phase: 1.42 })
    return { x: -0.431, hand: [0.126, 1.276, 0.356], yaw: 1.349, gaze: 0.248,
      target: [0.345, 1.247, -0.168], distance: 1.127, angle: [1.641, 0.721, 0.812],
      center: [0.232, 0.953, 0], view: [1.661, 0.812, -0.971] }
  }
  for (const x of [-0.241, -1.052]) {
    for (const z of [-2.3, -0.823, 0.654, 2.131]) {
      disc(k, x, 0.463, z, 0.023, 0.926, 'metal', 'y')
      disc(k, x, 0.022, z, 0.077, 0.044, 'steel', 'y')
    }
    disc(k, x, 0.931, -0.089, 0.038, 4.624, 'timber')
  }
  if (!k.ctx.onSite) bench(k, -2.269, -2.074, 1.822, 0.563, 0.471, 'timber')
  person(k, 'senior', { x: -0.636, z: 0.059, yaw: -0.043, lean: 0.233, gaze: 0.366, scale: 0.962,
    hand: [-1.053, 0.943, 0.411], support: [-0.24, 0.945, 0.36] })
  return { x: -1.436, z: 0.053, yaw: 1.448, lean: 0.205, hand: [-0.929, 1.012, 0.217], support: [-0.828, 1.242, 0.022],
    target: [-0.943, 1.052, 0.327], distance: 1.262, angle: [0.404, 0.574, 1], center: [-0.902, 0.929, 0.081], view: [-0.831, 0.296, 1] }
}

export const careActivities = {
  wardCart: trolley, gurney: trolley, surgeryLight: prep, scanner: prep, pharmacy, folder, walker: assisted, rehab: assisted,
}
