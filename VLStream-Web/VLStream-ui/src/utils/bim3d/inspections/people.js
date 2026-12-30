import * as THREE from 'three'
import { animate, each } from '../primitives/core.js'
import { DetailMesh } from '../primitives/detailMesh.js'
import { contact } from './tools.js'

// Measurements in metres. The same joint positions drive the sleeves, hands
// and held objects, including when someone kneels or reaches over a counter.
const navy = '#23384c', white = '#edf2f0', charcoal = '#222d38', aqua = '#328989'
const uniforms = {
  maintenance: [navy, aqua, 'cap'], gardener: ['#387058', '#aac7ac', 'cap'], cleaner: ['#448b96', navy, 'cap'],
  utility: ['#244976', '#e5e7cc', 'hard'], mechanic: ['#315582', '#789ab6', 'hard'],
  logistics: [navy, '#f8bd3c', 'vest'], inspector: [navy, '#ccde61', 'vest'], builder: ['#304454', '#e77820', 'vest'],
  process: ['#304d74', '#e1e5db', 'hard'], cold: ['#37699a', '#a6cad5', 'cap'],
  ranger: ['#44646c', '#f18433', 'life'], farmer: ['#24434c', '#e97621', 'life'], pool: ['#72b5d2', '#e5eff1', 'cap'],
  foundry: ['#acada8', '#e1c889', 'visor'], welder: ['#38516a', '#9baab2', 'visor'],
  water: ['#175e70', '#e8c862', 'hard'], grain: ['#516d82', '#d6cfad', 'hard'],
  surveyor: ['#48658a', '#e58421', 'vest'], ramp: [navy, '#c0db3d', 'vest'], rescue: ['#d65d28', white, 'cap'],
  firefighter: ['#203054', '#e2db51', 'fire'], sanitation: ['#438597', '#ec8830', 'vest'],
  grower: ['#327069', '#d6c291', 'straw'], stockman: ['#3e7663', '#b6b99b', 'cap'],
  fuel: ['#195467', '#ed7d2b', 'cap'], security: ['#203452', '#7692a9', 'cap'], dispatcher: [navy, '#d2ac74', 'cap'],
  clerk: ['#8eb3c4', navy, 'staff'], host: ['#394660', '#e3b784', 'suit'], driver: ['#95acc2', navy, 'staff'],
  porter: ['#223e58', '#d1aa68', 'suit'], visitor: ['#c39d77', charcoal, 'plain'], senior: ['#dcc8a5', '#968976', 'plain'],
  artisan: ['#d5c4a7', '#47403c', 'apron'], designer: ['#9a805f', '#624d40', 'plain'],
  vendor: ['#ece1cc', '#307457', 'apron'], florist: ['#e9e4d2', '#b68246', 'apron'],
  server: ['#e5e4d0', '#854633', 'apron'], retail: [white, '#1c7b67', 'apron'],
  instructor: ['#285485', '#8faebd', 'staff'], technician: ['#385669', '#69b3bc', 'staff'],
  lecturer: ['#665c56', '#deceae', 'suit'], librarian: ['#877565', '#e1c4a8', 'staff'],
  volunteer: ['#ae323b', white, 'staff'], courier: [navy, '#56a879', 'cap'], coach: [navy, '#eceeea', 'plain'],
  nurse: ['#4da1a1', '#c8dfdf', 'scrubs'], caregiver: ['#7bb3b3', white, 'scrubs'], clinical: ['#37867f', '#bcdadc', 'mask'],
  pharmacist: [white, '#48a6ac', 'scrubs'], curator: ['#50646a', '#a8afb0', 'staff'],
  chef: [white, '#97543e', 'toque'], cook: [white, '#64817d', 'mask'], clean: ['#dddfe5', '#80abb6', 'mask'],
}
const sides = [-1, 1], skin = '#c08b6a'
const headProtection = new Set(['hard', 'vest', 'visor', 'fire'])

