import * as THREE from 'three'
import { RoundedBoxGeometry } from 'three/addons/geometries/RoundedBoxGeometry.js'
import { animate, each, TAU } from '../primitives/core.js'
import { DetailMesh } from '../primitives/detailMesh.js'

export const sides = [-1, 1]
export const halfPi = Math.PI / 2
export const steel = '#9caab3', rubber = '#20272d', enamel = '#e2e7e6', teal = '#287e88', blue = '#246498'
export const warm = '#d89645', orange = '#e57024'

export function contact(k, x, z, width, depth, y = 0.008) {
  const shade = k.mesh(new THREE.PlaneGeometry(width, depth).rotateX(-Math.PI / 2), 'contact', x, y, z)
  shade.castShadow = shade.receiveShadow = false
  return shade
}

export function round(k, x, y, z, w, h, d, r, mat) {
  return k.mesh(new RoundedBoxGeometry(w, h, d, 2, r), mat, x, y, z)
}

export function cord(k, points, radius, mat = rubber, segments = 24) {
  const path = new THREE.CatmullRomCurve3(points.map(p => new THREE.Vector3(...p)))
  return k.mesh(new THREE.TubeGeometry(path, segments, radius, 8, false), mat)
}

// Axial parts can share a centre, e.g. a bearing with its axle, flange and bolts.
export function disc(k, x, y, z, radius, thickness, mat, axis = 'z', count = 24) {
  const mesh = k.cyl(x, y, z, radius, radius, thickness, mat, count)
  if (axis === 'z') mesh.rotation.x = halfPi
  if (axis === 'x') mesh.rotation.z = halfPi
  return mesh
}

export function circle(n, fn, offset = 0) {
  each(n, i => {
    const theta = i / n * TAU + offset
    fn(Math.cos(theta), Math.sin(theta), i, theta)
  })
}

export function flange(k, x, y, z, radius, axis = 'z', n = 8) {
  const hub = k.part('flange', x, y, z)
  if (axis === 'x') hub.parent.rotation.y = halfPi
  if (axis === 'y') hub.parent.rotation.x = -halfPi
  disc(hub, 0, 0, 0, radius, radius * 0.25, 'metal')
  disc(hub, 0, 0, 0, radius + 0.001, radius * 0.043, rubber)
  circle(n, (c, s) => disc(hub, c * radius * 0.82, s * radius * 0.82, 0, radius * 0.075, radius * 0.39, 'steel', 'z', 6))
}

export function wheel(k, x, y, z, r, axis = 'z', tread = rubber) {
  const hub = k.part('wheel', x, y, z)
  if (axis === 'x') hub.parent.rotation.y = halfPi
  disc(hub, 0, 0, 0, r, r * 0.61, tread, 'z', 36)
  for (const side of sides) {
    disc(hub, 0, 0, side * r * 0.28, r * 0.72, r * 0.077, '#43515b')
    disc(hub, 0, 0, side * r * 0.32, r * 0.65, r * 0.05, 'metal')
    circle(8, (c, s) => disc(hub, c * r * 0.48, s * r * 0.48, side * r * 0.344, r * 0.096, r * 0.01, 'ink', 'z', 10))
  }
  flange(hub, 0, 0, r * 0.344, r * 0.32, 'z', 6)
}

export function rail(k, x, z, width, color = 'metal', h = 1.03) {
  const count = Math.max(1, Math.ceil(width / 1.4))
  for (let i = 0; i <= count; i++) {
    const xx = x - width / 2 + i * width / count
    disc(k, xx, h / 2, z, 0.028, h, color, 'y', 12)
    disc(k, xx, 0.031, z, 0.075, 0.062, 'steel', 'y', 12)
  }
  for (const m of [0.51, 1]) disc(k, x, m * h, z, m * 0.014 + 0.016, width + 0.08, color, 'x', 14)
}

export function bench(k, x, z, w = 2.6, d = 0.9, y = 0.88, finish = 'metal', legs = 'steel') {
  k.box(x, y - 0.033, z, w, 0.066, d, finish)
  for (const i of sides) for (const j of sides) {
    const px = x + i * (w / 2 - 0.066), pz = z + j * (d / 2 - 0.066)
    k.box(px, y * 0.48, pz, 0.052, y * 0.96, 0.052, legs)
    disc(k, px, 0.025, pz, 0.049, 0.05, rubber, 'y', 12)
  }
  k.box(x, y - 0.116, z, w - 0.1, 0.114, d - 0.141, legs)
}

