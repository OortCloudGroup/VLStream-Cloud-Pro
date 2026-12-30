import * as THREE from 'three'
import { each } from './core.js'
import { vehicle } from './props.js'

// Keep the original bored solid and its openings. The broken rock and thin
// grass cover follow the existing crown and stop above the concrete rings.
export function tunnelApproach(k, { w, d, h, wall, r }) {
  const xs = [-0.5, -0.48, -0.3, -0.08, 0.16, 0.32, 0.49, 0.5]
  const ys = [0, 0.35, 0.77, 1, 0.84, 0.88, 0.38, 0]
  function crown(f) {
    const i = Math.max(1, xs.findIndex(t => t >= f)), q = (f - xs[i - 1]) / (xs[i] - xs[i - 1])
    return (ys[i - 1] + q * (ys[i] - ys[i - 1])) * h
  }
  const skin = k.surface(42, 30, (u,v) => {
    const x = (u - 0.5) * 0.98, z = (v - 0.5) * 0.928
    const rock = 1.68 * Math.sin(x * 19 + z * 13) + 1.05 * Math.cos(24 * z - x * 11) + 0.36 * Math.cos(z * 62)
    const edge = Math.min(u, 1 - u, v, 1 - v)
    return [x * w, Math.max(0.22, crown(x) + rock + 2.06 - 11 * Math.max(0, 1 - edge * 25)), z * d]
  }, 'bankTurf')
  const uv = skin.geometry.attributes.uv
  for (let i = 0; i < uv.count; i++) uv.setXY(i, uv.getX(i) * 4, uv.getY(i) * 5)
  let seed = Math.round(h * 499 + w * 367)
  const rand = () => (seed = (Math.imul(seed, 1664525) + 1013904223) >>> 0) / 4294967296
  for (const end of [-1, 1]) {
    const face = d * 0.43 * end
    each(55, (i, f) => {
      const x = f * 0.93, dx = Math.abs(Math.abs(x * w) - w * 0.22)
      const cap = crown(x)
      // Cut a clear arched opening through the decorative stone, too.
      const min = wall + Math.sqrt(Math.max(0, (r + 4.25) ** 2 - dx ** 2)) + 2.5
      if (cap < min) return
      const y = min + (cap - min) * rand()
      const rock = k.mesh(new THREE.IcosahedronGeometry(1, i % 3 ? 0 : 1), i % 4 ? 'rock' : 'soil', x * w, y, face)
      rock.scale.set(2.1 + 1.9 * rand(), 1.92 + 1.38 * rand(), 1.2 + rand() * 2)
      rock.rotation.set(rand(), rand() * Math.PI, rand())
      if (i % 4 === 0) k.oval(x * w, cap + rand(), face * 0.95, 3.6, 1.78, 4.3, i % 3 ? 'leaf' : 'leafLight')
    })
  }
  for (const sign of [-1, 1]) {
    const center = sign * w * 0.22
    const face = d * 0.431
    // Arch segments and a deeper parapet keep the portals legible from above.
    const pt = (a, radius, z) => [center + radius * Math.cos(a * Math.PI), wall + radius * Math.sin(a * Math.PI), z]
    k.surface(28, 1, (u, v) => pt(u, r + 0.73, face - 0.6 + 5.21 * v), 'concrete')
    k.surface(28, 1, (u, v) => pt(u, r + 1.42 * v, face + 4.58), 'trim')
    each(16, i => k.rod(pt(i / 16, r - 0.15, face + 3.6), pt((i + 1) / 16, r - 0.15, face + 3.6), 0.24, 'lamp'))
    for (const s of [-1, 1]) {
      const edge = center + s * r
      k.box(edge, wall / 2, face + 2.25, 1.61, wall, 4.81, 'concrete')
      k.box(edge, wall / 2, face + 4.63, 1.62, wall, 0.39, 'trim')
      k.box(edge, 2.16, face + 4.89, 1.39, 3.67, 0.23, 'hazard')
      k.box(center + s * r * 0.88, 0.7, 1, 1.52, 0.8, d, 'plinth')
      each(9, (i,f) => {
        k.box(center + s * r * 0.968, 3.86, f * d * 0.76, 0.37, 0.29, 4.78, 'lamp')
        k.box(center + s * r * 0.83, 1.32, f * d * 0.82, 0.29, 0.3, 0.96, 'gas')
      })
    }
    k.box(center, wall + r * 0.69, face + 2.92, r * 1.17, 2.19, 0.74, 'ink')
    for (const dx of [-3.5, 3.5]) {
      for (const side of [-1, 1]) k.box(center + dx + side * 0.436, wall + r * 0.69, face + 3.33, 1.36, 0.34, 0.21, 'beaconGreen').rotation.z = side * 0.77
    }
    // Both directions converge at the existing approach road in front.
    const lane = (t, lateral) => {
      const ease = t * t * (3 - 2 * t)
      return [center + (sign * 2.45 - center) * ease + lateral * (1 - 0.61 * ease),
        0.369 + (1 - t) * 0.032, face + t * d * 0.506]
    }
    k.surface(17, 1, (u, v) => lane(u, (v - 0.5) * r * 1.33), 'asphalt')
    for (const side of [-1, 1]) {
      k.surface(17, 1, (u, v) => {
        const [x,y,z] = lane(u, side * (r * 0.62 + v * 0.228))
        return [x, y + 0.055, z]
      }, side > 0 ? 'marking' : 'gas')
      each(5, i => {
        const a = lane(i * 0.2, side * r * 0.71), b = lane((i + 1) * 0.2, side * r * 0.71)
        k.rod([a[0], 1.32, a[2]], [b[0], 1.32, b[2]], 0.16, 'metal', true)
        k.box(a[0], 0.69, a[2], 0.33, 1.32, 0.33, 'steel')
      })
    }
    each(8, (_, f) => k.box(center, 0.43, f * d * 0.81, 0.21, 0.09, 4.74, 'marking'))
    const truck = k.part('tunnel traffic', center + 3.3 * sign, 0.43, face - (sign > 0 ? 8 : -6))
    truck.parent.rotation.y = Math.PI / 2 * sign
    truck.parent.scale.setScalar(1.36)
    vehicle(truck, sign > 0 ? 'parkedTrucks' : 'cars', 'cobalt')
  }
}
