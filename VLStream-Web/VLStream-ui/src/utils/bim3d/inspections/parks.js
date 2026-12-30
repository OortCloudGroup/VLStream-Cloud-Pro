import { animate, each } from '../primitives/core.js'
import { DetailMesh } from '../primitives/detailMesh.js'
import { circle, cone, cord, disc, enamel, flange, orange, round, rubber, sides, teal, toolbox, wheel } from './tools.js'
import { flower, jet, particles, ripples, tufts } from './nature.js'
import { person } from './people.js'

function noticeBoard(k) {
  for (const s of sides) k.box(0.36 + s * 0.59, 0.986, -0.25, 0.049, 1.96, 0.094, 'steel')
  k.box(0.36, 1.413, -0.235, 1.24, 0.987, 0.094, teal)
  for (const s of sides) {
    k.box(0.36 + s * 0.291, 1.415, -0.178, 0.541, 0.784, 0.01, 'ivory')
    disc(k, 0.36 + s * 0.291, 1.594, -0.161, 0.12, 0.012, s < 0 ? '#d39c5f' : '#8cb7b3')
    each(6, j => k.box(0.36 + s * 0.291, 1.372 - j * 0.059, -0.163, j === 5 ? 0.238 : 0.415, 0.017, 0.009, 'plinth'))
  }
  return { x: -0.553, yaw: 2, z: 0.1, hand: t => [-0.071, 1.536 + Math.sin(t * 1.53) * 0.163, -0.137],
    target: [0.214, 1.425, -0.227], distance: 1.74, gaze: 0.13 }
}

function fountain(k, action) {
  const publicSquare = action === 'notice'
  if (publicSquare && k.ctx.onSite) return noticeBoard(k)
  const pool = k.part('reflecting pool', publicSquare ? -0.89 : 0, 0, publicSquare ? -4.3 : 0)
  if (publicSquare) pool.parent.rotation.y = Math.PI / 2
  pool.box(1.545, 0.019, -1, 3.38, 0.036, 7.4, '#32747b')
  const lining = new DetailMesh()
  const slate = ['#33626a', '#3a6872', '#3d7278', '#326269', '#365e67']
  each(17, (i, u) => each(38, (j, v) => {
    const tone = slate[(i * i + j * 7 + i * j) % slate.length]
    lining.box(tone, [1.557 + u * 3.182, 0.04, -1 + v * 7.16], [0.184, 0.01, 0.186])
  }))
  lining.mount(pool, 'submerged slate')
  pool.water(1.557, 0.132, -1, 3.172, 7.156, false, { x: -1.198, z: 1 })
  for (const x of [-0.124, 3.242]) {
    pool.box(x, 0.092, -1, 0.188, 0.184, 7.53, 'plinth')
    each(12, (_, v) => pool.box(x, 0.193, -1 + v * 7.53, 0.201, 0.025, 0.624, '#777f7a'))
  }
  for (const z of [2.66, -4.66]) pool.box(1.556, 0.104, z, 3.364, 0.208, 0.212, 'plinth')
  each(5, i => {
    const z = 1.67 - i * 1.484
    const height = 0.097 + (i === 1 ? 0.032 : 0)
    disc(pool, 0.163, 0.09, z, 0.077, 0.093, 'stainless', 'y')
    disc(pool, 0.163, 0.053, z, 0.159, 0.012, 'dark', 'y')
    disc(pool, 0.163, 0.171, z, 0.098, height, 'stainless', 'y')
    flange(pool, 0.163, 0.152, z, 0.143, 'y')
    for (const y of [0.189, 0.205, 0.214]) pool.ring(0.163, y, z, 0.099, 0.099, 0.0027, 'metal')
    disc(pool, 0.163, 0.226, z, 0.059, 0.068, '#ad8949', 'y', 6)
    disc(pool, 0.163, 0.261, z, 0.043, 0.025, '#bca058', 'y', 32)
    for (const y of [0.264, 0.27]) pool.ring(0.163, y, z, 0.044, 0.044, 0.0023, 'stainless')
    disc(pool, 0.163, 0.274, z, 0.036, 0.004, '#203437', 'y')
    pool.ring(0.163, 0.277, z, 0.022, 0.022, 0.0036, '#d2b377')
    circle(8, (c, s) => disc(pool, 0.163 + c * 0.117, 0.181, z + s * 0.117, 0.007, 0.005, 'stainless', 'y', 6))
    jet(pool, [0.163, 0.278, z], [1.91, 0.136, z], 0.51 + (i % 2) * 0.09, 0.021, 54)
    ripples(pool, 1.91, 0.13, z, 0.46)
    particles(pool, 'jet spray', 105, 0.0047, 'whitewater', (p, t, a, b) => {
      p.set(1.91 + (a - 0.5) * t * 0.49, 0.148 + t * (1 - t) * b * 0.61, z + (b - 0.5) * t * 0.36)
      return 1.23 - t * 0.67
    }, 2.97)
  })
  if (publicSquare) return noticeBoard(k)
  toolbox(k, -1.47, -0.12)
  cone(k, -1.79, -1.637)
  cone(k, -0.524, -1.694)
  for (const z of [1.19, -1.74]) {
    pool.box(-0.314, 0.004, z, 0.137, 0.009, 0.973, 'dark')
    each(35, (_, v) => pool.box(-0.314, 0.011, z + v * 0.971, 0.132, 0.006, 0.014, 'stainless'))
    for (const side of sides) pool.box(-0.314 + 0.065 * side, 0.011, z, 0.008, 0.006, 0.973, 'metal')
  }
  disc(pool, 0.066, 0.201, 0.186, 0.026, 0.045, '#be964f', 'x', 6)
  const key = k.moving('nozzle spanner', 0.045, 0.201, 0.186)
  disc(key, 0, 0, 0, 0.031, 0.024, 'stainless', 'x')
  disc(key, -0.014, 0, 0, 0.016, 0.009, 'steel', 'x', 6)
  key.rod([0, 0, 0], [-0.19, 0.245, 0.039], 0.012, 'stainless')
  key.rod([-0.126, 0.161, 0.026], [-0.226, 0.287, 0.047], 0.021, rubber)
  for (const t of [0.64, 0.68, 1.1, 1.14]) key.rod([-0.195 * t, 0.248 * t, 0.04 * t],
    [-0.195 * (t + 0.019), 0.248 * (t + 0.019), 0.04 * (t + 0.019)], 0.022, teal)
  animate(k.ctx, 'adjust nozzle', (_, t) => { key.parent.rotation.x = Math.sin(t * 1.73) * 0.38 })
  person(k, 'host', { x: -1.79, z: -5.15, yaw: 1.95, lean: 0.038, gaze: 0.385, hand: [-1.45, 1.147, -5.084] })
  round(k, -1.441, 1.208, -5.08, 0.012, 0.155, 0.097, 0.005, rubber).rotation.z = -0.45
  return { hand: t => {
    const a = 0.38 * Math.sin(t * 1.73)
    return [-0.123, 0.201 + 0.217 * Math.cos(a) - 0.034 * Math.sin(a), 0.186 + 0.034 * Math.cos(a) + 0.217 * Math.sin(a)]
  }, support: [-0.142, 0.224, -0.049],
    pose: 'kneel', x: -0.681, lean: 0.61, gaze: 0.93, target: [0.221, 0.35, 0.169],
    distance: 1.38, angle: [0.76, 0.47, 1], center: [0.11, 0.72, 0], view: [0.513, 0.31, 1], range: 3.34 }
}

