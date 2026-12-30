import * as THREE from 'three'
import { animate, each, TAU } from './core.js'
import { DetailMesh } from './detailMesh.js'

function mittenCrab() {
  // Dorsal shell, two alternating sets of walking legs, and the two chelae.
  // Local +Z points towards the eyes. The crab walks sideways along X.
  const shell = new DetailMesh(), legs = [new DetailMesh(), new DetailMesh()], claws = new DetailMesh()
  const jade = '#323622', rim = '#c59d57', umber = '#664621', tip = '#dfc98d'
  shell.profile(jade, [
    [0.048, 0, 0], [0.061, 0.123, 0.092], [0.094, 0.166, 0.126], [0.113, 0.171, 0.138],
    [0.134, 0.148, 0.125], [0.156, 0.105, 0.09], [0.167, 0.044, 0.044], [0.169, 0, 0],
  ], 36, 0.018)
  shell.oval('#ccc192', [0, 0.066, 0], [0.132, 0.029, 0.109])
  for (const s of [-1, 1]) {
    shell.oval('#343821', [s * 0.055, 0.146, 0.018], [0.037, 0.018, 0.065], 0, 0.45 * s)
    each(18, i => {
      const a = i * 0.158
      shell.oval('#9a8047', [s * Math.sin(a) * 0.162, 0.116, Math.cos(a) * 0.133],
        [0.01, 0.004, 0.012], 0, a * s, 6)
    })
    shell.span(umber, [s * 0.073, 0.112, 0.105], [s * 0.094, 0.139, 0.134], 0.02, 0.014)
    shell.oval('#151b14', [s * 0.094, 0.141, 0.137], [0.013, 0.012, 0.013])
    for (let i = 0; i < 4; i++) {
      const a = 0.71 + i * 0.278, dx = s * Math.sin(a), dz = Math.cos(a)
      shell.span('#7b6532', [dx * 0.155, 0.107, dz * 0.122], [dx * 0.188, 0.12, dz * 0.151], 0.025, 0.002)
      const leg = legs[(i + (s > 0 ? 1 : 0)) % 2]
      const z = 0.069 - i * 0.047
      const joint = [s * (0.23 - i * 0.008), 0.073, z * 1.52]
      const knee = [s * (0.347 - i * (i === 3 ? 0.037 : 0.006)), 0.148, z * 2.44 - 0.017]
      const ankle = [knee[0] * 1.15, 0.065, z * 3.14 - 0.054]
      leg.span(umber, [s * 0.1, 0.078, z], joint, 0.028, 0.017)
      leg.span(jade, joint, knee, 0.021, 0.015)
      leg.oval(rim, knee, [0.016, 0.015, 0.015], 0, 0, 6)
      leg.span(umber, knee, ankle, 0.016, 0.011)
      leg.span('#483920', ankle, [ankle[0] * 1.07, 0, ankle[2] - 0.035], 0.012, 0.001)
    }
    claws.span(umber, [s * 0.084, 0.083, 0.09], [s * 0.194, 0.086, 0.155], 0.025, 0.028)
    claws.span(rim, [s * 0.194, 0.086, 0.155], [s * 0.141, 0.104, 0.233], 0.023, 0.034)
    claws.oval('#443122', [s * 0.136, 0.112, 0.237], [0.057, 0.055, 0.068], 0, -s * 0.72)
    each(68, i => {
      const a = TAU * i / 24, x = Math.sin(a), y = Math.cos(a), z = 0.268 - i * 0.0012
      claws.span('#4d321c', [s * 0.136 + x * 0.041, 0.112 + y * 0.041, z],
        [s * 0.136 + x * 0.067, 0.112 + y * 0.067, z + 0.02], 0.007, 0.0005, 3)
    })
    for (const side of [-1, 1]) {
      const hinge = [s * 0.078, 0.127 + side * 0.032, 0.292]
      claws.span('#a77941', [s * 0.115, 0.112 + side * 0.02, 0.255], hinge, 0.021, 0.011)
      claws.span(tip, hinge, [s * 0.044, 0.13 + side * 0.013, 0.296], 0.011, 0.002)
    }
  }
  return [shell, ...legs, claws]
}

// One inexpensive silhouette per animal beyond the detailed shell range.
// Retain the moving colony in the overview without drawing the full rig.
function distantCrab() {
  const mesh = new DetailMesh()
  mesh.oval('#49472b', [0, 0.106, 0], [0.184, 0.063, 0.151], 0, 0, 7)
  for (const side of [-1, 1]) {
    for (let i = 0; i < 4; i++) {
      const z = 0.095 - i * 0.062
      mesh.span('#715734', [side * 0.11, 0.098, z], [side * 0.39, 0.043, z * 2.4], 0.03, 0.013, 4)
    }
    mesh.oval('#976538', [side * 0.17, 0.096, 0.166], [0.053, 0.055, 0.107], 0, 0.43 * side, 5)
  }
  return mesh.geometry()
}

