import * as THREE from 'three'
import { RoomEnvironment } from 'three/addons/environments/RoomEnvironment.js'
import { Sky } from 'three/addons/objects/Sky.js'
import { RGBELoader } from 'three/addons/loaders/RGBELoader.js'
import { mergeGeometries } from 'three/addons/utils/BufferGeometryUtils.js'
import { BIM_THEMES } from '../bimTemplateCatalog.mjs'
import { assetBase } from './materials.js'

const clamp = THREE.MathUtils.clamp

export function createWorldAtmosphere({ scene, renderer, themes = BIM_THEMES, quality, onEnvReady }) {
  const daylight = new Sky()
  daylight.scale.setScalar(4500)
  daylight.renderOrder = -20
  const physical = daylight.material.uniforms
  for (const [key, value] of Object.entries({
    turbidity: 4.5,
    rayleigh: 1.55,
    mieCoefficient: 0.004,
    mieDirectionalG: 0.82,
    cloudCoverage: quality === 'low' ? 0 : 0.28,
    cloudDensity: 0.13,
  }))
    physical[key].value = value
  const sunDir = new THREE.Vector3()
  const uniforms = {
    top: { value: new THREE.Color() },
    horizon: { value: new THREE.Color() },
    haze: { value: new THREE.Color() },
    blend: { value: 1 },
  }
  const dome = new THREE.Mesh(
    new THREE.SphereGeometry(1, 48, 24),
    new THREE.ShaderMaterial({
      uniforms,
      side: THREE.BackSide,
      transparent: true,
      depthWrite: false,
      vertexShader: `varying vec3 direction; void main(){direction=position; vec4 clip=projectionMatrix*vec4(mat3(viewMatrix)*position,1.);gl_Position=clip.xyww;}`,
      fragmentShader: `uniform vec3 top,horizon,haze; uniform float blend; varying vec3 direction;
      void main(){ float altitude=normalize(direction).y;
      float clearSky=smoothstep(-0.04,0.09,altitude);
      vec3 color=mix(horizon,top,smoothstep(0.06,0.72,altitude));
      gl_FragColor=vec4(mix(haze,color,clearSky),1.-clearSky*(1.-blend));
      #include <tonemapping_fragment>
      #include <colorspace_fragment>
      }`,
    }),
  )
  dome.frustumCulled = false
  dome.renderOrder = -19
  const coords = []
  for (let index = 0; index < 720; index++) {
    const angle = index * 2.39996,
      elevation = (index + 20) / 741,
      radius = 2600 * Math.sqrt(1 - elevation * elevation)
    coords.push(radius * Math.cos(angle), 2600 * elevation, radius * Math.sin(angle))
  }
  const stars = new THREE.Points(
    new THREE.BufferGeometry().setAttribute('position', new THREE.Float32BufferAttribute(coords, 3)),
    new THREE.PointsMaterial({
      color: '#c6d9f4',
      size: 1.2,
      sizeAttenuation: false,
      fog: false,
      transparent: true,
      depthWrite: false,
    }),
  )
  stars.renderOrder = -18
  scene.add(daylight, dome, stars)
  const fog = (scene.fog = new THREE.FogExp2(themes.night.fogColor, themes.night.fogDensity))
  const targets = new Map(),
    pending = new Set()
  let generator,
    roomTarget,
    disposed = false,
    selected
  if (renderer?.isWebGLRenderer && typeof document !== 'undefined' && renderer.getContext?.()?.createFramebuffer) {
    generator = new THREE.PMREMGenerator(renderer)
    const room = new RoomEnvironment()
    try {
      roomTarget = generator.fromScene(room, 0.04)
    } catch {
      generator.dispose()
      generator = null
    } finally {
      room.dispose()
    }
  }
  function setTheme(id) {
    if (disposed) return
    selected = id
    const cached = targets.get(id)
    scene.environment = (cached || roomTarget)?.texture || null
    if (!generator || cached || id === 'blueprint' || pending.has(id)) return
    pending.add(id)
    new RGBELoader()
      .loadAsync(`${assetBase()}bim-assets/hdri/${id}.hdr`)
      .then((texture) => {
        try {
          if (disposed) return
          const target = generator.fromEquirectangular(texture)
          targets.set(id, target)
          if (selected === id) {
            scene.environment = target.texture
            onEnvReady?.(id)
          }
        } finally {
          texture.dispose()
        }
      })
      .catch(() => {})
      .finally(() => pending.delete(id))
  }
  function paint(palette) {
    const day = palette.daylight ?? Number(selected === 'day')
    uniforms.top.value.set(palette.skyTop)
    uniforms.horizon.value.set(palette.skyHorizon)
    uniforms.haze.value.set(palette.fogColor)
    uniforms.blend.value = 1 - day * 0.55
    daylight.visible = day > 0.001
    stars.material.opacity = palette.stars ?? Number(selected === 'night') * 0.65
    stars.visible = stars.material.opacity > 0.001
    fog.color.set(palette.fogColor)
    fog.density = palette.fogDensity
    sunDir.setFromSphericalCoords(
      1,
      THREE.MathUtils.degToRad(90 - palette.sunElevation),
      THREE.MathUtils.degToRad(48),
    )
    physical.sunPosition.value.copy(sunDir).multiplyScalar(450000)
  }
  setTheme('night')
  paint(themes.night)
  return {
    sunDir,
    setTheme,
    paint,
    dispose() {
      if (disposed) return
      disposed = true
      scene.environment = null
      if (scene.fog === fog) scene.fog = null
      for (const obj of [daylight, dome, stars]) {
        obj.removeFromParent()
        obj.geometry.dispose()
        obj.material.dispose()
      }
      for (const target of targets.values()) target.dispose()
      targets.clear()
      roomTarget?.dispose()
      generator?.dispose()
    },
  }
}