function garden(k, action) {
  const watering = action === 'watering', bloom = action === 'hydrangea'
  const bed = k.part('flowerbed', 0.492, 0, 0)
  bed.box(0, 0.11, 0, 1.318, 0.22, 5.44, 'soil')
  for (const s of sides) bed.box(s * 0.632, 0.141, 0, 0.095, 0.282, 5.46, 'paving')
  const leaves = bed.moving('leaves')
  each(4, (i, u) => {
    const row = leaves.part('border', u * 1.17, 0, 0)
    row.parent.rotation.y = Math.PI / 2
    tufts(row, 0, 0.221, 0, 25, 5.21, bloom ? 0.54 : 0.36, watering && ['#da9baa', '#8f80ae', '#f4c596'], 5 + i)
  })
  animate(k.ctx, 'breeze', (_, t) => { leaves.parent.rotation.z = 0.021 * Math.sin(t * 1.9) })
  if (bloom) {
    const clusters = new DetailMesh()
    each(7, (_, f) => {
      const x = -0.087 + 0.136 * Math.sin(f * 12)
      clusters.span('#608331', [x, 0.29, f * 4.01], [x, 0.796, f * 4.01], 0.012)
      each(20, i => {
        const a = i * 2.4, r = Math.sqrt((i + 1) / 21) * 0.164
        flower(clusters, [x + Math.sin(a) * r, 0.896 - r * r * 4, f * 4.01 + Math.cos(a) * r], 0.048, i % 2 ? '#e5b2cc' : '#bb89aa')
      })
    })
    clusters.mount(leaves, 'hydrangeas')
  }
  if (watering) {
    const can = k.moving('watering can', -0.117, 0.794, 0.221)
    can.cyl(0, -0.061, 0, 0.122, 0.127, 0.243, '#608b85', 28)
    disc(can, 0, 0.062, 0, 0.112, 0.011, 'ink', 'y')
    cord(can, [[-0.093, 0.031, 0], [-0.091, 0.152, 0], [0.068, 0.172, 0], [0.104, 0.036, 0]], 0.013, 'steel')
    can.rod([0.084, -0.11, 0], [0.372, 0.111, 0], 0.026, 'metal')
    can.cyl(0.375, 0.121, 0, 0.058, 0.03, 0.071, 'metal').rotation.z = -1.664
    animate(k.ctx, 'tip watering can', (_, t) => { can.parent.rotation.z = -0.604 + Math.sin(t * 1.45) * 0.083 })
    particles(k, 'watering', 105, 0.006, 'netRipple', (p, t, a, b) => {
      p.set(0.283 + t * (a * 0.202 + 0.125), 0.681 - 0.351 * t * t, 0.22 + (b - 0.5) * (0.068 + t * 0.24))
      return 0.65 + b
    }, 2.2)
    return { pose: 'kneel', hand: [-0.056, 0.935, 0.22], support: [-0.241, 0.786, 0.117],
      target: [0.242, 0.57, 0.211], distance: 1.431, center: [0.07, 0.8, 0], range: 3.24, gaze: 0.63, lean: 0.362 }
  }
  const height = bloom ? 0.904 : 0.595
  const pivot = k.moving('shears', 0.066, height, 0.056)
  for (const s of sides) {
    const blade = pivot.moving('hedge blade')
    blade.box(0.123, 0, 0, 0.246, 0.008, 0.029, 'metal')
    blade.box(-0.136, 0, 0, 0.278, 0.023, 0.028, rubber)
    disc(blade, -0.204, 0, 0, 0.021, 0.119, orange, 'x')
    animate(k.ctx, 'trim', (_, t) => { blade.parent.rotation.y = s * (0.253 + 0.199 * Math.cos(t * 4.22)) })
  }
  disc(pivot, 0, 0, 0, 0.023, 0.036, 'steel', 'y')
  const grip = s => t => [-0.128, height, 0.056 + s * 0.203 * Math.sin(0.253 + Math.cos(t * 4.22) * 0.199)]
  toolbox(k, -1.38, -0.287, '#787044')
  return { pose: 'kneel', hand: grip(1), support: grip(-1), target: [0.181, height, 0.028],
    distance: 1.247, angle: [0.1, 0.718, 1], center: [0.014, 0.792, 0], range: 3.36, gaze: 0.59, lean: 0.367 }
}

