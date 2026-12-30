import { animate, each } from '../primitives/core.js'
import { DetailMesh } from '../primitives/detailMesh.js'
import { bench, circle, cord, disc, enamel, halfPi, handTool, label, louver, panel, round, rubber, sides, teal } from './tools.js'
import { jet, leaf, noise, particles } from './nature.js'
import { person } from './people.js'

function greens(k, x, y, z, r, count, rice = false) {
  const filling = new DetailMesh()
  const colors = rice ? ['#fcdd8c', '#ebbd6c', '#d49347', '#f0ce6b'] : ['#5d942c', '#e8ae37', '#bd5335', '#89af47']
  each(count, i => {
    const u = Math.sqrt(noise(i + 8)), a = i * 2.39996
    const size = r * (0.126 + 0.08 * noise(i))
    filling.oval(colors[(i + (i % 3)) % 4], [x + r * u * Math.cos(a), y + (1 - u) * r * 0.38 + noise(i + 87) * 0.013, z + r * u * Math.sin(a)],
      [size, size * 0.58, size * 0.61], a, i * 0.427, 7)
  })
  filling.mount(k, 'dish')
}

function steam(k, x, y, z) {
  particles(k, 'steam', 93, 0.019, 'whitewater', (p, t, a, b) => {
    p.set(x + (a - 0.5) * 0.347 + Math.sin(6.28 * t) * b * 0.047, y + t * (0.312 + a * 0.167), z + (b - 0.5) * 0.219)
    return (1 - t) * (0.219 + b * 0.409)
  }, 0.617)
}

function porcelain(k, x, y, z, r, deep = false) {
  const h = deep ? r * 0.702 : r * 0.216
  k.cyl(x, y + h / 2, z, r, r * 0.459, h, enamel, 32)
  k.ring(x, y + h, z, r * 0.955, r * 0.955, r * 0.039, enamel)
  k.ring(x, y + h + 0.002, z, r * 0.891, r * 0.891, r * 0.012, '#426c8d')
}

function tray(k, x, y, z, covered) {
  const box = k.part('divided tray', x, y, z)
  const base = covered ? '#ecdec2' : 'metal'
  round(box, 0, 0.024, 0, 0.337, 0.048, 0.236, 0.018, base)
  for (const s of sides) {
    round(box, s * 0.079, 0.053, 0, 0.147, 0.016, 0.207, 0.007, '#b6b4a2')
    greens(box, s * 0.079, 0.068, 0, 0.067, 64, s < 0)
  }
  if (covered) {
    round(box, 0, 0.074, 0, 0.347, 0.076, 0.242, 0.023, 'guardGlass')
    box.box(0, 0.076, 0, 0.028, 0.078, 0.251, '#31958d')
    label(box, 0.093, 0.052, 0.123, 0.086, 0.051)
  }
}

function cabinet(k, x, z, width, height, doors, controlPanel = false) {
  const w = width / doors, top = height - (controlPanel ? 0.249 : 0.043)
  k.box(x, height * 0.5, z - 0.056, width, height, 0.099, rubber)
  each(doors, (_, f) => {
    const px = x + f * width
    k.box(px, (top + 0.094) / 2, z, w - 0.012, top - 0.098, 0.045, 'stainless')
    for (const s of sides) disc(k, px + s * w * 0.225, top - 0.083, z + 0.046, 0.012, 0.05, 'metal')
    disc(k, px, top - 0.083, z + 0.073, 0.014, w * 0.546, rubber, 'x')
  })
  if (controlPanel) {
    k.box(x, height - 0.125, z - 0.006, width, 0.222, 0.049, 'stainless')
    for (const offset of [-0.795, -0.742]) disc(k, x - offset, height - 0.121, z + 0.027, 0.013, 0.014, 'beaconGreen')
    louver(k, x - 0.274, height - 0.124, z + 0.021, 0.39, 0.139, 5)
  }
}