// The floor and the animals share the same local origin across all ponds.
export function stockShoals(kit, sites, reeds) {
  if (!sites.length) return
  const animals = []
  const bed = new THREE.PlaneGeometry(7.6, 7.6, 36, 36).rotateX(-Math.PI / 2)
  const { position, uv } = bed.attributes
  for (let i = 0; i < position.count; i++) {
    const x = position.getX(i), z = position.getZ(i)
    position.setY(i, Math.sin(x * 13 + z * 21) * 0.006 - THREE.MathUtils.smoothstep(Math.hypot(x, z), 2, 3.7) * 0.16)
    uv.setXY(i, (x + 0.46) / 2.35, (z + 0.94) / 2.35)
  }
  bed.computeVertexNormals()
  const beds = new THREE.InstancedMesh(bed, kit.mats.pondGravel, sites.length)
  beds.name = 'submerged gravel'
  beds.receiveShadow = true
  kit.parent.add(beds)
  const stones = new THREE.InstancedMesh(new THREE.IcosahedronGeometry(1, 1), kit.mats.rock, 56 * sites.length)
  stones.receiveShadow = stones.castShadow = true
  stones.name = 'river stones'
  kit.parent.add(stones)
  const pose = new THREE.Object3D()
  sites.forEach(({ x, y, z, deck }, index) => {
    const floor = y - 0.235
    beds.setMatrixAt(index, new THREE.Matrix4().makeTranslation(x, floor, z))
    each(56, i => {
      const a = i * 2.4 + index, r = 1.73 + 1.35 * Math.sin(i * 5.8) ** 2
      const size = 0.035 + 0.15 * Math.sin(i * 1.8) ** 4
      pose.position.set(x + Math.sin(a) * r, floor, z + Math.cos(a) * r)
      pose.rotation.set(0.22 * Math.cos(i), a, 0.14)
      pose.scale.set(size * 1.45, size * 0.75, size)
      pose.updateMatrix()
      stones.setMatrixAt(index * 56 + i, pose.matrix)
    })
    if (reeds) {
      for (const [dx, dz] of [[1.95, -0.1], [2.1, 1.02], [-1.95, -0.48], [-2.24, -0.29]]) {
        reeds.push([x + dx, floor, z + dz, 0.49])
      }
    }
    const group = [[0, 0.32, -0.45, 1], [-0.94, 0.75, 0.77, 0.86], [0.92, 0.82, -1.16, 0.92],
      [0.68, -0.68, 0.21, 0.88], [-0.58, -0.6, -2.21, 0.74]]
    for (const [dx, dz, yaw, scale] of group.slice(0, deck ? 5 : 3)) {
      animals.push({ x: x + dx, y: floor, z: z + dz, scale, yaw: yaw + (deck ? 0 : index) })
    }
  })
  const parts = mittenCrab().map((piece, i) => {
    const mesh = new THREE.InstancedMesh(piece.geometry(), kit.mats.wetShell, animals.length)
    mesh.name = ['mitten crabs', 'walking legs A', 'walking legs B', 'mitten claws'][i]
    mesh.castShadow = mesh.receiveShadow = true
    kit.parent.add(mesh)
    return mesh
  })
  const shadows = new THREE.InstancedMesh(new THREE.PlaneGeometry(0.93, 0.81).rotateX(-Math.PI / 2),
    kit.mats.contact, animals.length)
  shadows.name = 'crab contact shadows'
  shadows.renderOrder = -1
  kit.parent.add(shadows)
  const distant = new THREE.InstancedMesh(distantCrab(), kit.mats.wetShell, animals.length)
  distant.name = 'distant crabs'
  distant.instanceMatrix.setUsage(THREE.DynamicDrawUsage)
  distant.frustumCulled = false
  kit.parent.add(distant)
  const eye = new THREE.Vector3()
  const draws = [...parts, shadows]
  const move = (_, time, camera) => {
    // Keep distant shoals out of the shadow and reflection passes too.
    // The packed index can change, the phase belongs to the individual.
    if (camera) kit.parent.worldToLocal(eye.copy(camera.position))
    let count = 0, far = 0
    animals.forEach(({ x, y, z, scale, yaw }, i) => {
      const distance = camera ? Math.hypot(x - eye.x, z - eye.z, y - eye.y) : 0
      const phase = i * 7.9 + time * (0.45 + (i % 3) * 0.06)
      const walk = Math.tanh(1.65 * Math.sin(phase)), stride = Math.sin(17 * walk)
      const slide = 0.178 * walk
      const size = scale * (1 + 0.62 * THREE.MathUtils.smoothstep(distance, 32, 150))
      pose.scale.set(size, scale, size)
      pose.position.set(x + Math.cos(yaw) * slide, y + 0.012, z - Math.sin(yaw) * slide)
      pose.rotation.set(0, yaw, 0)
      pose.updateMatrix()
      if (distance > 86) {
        distant.setMatrixAt(far++, pose.matrix)
        return
      }
      shadows.setMatrixAt(count, pose.matrix)
      for (let piece = 0; piece < parts.length; piece++) {
        const step = piece === 1 ? stride : piece === 2 ? -stride : 0
        const travel = slide + step * 0.016
        pose.position.set(x + Math.cos(yaw) * travel, y + Math.max(0, step) * 0.012, z - Math.sin(yaw) * travel)
        pose.rotation.set(piece === 3 ? -0.13 * Math.sin(phase * 3) : 0, yaw + 0.09 * walk, 0, 'YXZ')
        pose.updateMatrix()
        parts[piece].setMatrixAt(count, pose.matrix)
      }
      count++
    })
    distant.count = far
    if (far) distant.instanceMatrix.needsUpdate = true
    for (const part of draws) {
      part.count = count
      if (count) part.instanceMatrix.needsUpdate = true
    }
  }
  move(0, 0)
  for (const part of draws) {
    part.instanceMatrix.setUsage(THREE.DynamicDrawUsage)
    part.computeBoundingSphere()
    part.boundingSphere.radius += 0.5
  }
  animate(kit.ctx, 'mitten-crab', move)
}