function pottery(k) {
  const pedestal = k.part('pottery wheel', 0.041, 0, 0)
  disc(pedestal, 0, 0.311, 0, 0.189, 0.622, 'steel', 'y')
  disc(pedestal, 0, 0.633, 0, 0.331, 0.08, '#a9aba5', 'y', 40)
  const rotor = pedestal.moving('turntable', 0, 0.688, 0)
  disc(rotor, 0, 0, 0, 0.256, 0.029, 'metal', 'y', 40)
  for (const r of [0.181, 0.213, 0.226]) rotor.ring(0, 0.015, 0, r, r, 0.004, '#b9764f')
  const clay = new DetailMesh()
  clay.profile('#ae6748', [[0.014, 0.107, 0.107], [0.066, 0.096, 0.096], [0.11, 0.123, 0.123],
    [0.19, 0.158, 0.158], [0.245, 0.143, 0.143], [0.284, 0.123, 0.123], [0.333, 0.132, 0.132],
    [0.337, 0.122, 0.122], [0.284, 0.113, 0.113], [0.225, 0.125, 0.125], [0.11, 0, 0]], 48, 0.012)
  each(11, i => { const r = 0.156 - Math.pow(i - 5, 2) * 0.00114; clay.hoop('#bc7354', [0, 0.121 + i * 0.013, 0], r, 0.003) })
  clay.mount(rotor, 'wheel-thrown clay')
  animate(k.ctx, 'throwing', (_, t) => { rotor.parent.rotation.y = t * 4.25 })
  disc(k, -0.569, 0.21, 0.106, 0.172, 0.42, 'timber', 'y')
  for (let r = 0; r < 3; r++) {
    k.box(-1.51, 0.376 + r * 0.52, -1.71, 3.02, 0.059, 0.495, 'timber')
    each(6, (i, f) => {
      const hue = [teal, '#c78c63', '#af6947'][(i + r) % 3]
      k.cyl(-1.51 + f * 2.97, 0.551 + r * 0.52, -1.71, 0.121, 0.107, 0.294, hue)
      k.oval(-1.51 + f * 2.97, 0.564 + r * 0.52, -1.71, 0.165, 0.116, 0.165, hue)
    })
  }
  for (const x of [-2.91, -0.095]) k.box(x, 0.816, -1.76, 0.065, 1.632, 0.338, 'timber')
  return { x: -0.566, z: 0.096, pose: 'sit', hand: t => [-0.064, 0.921 + 0.057 * Math.sin(t), 0.124],
    support: [-0.08, 0.926, -0.097], target: [0.033, 0.86, 0], distance: 0.951, range: 3.26, center: [-0.134, 0.741, 0], gaze: 0.412 }
}

