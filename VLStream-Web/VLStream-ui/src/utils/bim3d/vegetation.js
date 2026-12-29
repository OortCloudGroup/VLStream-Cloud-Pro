import * as THREE from 'three'
import { mergeGeometries } from 'three/addons/utils/BufferGeometryUtils.js'

// One small patch of arching blades, instanced only at the pond margins.
export function plantReeds(parent, mats, placements) {
  if (!placements.length) return
  const positions = [], colors = [], indices = []
  const base = new THREE.Color('#294a27'), tip = new THREE.Color('#b5cb57')
  let seed = 2689
  const random = () => (seed = (Math.imul(seed, 1664525) + 1013904223) >>> 0) / 4294967296
  for (let i = 0; i < 54; i++) {
    const a = random() * Math.PI * 2, x = random() * 1.7 - 0.85, z = random() * 1.4 - 0.7
    const h = 0.52 + random() * 1.08, bend = random() * 0.63
    const dx = Math.cos(a), dz = Math.sin(a)
    const start = positions.length / 3
    for (const [s, t] of [[-1, 0], [1, 0], [-1, 0.6], [1, 0.6], [0, 1]]) {
      const radius = 0.059 * s * (1 - t * 0.65)
      positions.push(x + dx * radius + dz * bend * t * t, h * t, z + dz * radius - dx * bend * t * t)
      const color = base.clone().lerp(tip, t * 0.85)
      colors.push(color.r, color.g, color.b)
    }
    for (const n of [0, 1, 2, 1, 3, 2, 2, 3, 4]) indices.push(start + n)
  }
  const geometry = new THREE.BufferGeometry()
  geometry.setAttribute('position', new THREE.Float32BufferAttribute(positions, 3))
  geometry.setAttribute('color', new THREE.Float32BufferAttribute(colors, 3))
  geometry.setIndex(indices)
  geometry.computeVertexNormals()
  const reeds = new THREE.InstancedMesh(geometry, mats.reeds, placements.length)
  const pose = new THREE.Object3D()
  placements.forEach(([x, y, z, size = 1], index) => {
    pose.position.set(x, y, z)
    pose.scale.set(1.16, 0.7 + random() * 0.61, 1).multiplyScalar(size)
    pose.rotation.y = random() * Math.PI
    pose.updateMatrix()
    reeds.setMatrixAt(index, pose.matrix)
  })
  reeds.name = 'bank reeds'
  reeds.receiveShadow = true
  parent.add(reeds)
}

// Crossed cutouts plus a rounded, top-facing crown keep the silhouette from collapsing
// when the camera turns or switches to plan view. Coordinates use the trunk as origin.
export function treeGeometry() {
  const pieces = []
  for (let i = 0; i < 6; i++) {
    const face = new THREE.PlaneGeometry(1, 1).translate(0, 0.5, 0)
    const normals = face.attributes.normal
    for (let j = 0; j < normals.count; j++) normals.setXYZ(j, j % 2 ? 0.34 : -0.34, 0.88, 0.36)
    face.rotateY(Math.PI * i / 3)
    pieces.push(face)
  }
  const crown = new THREE.PlaneGeometry(0.94, 0.89, 5, 5).rotateX(-Math.PI / 2)
  const { position, uv } = crown.attributes
  for (let i = 0; i < position.count; i++) {
    const r = Math.hypot(position.getX(i), position.getZ(i))
    position.setY(i, 0.95 - r * r * 1.19)
    uv.setY(i, 0.17 + uv.getY(i) * 0.83)
  }
  crown.computeVertexNormals()
  pieces.push(crown)
  const result = mergeGeometries(pieces)
  pieces.forEach(piece => piece.dispose())
  return result
}

export function plantTrees(parent, mats, trees, name = 'trees') {
  if (!trees.length) return
  const crowns = new THREE.InstancedMesh(treeGeometry(), mats.foliage, trees.length)
  const shadows = new THREE.InstancedMesh(new THREE.PlaneGeometry(1, 1).rotateX(-Math.PI / 2), mats.contact, trees.length)
  const pose = new THREE.Object3D(), color = new THREE.Color()
  crowns.name = name
  crowns.castShadow = crowns.receiveShadow = true
  trees.forEach(([x, y, z, width, height, depth, turn = 0], i) => {
    pose.position.set(x, y, z)
    pose.rotation.y = turn
    pose.scale.set(width, height, depth)
    pose.updateMatrix()
    crowns.setMatrixAt(i, pose.matrix)
    const variation = Math.sin(i * 17.34 + x)
    color.set(variation < -0.96 ? '#e29b64' : variation > 0 ? '#d8fcec' : '#ffefce')
    crowns.setColorAt(i, color.multiplyScalar(0.86 + 0.2 * Math.cos(z)))
    pose.position.y += 0.07
    pose.scale.set(width * 1.28, 1, depth * 1.28)
    pose.updateMatrix()
    shadows.setMatrixAt(i, pose.matrix)
  })
  parent.add(crowns, shadows)
}
