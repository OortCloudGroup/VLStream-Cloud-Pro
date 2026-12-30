import { each, grid, TAU } from './core.js'
import { occupant } from './occupants.js'

const mint = '#558d8a'
const tones = ['#4d8594', '#83b294', '#c8a155', '#7391aa', '#cd7f52', '#5ba6aa']

function medicineShelf(k, width, height, depth, index) {
  const step = (height - 0.72) / 4
  k.box(0, height * 0.5, -depth * 0.4, width, height, depth * 0.13, 'plinth')
  for (const side of [-1, 1]) k.box(side * width * 0.483, height / 2, 0, 0.176, height, depth, mint)
  k.box(0, height, 0, width, 0.196, depth, '#c6d7d6')
  each(4, i => {
    const y = 0.28 + i * step
    k.box(0, y, 0, width, 0.116, depth, 'metal')
    each(5, (j, f) => {
      const n = index + j * 2 + i, x = f * width * 0.92
      const color = tones[n % tones.length], h = step * (0.62 + 0.113 * Math.sin(i + x))
      k.box(x, y + 0.064 + h / 2, 0.09, width * 0.157, h, depth * 0.67, n % 4 ? 'ivory' : color)
      k.box(x, y + h * 0.357, 0.106 + depth * 0.34, width * 0.152, h * 0.319, 0.035, n % 4 ? color : 'ivory')
    })
  })
  k.box(0, height - 0.231, 0.517 * depth, width, 0.521, 0.142, mint)
  k.box(0, height - 0.231, 0.544 * depth, width * 0.42, 0.143, 0.168, 'ivory')
}

export function pharmacy(k, { w, d, h, rows, variant }) {
  const dispensary = variant === 'dispensing'
  const cols = dispensary ? 3 : 5, lines = Math.min(rows, Math.floor(d / 9))
  const aisle = d * 0.736 / lines
  grid(lines, cols, w * 0.837, d * 0.736, (x, z, i, j) => {
    const shelf = k.part('medicine cabinet', x, 0.39, z - d * 0.094)
    medicineShelf(shelf, w * 0.725 / cols, h * 0.581, Math.min(3.45, aisle * 0.41), i * cols + j)
    if (i % 2 === 0 && j === (i + 1) % cols) occupant(shelf, 0.584, 0, aisle * 0.48, 2.915, 2.972, 'medical', i)
  })
  k.box(0, 0.398, d * 0.298, w * 0.878, 0.056, 0.315, mint)
  k.box(0, 1.738, d * 0.412, w * 0.825, 2.711, 3.967, mint)
  k.box(0, 3.218, d * 0.412, w * 0.836, 0.362, 4.217, 'ivory')
  each(dispensary ? 2 : 5, (i, f) => {
    const x = f * w * 0.827, z = d * 0.409
    k.box(x, 3.89, z, 0.274, 1.078, 0.291, 'metal')
    k.box(x, 4.848, z, 2.938, 1.84, 0.288, 'ink')
    k.box(x, 4.859, z - 0.16, 2.677, 1.591, 0.062, 'display')
    k.box(x + 3.45, 3.706, z, 2.452, 0.516, 1.893, '#a1c8c3')
    if (!i || i % 2) occupant(k, x, 0.382, z - 3.636, 0.248, 3.22, 'medical', i)
  })
}

function gantry(kit, radius, depth, mri) {
  // Concentric shells leave a visible bore, with the table on its axis.
  const r = radius, accent = mri ? '#417995' : mint
  const shell = (v, material) => kit.surface(48, 1, (a, t) =>
    [Math.sin(a * TAU) * v, Math.cos(a * TAU) * v, (t - 0.5) * depth], material)
  shell(r, 'ivory')
  shell(r * 0.501, '#647580')
  for (const sign of [-1, 1]) {
    const dz = depth / 2 * sign
    kit.surface(48, 1, (a, t) => {
      const v = r * (0.5 + t * 0.5)
      return [Math.sin(a * TAU) * v, Math.cos(a * TAU) * v, dz]
    }, 'ivory')
    for (const [offset, thick, mat] of [[0.519, 0.062, accent], [0.591, 0.019, 'beaconCyan'], [0.964, 0.04, 'trim']]) {
      kit.ring(0, 0, dz, r * offset, r * offset, r * thick, mat).rotation.x = TAU / 4
    }
    kit.box(r * 0.781 * sign, 0.219, depth / 2 + 0.187, r * 0.183, r * 0.312, 0.365, 'ink')
    kit.box(r * 0.781 * sign, 0.576, depth / 2 + 0.391, r * 0.128, r * 0.095, 0.056, 'display')
  }
  if (mri) for (const z of [-depth * 0.34, depth * 0.293]) kit.ring(0, 0, z, r, r, 0.151, accent).rotation.x = TAU / 4
}

export function imagingSuite(k, { w, d, h, variant }, desk) {
  const mri = variant === 'mri'
  const r = Math.min(h * 0.47, d * 0.156), z = -d * 0.171
  const floor = k.part('scanner', 0, 0.442, z)
  floor.box(0, 0.006, d * 0.131, w * 0.481, 0.089, d * 0.771, mri ? '#8ba5b0' : '#7aa49e')
  floor.box(0, 0.56, 0, r * 2.354, 1.131, d * (mri ? 0.295 : 0.152), 'ivory')
  gantry(floor.part('gantry', 0, r + 0.391, 0), r, d * (mri ? 0.277 : 0.135), mri)
  floor.box(0, r * 0.34, d * 0.278, 4.873, r * 0.654, d * 0.323, 'ivory')
  floor.box(0, r * 0.697, d * 0.23, 4.955, 0.451, d * 0.462, 'metal')
  floor.box(0, r * 0.775, d * 0.225, 4.117, 0.339, d * 0.433, '#41617c')
  floor.oval(0, r * 0.864, d * 0.092, 1.581, 0.438, 1.284, 'ivory')
  occupant(floor, 4.442, 0.069, d * 0.223, -1.49, 3.212, 'medical')
  k.box(-w * 0.283, h * 0.242, 0, 0.763, h * 0.486, d * 0.765, '#84a9aa')
  k.box(-w * 0.283, h * 0.6, 0, 0.414, h * 0.23, d * 0.423, 'glassRoof')
  desk(k, -w * 0.392, -d * 0.072, 6.72, -TAU / 4, 2.114, 1)
  for (const sign of [-1, 1]) {
    k.box(-w * 0.424, 2.234, d * 0.338 * sign, w * 0.097, 4.025, d * 0.145, 'ivory')
    k.box(-w * 0.424, 4.349, d * 0.338 * sign, w * 0.101, 0.291, d * 0.149, mint)
  }
  each(4, (i, f) => {
    const dz = f * d * 0.622
    k.box(w * 0.405, 2.36, dz, 5.47, 4.032, d * 0.151, 'ivory')
    k.box(w * 0.405, 4.511, dz, 5.5, 0.213, d * 0.154, '#82acaa')
    k.box(w * 0.369, 3.616, dz, 0.278, 0.209, 3.86, 'steel')
    if (i % 2) k.box(w * 0.405, 5.044, dz, 2.421, 1.129, 3.459, '#e2e9df')
  })
}
