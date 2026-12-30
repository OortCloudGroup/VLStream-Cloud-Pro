import { each } from '../primitives/core.js'
import { DetailMesh } from '../primitives/detailMesh.js'
import { bench, disc, handTool, label, louver, panel, round, sides, teal } from './tools.js'
import { leaf, noise, particles } from './nature.js'

const leaves = ['#3b7939', '#458734', '#6b922f', '#74a23e', '#5a9731']

function branch(mesh, x, y, z, seed, n, tea = false) {
  const stem = tea ? 0.142 + noise(seed + 73) * 0.129 : 0.361
  const dx = tea ? noise(seed + 2) * 0.145 - 0.065 : 0.046
  const dz = tea ? noise(seed + 6) * 0.124 - 0.062 : 0
  mesh.span(tea ? '#719340' : '#63853b', [x, y, z], [x + dx, y + stem, z + dz], 0.0071, 0.0036, tea ? 5 : 8)
  each(n, i => {
    const t = i / n
    const l = (tea ? 0.104 : 0.152) * (0.85 + noise(i + seed) * 0.26)
    const col = tea && i >= n - 3 ? ['#c1d76d', '#8eb73b', '#9bc450', '#d3db73'][seed % 4] : leaves[(i + seed) % leaves.length]
    leaf(mesh, [x + dx * t, y + t * stem, z + dz * t], 2.39 * i + seed, l * (1 - t * 0.65), l * (tea ? 0.187 : 0.28), l * (t - 0.23), col)
  })
}

export function fruit(mesh, kind, x, y, z, i, radius = 0.053) {
  const apple = kind === 'apples'
  const r = (0.89 + 0.17 * noise(i)) * radius
  const tint = apple ? ['#b3321f', '#de5932', '#b9431d', '#df8c38'] : ['#d84225', '#e25a24', '#c73316', '#e94212']
  mesh.oval(tint[i % 4], [x, y, z], [r, r * (apple ? 1.071 : 0.931), r], 0, 0, 16)
  mesh.span(apple ? '#69502a' : '#47732c', [x, y + r * 0.84, z], [x + 0.01, y + r * 1.48, z], 0.0042, 0.0027)
  if (apple) leaf(mesh, [x + 0.01, y + r * 1.33, z], 0.417 + i, r * 1.46, r * 0.39, r * 0.48, '#3e7034')
  else each(5, j => leaf(mesh, [x, y + r * 0.964, z], j * 1.257 + i, r * 0.591, r * 0.124, -r * 0.238, '#43752d'))
}

export function crate(k, x, y, z, w, d, h, color, kind) {
  const bin = k.part('harvest crate', x, y, z)
  bin.box(0, 0.013, 0, w, 0.026, d, color)
  for (const s of sides) {
    for (const t of sides) bin.box(s * w * 0.47, h / 2, t * d * 0.464, 0.024, h, 0.024, color)
    each(3, i => {
      bin.box(s * w / 2, (i + 0.5) * h / 3, 0, 0.018, h * 0.244, d, color)
      bin.box(0, (i + 0.5) * h / 3, s * d / 2, w, h * 0.244, 0.018, color)
    })
  }
  if (kind) {
    const mix = new DetailMesh()
    each(5, (i, u) => each(4, (j, v) => {
      const a = i + 5 * j
      if (kind === 'greens') {
        each(11, b => leaf(mix, [u * w * 0.96, h - 0.057, v * d * 0.95], 2.395 * b,
          0.084 - b * 0.005, 0.035, 0.034 + b * 0.013, leaves[b % leaves.length]))
      } else fruit(mix, kind, u * w * 0.96, h - 0.014 + noise(a) * 0.033, v * d * 0.95, a, Math.min(w / 10.5, d / 8.4))
    }))
    mix.mount(bin, 'fresh produce')
  }
  return bin
}