export function label(k, x, y, z, w, h) {
  k.box(x, y, z, w, h, 0.002, '#f6f3e6')
  each(19, i => {
    const t = (Math.sin(i * 5.7) + 1.2) * 0.01
    k.box(x + (i - 9) * w * 0.043, y - h * 0.088, z + 0.0014, w * (0.015 + t), h * 0.55, 0.001, rubber)
  })
  k.box(x - 0.12 * w, y + h * 0.311, z + 0.0014, w * 0.59, h * 0.07, 0.001, 'dark')
}

export function keys(k, x, y, z, cols = 3, rows = 4, step = 0.021, cap = '#516476') {
  each(rows, (r, v) => each(cols, (c, u) => {
    k.box(x + u * cols * step, y, z + v * rows * step, step * 0.77, 0.008, step * 0.76,
      r === rows - 1 && c === cols - 1 ? teal : cap)
  }))
}

function instrumentFace(action) {
  if (action === 'thermal') return 'thermogram'
  if (['kiosk', 'books', 'ticket', 'checkout', 'wardCart', 'archive', 'cashier', 'parcels', 'documents', 'dock'].includes(action)) return 'document'
  if (['interlock', 'converter', 'robot', 'patch', 'substation', 'assembly', 'maquette'].includes(action)) return 'plan'
  if (['gate', 'siteGate', 'turnstile', 'badge', 'barrier', 'joystick'].includes(action)) return 'cameras'
  if (['scanner', 'detector', 'analyzer', 'meter', 'drain', 'staff', 'reservoir', 'gauge', 'buoy', 'radio'].includes(action)) return 'signal'
  return 'bars'
}

export function panel(k, x, y, z, w, h, caseColor = rubber, graphic = instrumentFace(k.ctx.action)) {
  const screen = k.part('instrument', x, y, z)
  round(screen, 0, 0, 0, w, h, 0.032, 0.011, caseColor)
  screen.box(0, 0, 0.017, w * 0.91, h * 0.86, 0.004, 'display')
  // Unnumbered diagrams only. There is no link to a camera, a monitor or
  // measured values. Pack the details for each instrument into a single draw.
  const face = new DetailMesh()
  const rect = (x, y, dx, dy, color, depth = 0) =>
    face.box(color, [x * w, y * h, 0.0198 + depth * 0.0006], [dx * w, dy * h, 0.0005])
  const ink = '#133047', cyan = '#5edadc', green = '#86d8b0'
  rect(0, 0, 0.89, 0.82, ink)
  rect(-0.385, 0, 0.109, 0.815, '#1f405b', 1)
  each(4, (i, f) => rect(-0.383, 0.19 - f * 0.426, 0.056, 0.053, i === 1 ? cyan : '#719bb1', 2))
  rect(-0.168, 0.331, 0.244, 0.031, '#dceef2', 1)
  rect(0.329, 0.331, 0.131, 0.031, '#6ba6bb', 1)
  if (graphic === 'thermogram') {
    const ramp = ['#3c2b70', '#854286', '#d34d75', '#ea7649', '#ffb438', '#ffe479']
    each(13, (i, u) => each(7, (j, v) => {
      const band = 1.5 + 3.89 * Math.exp(-11 * ((u + 0.11) ** 2 + (v + 0.12) ** 2)) - (i % 2) * 0.88
      rect(0.021 + u * 0.618, -0.038 + v * 0.594, 0.047, 0.084, ramp[Math.floor(band)], 1)
    }))
    each(6, (i, f) => rect(0.38, -0.038 + f * 0.594, 0.038, 0.095, ramp[i], 2))
    rect(0, 0.026, 0.078, 0.011, '#ffffff', 2)
    rect(0, 0.026, 0.007, 0.12, '#ffffff', 2)
  } else if (graphic === 'document') {
    rect(0.051, -0.037, 0.708, 0.596, '#c3d8dc', 1)
    each(5, (i, f) => {
      const yy = -0.049 - f * 0.557
      rect(-0.231, yy, 0.045, 0.053, i === 1 ? teal : '#819ba6', 2)
      const dx = 0.172 + i % 3 * 0.049
      rect(-0.157 + dx / 2, yy, dx, 0.029, ink, 2)
      rect(0.29, yy, 0.124, 0.033, i % 3 ? '#557a85' : '#30807c', 2)
    })
  } else if (graphic === 'plan') {
    each(7, (_, f) => rect(0.05 + f * 0.72, -0.036, 0.004, 0.618, '#35607a', 1))
    each(6, (_, f) => rect(0.05, -0.036 + f * 0.67, 0.715, 0.008, '#35607a', 1))
    for (const [cx, cy, dx, dy] of [[0.04,-0.033,0.584,0.43], [-0.138,0.05,0.228,0.264],
      [0.229,-0.105,0.208,0.288], [0.046,0.108,0.142,0.146]]) {
      for (const s of sides) {
        rect(cx + s * dx / 2, cy, 0.008, dy, cyan, 2)
        rect(cx, cy + s * dy / 2, dx, 0.013, cyan, 2)
      }
    }
  } else if (graphic === 'cameras') {
    for (const row of sides) for (const col of sides) {
      const x = 0.055 + col * 0.181, y = -0.037 + row * 0.157
      rect(x, y, 0.341, 0.291, row === col ? '#51809a' : '#697f94', 1)
      rect(x, y - 0.087, 0.338, 0.11, '#284455', 2)
      for (const s of sides) {
        rect(x + 0.109 * s, y, 0.089, s === row ? 0.179 : 0.105, '#305469', 3)
        rect(x + 0.107 * s, y + 0.028, 0.061, 0.021, '#74a1ae', 4)
      }
      rect(x, y + 0.025, 0.053, 0.011, '#d2e4e8', 4)
      rect(x, y + 0.025, 0.005, 0.071, '#d2e4e8', 4)
    }
  } else {
    each(5, (_, f) => rect(0.047, -0.056 + f * 0.617, 0.69, 0.006, '#33647c', 1))
    if (graphic === 'signal') {
      for (const side of sides) {
        const trace = i => [w * (-0.287 + 0.0132 * i), h * (side * 0.148 - 0.033 +
          0.049 * Math.sin(i * 0.548 + side) + 0.027 * Math.sin(i * 0.284 + side * 4)), 0.0212]
        each(50, i => face.span(side > 0 ? cyan : green, trace(i), trace(i+1), h * 0.009, h * 0.009, 4))
      }
    } else {
      each(10, i => {
        const a = Math.abs(Math.sin(i * 1.86 + w * 4)) * 0.39 + 0.13
        rect(i * 0.064 - 0.232, a / 2 - 0.29, 0.04, a, i < 7 ? cyan : green, 2)
      })
    }
  }
  face.mount(screen, 'equipment schematic')
  screen.box(w * 0.37, -h * 0.459, 0.018, w * 0.03, 0.004, 0.003, 'beaconGreen')
  return screen
}