// Separate the hot line, plate rack, and covered packing lines.
export function kitchenLine(k, place, action) {
  const hot = action === 'wok' || place === 'pass'
  k.box(0, 2.1, -3.42, 17, 4.2, 0.12, 'tile')
  k.box(0, 1.06, -3.31, 13.5, 0.32, 0.08, 'stainless')
  bench(k, 0, -2.75, 13.5, 1.21, 0.91, 'stainless')
  each(6, (i, f) => {
    const x = f * 10.92
    k.box(x, 0.453, -2.746, 1.807, 0.811, 1.063, 'stainless')
    cabinet(k, x, -2.205, 1.811, 0.845, 3)
    if (hot) {
      k.box(x, 2.35, -2.87, 1.81, 0.68, 1.28, 'stainless')
      louver(k, x, 2.33, -2.203, 1.65, 0.5, 7)
      k.box(x, 3.28, -2.82, 0.84, 1.23, 0.92, 'stainless')
      k.box(x, 1.97, -2.73, 1.74, 0.034, 0.39, 'lamp')
      disc(k, x, 1.825, -3.035, 0.019, 1.654, 'stainless', 'x')
      each(4, (j, u) => {
        const px = x - 0.393 + u * 0.703
        k.ring(px, 1.825, -3.035, 0.044, 0.044, 0.007, rubber).rotation.z = halfPi
        disc(k, px, 1.591, -3.034, 0.013, 0.395, 'metal', 'y', 12)
        if (j % 2) k.oval(px, 1.349, -3.024, 0.071, 0.079, 0.037, 'stainless')
        else k.box(px, 1.36, -3.02, 0.087, 0.131, 0.015, 'stainless')
      })
    } else {
      for (const s of sides) k.box(x + s * 0.881, 1.64, -3.203, 0.037, 1.471, 0.039, 'metal')
      for (const y of [1.392, 1.891, 2.341]) {
        k.box(x, y, -3.069, 1.79, 0.038, 0.444, 'stainless')
        for (const s of sides) {
          const px = x + s * 0.441
          if (action === 'dishwasher' || i % 3 === 0) {
            each(6, j => k.cyl(px, y + 0.044 + j * 0.031, -3.038, 0.179, 0.136, 0.048, j % 3 ? enamel : '#a2c3c3', 18))
          } else {
            k.box(px, y + 0.148, -3.031, 0.659, 0.244, 0.367, enamel)
            k.box(px, y + 0.276, -3.031, 0.681, 0.035, 0.392, i % 2 ? teal : '#557996')
            k.box(px, y + 0.159, -2.842, 0.207, 0.071, 0.017, '#6f8c92')
          }
        }
      }
    }
    if (hot && i % 2) {
      k.cyl(x, 1.1, -2.61, 0.282, 0.254, 0.377, 'stainless', 24)
      disc(k, x, 1.301, -2.61, 0.29, 0.026, 'metal', 'y')
      for (const s of sides) k.ring(x + s * 0.29, 1.21, -2.61, 0.077, 0.119, 0.014, rubber)
      k.ring(x, 1.323, -2.61, 0.073, 0.043, 0.013, rubber).rotation.x = halfPi
    } else {
      for (const shift of [-0.431, 0, 0.427]) each(5, j => {
        const px = x + shift
        k.cyl(px, 0.929 + 0.032 * j, -2.58, 0.165, 0.099, 0.036, enamel, 20)
      })
    }
  })
}

