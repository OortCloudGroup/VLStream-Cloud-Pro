import * as THREE from 'three'
import { animate, each, TAU } from '../primitives/core.js'
import { DetailMesh } from '../primitives/detailMesh.js'
import { circle, cord, disc, sides } from './tools.js'

export function noise(i) {
  const v = Math.sin(i * 19.823 + 17.39) * 12412.97
  return v - Math.floor(v)
}

// Add a folded, tapering leaf to a combined vertex-coloured mesh.
export function leaf(mesh, origin, yaw, length, radius, lift, color) {
  const [x, y, z] = origin, c = Math.cos(yaw), s = Math.sin(yaw)
  const first = mesh.positions.length / 3, tone = new THREE.Color(color)
  for (let i = 0; i <= 5; i++) {
    const f = i / 5, width = (0.05 + Math.sin(f * Math.PI)) * radius
    const bend = length * (0.27 * f + f * f * 0.73)
    for (const side of [-1, 0, 1]) {
      mesh.positions.push(x + bend * c - s * width * side,
        y + f * lift + Math.sin(f * Math.PI) * length * 0.27 + (side === 0 ? width * 0.24 : 0),
        z + bend * s + c * width * side)
      const shade = (0.63 + f * 0.53) * (side ? 0.93 : 1.23)
      mesh.colors.push(tone.r * shade, tone.g * shade, tone.b * shade)
    }
    if (!i) continue
    for (let j = 0; j < 2; j++) {
      const u = first + 3 * i + j
      mesh.indices.push(u - 3, u - 2, u, u, u - 2, u + 1)
    }
  }
}

export function flower(mesh, point, size, color) {
  const [x, y, z] = point
  circle(7, (c, s, i, angle) => {
    mesh.oval(color, [x + c * size * 0.55, y + size * (i % 2) * 0.12, z - s * size * 0.55],
      [size * 0.66, size * 0.23, size * 0.39], 0, angle, 7)
  })
  mesh.oval('#eab947', point, [size * 0.34, size * 0.28, size * 0.34], 0, 0, 8)
}

const greens = ['#5e8734', '#458044', '#6a9949', '#91a442', '#7d9a45', '#35714c']
export function tufts(k, x, y, z, count, width, height, flowers = false, seed = 1) {
  const leaves = new DetailMesh()
  each(count, (i, offset) => {
    const a = x + width * offset, b = z + (noise(i + seed) - 0.5) * height * 0.76
    const h = height * (0.65 + 0.42 * noise(i * 2 + seed))
    each(14, j => {
      const f = noise(i * 39 + j + seed)
      leaf(leaves, [a, y, b], j * 2.4, h * (0.13 + f * 0.67), h * (flowers ? 0.105 : 0.038), h * (1 - 0.66 * f), greens[(i + j) % greens.length])
    })
    if (flowers) {
      const tip = [a + h * 0.05, y + h * 1.08, b - h * 0.06]
      leaves.span('#547d35', [a, y, b], tip, 0.006)
      const color = Array.isArray(flowers) ? flowers[i % flowers.length] : ['#ee966f', '#f2c4a6', '#e9d0ed'][i % 3]
      flower(leaves, tip, h * 0.134, color)
    }
  })
  return leaves.mount(k, 'ornamental border')
}

export function planter(k, x, z, w = 3.6, h = 0.44, blossoms = false) {
  k.box(x, h / 2, z, w, h, 0.71, 'concrete')
  k.box(x, h, z, w - 0.089, 0.031, 0.62, 'soil')
  tufts(k, x, h + 0.01, z, Math.ceil(w * 6), w - 0.09, 0.48, blossoms)
}

export function pot(k, x, y, z, h = 0.36, color = 'ivory') {
  k.cyl(x, y + h * 0.5, z, 0.42 * h, 0.314 * h, h, color, 24)
  disc(k, x, y + h, z, h * 0.375, 0.013, 'soil', 'y')
  tufts(k, x, y + h, z, 4, h * 0.45, h * 1.24)
}

export function ripples(k, x, y, z, radius, n = 3) {
  each(n, i => {
    const set = k.moving('ring waves', x, y + 0.007, z)
    set.ring(0, 0, 0, radius, radius * 0.88, 0.006, 'netRipple')
    animate(k.ctx, 'ripples', (_, time) => {
      const t = (time * 0.57 + i / n) % 1
      set.parent.scale.set(0.09 + t, 1 - t, 0.09 + t)
      set.parent.position.y = y + 0.006 - 0.011 * t * t
    })
  })
}