export function louver(k, x, y, z, w, h, n = 12) {
  k.box(x, y, z, w, h, 0.02, '#242d31')
  each(n, (i, f) => { k.box(x, y + f * h, z + 0.014, w - 0.018, h * 0.54 / n, 0.018, 'steel').rotation.x = 0.45 })
}

export function toolbox(k, x, z, color = '#35434a', base = 0) {
  const box = k.part('tool case', x, base, z)
  box.parent.rotation.y = 0.31
  round(box, 0, 0.067, 0, 0.51, 0.134, 0.284, 0.024, color)
  box.box(0, 0.135, 0, 0.476, 0.01, 0.251, rubber)
  const lid = box.part('lid', 0, 0.125, -0.113)
  lid.parent.rotation.x = -0.31
  round(lid, 0, 0.134, 0, 0.506, 0.271, 0.043, 0.016, color)
  lid.box(0, 0.131, 0.022, 0.466, 0.24, 0.012, rubber)
  each(7, (i, f) => {
    const xx = f * 0.42
    const m = i % 3 === 0 ? orange : i % 3 === 1 ? teal : '#d2ad5c'
    disc(lid, xx, 0.085, 0.04, 0.018, 0.089, m, 'y', 10)
    disc(lid, xx, 0.167, 0.04, 0.0065, 0.125, 'metal', 'y', 10)
    disc(box, xx, 0.144, 0.065, 0.021, 0.041, 'steel', 'y', 8)
  })
  for (const s of sides) box.box(s * 0.155, 0.11, 0.15, 0.048, 0.053, 0.018, 'metal')
}