// Taper a continuous hairline behind the ears, then gather the strands at
// the crown. Both the profile and the back of the head are visible on orbit.
function hairline(face, color, bun) {
  const first = face.positions.length / 3, count = 52
  const tone = new THREE.Color(color)
  each(10, row => {
    each(count, i => {
      const a = i * Math.PI * 2 / count
      const c = Math.cos(a), s = Math.sin(a), t = row / 9
      const waves = Math.sin(14 * a + t * 2.4)
      const start = 0.008 + 0.069 * c - 0.016 * c * c - 0.005 * Math.sin(2 * a)
        + 0.005 * Math.sin(a * 4) + 0.0026 * waves
      const y = start + (0.151 - start) * Math.sin(t * Math.PI * 0.5)
      const r = Math.sqrt(1 - Math.min(1, ((y - 0.036) / (y < 0.036 ? 0.21 : 0.115)) ** 2))
      const sweep = Math.sin(t * Math.PI) * (bun ? 0.001 : 0.003)
      face.positions.push(s * (0.095 + waves * 0.0012) * r + sweep, y, -0.008 - sweep + c * 0.126 * r)
      const shine = 0.95 + 0.22 * waves + 0.18 * Math.sin(a * 11 + t) + 0.14 * t
      face.colors.push(tone.r * shine, tone.g * shine, tone.b * shine)
      if (!row) return
      const u = first + row * count + i, v = first + row * count + (i + 1) % count
      face.indices.push(u - count, v - count, u, u, v - count, v)
    })
  })
  if (bun) {
    face.oval(color, [0, -0.021, -0.133], [0.056, 0.056, 0.052], 0, 0, 18)
    face.hoop('#473a32', [0, -0.016, -0.116], 0.05, 0.004, Math.PI / 2)
  }
}

function head(actor, role, style, fabric, trim, bun) {
  const face = new DetailMesh()
  const hair = role === 'senior' ? '#999690' : '#282422'
  face.profile(skin, [
    [-0.136, 0.025, 0.032, 0.032], [-0.124, 0.049, 0.062, 0.024],
    [-0.076, 0.078, 0.091, 0.005], [-0.025, 0.083, 0.102],
    [0.043, 0.084, 0.108, -0.006], [0.095, 0.071, 0.087, -0.011], [0.125, 0, 0],
  ], 24)
  hairline(face, hair, bun)
  for (const s of sides) {
    face.oval(skin, [s * 0.084, -0.034, -0.008], [0.013, 0.031, 0.018], -0.23)
    face.oval('#a56d55', [s * 0.095, -0.032, -0.008], [0.003, 0.018, 0.011], -0.21)
    face.oval(skin, [s * 0.096, -0.041, 0], [0.004, 0.011, 0.008])
    face.oval(hair, [s * 0.083, 0.006, 0.023], [0.007, 0.035, 0.017], -0.196)
    face.oval('#e3c9ac', [s * 0.035, -0.021, 0.091], [0.014, 0.0055, 0.005], 0, s * 0.41)
    face.oval('#362c25', [s * 0.034, -0.022, 0.095], [0.005, 0.005, 0.003])
    face.oval('#e8dbc1', [s * 0.033, -0.02, 0.098], [0.001, 0.001, 0.001], 0, 0, 6)
    face.span('#483021', [s * 0.014, -0.004, 0.1], [s * 0.04, 0.002, 0.091], 0.0039, 0.003)
    face.span('#483021', [s * 0.04, 0.002, 0.091], [s * 0.055, -0.003, 0.078], 0.003, 0.0015)
    face.oval('#b88060', [s * 0.011, -0.059, 0.103], [0.008, 0.007, 0.008])
  }
  face.oval(skin, [0, -0.04, 0.103], [0.011, 0.026, 0.013], -0.28)
  face.oval('#ad6d5d', [0, -0.086, 0.093], [0.018, 0.0053, 0.006])
  face.oval('#854d3f', [0, -0.083, 0.095], [0.022, 0.0022, 0.005])
  if (style === 'cap') {
    face.profile(fabric, [[0.031, 0.102, 0.134, -0.01], [0.055, 0.104, 0.135, -0.009],
      [0.098, 0.096, 0.122, -0.009], [0.137, 0.069, 0.092, -0.01], [0.163, 0.011, 0.012, -0.012],
      [0.164, 0, 0, -0.012]], 32, 0.012)
    face.oval(fabric, [0, 0.039, 0.099], [0.096, 0.009, 0.089], 0.093)
    face.box(trim, [0, 0.073, 0.121], [0.033, 0.012, 0.006])
    face.oval(trim, [0, 0.165, -0.012], [0.011, 0.006, 0.011])
    for (const s of sides) {
      face.oval(trim, [s * 0.092, 0.103, -0.04], [0.006, 0.005, 0.005])
      face.oval(charcoal, [s * 0.096, 0.103, -0.04], [0.003, 0.003, 0.003])
    }
  } else if (headProtection.has(style)) {
    const color = style === 'fire' || style === 'vest' ? '#ffc342' : style === 'visor' ? '#ed8036' : white
    face.oval(color, [0, 0.091, -0.008], [0.114, 0.099, 0.14], 0, 0, 20)
    face.oval(color, [0, 0.051, 0.022], [0.133, 0.012, 0.174], 0.035, 0, 22)
    face.oval(color, [0, 0.134, -0.014], [0.035, 0.062, 0.119])
    for (const s of sides) {
      face.oval(color, [s * 0.053, 0.144, -0.011], [0.008, 0.039, 0.099])
      face.box('#545958', [s * 0.108, 0.062, 0.009], [0.012, 0.014, 0.041])
      each(3, j => face.box('#51595c', [s * 0.112, 0.106, 0.007 - j * 0.019], [0.004, 0.005, 0.011]))
      face.span('#404341', [s * 0.099, 0.043, 0.01], [s * 0.065, -0.109, 0.007], 0.006)
      face.span('#404341', [s * 0.065, -0.109, 0.007], [0, -0.132, 0.035], 0.006)
    }
    if (style === 'visor' || role === 'process' || role === 'mechanic') {
      face.oval('#264557', [0, -0.024, 0.087], [0.098, 0.029, 0.033])
      face.box('#9abfc4', [0, -0.015, 0.117], [0.059, 0.004, 0.003])
      for (const s of sides) face.span(charcoal, [s * 0.087, -0.026, 0.087], [s * 0.09, -0.015, -0.038], 0.006)
    }
  } else if (style === 'mask' || style === 'toque') {
    face.oval(fabric, [0, 0.08, -0.02], [0.113, 0.088, 0.145])
    if (style === 'toque') {
      face.profile(white, [[0.065, 0.111, 0.119], [0.109, 0.112, 0.121], [0.214, 0.125, 0.132],
        [0.246, 0.105, 0.111], [0.247, 0, 0]], 54, 0.032)
      face.span(white, [0, 0.059, 0], [0, 0.111, 0], 0.125, 0.124, 32)
    }
    face.oval('#c1dada', [0, -0.086, 0.072], [0.077, 0.058, 0.056], -0.22)
    for (const s of sides) face.span(white, [s * 0.064, -0.061, 0.087], [s * 0.09, -0.026, -0.008], 0.003)
  } else if (style === 'straw') {
    face.profile('#c69856', [[0.028, 0.264, 0.264], [0.158, 0.101, 0.101], [0.185, 0.031, 0.031], [0.19, 0, 0]], 36)
    each(8, i => face.hoop('#a5763c', [0, 0.029 + i * 0.018, 0], 0.264 - i * 0.0226, 0.002))
    each(42, j => {
      const angle = j * Math.PI / 21
      const straw = r => [r * Math.sin(angle), 0.24 - 0.797 * r, r * Math.cos(angle)]
      face.span(j % 2 ? '#d7b372' : '#926632', straw(0.102), straw(0.264), 0.0012, 0.0019, 4)
    })
  }
  return face.mount(actor, 'head and headwear')
}