// One instanced draw for each spray, with a deterministic particle phase.
// Evaluate the trajectory in local space so the spout may be animated too.
export function particles(k, name, n, radius, mat, path, speed = 1) {
  const drops = new THREE.InstancedMesh(new THREE.SphereGeometry(radius, 7, 5), k.mats[mat] || k.library.tintMaterial(mat), n)
  drops.name = name
  drops.frustumCulled = false
  drops.instanceMatrix.setUsage(THREE.DynamicDrawUsage)
  k.parent.add(drops)
  const matrix = new THREE.Matrix4(), point = new THREE.Vector3()
  const seeds = Array.from({ length: n }, (_, i) => [noise(i), noise(i + 383), noise(i + 1438)])
  function update(_, time) {
    for (let i = 0; i < n; i++) {
      const [a, b, c] = seeds[i]
      const t = (time * speed * (0.78 + a * 0.39) + c) % 1
      const scale = path(point, t, a, b, i) ?? 1
      drops.setMatrixAt(i, matrix.makeScale(scale, scale, scale).setPosition(point))
    }
    drops.instanceMatrix.needsUpdate = true
  }
  update(0, 0)
  animate(k.ctx, name, update)
  return drops
}

export function jet(k, origin, end, rise, radius, n = 30) {
  const at = (p, t) => p.set(origin[0] + (end[0] - origin[0]) * t,
    origin[1] + (end[1] - origin[1]) * t + 4 * rise * t * (1 - t), origin[2] + (end[2] - origin[2]) * t)
  const line = Array.from({ length: 11 }, (_, i) => at(new THREE.Vector3(), i / 10).toArray())
  cord(k, line, radius * 0.81, 'netRipple')
  // Keep a clear core and thin, broken highlights. The jet starts as a
  // continuous stream and disperses into finer droplets on the way down.
  if (rise > 0.03) {
    for (const side of sides) {
      const strand = line.map(([x, y, z], i) => [x, y + Math.sin(i * 1.39 + side) * radius * 0.25,
        z + side * radius * (0.65 + 0.026 * i)])
      cord(k, strand, radius * 0.187, 'netRipple')
    }
  }
  particles(k, 'water droplets', Math.ceil(n * 2.2), radius * 0.23, 'whitewater', (p, t, a, b) => {
    at(p, t)
    const width = radius * (1.62 + t * t * 4.3)
    p.z += width * (a - 0.5)
    p.y += width * (b - 0.5)
    return (0.57 + a * 0.65) * (0.32 + t)
  }, rise > 0.03 ? Math.sqrt(9.81 / (8 * rise)) : 2.6)
}

export function windRotor(k, x, z, h) {
  k.cyl(x, h / 2, z, h * 0.021, h * 0.036, h, 'ivory', 20)
  k.box(x, h, z, h * 0.065, h * 0.057, h * 0.145, 'ivory')
  const rotor = k.moving('wind turbine', x, h, z + h * 0.088)
  rotor.oval(0, 0, 0, h * 0.035, h * 0.033, h * 0.049, 'chalk')
  each(3, i => {
    const blade = rotor.part('blade')
    blade.parent.rotation.z = i * TAU / 3
    blade.cyl(0, h * 0.232, 0, h * 0.004, h * 0.024, h * 0.46, 'ivory', 12).scale.z = 0.36
  })
  animate(k.ctx, 'wind generation', (_, t) => { rotor.parent.rotation.z = t * 0.48 + x })
}

export function pv(k, x, y, z, width, depth, tilt = -0.21, detailed = false) {
  const panel = k.part('solar cells', x, y, z)
  panel.parent.rotation.x = tilt
  panel.box(0, 0, 0, width, 0.038, depth, 'metal')
  panel.box(0, 0.021, 0, width - 0.022, 0.009, depth - 0.022, 'solarPanel')
  if (detailed) {
    each(6, (i, u) => each(10, (j, v) => {
      panel.box(u * (width - 0.04), 0.027, v * (depth - 0.04), (width - 0.066) / 6, 0.005, (depth - 0.084) / 10,
        (i + j * j) % 3 ? '#173a67' : '#193860')
    }))
    each(30, (_, u) => panel.box(u * (width - 0.04), 0.03, 0, 0.0016, 0.002, depth - 0.042, 'metal'))
  }
  for (const sign of sides) panel.box(sign * (width / 2 - 0.01), 0.025, 0, 0.017, 0.024, depth, 'metal')
  return panel
}
