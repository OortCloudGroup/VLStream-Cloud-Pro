import * as THREE from 'three'

function clip(polygon, height, above) {
  const result = []
  for (let index = 0; index < polygon.length; index++) {
    const current = polygon[index],
      previous = polygon[(index + polygon.length - 1) % polygon.length]
    const before = above ? previous[1] >= height : previous[1] < height,
      after = above ? current[1] >= height : current[1] < height
    if (before !== after) {
      const ratio = (height - previous[1]) / (current[1] - previous[1])
      result.push(previous.map((value, axis) => value + (current[axis] - value) * ratio))
    }
    if (after) result.push(current)
  }
  return result
}
function geometryForBand(geo, low, high) {
  const { position, normal, uv } = geo.attributes,
    positions = [],
    normals = [],
    uvs = [],
    indices = geo.index
  const vertexAt = (offset) => {
    const index = indices ? indices.getX(offset) : offset
    return [
      position.getX(index),
      position.getY(index),
      position.getZ(index),
      normal.getX(index),
      normal.getY(index),
      normal.getZ(index),
      uv.getX(index),
      uv.getY(index),
    ]
  }
  for (let start = 0; start < (indices?.count ?? position.count); start += 3) {
    let polygon = [vertexAt(start), vertexAt(start + 1), vertexAt(start + 2)]
    if (Number.isFinite(low)) polygon = clip(polygon, low, true)
    if (Number.isFinite(high)) polygon = clip(polygon, high, false)
    for (let fan = 2; fan < polygon.length; fan++)
      for (const vertex of [polygon[0], polygon[fan - 1], polygon[fan]]) {
        positions.push(...vertex.slice(0, 3))
        normals.push(...vertex.slice(3, 6))
        uvs.push(...vertex.slice(6))
      }
  }
  if (!positions.length) return null
  const result = new THREE.BufferGeometry()
  result.setAttribute('position', new THREE.Float32BufferAttribute(positions, 3))
  result.setAttribute('normal', new THREE.Float32BufferAttribute(normals, 3))
  result.setAttribute('uv', new THREE.Float32BufferAttribute(uvs, 2))
  return result
}

export function distributeStrata(source, levels, channel, skip = []) {
  function distribute(node, matrix) {
    node.updateMatrix()
    const transform = matrix.clone().multiply(node.matrix)
    if (node.userData.moving) {
      const bounds = new THREE.Box3().setFromObject(node)
      const y = bounds.getCenter(new THREE.Vector3()).y
      const level = levels.findLast((layer) => layer.bottom <= y) || levels[0]
      const mount = new THREE.Group()
      mount.userData.moving = true
      mount.applyMatrix4(matrix)
      mount.position.y -= level.bottom
      level[channel].add(mount)
      mount.add(node)
      return
    }
    if (node.isGroup) {
      for (const child of [...node.children]) if (!skip.includes(child)) distribute(child, transform)
      return
    }
    if (!node.isMesh) return
    const geometry = node.geometry
    geometry.applyMatrix4(transform)
    geometry.computeBoundingBox()
    const { min, max } = geometry.boundingBox
    for (let index = 0; index < levels.length; index++) {
      const level = levels[index],
        low = index ? level.bottom : -Infinity,
        high = levels[index + 1]?.bottom ?? Infinity
      if (max.y < low || min.y >= high) continue
      const piece = min.y >= low && max.y < high ? geometry.clone() : geometryForBand(geometry, low, high)
      if (!piece) continue
      piece.translate(0, -level.bottom, 0)
      level[channel].add(new THREE.Mesh(piece, node.material))
    }
    geometry.dispose()
  }
  source.updateWorldMatrix(true, true)
  for (const child of [...source.children]) if (!skip.includes(child)) distribute(child, new THREE.Matrix4())
}