function trousers(actor, role, fabric, pose) {
  const lower = new DetailMesh()
  const color = ['cook', 'clean', 'clinical', 'caregiver', 'stockman', 'nurse'].includes(role) ? fabric : navy
  const hipY = pose === 'stand' ? 0.9 : 0.46
  for (const s of sides) {
    const x = s * 0.118
    const foot = pose === 'kneel' ? (s < 0 ? -0.3 : 0.39) : pose === 'sit' ? 0.42 : s * 0.092
    const knee = pose === 'kneel' && s < 0 ? [x, 0.1, 0.113] : [x, 0.47, pose === 'stand' ? 0.057 + foot : 0.4]
    const ankle = [x, 0.128, foot]
    contact(actor, x, foot + 0.048, 0.31, 0.51, 0.01)
    lower.oval('#161d21', [x, 0.036, foot + 0.054], [0.089, 0.035, 0.161])
    lower.oval('#36393a', [x, 0.081, foot + 0.052], [0.08, 0.064, 0.144])
    lower.span(charcoal, [x, 0.081, foot], [x, 0.167, foot], 0.082, 0.075, 14)
    each(4, i => lower.span('#73756c', [x - 0.038, 0.14 - i * 0.005, foot + 0.067 + i * 0.018],
      [x + 0.038, 0.14 - i * 0.005, foot + 0.067 + i * 0.018], 0.003))
    lower.span(color, ankle, knee, 0.084, 0.094, 16)
    lower.oval(color, knee, [0.094, 0.104, 0.101])
    lower.span(color, knee, [x * 0.77, hipY, 0], 0.096, 0.119, 16)
    if (pose === 'stand') {
      for (const y of [0.173, 0.199, 0.431, 0.511]) lower.oval(color, [x, y, foot + (y - 0.14) * 0.15], [0.096, 0.029, 0.095], 0.145 * s)
      if (role === 'farmer' || role === 'sanitation') lower.span('#293c35', ankle, [x, 0.38, foot + 0.04], 0.093, 0.106, 18)
    }
  }
  lower.oval(color, [0, hipY, 0], [0.208, 0.134, 0.151])
  lower.mount(actor, 'trousers and shoes')
  return hipY
}

