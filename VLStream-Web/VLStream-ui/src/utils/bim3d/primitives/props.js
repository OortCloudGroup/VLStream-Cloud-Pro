import * as THREE from 'three'
import { Kit, group, batch, each } from './core.js'
import { treeGeometry } from '../vegetation.js'

export function vehicle(kit, kind = 'cars', bodyColor = 'ivory') {
  const long = kind === 'buses' ? 9 : kind === 'parkedTrucks' || kind === 'fireTrucks' ? 8 : 4.5,
    wide = kind === 'cars' ? 2 : 2.5,
    paint =
      kind === 'fireTrucks' ? 'fire' : kind === 'buses' ? 'cobalt' : kind === 'parkedTrucks' ? 'steam' : bodyColor
  kit.box(0, 0.66, 0, long, 0.65, wide, paint)
  if (kind === 'cars') {
    kit.box(-0.15, 1.575, 0, 1.89, 0.11, 1.64, paint)
    for (const side of [-1, 1]) {
      const frame = (u, v) => [-0.15 + (u - 0.5) * (3.24 - v * 1.39), 0.982 + v * 0.561, side * (0.94 - v * 0.131)]
      kit.surface(2, 1, frame, 'windscreen')
      kit.surface(2, 1, (u, v) => [-0.15 + side * (1.62 - v * 0.695), 0.982 + v * 0.561,
        (2 * u - 1) * (0.94 - v * 0.131)], 'windscreen')
      for (const edge of [0, 0.5, 1]) kit.rod(frame(edge, 0), frame(edge, 1), 0.047, edge === 0.5 ? 'ink' : paint, true)
      kit.box(1.05, 1.11, side, 0.21, 0.13, 0.24, paint)
      kit.box(2.23 * side, 0.58, 0, 0.081, 0.21, 1.4, 'dark')
      kit.box(2.28 * side, 0.63, 0, 0.038, 0.16, 0.52, 'cobalt')
    }
  } else {
    kit.box(long * 0.05, 1.28, 0, long * 0.67, 0.75, wide * 0.88, 'dark')
    kit.box(long * 0.04, 1.69, 0, long * 0.64, 0.17, wide * 0.89, paint)
  }
  if (['fireTrucks', 'parkedTrucks'].includes(kind)) {
    kit.box(2.72, 1.39, 0, 2.37, 1.83, 2.41, paint)
    kit.box(2.83, 1.94, 0, 2.27, 0.81, 2.455, 'windscreen')
    kit.box(2.74, 2.44, 0, 2.44, 0.19, 2.53, paint)
    kit.box(3.91, 1.22, 0, 0.22, 0.53, 1.56, 'rackGrille')
  }
  if (kind === 'parkedTrucks') kit.box(-long * 0.15, 1.85, 0, long * 0.68, 2.1, wide, 'corrugated')
  if (kind === 'buses') each(8, (_, frac) => kit.box(frac * long * 0.84, 1.39, 0, 0.1, 0.8, wide * 0.97, 'metal'))
  if (kind === 'fireTrucks') {
    kit.box(-1.26, 1.56, 0, 5.26, 1.81, 2.44, 'fire')
    for (const s of [-1, 1]) {
      kit.truss([-3.81, 2.65, s * 0.47], [3.06, 2.65, s * 0.47], 0.32, 9, 'metal', 0.066)
      kit.box(3.51, 2.62, s * 0.71, 0.49, 0.31, 0.77, 'beaconRed')
      each(3, (_, f) => kit.box(-1.26 + f * 5.08, 1.54, s * 1.22, 1.4, 1.25, 0.055, 'steel'))
      kit.box(-1.28, 1, s * 1.26, 5.13, 0.19, 0.08, 'gas')
    }
    each(10, (_, f) => kit.box(-0.39 + f * 6.74, 2.84, 0, 0.103, 0.11, 0.95, 'ivory'))
  }
  if (kind === 'ambulances') {
    kit.box(-0.45, 1.65, 0, long * 0.6, 1.55, wide, 'chalk')
    for (const sign of [-1, 1]) {
      kit.box(-0.45, 1.7, sign * wide * 0.51, 0.78, 0.23, 0.09, 'fire')
      kit.box(-0.45, 1.7, sign * wide * 0.51, 0.23, 0.78, 0.09, 'fire')
    }
    kit.box(1.1, 2.2, 0, 0.32, 0.3, wide * 0.72, 'beaconCyan')
  }
  for (const axle of [-1, 1])
    for (const side of [-1, 1]) {
      const wheel = kit.cyl(axle * long * 0.31, 0.48, side * wide * 0.48, 0.44, 0.44, 0.26, 'ink', 10)
      wheel.rotation.x = Math.PI / 2
      kit.cyl(axle * long * 0.31, 0.48, side * (wide * 0.48 + 0.133), 0.24, 0.24, 0.027, 'rim', 10).rotation.x = Math.PI / 2
      kit.box(axle*long * 0.5, 1.02, side * wide * 0.32, 0.12, 0.18, 0.34, axle>0?'lamp':'fire')
    }
}
export function tree(kit, variant) {
  if (variant==='shingle') {
    for(let stone=0;stone<11;stone++) {
      const angle=stone*2.4, radius=0.4+stone%3*0.3
      const pebble=kit.mesh(new THREE.IcosahedronGeometry(1,0),'rock',Math.cos(angle)*stone*0.31,0.18,Math.sin(angle)*stone*0.31)
      pebble.scale.set(radius,radius*0.49,radius*0.78)
    }
    return
  }
  kit.mesh(treeGeometry(), 'foliage').scale.set(8.4, 9.5, 8.4)
  kit.mesh(new THREE.PlaneGeometry(11, 11).rotateX(-Math.PI / 2), 'contact', 0, 0.08, 0)
  if(variant==='uplight') kit.mesh(new THREE.PlaneGeometry(7,7).rotateX(-Math.PI/2),'streetPool',0,0.16,0)
}
export function aircraft(kit) {
  const sections = [[-6.4, 1.85, 0.08], [-5.7, 1.75, 0.38], [-3.4, 1.61, 0.8],
    [3.94, 1.61, 0.8], [5.17, 1.59, 0.71], [5.97, 1.49, 0.43], [6.31, 1.42, 0.08]]
  kit.surface(16, sections.length - 1, (u, v) => {
    const [x, y, r] = sections[Math.round(v * (sections.length - 1))]
    return [x, y + r * Math.cos(u * Math.PI * 2), r * Math.sin(u * Math.PI * 2)]
  }, 'ivory')
  for (const side of [-1, 1]) {
    kit.surface(
      1,
      1,
      (span, chord) => [1.4 - 2.9 * span - chord * (3 - 2.32 * span), 1.41 + span * 0.52, side * (0.5 + span * 5.8)],
      'chalk',
    )
    kit.oval(0, 1.1, side * 2.5, 1.3, 0.43, 0.43, 'cobalt')
    kit.cyl(1.02, 1.1, side * 2.5, 0.305, 0.324, 0.27, 'metal').rotation.z = Math.PI / 2
    kit.cyl(1.18, 1.1, side * 2.5, 0.256, 0.256, 0.1, 'ink').rotation.z = Math.PI / 2
    kit.surface(1, 1, (u, v) => [-4.12 - u * 1.21 - v * (1.72 - u), 1.87 + u * 0.28, side * (0.24 + u * 2.19)], 'ivory')
    kit.rod([-1.85, 1.91, side * 6.27], [-1.98, 2.55, side * 6.39], 0.12, 'cobalt', true)
    each(17, (_, f) => kit.box(0.35 + f * 7.31, 1.78, side * 0.778, 0.18, 0.16, 0.049, 'ink'))
    kit.box(0.24, 1.52, side * 0.789, 7.13, 0.12, 0.033, 'cobalt')
    for (const axle of [-0.81, 4.62]) {
      const z = side * (axle < 0 ? 1.03 : 0.19)
      kit.cyl(axle, 0.74, z, 0.053, 0.069, 1.04, 'steel')
      kit.cyl(axle, 0.21, z, 0.21, 0.21, 0.22, 'ink').rotation.x = Math.PI / 2
    }
  }
  kit.surface(
    1,
    1,
    (height, chord) => [-3.9 - height * 1.7 - chord * (2 - height), 1.8 + height * 2.7, 0],
    'cobalt',
  )
  kit.oval(5.32, 1.92, 0, 0.48, 0.18, 0.67, 'dark')
}
const shapes = {
  trees: tree,
  aircraft,
  streetLights(kit,variant) {
    if (variant==='yard-flood') {
      kit.cyl(0,9,0,0.27,0.49,18,'steel')
      kit.box(0,18,0,4.2,0.5,1.1,'steel')
      for (const side of [-1,1]) kit.box(side*1.3,17.75,0.25,1.5,0.63,1,'lamp')
      kit.mesh(new THREE.PlaneGeometry(18,13).rotateX(-Math.PI/2),'streetPool',0,0.37,0)
      return
    }
    const pool = new THREE.PlaneGeometry(9, 7).rotateX(-Math.PI / 2)
    kit.mesh(pool, 'streetPool', 1.9, 0.37, 0)
    kit.cyl(0, 3.6, 0, 0.16, 0.29, 7.2, 'steel')
    kit.rod([0, 6.9, 0], [1.8, 7.6, 0], 0.15, 'metal')
    kit.oval(1.9, 7.55, 0, 0.83, 0.18, 0.38, 'lamp')
  },
  fence(kit) {
    for (const sign of [-1, 1]) kit.box(sign * 3, 1.4, 0, 0.24, 2.8, 0.24, 'steel')
    for (const height of [0.6, 2.35]) kit.box(0, height, 0, 6, 0.16, 0.15, 'metal')
    each(12, (_, frac) => kit.box(frac * 6, 1.45, 0, 0.1, 2.1, 0.1, 'steel'))
  },
  containers(kit,variant) {
    if (variant==='yard-crane') {
      for(const rail of [-8,8]) {
        kit.truss([-15,12,rail],[15,12,rail],1.7,10,'gas',0.29)
        for(const end of [-15,15]) {
          kit.box(end,1,rail,3,1.9,1.4,'ink')
          kit.rod([end,1.8,rail],[end*0.96,12,rail],0.72,'quayOrange',true)
          kit.rod([end,12,rail],[end,12,0],0.5,'gas')
        }
      }
      kit.box(0,12.5,0,3,0.8,17,'steel');kit.box(0,9.7,0,7,0.4,2.6,'gas')
      return
    }
    if(variant==='yard') {
      const finishes=['cobalt','quayOrange','industrialWater','gas','fire']
      for(let row=0;row<3;row++) for(let tier=0;tier<2+(row===1);tier++)
        kit.box(0,1.35+tier*2.72,(row-1)*3.5,9,2.65,3.25,finishes[(row*2+tier)%finishes.length])
      return
    }
    kit.box(0, 1.35, 0, 9, 2.7, 3.3, 'rust')
    each(17, (_, frac) => kit.box(frac * 9, 1.37, 0, 0.11, 2.5, 3.42, 'steam'))
    for (const side of [-1, 1]) kit.box(4.53, 1.36, side * 0.88, 0.12, 2.45, 0.13, 'metal')
  },
  boats(kit, variant) {
    if (variant === 'container-ship') {
      const breadth = (along) => 8 * Math.min(1, (1 - along) * 7, 0.6 + along * 5)
      for (const side of [-1, 1]) {
        kit.surface(24, 2, (along, up) => [(along - 0.5) * 79, -0.5 + up * 4.8, side * breadth(along) * (0.78 + up * 0.22)], 'ink')
      }
      kit.surface(24, 1, (along, across) => [(along - 0.5) * 79, 4.3, (2 * across - 1) * breadth(along)], 'rust')
      kit.box(-39.5, 1.9, 0, 0.2, 4.8, 8.5, 'ink')
      kit.box(-29, 7.2, 0, 8, 6, 12, 'ivory')
      kit.box(-29, 10.5, 0, 9, 1.3, 13, 'glassRoof')
      kit.box(-30, 12.6, 0, 2, 3.2, 2, 'fire')
      for(const sign of [-1,1]) kit.surface(32,1,(u,v)=>[(u-0.5)*80,0.16,sign*(breadth(u)+0.7+v*(0.5+Math.sin(u*18)**2))],'whitewater')
      const finishes = ['fire', 'cobalt', 'olive', 'rust', 'steam']
      for (let bay = 0; bay < 6; bay++)
        for (let row = 0; row < 3; row++)
          for (let tier = 0; tier < 2 + (bay + row) % 2; tier++)
            kit.box(-19 + bay * 8.8, 5.65 + tier * 2.75, (row - 1) * 4.5, 8.3, 2.6, 4.1, finishes[(bay + row * 2 + tier) % finishes.length])
      return
    }
    kit.surface(
      12,
      4,
      (u, v) => [(u - 0.5) * 11, 0.3 + Math.abs(v - 0.5) * 1.6, Math.sin(Math.PI * u) ** 0.6 * (v - 0.5) * 3.8],
      'boardwalk',
    )
    kit.oval(0, 1.02, 0, 5.4, 0.25, 1.68, 'wood')
    kit.box(-1.4, 1.9, 0, 3.2, 1.6, 2, 'ivory')
    kit.box(-1.4, 2.1, 0, 3.27, 0.57, 2.1, 'dark')
    kit.box(-1.4, 2.8, 0, 3.7, 0.24, 2.4, 'cobalt')
  },
  drones(kit) {
    kit.oval(0, 1.4, 0, 0.85, 0.35, 0.52, 'dark')
    for (const dx of [-1, 1])
      for (const dz of [-1, 1]) {
        kit.rod([0, 1.4, 0], [dx, 1.7, dz], 0.11, 'metal')
        kit.oval(dx, 1.75, dz, 0.73, 0.05, 0.16, 'steel')
      }
  },
  tables(kit) {
    kit.box(0, 1, 0, 2.8, 0.2, 1.5, 'timber')
    kit.cyl(0, 1.77, 0, 0.071, 0.094, 3.55, 'metal')
    kit.cyl(0, 3.2, 0, 0.28, 3.63, 0.95, 'ivory', 10)
    kit.cyl(0, 2.66, 0, 3.63, 3.63, 0.19, 'ivory', 10)
    kit.cyl(0, 3.72, 0, 0.085, 0.41, 0.19, 'metal', 10)
    for (const side of [-1, 1]) {
      kit.box(side * 1.1, 0.5, 0, 0.17, 0.95, 1.1, 'steel')
      kit.box(0, 0.56, side * 1.3, 2.3, 0.18, 0.52, 'timber')
      kit.box(0, 0.28, side * 1.3, 1.93, 0.47, 0.34, 'plinth')
    }
  },
}
for (const name of ['cars', 'parkedTrucks', 'buses', 'ambulances', 'fireTrucks'])
  shapes[name] = (kit,variant) => {
    if(variant!=='tanker') return vehicle(kit,name)
    kit.box(0,0.85,0,10,0.65,2.65,'dark'); kit.box(3.8,1.85,0,2.2,2.2,2.55,'orange')
    kit.box(4.94,2.27,0,0.1,0.7,2.24,'dark')
    kit.rod([-4.5,2.4,0],[2.2,2.4,0],1.29,'metal')
    for(const axle of [-3.7,-2.3,3.7]) for(const side of [-1,1]) kit.rod([axle,0.67,side*1.1],[axle,0.67,side*1.4],0.65,'ink')
    kit.box(-1,2.3,1.3,2.1,0.6,0.08,'hazard')
  }