function vines(k) {
  for (const x of k.ctx.onSite ? [0.357] : [0.357, 2.35, 4.37]) {
    const bed = new DetailMesh()
    k.box(x, 0.238, 0, 0.438, 0.12, 7.33, 'ivory')
    disc(k, x, 0.305, 0, 0.012, 7.33, 'ink')
    each(k.ctx.onSite ? 7 : 11, (i, f) => {
      const z = f * 6.58
      bed.span('#9ca796', [x, 0.294, z], [x, 3.68, z], 0.0039)
      bed.span('#527131', [x, 0.294, z], [x, 2.485, z], 0.017, 0.007)
      each(6, j => branch(bed, x - 0.04, 0.326 + 0.341 * j, z, j + i, 9))
      for (const h of [0.68, 1.126, 1.564]) {
        bed.span('#467039', [x, h + 0.217, z], [x - 0.208, h - 0.121, z], 0.005)
        each(6, j => fruit(bed, 'tomatoes', x - 0.083 - j * 0.024, h + 0.131 - 0.048 * j, z + (j % 2 ? 0.055 : -0.054), i + j, 0.051))
      }
    })
    bed.mount(k, 'tomatoes on trellises')
    if (k.ctx.onSite) {
      for (const z of [-3.49, 3.49]) k.box(x, 1.84, z, 0.044, 3.68, 0.044, 'metal')
      k.box(x, 3.68, 0, 0.05, 0.05, 7.19, 'steel')
    }
    each(5, (_, f) => k.box(x, 0.104, 6.6 * f, 0.068, 0.207, 0.14, 'steel'))
  }
  crate(k, -0.605, 0, 0.746, 0.596, 0.414, 0.217, teal, 'tomatoes')
  return { x: -0.501, z: 0.108, lean: 0.239, hand: t => [0.106, 1.054 + 0.036 * Math.sin(t * 2), 0.088],
    support: [0.159, 1.18, -0.104], target: [0.184, 1.116, 0], angle: [-0.63, 0.32, 1], distance: 0.886,
    view: [-0.21, 0.206, 1], center: [-0.061, 1.005, 0], range: 3.91 }
}

function orchard(k) {
  const plant = new DetailMesh()
  plant.span('#6a4930', [0.89, 0, 0], [0.863, 1.88, -0.022], 0.109, 0.037, 12)
  each(12, i => {
    const z = Math.sin(i * 2.41) * 0.773, h = 1.124 + Math.abs(z) * 0.249 + i * 0.109
    const x = i % 2 ? 1.641 : 0.076
    plant.span('#654829', [0.872, h - 0.336, 0], [x, h + 0.231, z], 0.043, 0.013)
    each(6, j => {
      const b = j / 6
      branch(plant, x * (1 - b) + 0.87 * b, h + 0.191 - b * 0.551, z * (1 - b), j + i, 9)
    })
    each(3, j => fruit(plant, 'apples', x + 0.049 + j * 0.072, h + 0.103 - j * 0.047, z + (j % 2 ? -0.069 : 0.041), i + j, 0.064))
  })
  const tree = plant.mount(k, 'bearing apple tree')
  for (const x of k.ctx.onSite ? [] : [0, 3.47, -3.53]) {
    disc(k, x + 0.756, 0.023, -0.529, 0.016, 11, rubberPipe)
    for (const z of [-2.61, -5.21, -7.8]) {
      const copy = tree.clone()
      copy.position.set(x, 0, z)
      copy.rotation.y = z * 2.1
      copy.userData.keep = true
      k.parent.add(copy)
    }
  }
  crate(k, -0.332, 0, 0.839, 0.676, 0.491, 0.217, 'timber', 'apples')
  return { x: -0.497, z: 0.151, hand: t => [0.115, 1.178 + Math.sin(1.91 * t) * 0.023, 0.144], support: [0.106, 1.314, -0.093], gaze: 0.382,
    target: [0.213, 1.227, 0.024], angle: [-0.62, 0.27, 1], distance: 0.92, center: [0.129, 1.045, 0.14], view: [-0.146, 0.24, 1] }
}
const rubberPipe = '#273838'

