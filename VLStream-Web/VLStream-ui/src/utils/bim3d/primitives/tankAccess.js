import * as THREE from 'three'
import { each, TAU } from './core.js'

// Keep treads, supporting stringers and handrails on a common helix. The
// width shrinks with the available clearance on small utility tanks.
function stair(k, radius, height) {
  const width = Math.min(1.65, radius * 0.22), rise = height * 0.884 - 0.57
  const steps = Math.min(84, Math.max(18, Math.ceil(rise / 0.37)))
  const sweep = Math.min(TAU * 0.91, Math.max(2.16, rise * 1.42 / radius))
  const arc = (t, offset, y) => {
    const a = t * sweep - 0.085
    return [(radius + offset) * Math.cos(a), 0.57 + rise * t + y, (radius + offset) * Math.sin(a)]
  }
  const run = (radius + width / 2) * sweep / steps
  each(steps, i => {
    const t = (i + 0.5) / steps
    k.box(...arc(t, width / 2, 0), width, 0.11, run * 1.12, 'steel').rotation.y = 0.085 - t * sweep
  })
  const turns = Math.ceil(steps / 2)
  for (const [offset, y, size, mat] of [[0.08, -0.08, 0.086, 'steel'], [width, -0.08, 0.108, 'steel'],
    [width, 0.56, 0.048, 'metal'], [width, 1.12, 0.065, 'gas']]) {
    const points = Array.from({ length: turns + 1 }, (_, i) => new THREE.Vector3(...arc(i / turns, offset, y)))
    k.mesh(new THREE.TubeGeometry(new THREE.CatmullRomCurve3(points), turns, size, 5), mat)
  }
  const posts = Math.ceil(turns / 2)
  each(posts + 1, i => k.rod(arc(i / posts, width, 0), arc(i / posts, width, 1.12), 0.057, 'metal'))
  k.box(...arc(1, width / 2, 0), width * 1.25, 0.17, width * 1.37, 'metal').rotation.y = 0.085 - sweep
}

export function tankFittings(kit, x, z, r, height) {
  const tank = kit.part('tank fittings', x, 0, z)
  stair(tank, r, height)
  const top = height * 0.95, outlet = height * 0.17
  const seams = Math.ceil(height / 4.3)
  each(seams - 1, i => {
    tank.cyl(0, height * (0.05 + (i + 1) / seams * 0.82), 0, r + 0.029, r + 0.029, 0.079, '#a6adae', 40)
  })
  tank.cyl(0, 0.71, 0, r * 1.04, r * 1.045, 0.49, 'concrete', 40)
  tank.cyl(0, 1.015, 0, r + 0.14, r + 0.14, 0.17, 'steel', 40)
  // Roof manway, breathers, lightning finial and service riser.
  tank.cyl(0, top + 0.1, 0, r * 0.179, r * 0.179, 0.24, 'steel', 24)
  for (const sign of [-1, 1]) {
    const px = sign * r * 0.32
    tank.cyl(px, top + 0.22, 0, 0.2, 0.22, 1.11, 'metal')
    tank.cyl(px, top + 0.71, 0, 0.29, 0.29, 0.27, 'steel')
    tank.cyl(px, top + 0.94, 0, 0.19, 0.48, 0.21, 'metal')
  }
  const px = -0.46 * r, pz = -0.92 * r
  tank.cyl(px, height * 0.457, pz, 0.161, 0.161, height * 0.884, 'fire')
  each(seams, i => tank.cyl(px, (i + 0.5) * height * 0.86 / seams + 0.56, pz, 0.227, 0.227, 0.12, 'steel'))
  tank.cyl(px, height * 0.94, pz, 0.058, 0.081, 0.13 * height, 'metal')
  // Flanged outlet and the isolation valve at the base.
  tank.rod([0, outlet, r], [0, outlet, r + 1.95], 0.46, 'steam')
  for (const dz of [0.4, 1.68]) tank.rod([0, outlet, r + dz], [0, outlet, r + dz + 0.158], 0.69, 'metal')
  tank.cyl(0, outlet + 0.54, r + 1.13, 0.16, 0.25, 1.23, 'steel')
  tank.ring(0, outlet + 1.13, r + 1.13, 0.56, 0.56, 0.085, 'fire')
  for (const a of [0, Math.PI / 2]) tank.box(0, outlet + 1.13, r + 1.13, 1.08, 0.072, 0.076, 'fire').rotation.y = a
  tank.cyl(0, outlet / 2, r + 1.98, 0.39, 0.39, outlet, 'metal')
  tank.oval(0, outlet, r + 1.98, 0.47, 0.46, 0.46, 'metal')
  tank.box(0, 0.79, r + 1.97, 1.67, 0.55, 1.42, 'concrete')
}

export function pressureVessel(kit, x, z, r, h) {
  const sphere = kit.part('pressure vessel', x, h * 0.6, z)
  sphere.mesh(new THREE.SphereGeometry(r, 48, 32), 'metal')
  if (r < 4) return
  for (const lat of [-0.68, -0.36, 0.36, 0.68]) {
    const band = r * Math.sqrt(1 - lat * lat)
    sphere.ring(0, lat * r, 0, band, band, 0.061, '#8a979f')
  }
  // A curved ladder meets the upper platform and continues straight down
  // to grade, including on tanks of different heights.
  const point = (side, t) => [side * r * 0.065, (r + 0.36) * Math.sin(t), (r + 0.36) * Math.cos(t)]
  const start = -0.35, steps = 26, rise = h * 0.6 + point(0, start)[1]
  for (const side of [-1, 1]) {
    const foot = point(side, start)
    sphere.rod(foot, [foot[0], -h * 0.6, foot[2]], 0.085, 'steel')
    const path = Array.from({ length: steps + 1 }, (_, i) => new THREE.Vector3(...point(side, start + 1.61 * i / steps)))
    sphere.mesh(new THREE.TubeGeometry(new THREE.CatmullRomCurve3(path), steps, 0.066, 5), 'steel')
    sphere.cyl(side * 0.75, r + 0.43, 0, 0.23, 0.32, 0.9, 'steel')
    sphere.cyl(side * 0.75, r + 0.91, 0, 0.47, 0.47, 0.14, 'fire')
  }
  each(steps, i => {
    const a = start + 1.61 * i / steps
    sphere.rod(point(-1, a), point(1, a), 0.064, 'metal')
  })
  each(Math.ceil(rise / 0.66), (_, p) => kit.box(x, rise * (p + 0.5), z + point(0, start)[2], r * 0.138, 0.11, 0.12, 'metal'))
}