export function surroundingKind(recipe) {
  const override = typeof recipe.context === 'string' ? recipe.context : recipe.context?.type
  if (['studio', 'canyon', 'coast', 'pastoral', 'hills', 'urban'].includes(override)) return override
  const { terrain, industryId } = recipe
  if (recipe.mode === 'cutaway') return 'studio'
  if (industryId === 'smart-water') return terrain.type === 'mountain' || terrain.hydrology === 'impounded' ? 'canyon' : 'pastoral'
  if (['wastewater', 'hazardous-production'].includes(industryId)) return 'hills'
  if (['smart-construction', 'city-management', 'gas-station'].includes(industryId)) return terrain.type === 'hills' ? 'hills' : 'urban'
  if (recipe.id === 'gov-public-10' || (terrain.type === 'mountain' && terrain.water?.length)) return 'canyon'
  if (
    recipe.id === 'transport-hub-07' ||
    terrain.type === 'coast' ||
    terrain.water?.some((body) => body.kind === 'sea')
  )
    return 'coast'
  if (industryId === 'smart-agri') return 'pastoral'
  if (['industrial-mfg', 'data-energy', 'transport-hub'].includes(industryId)) return 'hills'
  return 'urban'
}

function instances(parent, name, geometry, material, placements) {
  if (!placements.length) {
    geometry.dispose()
    return
  }
  const mesh = new THREE.InstancedMesh(geometry, material, placements.length),
    pose = new THREE.Object3D()
  placements.forEach(([x, y, z, width, height, depth, rotation = 0], index) => {
    pose.position.set(x, y, z)
    pose.scale.set(width, height, depth)
    pose.rotation.y = rotation
    pose.updateMatrix()
    mesh.setMatrixAt(index, pose.matrix)
  })
  mesh.name = name
  mesh.receiveShadow = true
  parent.add(mesh)
}

const smooth = THREE.MathUtils.smoothstep
export function meadowHeight(x, z, kind) {
  const roll = 0.52 + 0.27 * Math.sin(x / 115 + z / 83) + 0.21 * Math.cos(z / 78 - x / 154)
  const distance = Math.max(0, Math.abs(x) - 160, Math.abs(z) - 90)
  return -0.2 + roll * (kind === 'pastoral' ? 5 + distance * 0.022 : 14 + distance * 0.058)
}

