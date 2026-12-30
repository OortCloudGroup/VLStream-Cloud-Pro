import { animate, each, grid } from '../primitives/core.js'
import { bench, circle, cord, disc, enamel, keys, louver, orange, panel, round, rubber, sides, teal } from './tools.js'
import { person } from './people.js'
import { pot } from './nature.js'
import { rack } from './interiors.js'

function lamp(k, x, z, y) {
  disc(k, x, y + 0.011, z, 0.112, 0.022, rubber, 'y')
  k.rod([x, y, z], [x + 0.084, y + 0.418, z], 0.01, rubber)
  k.rod([x + 0.084, y + 0.418, z], [x - 0.211, y + 0.64, z], 0.011, 'steel')
  k.cyl(x - 0.211, y + 0.587, z, 0.041, 0.124, 0.132, '#54636a', 24)
  disc(k, x - 0.211, y + 0.521, z, 0.11, 0.008, 'lamp', 'y')
}

function pads(k, x, y, z) {
  k.box(x, y + 0.019, z, 0.247, 0.038, 0.32, '#a8643b')
  k.box(x, y + 0.04, z, 0.237, 0.006, 0.317, '#ece6ce')
  each(14, (_, u) => k.box(x, y + 0.044, z + u * 0.288, 0.209, 0.001, 0.001, '#928f84'))
  k.rod([x - 0.054, y + 0.049, z + 0.119], [x + 0.031, y + 0.049, z - 0.043], 0.007, rubber)
}

function terrain(k, action) {
  const relief = action === 'terrain'
  bench(k, 0.576, -0.097, 1.762, 1.126, 0.897, relief ? '#33475b' : 'timber')
  const model = k.part('model', 0.298, 0.895, -0.009)
  model.box(0, 0.027, 0, 0.923, 0.054, 0.733, '#ded2af')
  if (relief) {
    grid(26, 34, 0.909, 0.707, (x, z) => {
      const hill = 0.125 + 0.1 * Math.sin(x * 9 + z * 7.211) * Math.cos(x * 5 + 0.7) + 0.04 * Math.cos(z * 12.228)
      const river = Math.abs(z - 0.087 * Math.cos(x * 11.389)) < 0.039
      const h = river ? 0.012 : Math.max(0.026, hill)
      model.box(x, 0.053 + h / 2, z, 0.027, h, 0.027, river ? '#518dba' : h > 0.179 ? '#c6b590' : h > 0.115 ? '#648557' : '#a0ac6f')
    })
    radioSet(k, 1.013, 0.9, 0.101)
    person(k, 'security', { x: 1.077, z: -1.039, yaw: -0.704, phase: 1.563, gaze: 0.419 })
  } else {
    model.box(0, 0.056, 0, 0.891, 0.006, 0.717, '#a0ae80')
    for (const x of [-0.383, -0.019, 0.371]) model.box(x, 0.061, 0, 0.041, 0.006, 0.729, '#8b918b')
    for (const z of [-0.302, -0.019, 0.293]) model.box(0, 0.062, z, 0.884, 0.006, 0.044, '#8b918b')
    for (const [x, z, h, w] of [[-0.238, -0.169, 9, 0.151], [0.216, -0.116, 14, 0.189],
      [0.156, 0.127, 6, 0.221], [-0.158, 0.114, 3, 0.191]]) {
      model.box(x, 0.064 + h * 0.014, z, w - 0.023, h * 0.028, 0.095, '#acbebf')
      each(h + 1, j => model.box(x, 0.065 + j * 0.028, z, w, 0.011, 0.116, enamel))
      each(5, (_, u) => model.oval(x + u * 0.231, 0.083, z + 0.092, 0.021, 0.029, 0.021, '#598140'))
    }
    lamp(k, 1.251, -0.471, 0.899)
    person(k, 'designer', { x: 0.554, z: -1.06, yaw: -0.463, phase: 2.164, hand: [0.549, 1.021, -0.507], gaze: 0.573 })
  }
  pads(k, 0.994, 0.899, -0.324)
  const ruler = k.moving('scale ruler', -0.158, 1.142, 0.273)
  ruler.rod([0, 0, 0], [0.386, -0.092, -0.198], 0.008, relief ? orange : '#cec093', true)
  animate(k.ctx, 'discuss', (_, t) => { ruler.parent.rotation.y = Math.sin(t * 1.239) * 0.35 })
  return { x: -0.742, lean: 0.226, hand: [-0.158, 1.142, 0.273], gaze: 0.586,
    target: [0.307, 1.113, 0.051], angle: [0.313, relief ? 1.431 : 0.803, 1], distance: 1.158,
    view: [0.784, 0.519, 1], center: [0.13, 1.08, -0.133] }
}

