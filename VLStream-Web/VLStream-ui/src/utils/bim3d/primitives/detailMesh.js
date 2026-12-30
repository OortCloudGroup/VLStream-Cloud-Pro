import * as THREE from 'three'

// Assemble the small, differently coloured parts of a moving object into a
// single indexed draw. Keep the join between rigid parts at the actual joint.
export class DetailMesh {
  positions = []
  indices = []
  colors = []

  add(g, color) {
    const pos = g.attributes.position, start = this.positions.length / 3
    const c = new THREE.Color(color)
    for (let i = 0; i < pos.count; i++) {
      this.positions.push(pos.getX(i), pos.getY(i), pos.getZ(i))
      this.colors.push(c.r, c.g, c.b)
    }
    for (const index of g.index.array) this.indices.push(start + index)
    g.dispose()
  }

  oval(color, point, size, pitch = 0, yaw = 0, sides = 10) {
    this.add(new THREE.SphereGeometry(1, sides, Math.ceil(sides * 0.65))
      .scale(...size).rotateX(pitch).rotateY(yaw).translate(...point), color)
  }

  span(color, from, to, radius, endRadius = radius, sides = 8) {
    const a = new THREE.Vector3(...from), b = new THREE.Vector3(...to)
    const axis = b.clone().sub(a), mid = a.lerp(b, 0.5)
    const body = new THREE.CylinderGeometry(endRadius, radius, axis.length(), sides)
    const orientation = new THREE.Quaternion().setFromUnitVectors(new THREE.Vector3(0, 1, 0), axis.normalize())
    this.add(body.applyQuaternion(orientation).translate(mid.x, mid.y, mid.z), color)
  }

  hoop(color, center, radius, gauge, pitch = 0) {
    this.add(new THREE.TorusGeometry(radius, gauge, 5, 40)
      .rotateX(Math.PI / 2 + pitch).translate(...center), color)
  }

  box(color, center, size, pitch = 0, yaw = 0) {
    this.add(new THREE.BoxGeometry(...size).rotateX(pitch).rotateY(yaw).translate(...center), color)
  }

  // Cross sections from bottom to top. Offsetting each centre lets the
  // clothing follow the pose without bending a cylinder through the joints.
  profile(color, rings, sides = 20, folds = 0) {
    const c = new THREE.Color(color)
    const start = this.positions.length / 3
    rings.forEach(([y, rx, rz, z = 0, x = 0], row) => {
      for (let i = 0; i < sides; i++) {
        const a = i / sides * Math.PI * 2
        const k = 1 + folds * (Math.sin(7 * a + row * 0.8) + 0.4 * Math.sin(3 * a - row))
        this.positions.push(x + rx * Math.sin(a) * k, y, z + rz * Math.cos(a) * k)
        this.colors.push(c.r, c.g, c.b)
        if (!row) continue
        const u = start + row * sides + i, v = start + row * sides + (i + 1) % sides
        this.indices.push(u - sides, v - sides, u, u, v - sides, v)
      }
    })
  }

  geometry() {
    const g = new THREE.BufferGeometry()
    g.setAttribute('position', new THREE.Float32BufferAttribute(this.positions, 3))
    g.setAttribute('color', new THREE.Float32BufferAttribute(this.colors, 3))
    g.setIndex(this.indices)
    g.computeVertexNormals()
    return g
  }

  mount(kit, name, material = kit.mats.workwear) {
    const mesh = kit.mesh(this.geometry(), material)
    mesh.name = name
    mesh.userData.keep = true
    return mesh
  }
}