function jacket(actor, role, fabric, trim, style) {
  const body = new DetailMesh(), vest = style === 'life' || style === 'vest', apron = style === 'apron'
  const coat = vest || apron ? trim : fabric
  body.profile(fabric, [[0, 0.162, 0.108], [0.044, 0.182, 0.134], [0.19, 0.169, 0.119], [0.335, 0.207, 0.132],
    [0.465, 0.216, 0.118], [0.515, 0.175, 0.091], [0.555, 0.07, 0.067], [0.55, 0, 0]], 32, 0.028)
  if (vest || apron) body.profile(trim, [[apron ? -0.215 : 0.042, 0.218, 0.164], [0.165, 0.191, 0.144],
    [0.415, 0.219, 0.143], [0.485, apron ? 0.146 : 0.215, 0.121], [0.53, 0.111, 0.091]], 28, 0.015)
  body.span(skin, [0, 0.487, 0], [0, 0.643, 0.017], 0.068, 0.061, 16)
  body.profile(style === 'suit' ? white : coat, [[0.524, 0.106, 0.084], [0.57, 0.084, 0.075]], 20)
  if (headProtection.has(style) || style === 'life' || style === 'cap') {
    const tape = style === 'life' ? charcoal : '#dadfd7'
    for (const y of [0.178, 0.284]) {
      const radius = (y - 0.178) * 0.16
      const x = (vest ? 0.197 : 0.179) + radius, z = vest ? 0.148 : 0.132
      body.profile(tape, [[y, x, z], [y + 0.028, x + 0.005, z + 0.002]], 28, 0.014)
    }
    for (const s of sides) {
      body.box(coat, [s * 0.105, 0.394, vest ? 0.127 : 0.113], [0.108, 0.093, 0.018], 0, s * 0.34)
      body.box(vest ? white : trim, [s * 0.104, 0.429, vest ? 0.142 : 0.129], [0.107, 0.017, 0.009], 0, s * 0.34)
    }
    body.box(charcoal, [0, 0.254, 0.151], [0.01, 0.426, 0.01])
    body.box('#343534', [0.18, 0.075, 0.032], [0.099, 0.155, 0.101])
    for (const s of sides) {
      body.span(coat, [s * 0.039, 0.492, 0.109], [s * 0.155, 0.476, 0.085], 0.01)
      body.box('#353e48', [s * 0.105, 0.411, vest ? 0.15 : 0.138], [0.012, 0.012, 0.004], 0, s * 0.34)
      body.span(coat, [s * 0.124, 0.333, -0.104], [s * 0.18, 0.46, -0.068], 0.005)
    }
    body.box('#9baab0', [0, 0.422, 0.16], [0.014, 0.033, 0.009])
  } else {
    // Follow the convex front of the shirt, so the neckline doesn't
    // disappear into the chest during a bend or a seated pose.
    for (const s of sides) {
      const collar = [[0.083, 0.551, 0.047], [0.075, 0.515, 0.089], [0.057, 0.466, 0.119],
        [0.033, 0.42, 0.132], [0, 0.376, 0.139]]
      for (let i = 1; i < collar.length; i++) {
        const point = ([x, y, z]) => [s * x, y, z]
        body.span(trim, point(collar[i - 1]), point(collar[i]), 0.0095)
      }
    }
    if (style === 'plain' || style === 'suit') {
      for (const [y,z] of [[0.347,0.135], [0.269,0.129], [0.189,0.123], [0.112,0.131]])
        body.oval(trim, [0, y, z], [0.0064, 0.0064, 0.005])
      body.box(trim, [-0.104, 0.388, 0.113], [0.079, 0.011, 0.007], 0, -0.363)
    }
    if (style === 'staff' || style === 'suit' || style === 'scrubs') {
      body.box(white, [0.012, 0.322, 0.145], [0.067, 0.091, 0.008])
      body.box(trim, [0.012, 0.342, 0.151], [0.054, 0.025, 0.003])
    }
    if (style === 'toque') for (const s of sides) each(4, i => body.oval(trim, [s * 0.047, 0.421 - i * 0.072, 0.125], [0.008, 0.008, 0.007]))
  }
  body.mount(actor, 'work clothes')
}