function mixer(k) {
  bench(k, 0.459, 0, 1.461, 0.879, 0.891, '#704734')
  const board = k.part('faders', 0.302, 0.994, 0)
  board.parent.rotation.x = 0.142
  round(board, 0, 0, 0, 0.953, 0.108, 0.676, 0.027, '#273442')
  each(18, (i, f) => {
    const x = f * 0.886
    each(5, (j, u) => disc(board, x, 0.067, u * 0.282 - 0.139, 0.017, 0.036,
      [teal, '#cf7f4d', '#abc6c8', '#8297af', '#5f747e'][j], 'y', 14))
    board.box(x, 0.059, 0.184, 0.007, 0.01, 0.227, rubber)
    each(9, (_, v) => board.box(x + 0.014, 0.057, 0.188 + v * 0.224, 0.009, 0.007, 0.002, '#c1c9bf'))
    if (i !== 1) board.box(x, 0.074, 0.166 + Math.sin(i * 1.626) * 0.087, 0.032, 0.027, 0.049, enamel)
    board.box(x, 0.059, 0.021, 0.024, 0.012, 0.021, i % 4 ? 'beaconGreen' : 'beaconAmber')
  })
  const grip = board.moving('fader', -0.369, 0.077, 0.151)
  grip.box(0, 0, 0, 0.034, 0.033, 0.049, '#d45d44')
  animate(k.ctx, 'mix', (_, t) => { grip.parent.position.z = 0.155 + 0.071 * Math.sin(t * 1.421) })
  pads(k, 0.988, 0.896, -0.046)
  return { x: -0.658, lean: 0.302, gaze: 0.747, hand: () => [-0.072, 1.082 - grip.parent.position.z * 0.142, grip.parent.position.z],
    target: [0.194, 1.04, 0.043], angle: [0.374, 1.241, 1], distance: 1.084, view: [0.458, 0.583, 1] }
}

function radioSet(k, x, y, z) {
  const unit = k.part('radio', x, y, z)
  round(unit, 0, 0.075, 0, 0.271, 0.151, 0.203, 0.024, rubber)
  unit.box(0.028, 0.096, 0.106, 0.133, 0.056, 0.013, '#709e92')
  disc(unit, -0.082, 0.078, 0.116, 0.036, 0.061, 'steel')
  disc(unit, 0.108, 0.344, -0.062, 0.009, 0.396, rubber, 'y')
  each(6, (_, f) => unit.box(f * 0.143 + 0.022, 0.032, 0.107, 0.018, 0.014, 0.011, '#bec8ca'))
  return unit
}