function tea(k) {
  const bed = new DetailMesh()
  each(k.ctx.onSite ? 23 : 49, (i, v) => each(7, (j, u) => {
    const seed = i * 97 + j * 13
    const x = u * 1.108 + (noise(seed) - 0.5) * 0.146
    const z = v * (k.ctx.onSite ? 2.46 : 6.87) + (noise(seed + 1) - 0.5) * 0.14
    branch(bed, 0.506 + x, 0.796 - 0.71 * x * x + noise(seed + 3) * 0.089, z, seed, 7, true)
  }))
  // The sprig just above the lip of the basket is the one being picked.
  branch(bed, 0.084, 0.782, -0.067, 199, 8, true)
  const leaves = bed.mount(k, 'tea shoots')
  const shrubs = new DetailMesh()
  const leavesPalette = ['#537e31', '#669738', '#476d2a', '#4b8830']
  const rows = k.ctx.onSite ? 0 : 7
  for (let i = -rows; i <= rows; i++) {
    const x = i * 1.89
    each(k.ctx.onSite ? 5 : 41, j => {
      const seed = (i + 7) * 47 + j
      const z = (k.ctx.onSite ? 1.204 : 7.14) - j * 0.602
      const cx = x + 0.517 + Math.sin(z * 0.46) * Math.min(0.61, z * z * 0.0042)
      const cy = 0.419 + noise(seed) * 0.055
      shrubs.oval(['#31592a', '#38642a', '#3e6e2a'][seed % 3], [cx, cy, z], [0.606, 0.443, 0.689], 0, 0, 9)
      // Low foliage breaks up the horizon without cloning hundreds of
      // individual stems into the distant rows.
      each(6, (n, f) => {
        const offset = f * 1.12 + noise(seed + n) * 0.064
        const y = cy + 0.374 - 0.83 * offset * offset
        shrubs.oval(leavesPalette[(seed + n) % leavesPalette.length], [cx + offset, y, z + noise(seed * 7 + n) * 0.59 - 0.29],
          [0.129, 0.074 + noise(seed + n + 4) * 0.081, 0.194], 0, n * 2.4, 6)
      })
    })
    if (Math.abs(i) < 2 && i !== 0) {
      const extra = leaves.clone()
      extra.position.x = x
      if (i > 0) {
        extra.rotation.y = Math.PI
        extra.position.x += 1.012
      }
      k.parent.add(extra)
    }
  }
  shrubs.mount(k, 'tea hedgerows')
  const basket = new DetailMesh()
  basket.profile('#a98144', [[0, 0.111, 0.111], [0.18, 0.184, 0.184], [0.293, 0.18, 0.18]])
  each(17, i => basket.hoop(i % 2 ? '#d5ac65' : '#bb8a52', [0, i * 0.017, 0], 0.114 + Math.min(0.07, i * 0.0064), 0.009))
  each(29, i => leaf(basket, [0, 0.236, 0], i * 2.39, 0.14, 0.035, noise(i) * 0.071, '#8da147'))
  basket.mount(k, 'picking basket').position.set(-0.34, 0.647, 0.364)
  return { x: -0.554, hand: [-0.29, 0.875, 0.223], support: t => [0.071 + 0.04 * Math.sin(t * 1.8), 1.023, -0.068],
    gaze: 0.746, lean: 0.435, target: [0.107, 0.972, -0.01], angle: [-0.018, 0.991, 1], distance: 1.127,
    view: [-0.203, 0.49, 1], center: [-0.134, 1.074, 0], range: 3.72 }
}

function sacks(k) {
  k.box(-1.942, 0.071, -2.113, 1.946, 0.141, 1.22, 'timber')
  each(5, i => each(6, j => {
    const x = -1.942 + (j % 3 - 1) * 0.614 + Math.sin(i * 19 + j) * 0.033
    const z = -2.113 + (j < 3 ? 0.294 : -0.294)
    const pack = k.part('grain sack', x, 0.217 + i * 0.137, z)
    pack.parent.rotation.y = Math.sin(i * 7.47 + j) * 0.06
    pack.oval(0, 0, 0, 0.337, 0.097, 0.315, i % 2 ? '#c8b388' : '#d9c499')
    pack.box(0, 0.001, 0.295, 0.412, 0.015, 0.034, '#a88855')
  }))
  k.box(1.826, 0.565, -2.598, 2.71, 1.135, 1.432, '#345e64')
  for (const s of sides) k.box(1.826 + s * 1.299, 1.229, -2.598, 0.084, 0.248, 1.428, 'metal')
  k.box(1.826, 1.113, -2.596, 2.748, 0.173, 1.464, 'rackGrille')
  k.box(1.826, 1.289, -3.279, 2.681, 0.241, 0.069, teal)
  for (const x of [0.63, 1.34, 2.27, 3.025]) k.box(x, 0.563, -1.858, 0.082, 1.135, 0.082, 'steel')
}

