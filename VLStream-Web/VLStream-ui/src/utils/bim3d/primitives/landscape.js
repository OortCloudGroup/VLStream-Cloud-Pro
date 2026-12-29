import * as THREE from 'three'
import { Kit, group, definePrimitive, each, TAU, animate, batch } from './core.js'
import { vehicle } from './props.js'
import { canyonHeight, meadowHeight, landscapeTint } from '../environment.js'

function field(kit, width, depth, y) {
  kit.box(0, y, 0, width, 0.2, depth, 'pitch')
  const line = 0.23
  for (const side of [-1, 1]) {
    kit.box(0, y + 0.13, side * depth * 0.46, width * 0.94, 0.04, line, 'marking')
    kit.box(side * width * 0.47, y + 0.13, 0, line, 0.04, depth * 0.92, 'marking')
    kit.box(side * width * 0.32, y + 0.14, 0, line, 0.04, depth * 0.54, 'marking')
    for (const sign of [-1, 1])
      kit.box(side * width * 0.395, y + 0.14, sign * depth * 0.27, width * 0.15, 0.04, line, 'marking')
    kit.truss(
      [side * width * 0.47, y + 0.2, -depth * 0.09],
      [side * width * 0.47, y + 0.2, depth * 0.09],
      1.4,
      3,
      'chalk',
      0.1,
    )
  }
  kit.box(0, y + 0.13, 0, line, 0.04, depth * 0.92, 'marking')
  kit.ring(0, y + 0.14, 0, depth * 0.14, depth * 0.14, 0.14, 'marking')
}
function ovalTrack(kit, w, d, y, meters = 400) {
  const r = Math.min(d * 0.47, w * 0.24),
    straight = w * 0.49 - r
  const lanes = meters === 400 ? 8 : 6
  const path = (u, v) => {
    const n = u * 4,
      i = Math.min(3, Math.floor(n)),
      t = n - i,
      rad = r * (0.74 + 0.26 * v)
    if (i === 0) return [straight + rad * Math.cos(Math.PI * (t - 0.5)), y, rad * Math.sin(Math.PI * (t - 0.5))]
    if (i === 1) return [straight * (1 - 2 * t), y, rad]
    if (i === 2) return [-straight + rad * Math.cos(Math.PI * (t + 0.5)), y, rad * Math.sin(Math.PI * (t + 0.5))]
    return [straight * (2 * t - 1), y, -rad]
  }
  kit.surface(120, 1, path, 'track')
  for (let lane = 0; lane <= lanes; lane++)
    kit.surface(
      100,
      1,
      (u, v) => {
        const point = path(u, lane / lanes + v * 0.01)
        point[1] += 0.025
        return point
      },
      'marking',
    )
  field(kit, Math.min(w * 0.65, straight * 2 + r * 0.42), r * 1.27, y + 0.03)
}
export const landscape = {
  fountain_plaza: definePrimitive('fountain_plaza', ({ w, d, h, sunken, jetHeight }, kit) => {
    const r = Math.min(w, d) * 0.35
    kit.box(0, 0.15, 0, w, 0.3, d, 'paving')
    kit.cyl(0, h * 0.24, 0, r * 1.18, r * 1.24, h * 0.43, 'concrete', 48)
    kit.water(0, h * 0.49, 0, r * 2.1, r * 2.1, true)
    const rise=jetHeight ?? Math.max(1.6,h*0.8)
    kit.emitter('fountain_jet', { y: h * 0.52, w: r * 2, d: r * 2, h: rise })
    if(jetHeight) {
      kit.cyl(0,h*0.63,0,r*0.43,r*0.48,h*0.34,'plinth',40)
      kit.water(0,h*0.81,0,r*0.82,r*0.82,true)
      kit.emitter('fountain_jet',{y:h*0.82,w:r*0.75,d:r*0.75,h:rise*1.3})
    }
    kit.ring(0, h * 0.5, 0, r * 1.08, r * 1.08, 0.44, 'ivory')
    if (jetHeight) kit.ring(0, h*0.5+0.24, 0, r*1.08, r*1.08, 0.32, 'beaconCyan')
    if (sunken) kit.ring(0, 0.62, 0, r * 1.28, r * 1.28, 0.61, 'plinth')
    each(12, (index) => {
      const angle = (index * TAU) / 12,
        pt = (t) => [
          r * (0.8 - 0.42 * t) * Math.cos(angle),
          h * 0.52 + Math.sin(t * Math.PI) * rise,
          r * (0.8 - 0.42 * t) * Math.sin(angle),
        ]
      each(7, (step) => kit.rod(pt(step / 7), pt((step + 1) / 7), jetHeight ? 0.21 : 0.13, jetHeight ? 'whitewater' : 'glassRoof'))
    })
    kit.cyl(0, h * 0.98, 0, 0.12, 0.45, h, 'glassRoof')
    kit.ring(0, h * 0.52, 0, r * 0.32, r * 0.32, 0.16, 'beaconCyan')
  }),
  athletic_track: definePrimitive('athletic_track', ({ w, d, h, trackMeters }, kit) => {
    kit.box(0, h * 0.15, 0, w, h * 0.3, d, 'grass')
    ovalTrack(kit, w, d, h * 0.36, trackMeters)
  }),
  stadium_bowl: definePrimitive('stadium_bowl', ({ w, d, h }, kit) => {
    const ellipse = (angle, rad, y) => [Math.cos(angle) * w * 0.49 * rad, y, Math.sin(angle) * d * 0.49 * rad]
    for (let tier = 0; tier < 9; tier++) {
      const rad = 0.6 + tier * 0.041,
        y = h * (0.1 + tier * 0.086)
      kit.surface(64, 1, (u, v) => ellipse(u * TAU, rad + v * 0.042, y), tier % 3 ? 'cobalt' : 'ivory')
      kit.surface(64, 1, (u, v) => ellipse(u * TAU, rad, y - v * h * 0.087), 'concrete')
    }
    kit.surface(64, 1, (u, v) => ellipse(u * TAU, 0.966 - v * 0.08, h * (0.79 - v * 0.75)), 'metal')
    for (const side of [0, Math.PI]) {
      const membrane = (u,v,drop=0) => ellipse(side+(0.12+0.76*u)*Math.PI,0.76+0.24*v,
        h*(1.12-0.10*v-0.055*Math.sin(u*11*Math.PI)**2+0.065*Math.sin(v*Math.PI))-drop)
      kit.surface(
        72,
        5,
        membrane,
        'chalk',
      )
      each(12, (index) => {
        const u=index/11, depth=h*0.026
        for (const v of [0,0.5]) kit.truss(membrane(u,v,depth+0.36),membrane(u,v+0.5,depth+0.36),depth,3,'steel',0.18)
      })
      each(72,index=>kit.rod(membrane(index/72,1,0.24),membrane((index+1)/72,1,0.24),0.23,'ivory'))
    }
    field(kit, w * 0.44, d * 0.43, 0.3)
    for (const x of [-1, 1])
      for (const z of [-1, 1]) {
        const px = x * w * 0.39,
          pz = z * d * 0.39
        kit.rod([px, 0, pz], [px, h * 1.16, pz], 0.65, 'metal')
        kit.box(px, h * 1.16, pz, 5.4, 2, 0.55, 'dark')
        each(5, (_, pos) => kit.oval(px + pos * 5, h * 1.16, pz - z * 0.35, 0.4, 0.57, 0.22, 'lamp'))
      }
  }),
  park_pavilion_bridge: definePrimitive('park_pavilion_bridge', ({ w, d, h }, kit) => {
    const deck = (t) => h * (0.14 + 0.3 * Math.sin(Math.PI * t))
    kit.surface(24, 1, (u, v) => [(u - 0.5) * w, deck(u), (v - 0.5) * d * 0.62], 'wood')
    for (const side of [-1, 1]) {
      kit.surface(
        24,
        1,
        (u, v) => [(u - 0.5) * w, deck(u) - v * (0.7 + h * 0.11 * Math.abs(2 * u - 1)), side * d * 0.31],
        'concrete',
      )
      each(16, (index) => {
        const point = (t, dy) => [(t - 0.5) * w, deck(t) + dy, side * d * 0.31]
        kit.rod(point(index / 16, 1.36), point((index + 1) / 16, 1.36), 0.18, 'wood')
        kit.rod(point(index / 16, 0.1), point(index / 16, 1.45), 0.15, 'rust')
      })
    }
    const r = Math.min(d * 0.48, w * 0.17)
    each(8, (index) => {
      const angle = (TAU * index) / 8
      kit.cyl(r * 0.76 * Math.cos(angle), h * 0.59, r * 0.76 * Math.sin(angle), 0.24, 0.3, h * 0.45, 'rust')
    })
    kit.cyl(0, h * 0.89, 0, r * 0.36, r, h * 0.2, 'factoryRoof', 8)
    kit.cyl(0, h * 0.99, 0, 0, r * 0.49, h * 0.16, 'dark', 8)
  }),
}