function consoleDesk(k, action) {
  const studio = action === 'dock', radio = action === 'radio', joystick = action === 'joystick'
  const height = studio ? 0.89 : 0.767
  bench(k, 0.621, 0, 1.873, 0.956, height, studio || radio ? 'timber' : '#405264')
  for (const x of [0.068, 0.821]) {
    disc(k, x, height + 0.151, -0.306, 0.028, 0.304, 'metal', 'y')
    disc(k, x, height + 0.01, -0.306, 0.103, 0.022, rubber, 'y')
    k.rod([x, height + 0.264, -0.306], [x, height + 0.337, -0.161], 0.02, 'steel')
    const graphic = x < 0.4 ? joystick ? 'cameras' : studio ? 'document' : 'signal' : 'plan'
    panel(k, x, height + 0.337, -0.161, 0.681, 0.383, rubber, graphic).parent.rotation.y = x < 0.4 ? -0.091 : -0.239
  }
  keys(k, 0.665, height + 0.007, 0.224, 15, 5, 0.028)
  round(k, 0.665, height + 0.007, 0.223, 0.457, 0.019, 0.181, 0.009, rubber)
  if (studio) {
    lamp(k, 1.37, -0.298, height)
    round(k, 0.146, 0.929, 0.186, 0.292, 0.079, 0.106, 0.016, '#46556c')
    each(5, (_, f) => k.box(0.146 + f * 0.224, 0.931, 0.238, 0.026, 0.014, 0.01, rubber))
    cord(k, [[0.012, 0.925, 0.192], [-0.19, 0.912, 0.229], [-0.207, 0.915, -0.363], [0.074, 1.202, -0.175]], 0.008)
    k.rod([0.014, 0.935, 0.189], [-0.075, 0.935, 0.189], 0.016, rubber)
    return { x: -0.583, hand: [-0.087, 0.939, 0.187], lean: 0.394, gaze: 0.715, target: [0.099, 0.932, 0.18],
      angle: [0.307, 0.779, 1], distance: 0.643, view: [-0.193, 0.382, 1] }
  }
  round(k, -0.663, 0.438, 0.131, 0.419, 0.09, 0.438, 0.044, '#303c46')
  round(k, -0.859, 0.719, 0.131, 0.08, 0.617, 0.467, 0.037, rubber)
  disc(k, -0.667, 0.212, 0.131, 0.047, 0.423, 'steel', 'y')
  circle(5, (a, b) => k.rod([-0.667, 0.09, 0.131], [-0.667 + a * 0.314, 0.023, 0.131 + b * 0.314], 0.024, rubber))
  const seat = { x: -0.629, yaw: 1.849, pose: 'sit', gaze: 0.157, lean: 0.17, center: [0.083, 0.928, 0], range: 3.429 }
  if (radio) {
    radioSet(k, 0.059, 0.769, 0.051)
    pads(k, 0.216, 0.77, 0.289)
    round(k, -0.264, 1.064, 0.179, 0.062, 0.119, 0.063, 0.026, rubber)
    const points = Array.from({ length: 81 }, (_, i) =>
      [-0.261 + i * 0.0039, 0.797 + 0.246 * ((i - 50) / 50) ** 2 + 0.009 * Math.sin(i), 0.184 + 0.011 * Math.cos(i)])
    cord(k, points, 0.005, rubber, 126)
    return { ...seat, hand: [-0.269, 1.024, 0.189], target: [-0.043, 0.905, 0.123], distance: 0.794 }
  }
  round(k, 0.024, 0.805, 0.221, 0.469, 0.073, 0.275, 0.031, '#1c2937')
  if (joystick) {
    const grip = k.moving('joystick', -0.076, 0.839, 0.21)
    disc(grip, 0, 0.068, 0, 0.019, 0.136, 'metal', 'y')
    grip.oval(0, 0.132, 0, 0.048, 0.061, 0.052, rubber)
    disc(grip, 0, 0.19, 0, 0.022, 0.013, orange, 'y')
    animate(k.ctx, 'pan control', (_, t) => { grip.parent.rotation.z = Math.sin(1.426 * t) * 0.247 })
    keys(k, 0.114, 0.845, 0.217, 4, 4, 0.038, '#758a9f')
    return { ...seat, hand: () => [-0.076 - 0.131 * Math.sin(grip.parent.rotation.z), 0.944, 0.237],
      target: [0.007, 0.889, 0.254], distance: 0.745, angle: [0.377, 0.711, 1] }
  }
  k.oval(-0.112, 0.846, 0.193, 0.056, 0.056, 0.056, '#bb5139')
  grid(3, 4, 0.226, 0.193, (x, z, i, j) => {
    disc(k, x + 0.092, 0.847, z + 0.222, 0.021, 0.02, 'steel', 'y')
    disc(k, x + 0.092, 0.861, z + 0.222, 0.016, 0.01, [enamel, teal, 'beaconGreen', orange][(i + j) % 4], 'y')
  })
  return { ...seat, hand: [-0.119, 0.909, 0.192], target: [0.049, 0.826, 0.221],
    distance: 0.687, angle: [0.106, 1.124, 1], view: [0.611, 0.358, 1] }
}

function presentation(k, action) {
  const mic = action === 'microphone', cinema = action === 'cinema'
  if (mic) {
    k.box(0.194, 0.539, -0.024, 0.686, 1.078, 0.582, 'timber')
    k.box(0.194, 1.121, -0.024, 0.834, 0.103, 0.668, 'timber').rotation.z = 0.191
    k.box(0.215, 0.14, -0.023, 0.694, 0.091, 0.592, '#b79b58')
    for (const s of sides) {
      const z = s * 0.187
      disc(k, 0.377, 1.213, z, 0.058, 0.035, rubber, 'y')
      cord(k, [[0.376, 1.224, z], [0.343, 1.406, z], [0.252, 1.487, z], [-0.036, 1.532, z]], 0.01)
      round(k, -0.066, 1.531, z, 0.117, 0.043, 0.041, 0.02, '#222529')
      disc(k, 0, 1.531, z, 0.014, 0.013, 'beaconRed', 'x')
    }
    return { x: -0.636, lean: 0.168, gaze: 0.115, hand: [-0.023, 1.514, 0.193], support: [-0.2, 1.089, -0.153],
      target: [0.119, 1.427, 0], distance: 0.903, angle: [0.674, 0.357, 1], view: [0.573, 0.174, 1] }
  }
  const size = cinema ? 1.636 : 1, r = 0.072 * size
  bench(k, 0.403, 0, 1.181, 0.877, 0.971, cinema ? 'steel' : 'timber')
  round(k, 0.304, 0.971 + 0.118 * size, -0.146, 0.593 * size, 0.236 * size, 0.363 * size, 0.042, cinema ? '#273540' : enamel)
  const y = 0.971 + 0.116 * size
  louver(k, 0.432, y, -0.134 + 0.183 * size, 0.218 * size, 0.138 * size, 7)
  const lens = k.part('optics', 0.092, y, 0.183 * size - 0.147)
  disc(lens, 0, 0, 0.092, r, 0.218, rubber)
  each(9, i => disc(lens, 0, 0, 0.059 + i * 0.015, r * 1.087, 0.009, '#47545f'))
  disc(lens, 0, 0, 0.206, r * 0.866, 0.012, '#324366')
  disc(lens, 0, 0, 0.215, r * 0.57, 0.011, 'lamp')
  if (!cinema) {
    k.box(-0.671, 1.717, -2.364, 4.043, 1.419, 0.083, '#284b42')
    k.box(-0.671, 0.992, -2.334, 4.156, 0.073, 0.091, 'timber')
    k.ring(-0.166, 1.558, -2.31, 0.331, 0.331, 0.006, enamel).rotation.x = Math.PI / 2
    for (const s of sides) k.rod([-1.361, 2.051, -2.311], [-1.361 + s * 0.526, 1.256, -2.311], 0.007, enamel)
    pot(k, 0.852, 0.972, 0.167, 0.143, teal)
  }
  return { x: -0.482, lean: 0.268, hand: [0.062 - r, y + 0.022, 0.181 * size - 0.024], gaze: 0.772,
    target: [0.141, y, 0.151 * size], distance: cinema ? 1.212 : 0.782, angle: [0.582, 0.413, 1],
    view: cinema ? [-0.414, 0.269, 1] : [0.413, 0.279, 1], range: 3.931 }
}