export const propTypes = Object.freeze(Object.keys(shapes))
export function buildProps(spec, ctx) {
  const draw = shapes[spec.type]
  if (!draw) throw new RangeError(`Unknown BIM prop: ${spec.type}`)
  const access = ctx.workSite?.access
  const clear = access && ['trees', 'cars', 'lamps'].includes(spec.type)
  const root = group(null, spec.type),
    prototype = group(null, 'prototype'),
    items = (spec.items || []).filter(p => !clear || Math.hypot(p.x - access.x, p.z - access.z) > access.radius + 3)
  if (!items.length) return root
  // Catalog fences are sampled at bay centres. Stretch only straight, regular
  // runs. Preserve explicit transforms and gaps in a hand-authored layout.
  let fenceRun
  if (spec.type === 'fence' && items.length > 1 && items.every(p => !p.rot && p.scale == null)) {
    const dx = items[1].x - items[0].x, dz = items[1].z - items[0].z
    const span = Math.hypot(dx, dz)
    if (span >= 6 && span <= 16 && items.every((p, i) =>
      Math.abs(p.x - items[0].x - i * dx) < 0.02 && Math.abs(p.z - items[0].z - i * dz) < 0.02))
      fenceRun = { angle: -Math.atan2(dz, dx), scale: span / 6 }
  }
  draw(new Kit(ctx, prototype), spec.variant)
  batch(prototype, ctx, false)
  const transform = new THREE.Object3D()
  for (const part of prototype.children) {
    const instances = new THREE.InstancedMesh(part.geometry, part.material, items.length)
    instances.castShadow = instances.receiveShadow = !['streetPool', 'contact'].includes(part.material.name)
    items.forEach((item, index) => {
      const terrainY=spec.type==='trees' ? ctx.siteElevation?.(item.x,item.z) ?? 0 : 0
      transform.position.set(item.x, item.y ?? item.baseY ?? terrainY, item.z)
      transform.rotation.y = (item.rot || 0)+(spec.type==='trees'?index*2.39996:0)
      transform.scale.setScalar(item.scale ?? (spec.type==='trees'?0.87+0.22*(0.5+0.5*Math.sin(index*4.32)):1))
      if (fenceRun) {
        transform.rotation.y = fenceRun.angle
        transform.scale.x = fenceRun.scale
      }
      transform.updateMatrix()
      instances.setMatrixAt(index, transform.matrix)
      if (spec.type === 'cars' && part.material.name === 'ivory') {
        instances.setColorAt(index, new THREE.Color(['#ffffff', '#91a1b7', '#396687', '#813e32', '#e5e6ed'][index % 5]))
      }
      if (spec.type === 'tables' && part.material.name === 'ivory')
        instances.setColorAt(index, new THREE.Color(['#ece4d5', '#af5642', '#f4ebd2', '#4a8891'][index % 4]))
    })
    instances.instanceMatrix.needsUpdate = true
    instances.computeBoundingSphere()
    root.add(instances)
  }
  return root
}
export const props = Object.fromEntries(
  propTypes.map((type) => [type, (params, ctx) => buildProps({ ...params, type }, ctx)]),
)