function service(k, action) {
  const line = action === 'trays'
  if (line) {
    bench(k, 1.63, 0.017, 3.452, 0.562, 0.859, rubber)
    for (const x of [0.575, 2.754]) {
      for (const s of sides) k.box(x, 0.384, s * 0.219, 0.069, 0.768, 0.061, 'metal')
      k.box(x, 0.176, 0, 0.062, 0.064, 0.475, 'metal')
    }
    k.box(1.644, 0.179, 0, 3.47, 0.039, 0.117, 'stainless')
    k.box(2.431, 0.523, 0.07, 0.66, 0.436, 0.481, 'stainless')
    louver(k, 2.423, 0.496, 0.312, 0.346, 0.181, 6)
    for (const z of [-0.238, 0.273]) k.box(1.63, 0.851, z, 3.449, 0.139, 0.047, 'metal')
    const belt = k.moving('sealed meals')
    each(7, i => tray(belt, 0.111 + i * 0.481, 0.859, 0.014, true))
    animate(k.ctx, 'inspect trays', (_, t) => { belt.parent.position.x = 0.122 + 0.15 * Math.sin(1.372 * t) })
    return { x: -0.62, lean: 0.297, gaze: 0.747, hand: handTool(k, [-0.141, 0.942, 0.226], 'scanner'),
      target: [0.366, 0.918, 0], angle: [-0.472, 1.239, 1], distance: 1.159, view: [-0.557, 0.437, 1] }
  }
  const wok = action === 'wok'
  bench(k, 0.817, 0, 2.233, 0.91, 0.851)
  if (wok) {
    k.box(0.812, 0.425, -0.02, 2.142, 0.716, 0.8, 'stainless')
    cabinet(k, 0.812, 0.401, 2.142, 0.783, 3, true)
    for (const x of [0.092, 1.06]) {
      k.cyl(x, 0.927, 0, 0.257, 0.094, 0.161, '#252d30', 36)
      k.ring(x, 1.015, 0, 0.259, 0.259, 0.009, '#273135')
      for (const s of sides) k.ring(x + s * 0.27, 1.022, 0, 0.051, 0.071, 0.01, rubber)
      greens(k, x, 1.017, 0, 0.18, 122)
      disc(k, x, 0.658, 0.451, 0.069, 0.085, rubber)
      k.box(x, 0.687, 0.498, 0.011, 0.041, 0.007, enamel)
    }
    steam(k, 0.173, 1.054, 0)
  } else {
    tray(k, -0.083, 0.852, 0.248, false)
    each(4, i => {
      const x = 0.172 + i * 0.454
      round(k, x, 0.894, -0.152, 0.429, 0.094, 0.472, 0.036, 'metal')
      round(k, x, 0.942, -0.152, 0.394, 0.023, 0.425, 0.011, '#898e83')
      greens(k, x, 0.957, -0.152, 0.183, 112, i % 2)
    })
    for (const x of [-0.124, 1.801]) disc(k, x, 1.231, -0.43, 0.021, 0.776, 'steel', 'y')
    k.box(0.836, 1.588, -0.215, 2.11, 0.023, 0.593, 'guardGlass')
  }
  const ladle = k.moving('ladle')
  ladle.rod([-0.109, 0.053, 0.082], [0.319, -0.131, -0.186], 0.012, 'metal')
  ladle.rod([-0.112, 0.053, 0.083], [0.063, -0.026, -0.04], 0.022, rubber)
  ladle.oval(0.337, -0.143, -0.201, 0.078, 0.024, 0.061, 'steel')
  greens(ladle, 0.337, -0.119, -0.201, 0.053, 16)
  animate(k.ctx, 'serve', (_, t) => {
    const a = t * 1.891
    ladle.parent.position.set(-0.209 + 0.059 * Math.cos(a), (wok ? 1.213 : 1.14) + 0.046 * Math.sin(a), (wok ? 0.208 : 0.081) + 0.105 * Math.cos(a))
    ladle.parent.rotation.y = 0.214 * Math.sin(a)
  })
  return { x: -0.743, hand: () => ladle.parent.position, lean: 0.236, gaze: 0.689,
    target: wok ? [0.092, 1.059, 0.014] : [0.105, 1.016, -0.032], distance: wok ? 1.084 : 1.232,
    angle: [0.269, 0.918, 1], view: [wok ? 0.423 : -0.522, 0.474, 1], center: [0.227, 1.027, 0] }
}

