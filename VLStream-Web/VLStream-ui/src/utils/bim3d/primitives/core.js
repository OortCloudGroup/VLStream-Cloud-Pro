import * as THREE from 'three'
import { mergeGeometries } from 'three/addons/utils/BufferGeometryUtils.js'
import { distributeStrata } from './strata.js'
import { createRealisticWater } from '../waterSystem.js'
import { createParticleEmitter } from '../particleSystem.js'

export const TAU = Math.PI * 2
export const each = (count, fn) => {
  for (let index = 0; index < count; index++) fn(index, (index + 0.5) / count - 0.5)
}
export const grid = (rows, cols, width, depth, fn) =>
  each(rows, (row, rz) => each(cols, (col, cx) => fn(cx * width, rz * depth, row, col)))
export function group(parent, name, x = 0, y = 0, z = 0) {
  const part = new THREE.Group()
  part.name = name
  part.position.set(x, y, z)
  parent?.add(part)
  return part
}
export function animate(ctx, name, fn) {
  fn.kind = name
  ctx.addAnimator?.(fn)
}
export class Kit {
  constructor(ctx, parent) {
    this.ctx = ctx
    this.parent = parent
    this.mats = ctx.mats
    this.library = ctx.mats.library || ctx.library
    this.detail = ctx.quality === 'low' ? 10 : 16
  }
  at(parent) {
    return new Kit(this.ctx, parent)
  }
  part(name, x = 0, y = 0, z = 0) {
    return this.at(group(this.parent, name, x, y, z))
  }
  moving(name, x = 0, y = 0, z = 0) {
    const part = this.part(name, x, y, z)
    part.parent.userData.moving = true
    return part
  }
  mesh(geo, finish, x = 0, y = 0, z = 0) {
    const mat = typeof finish === 'string' ? this.mats[finish] || this.library.tintMaterial(finish) : finish
    const mesh = new THREE.Mesh(geo, mat)
    mesh.position.set(x, y, z)
    mesh.castShadow = mesh.receiveShadow = !['streetPool', 'contact'].includes(mat.name)
    this.parent.add(mesh)
    return mesh
  }
  box(x, y, z, w, h, d, mat) {
    const geometry = new THREE.BoxGeometry(w, h, d),
      tile = {
        brick: 9,
        corrugated: 8,
        factoryRoof: 11,
        steel: 14,
        tile: 9,
        carpet: 6,
        timber: 5,
        dockBoards: 4,
        granite: 2.1,
        yard: 25.2,
        stainless: 0.45,
        paving: 6, antiStaticFloor: 1.8, roof_tile: 4, concrete: 8, plinth: 8, metal: 6, grass: 9, earth: 6, soil: 6,
        asphalt: 12,
        water: 18,
        crabPondBottom: 9,
        hazard: 3,
      }[mat]
    if (tile) {
      const uv = geometry.attributes.uv
      for (let index = 0; index < uv.count; index++) {
        const face = Math.floor(index / 4),
          width = face < 2 ? d : w,
          height = face === 2 || face === 3 ? d : h
        uv.setXY(
          index,
          uv.getX(index) * Math.max(0.4, width / tile),
          uv.getY(index) * Math.max(0.4, height / tile),
        )
      }
    }
    return this.mesh(geometry, mat, x, y, z)
  }
  cyl(x, y, z, top, bottom, height, mat, sides = this.detail) {
    return this.mesh(new THREE.CylinderGeometry(top, bottom, height, sides), mat, x, y, z)
  }
  oval(x, y, z, rx, ry, rz, mat) {
    const mesh = this.mesh(new THREE.SphereGeometry(1, this.detail, 10), mat, x, y, z)
    mesh.scale.set(rx, ry, rz)
    return mesh
  }
  ring(x, y, z, rx, rz, thick, mat) {
    const geo = new THREE.TorusGeometry(1, thick / rx, 6, 48)
    geo.rotateX(Math.PI / 2)
    geo.scale(rx, rx, rz)
    return this.mesh(geo, mat, x, y, z)
  }
  rod(start, end, radius, mat, flat = false) {
    const first = new THREE.Vector3(...start),
      last = new THREE.Vector3(...end),
      delta = last.clone().sub(first),
      len = delta.length()
    const mesh = flat
      ? this.box(0, 0, 0, radius * 2, len, radius * 2, mat)
      : this.cyl(0, 0, 0, radius, radius, len, mat, 8)
    mesh.position.copy(first).lerp(last, 0.5)
    if (len) mesh.quaternion.setFromUnitVectors(new THREE.Vector3(0, 1, 0), delta.normalize())
    return mesh
  }
  truss(start, end, height, panels = 6, mat = 'steel', radius = 0.19) {
    const point = (frac, dy) => start.map((val, index) => val + (end[index] - val) * frac + (index === 1 ? dy : 0))
    this.rod(start, end, radius, mat)
    this.rod(point(0, height), point(1, height), radius, mat)
    each(panels, (index) => {
      this.rod(point(index / panels, 0), point(index / panels, height), radius * 0.72, mat)
      this.rod(
        point(index / panels, index % 2 ? height : 0),
        point((index + 1) / panels, index % 2 ? 0 : height),
        radius * 0.75,
        mat,
      )
    })
  }
  surface(cols, rows, point, mat) {
    const pos = [],
      uv = [],
      indices = []
    for (let row = 0; row <= rows; row++)
      for (let col = 0; col <= cols; col++) {
        pos.push(...point(col / cols, row / rows))
        uv.push(col / cols, row / rows)
        if (row && col) {
          const end = row * (cols + 1) + col
          indices.push(end - cols - 2, end - 1, end, end - cols - 2, end, end - cols - 1)
        }
      }
    const geo = new THREE.BufferGeometry()
    geo.setIndex(indices)
    geo.setAttribute('position', new THREE.Float32BufferAttribute(pos, 3))
    geo.setAttribute('uv', new THREE.Float32BufferAttribute(uv, 2))
    geo.computeVertexNormals()
    return this.mesh(geo, mat)
  }
  gable(x, y, z, w, d, rise, mat = 'factoryRoof') {
    this.surface(1, 2, (u, v) => [x + (u - 0.5) * w, y + (1 - Math.abs(2 * v - 1)) * rise, z + (v - 0.5) * d], mat)
    for (const side of [-1, 1])
      this.surface(
        1,
        2,
        (u, v) => [x + (side * w) / 2, y + u * (1 - Math.abs(2 * v - 1)) * rise, z + (v - 0.5) * d],
        mat,
      )
    this.rod([x - w / 2, y + rise, z], [x + w / 2, y + rise, z], Math.min(0.26, rise * 0.08), 'metal')
  }
  facade(width, height, tint) {
    const mat = this.library.facadeMaterial(width, tint, height)
    this.ctx.registerFacade?.(mat)
    return mat
  }
  fan(x, y, z, radius, axis = 'z', kind = 'barn-fan') {
    const mount = this.part('fan housing', x, y, z)
    if (axis === 'y') mount.parent.rotation.x = -Math.PI / 2
    if (axis === 'x') mount.parent.rotation.y = Math.PI / 2
    const rim = mount.ring(0, 0, 0, radius, radius, radius * 0.12, 'metal')
    rim.rotation.x = Math.PI / 2
    mount.oval(0, 0, -radius * 0.1, radius, radius, radius * 0.12, 'dark')
    const rotor = mount.moving('impeller')
    each(5, (index) => {
      const spin = rotor.part('blade')
      spin.parent.rotation.z = (index * TAU) / 5
      const blade = spin.oval(
        radius * 0.15,
        radius * 0.48,
        0,
        radius * 0.19,
        radius * 0.43,
        radius * 0.085,
        'metal',
      )
      blade.rotation.z = -0.32
    })
    rotor.oval(0, 0, radius * 0.08, radius * 0.19, radius * 0.19, radius * 0.13, 'chalk')
    animate(this.ctx, kind, (dt, time) => {
      rotor.parent.rotation.z = time * 3.4
    })
    return rotor
  }
  water(x, y, z, w, d, round = false, shallow) {
    const water = createRealisticWater({ x, y, z, w, d, round, shallow, themeId: this.ctx.themeId, ctx: this.ctx })
    this.parent.add(water)
    return water
  }
  emitter(kind, settings) {
    if (!this.ctx.explicitParticles) this.parent.add(createParticleEmitter(kind, settings, this.ctx))
  }
  beacon(x, y, z, size = 0.65) {
    const lamp = this.oval(x, y, z, size, size, size, 'beaconRed')
    const pivot = this.moving('obstruction lamp')
    pivot.parent.add(lamp)
    animate(this.ctx, 'beacon', (_, time) => {
      pivot.parent.visible = time % 2.2 < 1.6
    })
  }
}