export function handTool(k, at = [-0.18, 1.068, 0.23], type = 'meter', sweep = 0.04) {
  const item = k.moving('handheld:' + type, ...at)
  if (type === 'scanner' || type === 'torch') {
    disc(item, 0, 0, 0, 0.021, 0.136, rubber, 'y', 14)
    if (type === 'torch') {
      disc(item, 0.021, 0.071, 0, 0.036, 0.158, charcoal, 'x')
      disc(item, 0.104, 0.071, 0, 0.032, 0.009, 'lamp', 'x')
    } else {
      round(item, 0.016, 0.072, 0, 0.116, 0.065, 0.081, 0.018, rubber)
      item.box(0.076, 0.075, 0, 0.008, 0.04, 0.065, 'beaconRed')
      item.box(0.025, 0.108, 0, 0.052, 0.005, 0.028, '#6edaab')
      item.box(0.021, 0.031, 0, 0.018, 0.021, 0.024, orange)
    }
  } else if (type === 'card') {
    item.box(0.051, 0.016, 0, 0.099, 0.004, 0.066, '#f2ebe2')
    item.box(0.079, 0.019, 0, 0.014, 0.003, 0.061, teal)
    item.box(0.054, 0.019, 0, 0.018, 0.002, 0.017, warm)
  } else {
    const screen = panel(item, 0.002, 0.084, -0.039, type === 'tablet' ? 0.263 : 0.098, 0.158, type === 'tablet' ? charcoal : orange)
    screen.parent.rotation.set(-0.9, -0.72, -0.73, 'YXZ')
    if (k.ctx.action === 'thermal') {
      screen.parent.rotation.set(-0.39, -0.61, -0.082, 'YXZ')
      round(screen, 0, 0, -0.047, 0.223, 0.128, 0.074, 0.013, '#d2933f')
      disc(screen, 0, 0, -0.105, 0.053, 0.071, rubber)
      disc(screen, 0, 0, -0.141, 0.039, 0.006, 'windscreen')
      disc(item, 0, -0.038, -0.078, 0.025, 0.142, rubber, 'y')
    }
    if (type === 'meter') disc(item, 0, 0.02, 0.003, 0.024, 0.108, rubber, 'y')
  }
  animate(k.ctx, 'handheld', (_, t) => {
    item.parent.position.y = at[1] + sweep * Math.sin(t * 1.7)
    item.parent.position.x = at[0] + sweep * Math.cos(t * 1.7)
    item.parent.rotation.z = Math.sin(t * 1.7) * 0.12 - (type === 'scanner' ? 0.18 : 0)
  })
  return () => item.parent.position
}

const charcoal = '#243444'
export function cart(k, x, z, w, d, h, mat, shelves = 2) {
  const unit = k.part('trolley', x, 0, z)
  for (const ix of sides) for (const iz of sides) {
    const xx = ix * (w / 2 - 0.038), zz = iz * (d / 2 - 0.038)
    disc(unit, xx, h / 2 + 0.05, zz, 0.021, h - 0.1, 'metal', 'y', 12)
    disc(unit, xx, 0.063, zz, 0.063, 0.043, '#353d42')
    disc(unit, xx, 0.063, zz, 0.04, 0.047, 'rim')
    for (const sign of sides) {
      unit.rod([xx, 0.063, zz + sign * 0.026], [xx - 0.007, 0.141, zz + sign * 0.026], 0.011, 'metal', true)
      disc(unit, xx, 0.063, zz + sign * 0.036, 0.014, 0.009, 'ink')
    }
    contact(unit, xx, zz, 0.25, 0.15)
  }
  each(shelves, i => {
    const y = h - i * (h - 0.173) / Math.max(1, shelves - 1)
    round(unit, 0, y - 0.026, 0, w, 0.052, d, 0.016, mat)
  })
  unit.rod([-w / 2 - 0.085, h + 0.075, -d * 0.4], [-w / 2 - 0.085, h + 0.075, d * 0.4], 0.02, 'metal')
  for (const s of sides) unit.rod([-w / 2 - 0.085, h + 0.075, s * d * 0.4], [-w / 2 + 0.021, h, s * d * 0.4], 0.019, 'metal')
  return unit
}

export function cone(k, x, z) {
  k.box(x, 0.032, z, 0.396, 0.064, 0.396, rubber)
  k.cyl(x, 0.356, z, 0.037, 0.177, 0.636, orange, 22)
  for (const y of [0.31, 0.514]) k.cyl(x, y, z, 0.18 - (y - 0.012) * 0.22, 0.18 - (y - 0.105) * 0.22, 0.093, enamel, 22)
}