function basket(k, x, y, z) {
  const bamboo = '#c38a49'
  disc(k, x, y + 0.058, z, 0.184, 0.116, bamboo, 'y', 48)
  disc(k, x, y + 0.118, z, 0.173, 0.008, '#dfbb7c', 'y')
  for (const h of [0.017, 0.045, 0.098, 0.128, 0.16]) k.ring(x, y + h, z, 0.18, 0.18, 0.012, h < 0.1 ? '#a9713d' : bamboo)
  circle(6, (c, s) => {
    const xp = x + 0.107 * c, zp = z + 0.107 * s
    k.oval(xp, y + 0.145, zp, 0.047, 0.042, 0.048, '#f5e8cc')
    circle(8, (a, b) => k.oval(xp + 0.014 * a, y + 0.177, zp + 0.014 * b, 0.009, 0.014, 0.009, '#f0dfbf'))
  })
  k.oval(x, y + 0.148, z, 0.052, 0.046, 0.049, '#f6edd6')
  steam(k, x, y + 0.165, z)
}

function dining(k, action) {
  const finish = action === 'plating'
  if (finish) {
    bench(k, 0.652, 0, 1.807, 0.959, 0.901)
    basket(k, 1.142, 0.903, -0.127)
    for (const x of [0.027, 0.448, 0.865]) {
      porcelain(k, x, 0.905, 0.194, 0.185)
      greens(k, x, 0.952, 0.194, 0.098, 97)
      circle(6, (a, b) => {
        k.oval(x + a * 0.121, 0.962, 0.194 + b * 0.121, 0.026, 0.017, 0.026, '#8e5e43')
        k.oval(x + a * 0.121, 0.977, 0.194 + b * 0.121, 0.013, 0.008, 0.013, '#c8ac7e')
      })
    }
    const tongs = k.moving('plating tongs', -0.114, 1.137, 0.174)
    for (const s of sides) tongs.rod([-0.063, 0.067, 0], [0.147, -0.136, s * 0.014], 0.006, 'metal')
    tongs.oval(0.146, -0.125, 0, 0.025, 0.009, 0.015, '#60902e')
    animate(k.ctx, 'finish', (_, t) => { tongs.parent.position.y = 1.171 + 0.039 * Math.cos(t * 1.813) })
    return { x: -0.611, hand: () => tongs.parent.position, lean: 0.298, gaze: 0.762,
      target: [0.104, 1.001, 0.184], distance: 0.752, angle: [0.196, 1.132, 1] }
  }
  disc(k, 0.578, 0.403, 0, 0.081, 0.806, 'steel', 'y')
  disc(k, 0.578, 0.028, 0, 0.379, 0.056, 'metal', 'y')
  disc(k, 0.578, 0.831, 0, 0.724, 0.061, 'timber', 'y', 48)
  person(k, 'visitor', { x: 1.526, yaw: -1.586, z: 0, hand: [1.077, 0.911, -0.204], pose: 'sit', phase: 1.74 })
  disc(k, 1.514, 0.227, 0, 0.247, 0.454, '#775742', 'y')
  for (const z of [0.329, -0.329]) {
    porcelain(k, 0.873, 0.862, z, 0.104, true)
    for (const s of sides) k.rod([0.887, 0.871, z - 0.131 + s * 0.012], [1.098, 0.871, z - 0.155 + s * 0.014], 0.005, '#6d4124')
  }
  const serving = k.moving('serving board', 0.143, 0.933, 0.029)
  round(serving, 0, 0, 0, 0.441, 0.041, 0.549, 0.018, '#884931')
  basket(serving, 0, 0.021, 0)
  animate(k.ctx, 'serve dim sum', (_, t) => { serving.parent.position.y = 0.969 + Math.sin(1.635 * t) * 0.079 })
  const grip = s => () => [-0.079, serving.parent.position.y, 0.021 + 0.164 * s]
  return { x: -0.559, z: 0.012, hand: grip(1), support: grip(-1), lean: 0.347, gaze: 0.654,
    target: [0.131, 1.114, 0.061], distance: 0.883, angle: [0.286, 0.943, 1], center: [0.446, 0.856, 0], view: [0.013, 0.477, 1] }
}