function infrastructure(k, action) {
  const patch = action === 'patch'
  for (const x of [-1.855, -1.226, -0.597, 0.032, 0.661, 1.29, 1.919]) rack(k, x, -0.689, x === 0.032)
  each(16, (i, f) => {
    if (i === 8 && !patch) return
    const y = 1.045 + f * 1.918
    k.box(0.032, y, -0.237, 0.519, 0.112, 0.043, 'rackGrille')
    if (patch && i >= 5 && i < 12) {
      each(12, (_, u) => {
        k.box(0.032 + u * 0.49, y, -0.206, 0.034, 0.041, 0.036, '#97a29e')
        k.box(0.032 + u * 0.49, y, -0.186, 0.024, 0.022, 0.007, rubber)
      })
    } else {
      k.box(-0.087, y, -0.216, 0.135, 0.062, 0.012, '#223543')
      each(4, j => k.box(0.125 + j * 0.035, y, -0.202, 0.016, 0.012, 0.011, j === i % 4 ? 'beaconAmber' : 'beaconGreen'))
    }
  })
  if (patch) {
    each(22, i => {
      const x = -0.201 + (i % 11) * 0.043, h = 0.991 + Math.floor(i / 11) * 0.122
      const color = i % 3 === 0 ? '#edbb3d' : '#197bbf'
      cord(k, [[x, h, -0.178], [x, h + 0.041, 0.017], [x + 0.091, h + 0.255, 0.092 + i * 0.004],
        [x, h + 0.353, -0.043], [x, h + 0.362, -0.178]], 0.006, color)
      for (const y of [h, h + 0.362]) k.box(x, y, -0.169, 0.021, 0.021, 0.05, color)
    })
    return { x: -0.632, hand: [-0.134, 1.159, 0.097], gaze: 0.301,
      target: [0.036, 1.235, -0.091], distance: 0.923, angle: [0.445, 0.291, 1], view: [0.731, 0.213, 1] }
  }
  const tray = k.moving('server tray', 0.034, 1.105, -0.022)
  tray.box(0, 0, 0, 0.517, 0.107, 0.713, 'metal')
  tray.box(0, 0, 0.351, 0.528, 0.109, 0.044, 'rackGrille')
  each(8, (i, f) => {
    const x = f * 0.451
    tray.box(x, 0.008, 0.373, 0.05, 0.068, 0.018, rubber)
    tray.box(x, 0.031, 0.384, 0.025, 0.008, 0.009, 'beaconGreen')
  })
  animate(k.ctx, 'seat tray', (_, t) => { tray.parent.position.z = -0.169 + 0.146 * Math.sin(1.308 * t) })
  return { x: -0.573, z: 0.371, yaw: 1.997, hand: () => [-0.184, 1.106, tray.parent.position.z + 0.389],
    support: [-0.214, 1.034, 0.031], gaze: 0.437, target: [0.008, 1.081, 0.094],
    angle: [0.338, 0.561, 1], distance: 0.972, view: [0.589, 0.221, 1] }
}

export const studioActivities = {
  maquette: terrain, terrain, mixer, dock: consoleDesk, joystick: consoleDesk, radio: consoleDesk, interlock: consoleDesk,
  projector: presentation, microphone: presentation, cinema: presentation, patch: infrastructure, server: infrastructure,
}