const clamp = (value) => Math.min(1, Math.max(0, value))
function distanceToRoad(x, z, road) {
  const dx = road.x2 - road.x1,
    dz = road.z2 - road.z1,
    t = clamp(((x - road.x1) * dx + (z - road.z1) * dz) / (dx * dx + dz * dz || 1))
  return Math.hypot(x - road.x1 - dx * t, z - road.z1 - dz * t) - road.w / 2
}
function ground(recipe, kit) {
  const { terrain, entities = [], roads = [], palette = {} } = recipe,
    seed = ((terrain.elevationSeed >>> 0) % 1021) * 0.013,
    type = terrain.type
  const feet = [...entities, ...(recipe.scenery || [])].filter(item => item.params.variant !== 'sluice').map(({ x, z, rot = 0, params }) => ({
    x,
    z,
    cos: Math.cos(rot),
    sin: Math.sin(rot),
    w: params.w / 2 + (params.benchShoulder || 0),
    d: params.d / 2 + (params.benchShoulder || 0),
    base: (params.baseY || 0) + (params.ridgeLift || 0),
  }))
  const waters = terrain.water || []
  const gradedRoutes = roads.map(road => road.quayside ? {...road,x1:-200,x2:200} : road)
  const geo = new THREE.PlaneGeometry(400, 248, 100, 62)
  geo.rotateX(-Math.PI / 2)
  const vertices = geo.attributes.position,
    colors = [],
    base = new THREE.Color(palette.ground || '#91a283'),
    sand = new THREE.Color('#dbc69d'),
    color = new THREE.Color()
  for (let i = 0; i < vertices.count; i++) {
    const x = vertices.getX(i),
      z = vertices.getZ(i)
    let clear = 1000, pad = 0,
      shore = 1000
    for (const foot of feet) {
      const dx = x - foot.x,
        dz = z - foot.z
      const gap = Math.max(
          Math.abs(dx * foot.cos - dz * foot.sin) - foot.w,
          Math.abs(dx * foot.sin + dz * foot.cos) - foot.d,
        )
      if (gap < clear) { clear = gap; pad = foot.base }
    }
    for (const road of gradedRoutes) {
      const gap = distanceToRoad(x, z, road)
      if (gap >= clear) continue
      clear = gap; pad = 0
      if (road.mountain) {
        const dx=road.x2-road.x1, dz=road.z2-road.z1
        const t=clamp(((x-road.x1)*dx+(z-road.z1)*dz)/(dx*dx+dz*dz || 1))
        pad=THREE.MathUtils.lerp(road.grade,road.endGrade,t)
      }
    }
    for (const body of waters) {
      const dx = Math.abs(x - body.x),
        dz = Math.abs(z - body.z)
      shore = Math.min(
        shore,
        body.kind === 'lake'
          ? ((Math.hypot(dx / (body.w / 2), dz / (body.d / 2)) - 1) * Math.min(body.w, body.d)) / 2
          : Math.max(dx - body.w / 2, dz - body.d / 2),
      )
    }
    const lift = clamp((clear - 7) / 20),
      wave = 0.5 + 0.24 * Math.sin(x * 0.046 + seed) + 0.26 * Math.cos(z * 0.057 - x * 0.019 + seed),
      heights = { flat: 0, hills: 11, valley: 15 * (Math.abs(x) / 200) ** 1.5, coast: 3, river: 4, mountain: 27 }
    const height =
      (heights[type] || 0) * wave * clamp((shore - 4) / 11) - clamp(-shore / 8) * (type === 'river' ? 4 : 2)
    const edge = clamp(Math.min(200 - Math.abs(x), 124 - Math.abs(z)) / 16)
    const kind = kit.ctx.surroundingKind, impounded = terrain.hydrology === 'impounded'
    const interior = THREE.MathUtils.smoothstep(Math.min(200-Math.abs(x),124-Math.abs(z)),0,24)
    let elevation = -0.2 + height * lift * edge
    if (impounded) {
      const natural = canyonHeight(x,z)
      elevation = THREE.MathUtils.lerp(natural,pad + 0.09,(1-THREE.MathUtils.smoothstep(clear,1,15))*interior)
    } else if (kind === 'pastoral' || kind === 'hills') {
      elevation += meadowHeight(x,z,kind)*(1-interior) + 0.2*(1-interior) + pad*(1-lift)*interior
    }
    vertices.setY(i, elevation)
    const uvScale = kind === 'canyon' ? 88 : 360
    geo.attributes.uv.setXY(i, x / uvScale, -z / uvScale)
    color
      .copy(base)
      .lerp(sand, type === 'coast' ? clamp(1 - Math.abs(shore) / 18) : 0)
      .multiplyScalar(0.9 + 0.12 * wave)
    if (kit.ctx.surroundingKind === 'studio') color.setScalar(1 - 0.83 * THREE.MathUtils.smoothstep(Math.hypot(x,z), 198, 360))
    if (impounded || kind === 'pastoral' || kind === 'hills') landscapeTint(color,base,x,z,kind)
    colors.push(color.r, color.g, color.b)
  }
  geo.setAttribute('color', new THREE.Float32BufferAttribute(colors, 3))
  geo.computeVertexNormals()
  const mat = terrain.hydrology === 'impounded' ? kit.mats.cliff : kit.ctx.surroundingKind === 'studio' ? kit.mats.studioFloor
    : recipe.id === 'smart-agri-02' ? kit.mats.riceFields : kit.mats.terrain
  mat.vertexColors = recipe.id !== 'smart-agri-02'
  const terrainMesh = kit.mesh(geo, mat)
  terrainMesh.userData.keep = true
  terrainMesh.userData.siteGround = true
  terrainMesh.castShadow = false
  const {widthSegments, heightSegments}=geo.parameters
  return (x,z)=>{
    const col=THREE.MathUtils.clamp((x/400+0.5)*widthSegments,0,widthSegments)
    const row=THREE.MathUtils.clamp((z/248+0.5)*heightSegments,0,heightSegments)
    const left=Math.min(widthSegments-1,Math.floor(col)), top=Math.min(heightSegments-1,Math.floor(row))
    const dx=col-left,dz=row-top,stride=widthSegments+1,index=top*stride+left
    return dx+dz<=1 ? (1-dx-dz)*vertices.getY(index)+dx*vertices.getY(index+1)+dz*vertices.getY(index+stride)
      : (dx+dz-1)*vertices.getY(index+stride+1)+(1-dx)*vertices.getY(index+stride)+(1-dz)*vertices.getY(index+1)
  }
}
export function buildTerrainAndWater(recipe, ctx) {
  const root = group(null, 'terrain / hydrology / circulation'),
    kit = new Kit(ctx, root)
  const bodies = (recipe.terrain.water || []).map(body => {
    if (ctx.surroundingKind === 'coast' && body.kind === 'sea') {
      const shore = body.z - Math.sign(body.z || 1) * body.d/2, end = Math.sign(body.z || 1)*124
      return { ...body, x: 0, w: 400, z: (end+shore)/2, d: Math.abs(end-shore) }
    }
    if (ctx.surroundingKind === 'canyon' && body.kind === 'river' && !body.reach) return body.w >= body.d ? { ...body, x: 0, w: 400 } : { ...body, z: 0, d: 248 }
    return body
  })
  ctx.siteElevation=ground({ ...recipe, terrain: { ...recipe.terrain, water: bodies } }, kit)
  for (const body of bodies) {
    if (body.carveOnly) continue
    if (body.reach) {
      const end = body.reach === 'reservoir' ? 1300 : -1300, lip = body.reach === 'reservoir' ? body.x-body.w/2 : body.x+body.w/2
      kit.water((lip+end)/2,body.level,0,Math.abs(end-lip),300)
    } else if (ctx.surroundingKind === 'coast' && body.kind === 'sea') {
      const sign = Math.sign(body.z||1), shore = body.z-sign*body.d/2
      kit.water(0,0.035,(shore+sign*1300)/2,2600,Math.abs(sign*1300-shore))
    } else kit.water(body.x, body.level ?? 0.035, body.z, body.w, body.d, body.kind === 'lake')
  }
  const matrices = [],
    pose = new THREE.Object3D()
  const siteRoads = (recipe.roads || []).filter(road => !road.exteriorOnly || ctx.surroundingKind !== 'studio')
  for (const road of siteRoads) {
    const dx = road.x2 - road.x1,
      dz = road.z2 - road.z1,
      length = Math.hypot(dx, dz)
    if (!length) continue
    if (road.mountain) {
      const adjacent = (atStart) => siteRoads.find(other => other.mountain && other!==road && (atStart
        ? other.x2===road.x1 && other.z2===road.z1 : other.x1===road.x2 && other.z1===road.z2))
      const nx=-dz/length,nz=dx/length
      const miter = other => {
        if (!other) return [nx,nz]
        const ox=other.x2-other.x1,oz=other.z2-other.z1,len=Math.hypot(ox,oz)
        const mx=nx-oz/len,mz=nz+ox/len,denom=mx*nx+mz*nz
        return [mx/denom,mz/denom]
      }
      const start=miter(adjacent(true)),end=miter(adjacent(false))
      kit.surface(Math.ceil(length/1.5),4,(u,v)=>{
        const offset=(v-0.5)*road.w, x=road.x1+u*dx+offset*THREE.MathUtils.lerp(start[0],end[0],u)
        const z=road.z1+u*dz+offset*THREE.MathUtils.lerp(start[1],end[1],u)
        return [x,ctx.siteElevation(x,z)+0.15,z]
      },'asphalt')
      continue
    }
    const angle = -Math.atan2(dz, dx),
      street = kit.part('road', (road.x1 + road.x2) / 2, 0.19, (road.z1 + road.z2) / 2)
    street.parent.rotation.y = angle
    street.box(0, 0, 0, length, 0.24, road.w, road.gravel ? 'rock' : 'asphalt')
    if(ctx.surroundingKind==='urban') for(const end of [-1,1]) {
      const x=end<0?road.x1:road.x2, z=end<0?road.z1:road.z2
      const junction=siteRoads.some(other=>other!==road && distanceToRoad(x,z,other)<=0 &&
        Math.abs(dx*(other.z2-other.z1)-dz*(other.x2-other.x1)) > length*Math.hypot(other.x2-other.x1,other.z2-other.z1)*0.45)
      if(junction && length>14) each(7,(_,pos)=>street.box(end*(length/2-5),0.165,pos*road.w*0.85,2.4,0.04,road.w*0.067,'marking'))
    }
    for (const side of [-1, 1]) street.box(0, 0.145, side * road.w * 0.44, length, 0.045, 0.14, 'marking')
    each(Math.max(1, Math.floor(length / 7)), (_, pos) => {
      pose.position.set(street.parent.position.x + dx * pos, 0.345, street.parent.position.z + dz * pos)
      pose.rotation.y = angle
      pose.updateMatrix()
      matrices.push(pose.matrix.clone())
    })
    if (road.traffic)
      for (const side of [-1, 1])
        each(Math.max(1, Math.floor(length / 53)), (index, pos) => {
          const car = street.moving('traffic', pos * length, 0.15, side * road.w * 0.23)
          car.parent.rotation.y = side > 0 ? 0 : Math.PI
          car.parent.scale.setScalar(Math.min(0.86, road.w * 0.094))
          vehicle(car, 'cars', ['ivory', 'metal', 'cobalt', 'ivory', 'ink'][(index * 3 + (side > 0 ? 2 : 0)) % 5])
          animate(ctx, 'traffic', (_, time) => {
            car.parent.position.x =
              side *
              ((((time * 4.6) / length + (index + (side > 0 ? 0.26 : 0.36)) / Math.max(1, Math.floor(length / 53))) % 1) - 0.5) *
              (length - 4)
          })
        })
  }
  if (matrices.length) {
    const markings = new THREE.InstancedMesh(
      new THREE.BoxGeometry(3, 0.045, 0.23),
      ctx.mats.marking,
      matrices.length,
    )
    matrices.forEach((matrix, index) => markings.setMatrixAt(index, matrix))
    markings.instanceMatrix.needsUpdate = true
    root.add(markings)
  }
  batch(root, ctx, false)
  return root
}