function washing(k, action) {
  const dishes = action === 'dishwasher'
  bench(k, 0.612, -0.041, 1.868, 0.969, 0.782)
  k.box(0.709, 0.391, -0.077, 1.628, 0.657, 0.843, 'stainless')
  cabinet(k, 0.709, 0.343, 1.628, 0.718, 3)
  if (dishes) {
    round(k, 1.146, 1.318, -0.043, 0.911, 1.109, 0.953, 0.073, 'metal')
    k.box(0.681, 1.058, -0.036, 0.024, 0.496, 0.817, '#303f4a')
    panel(k, 1.169, 1.596, 0.454, 0.438, 0.198)
    disc(k, 1.149, 1.287, 0.471, 0.027, 0.676, rubber, 'x')
    const tray = k.moving('draining rack')
    round(tray, 0.39, 0.838, 0, 0.953, 0.103, 0.711, 0.023, '#537f96')
    each(12, i => {
      const x = -0.023 + i * 0.073
      for (const z of [-0.166, 0.166]) {
        disc(tray, x, 0.99, z, 0.138, 0.015, enamel, 'x', 32)
        disc(tray, x + 0.013, 0.99, z, 0.095, 0.021, '#c0d3d5', 'x')
        tray.ring(x - 0.008, 0.99, z, 0.129, 0.129, 0.004, teal).rotation.z = halfPi
      }
    })
    steam(k, 0.644, 1.108, 0)
    animate(k.ctx, 'unload', (_, t) => { tray.parent.position.x = 0.123 + Math.sin(t * 1.163) * 0.132 })
    return { x: -0.498, lean: 0.376, hand: () => [-0.08 + tray.parent.position.x, 0.854, 0.23],
      support: () => [-0.08 + tray.parent.position.x, 0.854, -0.231], gaze: 0.652,
      target: [0.439, 1.026, 0], distance: 1.287, angle: [-0.589, 0.734, 1] }
  }
  for (const z of [-0.472, 0.392]) k.box(0.61, 0.855, z, 1.854, 0.169, 0.068, 'metal')
  for (const x of [-0.289, 0.606, 1.512]) k.box(x, 0.852, -0.039, 0.063, 0.173, 0.845, 'metal')
  for (const x of [0.169, 1.056]) {
    k.box(x, 0.818, -0.042, 0.822, 0.028, 0.806, 'water')
    cord(k, [[x, 0.94, -0.471], [x, 1.456, -0.465], [x, 1.61, -0.328], [x, 1.53, -0.081], [x, 1.324, 0]], 0.026, 'metal')
    disc(k, x, 1.306, 0, 0.052, 0.117, 'steel', 'y')
  }
  const veg = new DetailMesh()
  each(7, j => each(13, i => leaf(veg, [0.147 + Math.sin(j * 4.25) * 0.182, 0.814, Math.cos(j * 4.25) * 0.199],
    2.36 * i + j, 0.129 - i * 0.006, 0.044, 0.059 + i * 0.009, ['#729939', '#94af50', '#457a37'][i % 3])))
  veg.mount(k, 'leaf vegetables')
  const held = k.moving('rinse', -0.054, 0.996, 0.098)
  const bunch = new DetailMesh()
  each(17, j => leaf(bunch, [0, 0, 0], 0.291 * Math.sin(j * 2.4) - 0.331, 0.202 + j * 0.005, 0.055, 0.109 * Math.cos(j), j % 2 ? '#8ab448' : '#48804a'))
  bunch.mount(held, 'lettuce')
  for (const s of [-1, 0, 1]) jet(k, [0.17 + 0.014 * s, 1.254, 0], [0.131 + 0.036 * s, 0.97, 0.021], 0.002, 0.008)
  animate(k.ctx, 'turn leaves', (_, t) => { held.parent.rotation.x = Math.sin(t * 1.741) * 0.381 })
  return { x: -0.611, hand: [-0.059, 0.996, 0.111], lean: 0.349, gaze: 0.688,
    target: [0.134, 1.087, 0.022], distance: 0.939, angle: [0.231, 0.762, 1] }
}

export const cateringActivities = { buffet: service, wok: service, trays: service, plating: dining, steamer: dining, washing, dishwasher: washing }