function flattenStatic(parent) {
  for (const child of [...parent.children])
    if (child.isGroup) {
      flattenStatic(child)
      if (
        child.userData.moving ||
        child.userData.floorChannel ||
        !child.visible ||
        child.children.some((node) => node.isGroup)
      )
        continue
      child.updateMatrix()
      for (const mesh of [...child.children]) {
        mesh.applyMatrix4(child.matrix)
        parent.add(mesh)
      }
      parent.remove(child)
    }
}
export function batch(parent, ctx, edges = true, flatten = true) {
  if (flatten) flattenStatic(parent)
  for (const child of [...parent.children]) if (child.isGroup) batch(child, ctx, edges, false)
  const byMaterial = new Map()
  for (const child of [...parent.children])
    if (child.isMesh && !child.isInstancedMesh && !child.isWater && !child.userData.keep && !child.userData.moving) {
      const list = byMaterial.get(child.material) || []
      list.push(child)
      byMaterial.set(child.material, list)
    }
  for (const [mat, meshes] of byMaterial) {
    const pieces = meshes.map((mesh) => {
      mesh.updateMatrix()
      const geo = mesh.geometry.index ? mesh.geometry.toNonIndexed() : mesh.geometry.clone()
      geo.applyMatrix4(mesh.matrix)
      mesh.geometry.dispose()
      parent.remove(mesh)
      return geo
    })
    const geo = pieces.length === 1 ? pieces[0] : mergeGeometries(pieces)
    if (pieces.length > 1) pieces.forEach((piece) => piece.dispose())
    const mesh = new THREE.Mesh(geo, mat)
    mesh.name = mat.name
    mesh.castShadow = mesh.receiveShadow = !['streetPool', 'contact'].includes(mat.name)
    parent.add(mesh)
    if (edges && !/lamp|beacon|water|glassRoof|leaf|grass|display|foliage|contact|streetPool/.test(mat.name)) {
      const line = (ctx.mats.library || ctx.library).makeBlueprintOutline(
        geo,
        /gas|hazard|steam/.test(mat.name) ? '#facc15' : '#60a5fa',
      )
      mesh.add(line)
      ctx.registerBlueprintEdge?.(line)
    }
  }
}