export function canyonHeight(x, z) {
  const bend = 32 * Math.sin(x / 186) * smooth(Math.abs(x), 50, 260)
  const channel = 33 + 17 * smooth(x, 8, 175) + 7 * Math.sin(x / 93)
  const bank = Math.abs(z - bend) - channel
  const ridge = 0.56 + 0.22 * Math.sin(x / 92 + z / 65) + 0.16 * Math.cos(z / 52 - x / 126) + 0.06 * Math.sin(z / 19 + x / 35)
  const distance = Math.hypot(x,z), foothills = smooth(distance,170,690)
  const shoulder = -4 + 35 * smooth(bank, -3, 34)
  return shoulder*(1-0.86*foothills) + (28 + 65*ridge)*smooth(bank,27,195)*(1-foothills) - 38*smooth(distance,690,1300)
}

const meadowGreen = new THREE.Color('#afc580'), fieldGreen = new THREE.Color('#d4d598')
export function landscapeTint(color, base, x, z, kind) {
  color.copy(base)
  if (kind === 'pastoral' || kind === 'hills') {
    const furrows = Math.sin((x + 20 * Math.sin(z / 56)) / 29) * Math.cos((z + 16 * Math.sin(x / 62)) / 23)
    color.lerp(meadowGreen, 0.64).lerp(fieldGreen, smooth(furrows, -0.7, 0.8) * (kind === 'pastoral' ? 0.57 : 0.32))
  }
  return color.multiplyScalar(0.93 + 0.11 * Math.sin(x / 27) * Math.cos(z / 41))
}