function kernels(k, action) {
  bench(k, 0.681, -0.188, 1.54, 1.21, 0.871)
  const tray = k.part('grain pan', 0.225, 0.879, 0.135)
  disc(tray, 0, 0.022, 0, 0.238, 0.038, 'metal', 'y', 44)
  tray.ring(0, 0.058, 0, 0.232, 0.232, 0.011, 'steel')
  const grains = new DetailMesh()
  each(780, i => {
    const a = 2.399 * i, r = Math.sqrt(noise(i + 71)) * 0.216
    grains.oval(i % 3 === 0 ? '#cf9d43' : '#e3bf6e', [Math.cos(a) * r, 0.05 + (0.22 - r) * 0.156 + 0.016 * noise(i), Math.sin(a) * r],
      [0.009, 0.005, 0.005], noise(i + 21), a, 6)
  })
  grains.mount(tray, 'kernels')
  const meter = action === 'grainMeter'
  if (meter) {
    sacks(k)
    panel(k, 0.37, 1.07, -0.225, 0.303, 0.191, teal, 'trace')
    disc(k, 0.37, 0.932, -0.237, 0.026, 0.119, 'stainless', 'y')
    round(k, 0.816, 0.944, 0.023, 0.472, 0.147, 0.517, 0.024, '#286868')
    disc(k, 0.821, 1.106, -0.059, 0.167, 0.18, 'stainless', 'y')
    disc(k, 0.821, 1.194, -0.059, 0.15, 0.006, '#cca151', 'y')
    k.ring(0.821, 1.193, -0.059, 0.161, 0.161, 0.008, 'metal')
    for (const x of [0.93, 0.991]) disc(k, x, 0.958, 0.287, 0.017, 0.016, 'beaconGreen')
    label(k, 0.703, 0.952, 0.283, 0.133, 0.069)
  } else {
    for (const x of [-3.63, 2.759]) {
      k.box(x, 1.684, -1.58, 0.159, 3.372, 0.159, 'steel')
      k.box(x, 3.34, -0.117, 0.117, 0.168, 4.32, 'steel')
    }
    k.box(-0.48, 3.44, -0.117, 6.878, 0.128, 4.353, 'corrugated')
    round(k, 0.876, 1.105, -0.33, 0.541, 0.468, 0.549, 0.035, '#d2dee0')
    louver(k, 0.88, 1.085, -0.05, 0.37, 0.238)
    k.cyl(0.882, 1.527, -0.339, 0.297, 0.078, 0.416, 'metal', 26)
    disc(k, 0.228, 1.154, -0.258, 0.076, 0.522, 'stainless', 'y')
    particles(k, 'grain fall', 84, 0.006, '#d1a34f', (p, t, a, b) => {
      p.set(0.223 + a * 0.037, 1.213 - 0.24 * t * t, 0.061 + b * 0.03)
      return 1
    }, 3.47)
    k.rod([0.226, 1.358, -0.258], [0.232, 1.225, 0.069], 0.052, 'stainless')
  }
  return { hand: handTool(k, [-0.076, 1.038, 0.207], meter ? 'meter' : 'torch', 0.022), support: [-0.081, 0.919, -0.035],
    x: -0.619, gaze: 0.753, lean: 0.361, view: meter ? [-0.05, 0.432, 1] : [0.423, 0.223, 1],
    target: meter ? [0.284, 1.023, 0.131] : [0.222, 0.984, 0.12],
    distance: meter ? 1.337 : 1.061, angle: meter ? [0.061, 0.433, 1] : [0.19, 0.97, 1] }
}

export const harvestActivities = { apples: orchard, tomatoes: vines, tea, kernels, grainMeter: kernels }