export function levelSpecs(params) {
  const base = params.baseY || 0,
    end = base + params.h
  const definitions =
    params.levels
      ?.filter((level) => typeof level === 'object' && level.elevation >= base && level.elevation < end)
      .sort((left, right) => left.elevation - right.elevation) || []
  if (!definitions.length) {
    const count = Math.max(1, params.storeys || 1)
    each(count, (index) => definitions.push({ index, elevation: base + (params.h * index) / count }))
  }
  return definitions.map((level, index) => ({
    ...level,
    bottom: index ? level.elevation - base : 0,
    height: (definitions[index + 1]?.elevation ?? end) - (index ? level.elevation : base),
  }))
}
export function definePrimitive(name, draw, { building = false, storeyed = false } = {}) {
  return (params, ctx) => {
    const root = group(null, name)
    root.position.y = params.baseY || 0
    const entityId = params.entityId || params.id || name,
      label = params.label || name
    Object.assign(root.userData, { entityId, label, pickable: params.pickable !== false })
    const kit = new Kit(ctx, root),
      levels = []
    if (building) {
      const specs = levelSpecs(params)
      for (const spec of specs) {
        const floor = kit.part(`level:${spec.index}`, 0, spec.bottom, 0),
          roof = floor.part('roof'),
          interior = floor.part('interior')
        for (const part of [floor, roof, interior]) part.parent.userData.floorChannel = true
        interior.parent.visible = false
        levels.push({ ...spec, group: floor.parent, roofGroup: roof.parent, interior: interior.parent })
        if (storeyed || specs.length === 1)
          draw(
            {
              ...params,
              floorHeight: spec.height,
              floorBase: spec.bottom,
              first: spec === specs[0],
              last: spec === specs.at(-1),
            },
            floor,
            roof,
            interior,
          )
      }
      if (!storeyed && specs.length > 1) {
        const source = new Kit(ctx, group(null, 'continuous structure')),
          roof = source.part('roof'),
          inside = source.part('interior')
        inside.parent.visible = false
        draw(params, source, roof, inside)
        for (const level of levels) {
          level.interior.visible = inside.parent.visible
          level.roofGroup.visible = roof.parent.visible
        }
        distributeStrata(source.parent, levels, 'group', [roof.parent, inside.parent])
        distributeStrata(roof.parent, levels, 'roofGroup')
        distributeStrata(inside.parent, levels, 'interior')
      }
    } else draw(params, kit)
    batch(root, ctx)
    if (building && params.pickable !== false) {
      const geo = new THREE.BoxGeometry(params.w, params.h, params.d),
        proxy = new THREE.Mesh(geo, ctx.mats.concrete)
      proxy.position.y = params.h / 2
      proxy.visible = false
      proxy.name = 'picking proxy'
      proxy.userData.entityId = entityId
      const outline = (ctx.mats.library || ctx.library).makeBlueprintOutline(geo, '#facc15')
      outline.position.copy(proxy.position)
      outline.visible = false
      outline.userData.selection = true
      outline.name = 'selection outline'
      root.add(proxy, outline)
      root.userData.buildingData = { buildingId: entityId, label, levels, proxy, outline }
    }
    return root
  }
}

export function disposeGeometry(root) {
  const seen = new Set()
  root.traverse((node) => {
    node.userData.onDispose?.()
    if (node.isInstancedMesh) node.dispose()
    if (node.geometry && !node.userData.geometryDisposed && !seen.has(node.geometry)) {
      seen.add(node.geometry)
      node.geometry.dispose()
    }
  })
  root.removeFromParent()
}
