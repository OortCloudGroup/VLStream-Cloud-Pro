import * as THREE from 'three'

const tau = 2 * Math.PI
let sprite, spriteUsers = 0
function softSprite() {
  if (sprite) return sprite
  const size = 48,
    pixels = new Uint8Array(size * size * 4)
  for (let index = 0; index < size * size; index++) {
    const distance =
      Math.hypot(((index % size) + 0.5) / size - 0.5, (Math.floor(index / size) + 0.5) / size - 0.5) * 2
    const offset = index * 4
    pixels.fill(255, offset, offset + 3)
    pixels[offset + 3] = 255 * Math.max(0, 1 - distance * distance) ** 2
  }
  sprite = new THREE.DataTexture(pixels, size, size)
  sprite.magFilter = sprite.minFilter = THREE.LinearFilter
  sprite.needsUpdate = true
  return sprite
}

const budgets = { spillway_cascade: 850, basin_spray: 580, aerator_splash: 780, fountain_jet: 230, flare_steam: 110 }
export function createParticleEmitter(
  kind,
  { x = 0, y = 0, z = 0, w = 20, d = 20, h = 20, count, color, scale = 1, flame = true,
    gates = kind === 'spillway_cascade' ? 5 : 4 },
  ctx,
) {
  if (!Object.hasOwn(budgets, kind)) throw new RangeError(`Unknown particle emitter: ${kind}`)
  const root = new THREE.Group(),
    updates = [],
    materials = new Set()
  root.name = kind
  root.userData.moving = true
  root.position.set(x, y, z)
  root.scale.setScalar(scale)
  const total = THREE.MathUtils.clamp(
    Math.round(count ?? budgets[kind] * (ctx.quality === 'low' ? 0.35 : 1)),
    1,
    4096,
  )
  let seed = 89353,
    clock = 0,
    disposed = false
  const random = () => (seed = (Math.imul(seed, 1664525) + 1013904223) >>> 0) / 4294967296
  spriteUsers++
  function layer(name, amount, size, tint, speed, additive, place) {
    if (!amount) return
    const geo = new THREE.BufferGeometry(),
      rgba = new Float32Array(amount * 4),
      coords = new Float32Array(amount * 3)
    const seeds = Float32Array.from({ length: amount * 4 }, random),
      base = new THREE.Color(tint)
    const position = new THREE.BufferAttribute(coords, 3).setUsage(THREE.DynamicDrawUsage)
    const colors = new THREE.BufferAttribute(rgba, 4).setUsage(THREE.DynamicDrawUsage)
    geo.setAttribute('position', position)
    geo.setAttribute('color', colors)
    for (let index = 0; index < amount; index++) {
      const shade = 0.72 + seeds[index * 4] * 0.38
      rgba[index * 4] = base.r * shade
      rgba[index * 4 + 1] = base.g * shade
      rgba[index * 4 + 2] = base.b * shade
    }
    const mat = new THREE.PointsMaterial({
      size,
      map: softSprite(),
      transparent: true,
      vertexColors: true,
      blending: additive ? THREE.AdditiveBlending : THREE.NormalBlending,
      depthWrite: false,
      opacity: additive ? 0.9 : kind === 'spillway_cascade' ? 0.21 : name === 'impact mist' ? 0.67 : 0.49,
    })
    materials.add(mat)
    const points = new THREE.Points(geo, mat)
    points.name = name
    points.frustumCulled = false
    root.add(points)
    updates.push((time) => {
      for (let index = 0; index < amount; index++) {
        const offset = index * 4,
          phase = (seeds[offset] + time * speed * (0.86 + seeds[offset + 1] * 0.3)) % 1
        place(coords, index * 3, index, phase, seeds[offset + 1] - 0.5, seeds[offset + 2] - 0.5, seeds[offset + 3])
        rgba[offset + 3] = Math.min(1, phase * 10) * Math.min(1, (1 - phase) * 4)
      }
      position.needsUpdate = colors.needsUpdate = true
    })
  }
  function ripples(downstream) {
    const mat = new THREE.MeshBasicMaterial({
      color: '#b3e1e6',
      transparent: true,
      opacity: downstream ? 0.47 : 0.12,
      depthWrite: false,
      side: THREE.DoubleSide,
    })
    materials.add(mat)
    const rings = new THREE.InstancedMesh(new THREE.RingGeometry(downstream ? 0.91 : 0.975, 1, 40), mat, downstream ? 20 : 8)
    const pose = new THREE.Object3D()
    pose.rotation.x = -Math.PI / 2
    rings.frustumCulled = false
    root.add(rings)
    updates.push((time) => {
      for (let index = 0; index < rings.count; index++) {
        const phase = (index / rings.count + time * 0.38) % 1
        pose.position.set(
          downstream ? (((index % gates) + 0.5) / gates - 0.5) * w : ((index % 2) - 0.5) * w * 0.55,
          downstream ? -h + 0.08 : 0.05,
          downstream ? d * (1 + 0.9 * phase) : 0,
        )
        pose.scale.set(
          w * (downstream ? 0.077 : 0.23) * (0.4 + phase),
          d * (downstream ? 0.22 : 0.38) * (0.4 + phase),
          1,
        )
        pose.updateMatrix()
        rings.setMatrixAt(index, pose.matrix)
      }
      rings.instanceMatrix.needsUpdate = true
    })
  }
  const spray = color ?? '#d9f5ff'
  if (kind === 'spillway_cascade') {
    const mistCount = Math.floor(total * 0.27)
    layer(
      'sluice jets',
      total - mistCount,
      THREE.MathUtils.clamp(h * 0.086, 1.25, 3.4),
      color ?? '#eef8ff',
      1.48,
      false,
      (out, offset, index, phase, jitter, spread, grain) => {
        out[offset] = (((index % gates) + 0.5 + jitter * (0.65 + phase * 0.17)) / gates - 0.5) * w
        out[offset + 1] = -h * phase * phase + spread * h * 0.1
        out[offset + 2] = d * phase * (0.94 + grain * 0.12)
      },
    )
    layer(
      'impact mist',
      mistCount,
      THREE.MathUtils.clamp(h * 0.19, 3, 6),
      '#b6d5e0',
      0.53,
      false,
      (out, offset, index, phase, jitter, spread, grain) => {
        const jet = ((index % gates) + 0.5 + jitter * 0.82) / gates - 0.5
        out[offset] = jet * w * (1 - phase * 0.27)
        out[offset + 1] = -h + Math.sin(phase * Math.PI) * h * (0.052 + grain * 0.13)
        out[offset + 2] = d * (1 + spread * 0.19 + phase * 0.34)
      },
    )
    ripples(true)
  } else if (kind === 'basin_spray') {
    layer('impact mist', total, 3.1, spray, 0.97, false, (out, offset, index, phase, jitter, spread, grain) => {
      out[offset] = ((index % gates + 0.5 + jitter * 0.87) / gates - 0.5) * w
      out[offset + 1] = h * (4 * phase * (1 - phase) * grain - phase * phase * 0.61)
      out[offset + 2] = d * (phase + spread * 0.74)
    })
  } else if (kind === 'flare_steam') {
    const fire = flame ? Math.floor(total * 0.34) : 0
    layer(
      'steam',
      total - fire,
      Math.max(1.3, w * 0.52),
      color ?? '#ccd2d6',
      0.23,
      false,
      (out, offset, index, phase, jitter, spread, grain) => {
        out[offset] = phase * phase * w * 0.85 + jitter * w * (0.1 + phase)
        out[offset + 1] = phase * h * (0.9 + grain * 0.18)
        out[offset + 2] = spread * d * (0.16 + phase)
      },
    )
    layer(
      'flare',
      Math.ceil(fire*0.65),
      Math.max(0.85, w * 0.45),
      '#ff7926',
      1.4,
      true,
      (out, offset, index, phase, jitter, spread) => {
        out[offset] = w * (0.09 * Math.sin(phase * 6 + clock * 3) + jitter * 0.12)
        out[offset + 1] = phase * h * 0.28
        out[offset + 2] = spread * d * 0.18
      },
    )
    layer('hot core',Math.floor(fire*0.35),Math.max(0.5,w*0.23),'#fff0a6',1.8,true,(out,offset,index,phase,jitter,spread)=>{
      out[offset]=jitter*w*(1-phase)*0.13; out[offset+1]=phase*h*0.18; out[offset+2]=spread*d*0.11
    })
  } else {
    const aerator = kind === 'aerator_splash'
    layer(
      'droplets',
      total,
      aerator ? Math.max(0.17, h * 0.11) : Math.max(0.26, h * 0.067),
      aerator ? (color ?? '#f7fdff') : spray,
      aerator ? 1.12 : 0.78,
      !aerator,
      (out, offset, index, phase, jitter, spread, grain) => {
        const angle = ((index % 12) * tau) / 12,
          side = index % 2 ? -1 : 1
        out[offset] = aerator
          ? side * w * (0.245 + phase * 0.09) + jitter * w * (0.15 + phase * 0.21)
          : Math.cos(angle) * w * (0.38 - phase * 0.22) + jitter * 0.3
        out[offset + 1] = 4 * phase * (1 - phase) * h * (aerator ? 0.19 + grain * grain * 0.72 : 0.72 + grain * 0.32)
        out[offset + 2] = aerator
          ? d * (0.09 + phase * 0.6 + spread * (0.14 + phase * 0.38))
          : Math.sin(angle) * d * (0.38 - phase * 0.22) + spread * 0.3
      },
    )
    if (aerator) {
      layer('wake', Math.ceil(total * 2.2), 0.64, '#d2f0ee', 0.52, false,
        (out, offset, index, phase, jitter, spread, grain) => {
          out[offset] = (index % 2 ? -1 : 1) * w * (0.26 + jitter * (0.17 + phase * 0.29))
          out[offset + 1] = 0.05 + grain * 0.14
          out[offset + 2] = d * (0.24 + phase * phase * 0.62 + spread * 0.21)
        })
      ripples(false)
    }
  }
  function animate(delta) {
    if (disposed) return
    clock += delta
    for (let index = 0; index < updates.length; index++) updates[index](clock)
  }
  animate(0)
  animate.kind = kind
  ctx.addAnimator?.(animate)
  root.userData.onDispose = () => {
    if (!disposed) {
      disposed = true
      materials.forEach((material) => material.dispose())
      if (--spriteUsers === 0) { sprite?.dispose(); sprite = undefined }
      updates.length = 0
    }
  }
  return root
}
