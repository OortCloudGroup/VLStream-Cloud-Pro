import * as THREE from 'three'
import { animate, each } from './core.js'

// The reservoir and its rim share a shore curve and meet the upstream face
// of the dam. Keep the independent downstream gauge and walkway at river level.
export function headwaters(kit, dam) {
  const { w, h, d, baseY = 0 } = dam.params
  const pool = kit.moving('headwaters', dam.x, baseY, dam.z)
  pool.parent.rotation.y = dam.rot || 0
  const level = h * 0.593, lip = -d * 0.465, half = w * 0.479, reach = w * 1.37
  function shore(u, v) {
    const a = u * Math.PI
    const waviness = Math.sin(a) * (0.135 * Math.sin(5 * a) + 0.042 * Math.cos(9 * a) + 0.022 * Math.sin(17 * a))
    const r = 1 + waviness + v
    const bend = 0.23 * Math.sin(a * 2) * Math.sin(a)
    return [half * r * (Math.cos(a) * (1 + 0.69 * Math.sin(a) ** 1.65) + bend), reach * r * Math.sin(a)]
  }
  const water = pool.water(0, level, lip, half * 2, reach * 2, true)
  const { position, uv } = water.geometry.attributes
  uv.setXY(0, 0, 0)
  for (let i = 1; i < position.count; i++) {
    const [x, z] = shore((i - 1) / (position.count - 2), 0)
    position.setXY(i, x, z)
    uv.setXY(i, x / 14, z / 14)
  }

  // Exposed rock at the waterline gives way to broken, grass-covered ridges.
  function bank(u, v) {
    const a = Math.PI * u, slope = Math.sin(a)
    const t = v * (0.13 + 1.67 * slope ** 0.41)
    const [x, z] = shore(u, t)
    const crest = 0.145 + slope * (0.51 + 0.22 * Math.cos(6 * a) + 0.085 * Math.cos(11 * a))
    const rough = Math.cos(24 * a + 5 * v) + 0.47 * Math.sin(38 * a - 11 * v) + 0.24 * Math.sin(61 * a)
    const rise = v < 0 ? v * 6 : Math.sin(Math.min(1, v * 2.27) * Math.PI / 2)
    const fall = THREE.MathUtils.smoothstep(v, 0.42, 1.06)
    const y = (level + h * (crest * rise + 0.033 * rough)) * (1 - fall) - 4 * fall
    return [x, y, lip - z]
  }
  function ridge(rows, start, end, finish) {
    const mesh = pool.surface(128, rows, (u, v) => bank(u, start + v * (end - start)), finish)
    const { position, uv } = mesh.geometry.attributes
    const colors = []
    for (let i = 0; i < position.count; i++) {
      const x = position.getX(i), z = position.getZ(i), y = position.getY(i)
      const shade = 0.48 + 0.13 * Math.sin(x / 11 + Math.sin(z / 9)) * Math.cos(z / 15)
      if (finish === 'cliff') colors.push(0.5, 0.72, 0.93)
      else colors.push(0.73 * shade, 0.83 * shade, 0.64 * shade)
      uv.setXY(i, x / 66, (z - y * 0.56) / 66)
    }
    mesh.geometry.setAttribute('color', new THREE.Float32BufferAttribute(colors, 3))
    mesh.userData.keep = true
  }
  ridge(6, -0.1, 0.056, 'cliff')
  ridge(26, 0.056, 1.06, 'terrain')
  for (const u of [0, 1]) {
    pool.surface(29, 7, (s, t) => {
      const [x, y, z] = bank(u, s * 1.16 - 0.1)
      return [x, y * (1 - t) - 3 * t, z + d * t * 0.19]
    }, 'damConcrete')
  }
}

// A free jet from the low sill follows the parabolic chute. Give its foam a
// longer run into the tailwater, beyond the lip of the concrete apron.
export function sluiceFlow(kit, gates, width, lip, run, crest) {
  const span = width / gates
  each(gates, (i, fraction) => {
    const sheet = kit.surface(32, 52, (u, v) => {
      const t = v * 1.89
      const z = lip + t * run
      const spill = THREE.MathUtils.smoothstep(t, 0.95, 1.23)
      const wave = 0.14 * Math.sin(59 * u + 6 * v + 4 * i) + 0.096 * Math.cos(15 * u + 53 * v)
      const height = crest * Math.max(0, 1 - t * t) + 0.62 + wave
      const turbulence = 1.58 * Math.exp(-((t - 1.04) ** 2) * 66)
      const reach = 1 - THREE.MathUtils.smoothstep(t, 1.34, 1.87)
      const w = span * (0.75 + Math.min(t, 1) * 0.09 + spill * 0.16)
      return [fraction * width + (u - 0.5) * w, (height + turbulence - 0.31 * spill) * reach, z]
    }, 'spillway')
    const uv = sheet.geometry.attributes.uv
    for (let n = 0; n < uv.count; n++) uv.setX(n, uv.getX(n) + 2 * i)
  })
  kit.emitter('spillway_cascade', { y: crest + 0.45, z: lip, w: width, d: run, h: crest + 0.39, gates })
  const time = kit.mats.spillway.userData.flowTime
  animate(kit.ctx, 'sluice current', (_, t) => { time.value = t })
}

// A single sheet per gate, from beneath the curved steel panel, along the
// stilling basin and down to tailwater. The foam travels in the UV direction.
export function spillwayFlow(kit, gates) {
  const span = 54 / gates
  each(gates, (i, p) => {
    const x = p * 54
    const profile = (u, v) => {
      const z = v * 33 - 2
      const slope = Math.max(0, 1 - z / 15.6)
      return [x + (u - 0.5) * (span - 2.85), 0.97 + 6.52 * slope ** 2, z]
    }
    kit.surface(2, 24, (u, v) => profile(u, v * 0.65), 'damConcrete')
    const sheet = kit.surface(36, 54, (u, v) => {
      const [px, y, z] = profile(u, v)
      const spill = THREE.MathUtils.smoothstep(z, 19.45, 20.45)
      const wave = Math.sin(u * 51 + v * 6 + i) * 0.054 + Math.cos(v * 34 + u * 13 + i * 5) * 0.035
      const swell = Math.exp(-((v - 0.55) ** 2) * 113)
      const wake = 1 - THREE.MathUtils.smoothstep(v + 0.03 * Math.sin(u * 19 + i * 3), 0.72, 0.982)
      const height = y + 0.24 - spill * 1.064 + wave * (1 + 2 * swell) + swell * 0.36
      return [px + (u - 0.5) * spill * 2.97, height * wake, z]
    }, 'spillway')
    // A separate phase for each gate keeps adjacent currents independent.
    const uv = sheet.geometry.attributes.uv
    for (let n = 0; n < uv.count; n++) uv.setX(n, uv.getX(n) + 2 * i)
  })
  kit.emitter('basin_spray', { w: 54, h: 1.8, d: 5.5, y: 1.26, z: 16.4, gates })
  const time = kit.mats.spillway.userData.flowTime
  animate(kit.ctx, 'spillway current', (_, t) => { time.value = t })
}