const up = new THREE.Vector3(0, 1, 0)
// The local origin is at the centre of the handle, not the wrist. Leave a
// gap for a held object. A separate thumb opposes the four flexed fingers.
function makeHand(hand, color, side, gesture) {
  const loose = gesture === 'rest', bare = color === skin
  const dark = new THREE.Color(color).multiplyScalar(0.71)
  const x = side * (loose ? 0.001 : 0.018)
  hand.oval(color, [x, 0, -0.025], [0.026, 0.044, 0.052], 0.03, 0, 16)
  hand.oval(color, [0, 0, -0.049], [0.032, 0.039, 0.035], 0, 0, 14)
  each(4, i => {
    const y = 0.031 - 0.0205 * i, r = (i === 3 ? 0.009 : 0.0104) * (bare ? 1 : 1.13)
    const extend = gesture === 'point' && !i
    const len = [0.975, 1.06, 0.971, 0.793][i]
    const a = [x, y, 0.006 - Math.abs(i - 1) * 0.004]
    const b = [x + side * (loose ? 0.003 : 0.006), y, 0.036 * len]
    const c = [x - side * (extend ? 0.004 : loose ? 0.007 : 0.019), y - 0.001, (extend || loose ? 0.061 : 0.049) * len]
    const tip = [x - side * (extend ? 0.007 : loose ? 0.018 : 0.038), y - 0.003, (extend ? 0.083 : loose ? 0.074 : 0.034) * len]
    hand.oval(color, a, [r * 1.2, r, r * 1.45])
    hand.span(color, a, b, r, r * 0.94)
    hand.oval(color, b, [r, r * 0.94, r])
    hand.span(color, b, c, r * 0.91, r * 0.85)
    hand.oval(dark, c, [r * 0.87, r * 0.88, r * 0.91])
    hand.span(color, c, tip, r * 0.85, r * 0.77)
    hand.oval(color, tip, [r * 0.8, r * 0.79, r * 0.92])
  })
  const thumb = [-side * 0.022, 0.038, -0.011]
  hand.span(color, [0, 0.017, -0.046], thumb, 0.023, 0.015, 12)
  hand.oval(color, thumb, [0.016, 0.015, 0.015])
  hand.oval(color, [-side * 0.028, 0.037, 0.01], [0.013, 0.014, 0.032], -0.1, -side * 0.18, 14)
}