export function buildSurroundingContext(recipe, ctx) {
  const kind = surroundingKind(recipe),
    root = new THREE.Group(),
    mats = ctx.mats
  root.name = `horizon:${kind}`
  let seed = recipe.terrain.elevationSeed >>> 0
  const random = () => (seed = (Math.imul(seed, 1664525) + 1013904223) >>> 0) / 4294967296
  const groundTint = new THREE.Color(recipe.palette?.ground || '#91a283')
  const body =
    recipe.terrain.water?.find((water) => ['sea', 'river'].includes(water.kind)) || recipe.terrain.water?.[0]
  const riverAlongX = !body || body.w >= body.d
  function shoreline(x, z) {
    if (kind === 'coast') {
      const side = Math.sign(body?.z || 1)
      return side * ((body?.z ?? 88) - z) - (body?.d ?? 96) / 2
    }
    const along = riverAlongX ? x : z,
      across = riverAlongX ? z : x
    const bend = clamp((Math.abs(along) - 200) / 360, 0, 1) * 44 * Math.sin(along / 180)
    return (
      Math.abs(across - (riverAlongX ? body?.z || 0 : body?.x || 0) - bend) -
      (riverAlongX ? body?.d || 110 : body?.w || 110) / 2
    )
  }
  const watery = kind === 'coast' || kind === 'canyon'
  const edge = (x, z) => Math.max(Math.abs(x) - 200, Math.abs(z) - 124, 0)
  function height(x, z) {
    const dist = edge(x, z),
      wave = 0.52 + 0.27 * Math.sin(x / 115 + z / 83) + 0.21 * Math.cos(z / 78 - x / 154)
    if (kind === 'urban' || kind === 'studio') return -0.2
    if (recipe.terrain.hydrology === 'impounded') return canyonHeight(x, z)
    if (kind === 'pastoral' || kind === 'hills') return meadowHeight(x, z, kind)
    if (watery) {
      const bank = shoreline(x, z)
      return (
        -0.2 +
        Math.min(1, dist / 70) *
          (bank < 0
            ? -3
            : Math.min(1, bank / 165) * (kind === 'canyon' ? 38 + wave * 125 : wave * Math.min(55, dist / 7)))
      )
    }
    return -0.2 + wave * Math.min(1, dist / 170) * (kind === 'pastoral' ? 7 + dist * 0.022 : 15 + dist * 0.058)
  }
  const positions = [],
    uvs = [],
    colors = [],
    indices = [[], [], []],
    tint = new THREE.Color()
  function strip(minX, maxX, minZ, maxZ) {
    const nx = maxX - minX === 400 ? 100 : Math.ceil((maxX - minX) / 20),
      nz = maxZ - minZ === 248 ? 62 : Math.ceil((maxZ - minZ) / 20),
      start = positions.length / 3
    for (let row = 0; row <= nz; row++)
      for (let col = 0; col <= nx; col++) {
        const x = minX + (col * (maxX - minX)) / nx,
          z = minZ + (row * (maxZ - minZ)) / nz,
          y = height(x, z)
        positions.push(x, y, z)
        const scale = kind === 'canyon' ? 88 : 10
        uvs.push(x / scale, -z / scale)
        landscapeTint(tint, groundTint, x, z, kind)
        if (kind === 'studio') tint.setScalar(1 - 0.83 * THREE.MathUtils.smoothstep(Math.hypot(x, z), 198, 360))
        colors.push(tint.r, tint.g, tint.b)
        if (!row || !col) continue
        const br = start + row * (nx + 1) + col,
          bl = br - 1,
          tr = br - nx - 1,
          tl = tr - 1
        const rock = kind === 'canyon' && (recipe.terrain.hydrology === 'impounded' || y > 19 && shoreline(x, z) < 230)
        indices[rock ? 1 : 0].push(tl, bl, tr, tr, bl, br)
      }
  }
  const reach = 1300
  for (const [left, right] of [
    [-reach, -200],
    [-200, 200],
    [200, reach],
  ])
    for (const [near, far] of [
      [-reach, -124],
      [-124, 124],
      [124, reach],
    ]) {
      if (left !== -200 || near !== -124) strip(left, right, near, far)
    }
  const geo = new THREE.BufferGeometry()
  geo.setAttribute('position', new THREE.Float32BufferAttribute(positions, 3))
  geo.setAttribute('uv', new THREE.Float32BufferAttribute(uvs, 2))
  geo.setAttribute('color', new THREE.Float32BufferAttribute(colors, 3))
  geo.setIndex(indices.flat())
  geo.computeVertexNormals()
  let offset = 0
  indices.forEach((group, index) => {
    if (group.length) geo.addGroup(offset, group.length, index)
    offset += group.length
  })
  const baseMaterial = kind === 'studio' ? mats.studioFloor : mats.terrain
  baseMaterial.vertexColors = true
  if (kind === 'canyon') mats.cliff.vertexColors = true
  const ground = new THREE.Mesh(geo, [
    baseMaterial,
    kind === 'canyon' ? mats.cliff : baseMaterial,
    kind === 'pastoral' ? mats.soil : baseMaterial,
  ])
  ground.receiveShadow = true
  root.add(ground)
  if (kind === 'studio') {
    const stage = new THREE.Mesh(new THREE.RingGeometry(218, 226, 128), mats.dark)
    stage.rotation.x = -Math.PI / 2
    stage.position.y = -0.12
    root.add(stage)
    return root
  }
  if (watery && recipe.terrain.hydrology !== 'impounded' && !(kind === 'coast' && body?.kind === 'sea')) {
    const sheet = new THREE.BufferGeometry(),
      verts = [],
      uv = [],
      tris = []
    function ribbon(min, max, inner) {
      const steps = Math.ceil((max - min) / 24),
        start = verts.length / 3
      for (let index = 0; index <= steps; index++) {
        const along = min + ((max - min) * index) / steps
        let low, high
        if (kind === 'coast') {
          const positive = (body?.z ?? 88) >= 0,
            shore = (body?.z ?? 88) - ((positive ? 1 : -1) * (body?.d ?? 96)) / 2
          low = positive ? (inner ? 124 : shore) : -1300
          high = positive ? 1300 : inner ? -124 : shore
        } else {
          const center =
            (riverAlongX ? body?.z || 0 : body?.x || 0) +
            clamp((Math.abs(along) - 200) / 360, 0, 1) * 44 * Math.sin(along / 180)
          const radius = (riverAlongX ? body?.d || 110 : body?.w || 110) / 2
          low = center - radius
          high = center + radius
        }
        for (const across of [low, high]) {
          const x = kind === 'coast' || riverAlongX ? along : across,
            z = kind === 'coast' || riverAlongX ? across : along
          verts.push(x, 0.035, z)
          uv.push(x / 14, -z / 14)
        }
        const point = start + 2 * index
        if (index) tris.push(point - 2, point - 1, point, point, point - 1, point + 1)
      }
    }
    const limit = kind === 'coast' || riverAlongX ? 200 : 124
    ribbon(-1300, -limit, false)
    if (kind === 'coast') ribbon(-limit, limit, true)
    ribbon(limit, 1300, false)
    sheet.setAttribute('position', new THREE.Float32BufferAttribute(verts, 3))
    sheet.setAttribute('uv', new THREE.Float32BufferAttribute(uv, 2))
    sheet.setIndex(tris)
    sheet.computeVertexNormals()
    const sea = new THREE.Mesh(sheet, mats.water)
    sea.name = 'distant water'
    root.add(sea)
  }
  const roads = [],
    roadPieces = [],
    towers = [],
    vegetation = []
  if (kind === 'urban') {
    for (let avenue = -1050; avenue <= 1050; avenue += 150) {
      for (const side of [-1, 1]) {
        const gapX = Math.abs(avenue) < 124 ? 200 : 0,
          gapZ = Math.abs(avenue) < 200 ? 124 : 0
        roads.push(
          [(side * (1200 + gapX)) / 2, -0.08, avenue, 1200 - gapX, 0.1, 7],
          [avenue, -0.02, (side * (1200 + gapZ)) / 2, 7, 0.1, 1200 - gapZ],
        )
      }
    }
    const lots = []
    for (let col = -6; col <= 6; col++)
      for (let row = -6; row <= 6; row++) {
        const x = col * 150 + 56,
          z = row * 150 + 61
        if (Math.abs(x) > 230 || Math.abs(z) > 158) lots.push([x, z])
      }
    for (let index = 0; index < 140; index++) {
      const pick = index + Math.floor(random() * (lots.length - index))
      ;[lots[index], lots[pick]] = [lots[pick], lots[index]]
      const [x, z] = lots[index],
        h = (12 + random() * 56) * clamp(1 - Math.hypot(x, z) / 1700, 0.25, 1)
      towers.push([x, h / 2 - 0.2, z, 16 + random() * 27, h, 15 + random() * 24])
    }
    instances(root, 'city blocks', new THREE.BoxGeometry(), mats.cityBlock, towers)
    instances(root, 'stepped penthouses', new THREE.BoxGeometry(), mats.dark,
      towers.map(([x,y,z,w,h,d]) => [x,y+h*0.54,z,w*0.7,h*0.09,d*0.72]))
    instances(root, 'parapet caps', new THREE.BoxGeometry(), mats.steel,
      towers.map(([x,y,z,w,h,d]) => [x,y+h/2,z,w+0.5,0.55,d+0.5]))
    instances(root, 'street podiums', new THREE.BoxGeometry(), mats.concrete,
      towers.filter((_, index) => index % 3 !== 0).map(([x,,z,width,height,depth]) => [x+4,height*0.1-0.2,z-3,width+18,height*0.2,depth+12]))
    instances(root, 'pocket gardens', new THREE.IcosahedronGeometry(1, 1), mats.leafLight,
      towers.flatMap(([x,,z], index) => index % 3 ? [] : [[x+40,2.4,z,4,3,4],[x+45,3,z+5,4,3.5,3],[x+39,2,z+9,3,2.7,3]]))
    const stripes = [], poles = [], lanterns = []
    for (let x = -900; x <= 900; x += 150) for (let z = -900; z <= 900; z += 150) {
      if (!edge(x,z)) continue
      for (const sign of [-1,1]) {
        poles.push([x+sign*6,3,z+sign*7,0.26,6.3,0.26]); lanterns.push([x+sign*5.4,6.2,z+sign*7,1.5,0.3,0.55])
        for (let stripe=-3;stripe<=3;stripe++) stripes.push([x+stripe*0.9,0.12,z+sign*6,0.48,0.04,2.4],[x+sign*6,0.12,z+stripe*0.9,2.4,0.04,0.48])
      }
    }
    instances(root,'crosswalks',new THREE.BoxGeometry(),mats.marking,stripes)
    instances(root,'avenue poles',new THREE.BoxGeometry(),mats.steel,poles)
    instances(root,'avenue lights',new THREE.BoxGeometry(),mats.lamp,lanterns)
  } else if (kind === 'coast' && recipe.entities.some(entity => entity.type === 'port_gantry_quay')) {
    const inland = -Math.sign(body?.z || 1), caps = [], poles = [], lights = []
    for (let row = 0; row < 3; row++) for (let lot = -13; lot <= 13; lot++) {
      const x = lot * 70 + random()*28, z = inland * (195 + row*125 + random()*45)
      const width = 18 + random()*28, depth = 16 + random()*17, rise = 14 + random()*(25 + row*18), base = height(x,z)
      towers.push([x,base+rise/2-2,z,width,rise+4,depth])
      caps.push([x,base+rise,z+depth*0.5,width,0.65,0.45], [x-width*0.5,base+rise,z,0.45,0.65,depth])
    }
    instances(root,'harbor skyline',new THREE.BoxGeometry(),mats.cityBlock,towers)
    instances(root,'harbor cornice lights',new THREE.BoxGeometry(),mats.lamp,caps)
    const quayRoad = recipe.roads.find(road => road.quayside)
    if (quayRoad) for (const side of [-1, 1])
      for (let index = 0; index < 49; index++) {
        const x = index === 0 ? (side<0 ? quayRoad.x1 : quayRoad.x2) : side*(200+(index-1)*22), z = quayRoad.z1
        const nextX = side*(200+index*22), nextZ = z
        const top = height(x, z),
          next = height(nextX, nextZ)
        const path = new THREE.Vector3(nextX - x, next - top, nextZ - z),
          length = path.length()
        const lane = new THREE.BoxGeometry(length, 0.26, quayRoad.w)
        lane.applyQuaternion(new THREE.Quaternion().setFromUnitVectors(new THREE.Vector3(1, 0, 0), path.normalize()))
        lane.translate((x + nextX) / 2, (top + next) / 2 + 0.35, (z + nextZ) / 2)
        roadPieces.push(lane)
        if (index % 2 === 0) {
          const verge = z + inland*(quayRoad.w/2+1), base = height(x,verge)
          poles.push([x,base+4,verge,0.38,8,0.38]); lights.push([x,base+8,verge,2,0.5,1])
        }
      }
    instances(root,'quay road poles',new THREE.BoxGeometry(),mats.steel,poles)
    instances(root,'quay road lamps',new THREE.BoxGeometry(),mats.lamp,lights)
  }
  if (['pastoral','hills','canyon'].includes(kind)) {
    const sunlit = [], trunks = []
    const canyon = kind === 'canyon'
    for (let grove=0; grove<(canyon ? 320 : 105); grove++) {
      const nearBank = canyon && grove >= 96, centerX=(random()-0.5)*(nearBank ? 900 : 1830)
      const centerZ=nearBank ? (grove%2 ? -1 : 1)*(66+random()*220) : (random()-0.5)*1600
      const angle=random()*Math.PI*2, spread=14+random()*28, aspect=0.48+random()*0.42
      const count=8+Math.floor(random()*9)
      for (let tree=0; tree<count; tree++) {
        const azimuth=random()*Math.PI*2, distance=Math.sqrt(random())*spread
        const along=distance*Math.cos(azimuth), across=distance*Math.sin(azimuth)*aspect
        const x=centerX+along*Math.cos(angle)-across*Math.sin(angle), z=centerZ+along*Math.sin(angle)+across*Math.cos(angle)
        if (Math.max(Math.abs(x),Math.abs(z)) >= reach) continue
        const onSite=edge(x,z)===0, y=onSite ? ctx.siteElevation?.(x,z) : height(x,z)
        if ((onSite && !canyon) || !Number.isFinite(y) || (canyon && y<=24)) continue
        const radius=2+random()*2.9, rise=radius*(1.25+random()*0.8)
        trunks.push([x,y+rise*0.35,z,0.18*radius,rise*1.45,0.18*radius])
        vegetation.push([x,y+rise,z,radius*1.24,rise*0.76,radius,azimuth])
        sunlit.push([x+radius*0.45,y+rise*1.3,z-radius*0.25,radius*0.89,rise*0.69,radius,angle+tree])
      }
    }
    instances(root,'grove trunks',new THREE.CylinderGeometry(1,1,1,5),mats.wood,trunks)
    instances(root,'shelter belts',new THREE.IcosahedronGeometry(1,1),mats.leaf,vegetation)
    instances(root,'upper canopy',new THREE.IcosahedronGeometry(1,1),mats.leafLight,sunlit)
  }
  instances(root, 'outer avenues', new THREE.BoxGeometry(), mats.asphalt, roads)
  if (roadPieces.length) {
    const lanes = new THREE.Mesh(mergeGeometries(roadPieces), mats.asphalt)
    root.add(lanes)
    roadPieces.forEach((piece) => piece.dispose())
  }
  return root
}