function mower(k, action) {
  const lining = action === 'liner'
  const unit = k.part('grounds equipment', 0.559, 0, 0.054)
  for (const s of sides) for (const z of sides) wheel(unit, s * 0.251, 0.137, z * 0.275, 0.136)
  const color = lining ? enamel : '#498147'
  round(unit, 0, 0.185, 0, 0.76, 0.148, 0.5, 0.067, color)
  round(unit, 0.018, 0.351, 0, 0.382, 0.212, 0.397, 0.061, lining ? '#f3f2e3' : '#d35a27')
  disc(unit, 0.021, 0.446, 0, 0.133, 0.051, rubber, 'y')
  const rotor = unit.moving('mower fan', 0.021, 0.474, 0)
  circle(12, (a, b, i, theta) => { rotor.box(a * 0.074, 0, b * 0.074, 0.092, 0.022, 0.011, 'steel').rotation.y = -theta })
  animate(k.ctx, 'mower', (_, t) => { rotor.parent.rotation.y = -t * 8.51 })
  for (const s of sides) unit.rod([-0.241, 0.184, s * 0.217], [-0.811, 1.037, s * 0.212], 0.018, 'metal')
  disc(unit, -0.811, 1.037, 0, 0.024, 0.496, rubber)
  if (lining) {
    k.box(4, 0.006, 0.05, 6.22, 0.011, 0.099, 'marking')
    disc(unit, 0.376, 0.113, 0, 0.111, 0.092, 'ivory')
  } else {
    each(6, (_, t) => tufts(k, 0.959, 0, t, 17, 0.738, 0.073))
  }
  return { hand: [-0.253, 1.039, 0.24], support: [-0.253, 1.039, -0.129], x: -0.706, z: 0.053,
    target: [0.636, 0.247, 0.113], distance: 1.689, center: [0.043, 0.946, 0], angle: [0.86, 0.671, 1] }
}

function sprinkler(k) {
  k.box(1.606, 0.065, 0, 3.558, 0.126, 6.511, 'grass')
  for (const z of [-1.06, -0.68, 0.816]) tufts(k, 1.265, 0.13, z, 20, 2.397, 0.276, true)
  disc(k, 0.097, 0.251, 0, 0.027, 0.333, 'dark', 'y')
  const nozzle = k.moving('spray head', 0.097, 0.41, 0)
  disc(nozzle, 0, 0, 0, 0.057, 0.057, '#c7a662', 'y')
  each(6, i => jet(nozzle, [0, 0.032, 0], [1.53 + 0.261 * i, -0.278, 0.096 * i], 0.39 + i * 0.039, 0.006, 35))
  animate(k.ctx, 'irrigation', (_, t) => { nozzle.parent.rotation.y = Math.sin(t) * 0.41 })
  return { pose: 'kneel', x: -0.632, lean: 0.636, gaze: 0.81, hand: [0.051, 0.341, 0.034],
    support: [-0.28, 0.544, -0.098], target: [0.311, 0.512, 0], distance: 1.498, center: [0.311, 0.696, 0], range: 3.53 }
}

function glass(k) {
  k.box(0.111, 1.639, -0.727, 2.164, 3.28, 0.035, 'greenhouseGlass')
  for (const s of sides) k.box(0.111 + s * 1.06, 1.636, -0.727, 0.061, 3.28, 0.117, 'metal')
  const tool = k.moving('squeegee')
  tool.box(0, 0.205, -0.065, 0.52, 0.039, 0.022, rubber)
  tool.box(0, 0.186, -0.045, 0.491, 0.023, 0.028, 'metal')
  tool.rod([0, 0.194, -0.042], [0, -0.057, 0.131], 0.019, teal)
  const slide = t => 1.21 + Math.sin(t * 1.61) * 0.3
  tool.parent.position.set(-0.083, 1.21, -0.627)
  animate(k.ctx, 'wash glass', (_, t) => { tool.parent.position.y = slide(t) })
  k.cyl(-1.28, 0.186, -0.148, 0.192, 0.161, 0.372, teal, 26)
  disc(k, -1.28, 0.374, -0.148, 0.178, 0.016, 'water', 'y')
  return { yaw: 2.31, z: -0.149, x: -0.421, hand: t => [-0.083, slide(t), -0.533], gaze: 0.079,
    target: [0.01, 1.427, -0.703], distance: 1.801, angle: [1.39, 0.13, 1], view: [0.81, 0.243, 1] }
}

export const parkActivities = {
  fountain, notice: fountain, shears: garden, hydrangea: garden, watering: garden, pottery, mower, liner: mower, sprinkler, glass,
}