function arm(actor, side, fabric, trim, glove, sleeveBand, gesture) {
  const top = new DetailMesh(), sleeve = new DetailMesh(), palm = new DetailMesh()
  const length = 0.339
  top.profile(fabric, [[-0.069, 0, 0], [-0.035, 0.07, 0.071], [0.026, 0.084, 0.086],
    [0.147, 0.075, 0.081], [0.265, 0.062, 0.064], [0.304, 0.069, 0.073], [0.35, 0.054, 0.063]], 18, 0.045)
  if (sleeveBand) top.span(trim, [0, 0.142, 0], [0, 0.178, 0], 0.084, 0.081, 16)
  sleeve.oval(fabric, [0, 0, 0], [0.068, 0.066, 0.069])
  sleeve.profile(fabric, [[0, 0.066, 0.068], [0.058, 0.072, 0.073], [0.089, 0.065, 0.062],
    [0.134, 0.068, 0.064], [0.205, 0.054, 0.056], [0.239, 0.062, 0.056], [0.268, 0.043, 0.046]], 18, 0.052)
  const seam = new THREE.Color(fabric).multiplyScalar(0.68)
  sleeve.span(seam, [0, 0.25, 0], [0, 0.272, 0], 0.053, 0.05, 18)
  sleeve.span(glove, [0, 0.267, 0], [0, 0.311, 0], 0.041, 0.032, 16)
  if (sleeveBand) sleeve.span(trim, [0, 0.253, 0], [0, 0.258, 0], 0.0535, 0.0535, 18)
  for (const d of [-1, 1]) sleeve.span(seam, [0.056 * d, 0.21, 0.003], [0.052 * d, 0.26, 0.009], 0.0025)
  makeHand(palm, glove, side, gesture)
  const upper = top.mount(actor, 'upper arm'), lower = sleeve.mount(actor, 'forearm'), hand = palm.mount(actor, 'hand')
  const orientation = new THREE.Matrix4()
  const axis = new THREE.Vector3(), elbow = new THREE.Vector3(), plane = new THREE.Vector3(), vector = new THREE.Vector3()
  function align(mesh, a, b) {
    mesh.position.copy(a)
    mesh.scale.y = vector.subVectors(b, a).length() / length
    mesh.quaternion.setFromUnitVectors(up, vector.normalize())
  }
  return (shoulder, wrist) => {
    const distance = axis.subVectors(wrist, shoulder).length()
    axis.normalize()
    plane.set(side * 0.48, -1, -0.56)
    plane.addScaledVector(axis, -plane.dot(axis)).normalize()
    const bend = Math.sqrt(Math.max(0.0004, length * length - 0.25 * distance * distance))
    elbow.lerpVectors(shoulder, wrist, 0.5).addScaledVector(plane, bend)
    align(upper, shoulder, elbow)
    align(lower, elbow, wrist)
    hand.position.copy(wrist)
    if (gesture === 'point') {
      // Point coordinates refer to the contact point of the index finger.
      hand.position.addScaledVector(vector, -0.078)
      lower.scale.y -= 0.078 / length
    }
    hand.quaternion.setFromRotationMatrix(orientation.lookAt(wrist, elbow, up))
  }
}

// Wrist coordinates are in the same space as the equipment. A function can
// supply a moving grip, so a net, tongs or a tool stays attached to the palm.
export function person(kit, role, options = {}) {
  const { x = -0.76, z = 0.14, yaw = 1.68, pose = 'stand', phase = 0, lean = 0.18,
    hand, support, gaze = 0.29, scale = 1 } = options
  const [fabric, trim, style] = uniforms[role]
  const actor = kit.moving('operator:' + role, x, 0, z)
  actor.parent.rotation.y = yaw
  actor.parent.scale.setScalar(scale)
  const height = trousers(actor, role, fabric, pose)
  const chest = actor.moving('torso', 0, height, 0)
  jacket(chest, role, fabric, trim, style)
  const hairUp = ['nurse', 'librarian', 'caregiver', 'host', 'designer', 'florist', 'artisan', 'vendor', 'retail'].includes(role)
  const face = head(chest, role, style, fabric, trim, hairUp)
  face.position.set(0, 0.716, 0.039)
  const glove = headProtection.has(style) || style === 'cap' ? '#b8b6a5' : style === 'mask' ? '#87c2d1' : role === 'curator' ? white : skin
  const wrists = [hand, support]
  const limbs = sides.map((s, i) => arm(actor, s, fabric, trim, glove, headProtection.has(style),
    !wrists[i] ? 'rest' : !i && options.point ? 'point' : 'grasp'))
  const shoulder = new THREE.Vector3(), target = new THREE.Vector3(), inv = actor.parent.quaternion.clone().invert()
  function update(_, time) {
    const cycle = time * 1.57 + phase
    chest.parent.rotation.x = lean + Math.sin(cycle) * 0.016
    face.rotation.set(gaze - lean + 0.036 * Math.sin(cycle * 0.62), 0.065 * Math.sin(cycle * 0.45), 0.012)
    chest.parent.updateMatrix()
    for (let i = 0; i < 2; i++) {
      const p = wrists[i], s = sides[i]
      shoulder.set(s * 0.205, 0.457, 0).applyMatrix4(chest.parent.matrix)
      if (p) {
        const point = typeof p === 'function' ? p(time) : p
        if (point.isVector3) target.copy(point)
        else target.fromArray(point)
        target.sub(actor.parent.position).applyQuaternion(inv).divideScalar(scale)
      } else {
        const reach = pose === 'stand' ? 0.08 : 0.38
        target.set(s * 0.24, height + (pose === 'stand' ? -0.168 : 0.13), reach + Math.sin(cycle) * 0.022)
      }
      limbs[i](shoulder, target)
    }
  }
  update(0, 0)
  animate(kit.ctx, 'activity:' + role, update)
  return actor
}
