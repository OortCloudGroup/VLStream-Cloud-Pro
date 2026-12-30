import test from 'node:test'
import assert from 'node:assert/strict'
import * as THREE from 'three'
import { OrbitControls } from 'three/addons/controls/OrbitControls.js'
import { createMaterialLibrary } from '../src/utils/bim3d/materials.js'
import { applyBuildingLevel, buildSceneFromTemplate } from '../src/utils/bim3d/sceneBuilder.js'
import { createPinLayer } from '../src/utils/bim3d/pinLayer.js'
import { BIM_TEMPLATES, BIM_THEMES } from '../src/utils/bimTemplateCatalog.mjs'
import { createWorldAtmosphere, surroundingKind } from '../src/utils/bim3d/environment.js'
import { createRealisticWater, disposeWater, syncWaterTheme } from '../src/utils/bim3d/waterSystem.js'
import { normalizeImportedModel, parseGlbBuffer, saveCustomGlb, loadStoredGlb, deleteStoredGlb, MAX_GLB_BYTES } from '../src/utils/bim3d/glbImporter.js'
import { bindScenePointer, siteIndex } from '../src/utils/bim3d/BimSceneEngine.js'
import { measureOverview, placeCaptions, pondPose } from '../src/utils/bim3d/siteView.js'
import { createWorkDolly, projectActivities } from '../src/utils/bim3d/inspections/workView.js'
import { resolveWorkSite } from '../src/utils/bim3d/inspections/workSites.js'

test('BIM primary drag pans the background, orbits buildings and separates clicks from drags', () => {
  const canvas = Object.assign(new EventTarget(), {
    style: {}, clientHeight: 500, clientWidth: 700, ownerDocument: new EventTarget(),
    setPointerCapture() {}, releasePointerCapture() {},
  })
  const camera = new THREE.PerspectiveCamera(38, 1.4, 0.25, 3200)
  camera.position.set(0, 10, 50)
  const controls = new OrbitControls(camera)
  const events = new AbortController(), tower = {}, chosen = []
  bindScenePointer({canvas, controls, signal:events.signal, pick:e => e.clientX > 300 ? tower : null,
    hitsModel:e => e.clientX < 10, hover() {}, choose:building => chosen.push(building)})
  controls.connect(canvas)
  const send = (type, x, y, extra={}) => {
    const event = Object.assign(new Event(type), {pointerId:1, isPrimary:true, pointerType:'mouse',
      clientX:x, clientY:y, button:0, buttons:type === 'pointerup' ? 0 : 1, ...extra})
    canvas.dispatchEvent(event)
    if (type !== 'pointercancel') canvas.ownerDocument.dispatchEvent(event)
  }
  try {
    const direction = () => camera.position.clone().sub(controls.target).normalize()
    const initial = direction()
    send('pointerdown',210,160); send('pointermove',320,80); send('pointerup',320,80)
    assert.ok(controls.target.y < 0 && controls.target.x < 0)
    assert.ok(direction().distanceTo(initial) < 1e-8)
    const target = controls.target.clone()
    send('pointerdown',350,160); send('pointermove',200,160); send('pointerup',350,160)
    assert.ok(direction().distanceTo(initial) > 0.1 && controls.target.equals(target))
    send('pointerdown',350,160); send('pointercancel',350,160); send('pointerup',350,160)
    assert.equal(chosen.length,0)
    send('pointerdown',350,160); send('pointerup',352,161)
    assert.deepEqual(chosen,[tower])
    send('pointerdown',5,150)
    assert.equal(controls.mouseButtons.LEFT,THREE.MOUSE.ROTATE)
    send('pointerup',5,150)
    send('pointerdown',100,150,{ctrlKey:true})
    assert.equal(controls.mouseButtons.LEFT,THREE.MOUSE.ROTATE)
    send('pointerup',100,150)
  } finally { events.abort(); controls.dispose() }
})

function triangleGlb() {
  const positions = new Float32Array([0,0,0, 0,0,1, 1,0,0])
  const json = new TextEncoder().encode(JSON.stringify({ asset: { version: '2.0' }, buffers: [{ byteLength: 36 }],
    bufferViews: [{ buffer: 0, byteLength: 36 }], accessors: [{ bufferView: 0, componentType: 5126, count: 3, type: 'VEC3', min: [0,0,0], max: [1,0,1] }],
    meshes: [{ primitives: [{ attributes: { POSITION: 0 } }] }], nodes: [{ mesh: 0 }], scenes: [{ nodes: [0] }], scene: 0 }))
  const length = Math.ceil(json.length / 4) * 4, bytes = new Uint8Array(28 + length + positions.byteLength), view = new DataView(bytes.buffer)
  for (const [offset,value] of [[0,0x46546c67],[4,2],[8,bytes.length],[12,length],[16,0x4e4f534a],[20+length,36],[24+length,0x004e4942]]) view.setUint32(offset,value,true)
  bytes.fill(32,20,20+length); bytes.set(json,20); bytes.set(new Uint8Array(positions.buffer),28+length); return bytes.buffer
}

test('embedded GLB parses offline; rejects external resources, missing Draco, invalid headers and oversized input', async context => {
  const fetch = context.mock.method(globalThis, 'fetch', () => { throw Error('unexpected fetch') })
  const gltf = await parseGlbBuffer(triangleGlb()); const result = normalizeImportedModel(gltf.scene)
  assert.equal(result.meshCount, 1); result.dispose()
  const encode = data => new TextEncoder().encode(JSON.stringify({ asset: { version: '2.0' }, ...data })).buffer
  for (const resource of [{ buffers:[{ uri:'sidecar.bin' }] }, { images:[{ uri:'https://invalid/tex.png' }] }]) await assert.rejects(parseGlbBuffer(encode(resource)), /外部资源/)
  await assert.rejects(parseGlbBuffer(encode({ extensionsUsed:['KHR_draco_mesh_compression'] })), /本地解码器/)
  await assert.rejects(parseGlbBuffer(encode({}), { fileName:'renamed.glb' }), /魔数/)
  await assert.rejects(saveCustomGlb('test','bad.glb',new ArrayBuffer(10)), /魔数/)
  await assert.rejects(parseGlbBuffer(new ArrayBuffer(MAX_GLB_BYTES + 1)), /80 MB/)
  assert.equal(fetch.mock.callCount(), 0)
})

test('template-scoped fallback store snapshots bytes independently', async () => {
  const buffer = triangleGlb(), expected = buffer.slice(0)
  await saveCustomGlb('a','first.glb',buffer); await saveCustomGlb('b','second.glb',buffer)
  new Uint8Array(buffer).fill(0)
  const stored = await loadStoredGlb('a'); assert.deepEqual(stored.buffer, expected)
  assert.equal(stored.fileName,'first.glb'); assert.equal(stored.templateId,'a'); assert.ok(stored.updatedAt > 0)
  await deleteStoredGlb('a'); assert.equal(await loadStoredGlb('a'), null); assert.equal((await loadStoredGlb('b')).fileName,'second.glb'); await deleteStoredGlb('b')
})

test('normalization grounds and centers extreme scales, indexes roofs and disposes shared resources once', () => {
  for (const factor of [1e-12,1e12]) {
    const object = new THREE.Group(), geom = new THREE.BoxGeometry(2,8,4), texture = new THREE.Texture(), mat = new THREE.MeshStandardMaterial({map:texture, envMapIntensity:2})
    const released = []; for (const item of [geom,texture,mat]) item.addEventListener('dispose', () => released.push(item))
    const mesh = new THREE.Mesh(geom,mat); object.add(mesh,mesh.clone()); object.scale.setScalar(factor); object.position.set(7*factor,-9*factor,4*factor)
    const model = normalizeImportedModel(object); const center = model.bounds.getCenter(new THREE.Vector3()), size = model.bounds.getSize(new THREE.Vector3())
    assert.ok(Math.abs(center.x)+Math.abs(center.z)+Math.abs(model.bounds.min.y)<1e-10); assert.ok(Math.abs(size.y-140)<1e-10 && size.x<=280 && size.z<=180)
    assert.equal(model.meshCount,2); assert.ok(mesh.userData.pickable && mesh.userData.customGlb && mesh.castShadow && mesh.receiveShadow); assert.equal(mat.envMapIntensity,2)
    const surface = siteIndex({recipe:{entities:[]},terrain:new THREE.Group()}, {...model, meshes:[mesh]})
    assert.ok(Math.abs(surface(0,0,2).height-140)<1e-8); assert.deepEqual(surface(190,114,2),{height:0,floorIndex:2})
    model.dispose(); model.dispose(); assert.equal(released.length,3); assert.equal(new Set(released).size,3)
  }
})

test('six horizon types and authored emitters work without DOM, GPU or network', () => {
  const find = id => BIM_TEMPLATES.find(template => template.id === id).recipe
  const samples = { 'smart-park-01': 'urban', 'gov-public-10': 'canyon', 'transport-hub-07': 'coast',
    'smart-agri-02': 'pastoral', 'data-energy-01': 'studio', 'data-energy-02': 'hills' }
  for (const [id,kind] of Object.entries(samples)) {
    const recipe = find(id), site = buildSceneFromTemplate(recipe)
    try {
      const horizon = site.root.getObjectByName(`horizon:${kind}`)
      assert.ok(horizon && !site.models.includes(horizon)); assert.equal(site.models.length, recipe.entities.length)
      assert.equal(surroundingKind({ ...recipe, context: 'studio' }), 'studio')
      const extent = new THREE.Box3().setFromObject(horizon); assert.equal(extent.min.x,-1300); assert.equal(extent.max.z,1300)
      if (kind === 'urban' || kind === 'coast') {
        assert.equal(horizon.getObjectByName('city blocks'), undefined)
        assert.equal(horizon.getObjectByName('harbor skyline'), undefined)
      }
      if (kind === 'canyon') assert.ok(site.root.getObjectByName('spillway_cascade'))
      if (kind === 'pastoral') assert.ok(site.root.getObjectByName('aerator_splash'))
      if (kind === 'studio') assert.ok(site.root.getObjectByName('antiStaticFloor'))
      for (const animate of site.animators) animate(0.016,1)
      site.root.traverse(node => assert.ok(!node.isWater))
    } finally { site.dispose() }
  }
  const scene = new THREE.Scene(), sky = createWorldAtmosphere({ scene })
  try { sky.setTheme('day'); sky.paint(BIM_THEMES.day); assert.ok(Math.abs(sky.sunDir.y-0.5)<1e-6); assert.ok(scene.fog.isFogExp2); assert.equal(scene.environment,null) }
  finally { sky.dispose(); assert.equal(scene.children.length,0) }
})

test('sharing PBR images does not share Water targets or revive disposed libraries', async context => {
  mockDocument(context)
  const image = globalThis.Image, webgl = globalThis.WebGL2RenderingContext
  globalThis.Image = class {}; globalThis.WebGL2RenderingContext = class {}
  context.after(() => { if (image === undefined) delete globalThis.Image; else globalThis.Image=image
    if (webgl === undefined) delete globalThis.WebGL2RenderingContext; else globalThis.WebGL2RenderingContext=webgl })
  const requests = new Map()
  context.mock.method(THREE.TextureLoader.prototype,'loadAsync',url => new Promise((resolve,reject) => requests.set(url,{resolve,reject})))
  const first = createMaterialLibrary('day'), second = createMaterialLibrary('day')
  const wall = first.mats.concrete, surviving = second.mats.concrete, fallback = second.mats.water
  first.dispose()
  let sharedDisposed = 0
  const urls = [...requests.keys()]; assert.equal(urls.length,4)
  for(const [url,request] of requests) {
    if(url.endsWith('/rough.jpg')) { request.reject(new Error('offline miss')); continue }
    const texture=new THREE.Texture(); texture.addEventListener('dispose',()=>sharedDisposed++); request.resolve(texture)
  }
  await new Promise(resolve=>setImmediate(resolve))
  assert.equal(wall.normalMap,null); assert.ok(surviving.normalMap); assert.equal(surviving.map.colorSpace,THREE.SRGBColorSpace)
  assert.equal(surviving.roughnessMap,null); assert.ok(fallback.normalMap)
  const motions=[], ctx={ mats:second.mats, enableReflectiveWater:true, addAnimator:fn=>motions.push(fn) }
  const water = createRealisticWater({ x:0,y:0,z:0,w:10,d:7,round:true,ctx })
  assert.ok(water.isWater && water.userData.keep); const shader=water.material, target=shader.uniforms.mirrorSampler.value.renderTarget
  let freed=0; for(const owned of [shader,target,water.geometry]) owned.addEventListener('dispose',()=>freed++)
  motions[0](1); assert.equal(shader.uniforms.time.value,0.55)
  syncWaterTheme(water,'day',new THREE.Vector3(0,1,0)); assert.equal(shader.uniforms.sunDirection.value.y,1)
  water.userData.setReflectionActive(false)
  assert.equal(water.material, fallback)
  water.userData.setReflectionActive(true, 'night', new THREE.Vector3(1, 0, 0))
  assert.equal(water.material, shader)
  assert.equal(shader.uniforms.sunDirection.value.x, 1)
  disposeWater(water); disposeWater(water); second.dispose()
  assert.equal(freed,3); assert.equal(sharedDisposed,0)
})

function mockDocument(context) {
  const brush = new Proxy({ createLinearGradient: () => ({ addColorStop() {} }) }, { get: (target, key) => target[key] ?? (() => {}) })
  const element = () => ({ style: { setProperty() {} }, setAttribute() {}, append() {}, remove() {},
    setPointerCapture() {}, hasPointerCapture: () => false, getContext: () => brush })
  const previous = globalThis.document
  globalThis.document = { createElement: element, createElementNS: element }
  context.after(() => { if (previous) globalThis.document = previous; else delete globalThis.document })
}

test('pond inspection follows the pier, moves the nets and keeps crabs below the clear water without device slots', context => {
  mockDocument(context)
  const recipe = structuredClone(BIM_TEMPLATES.find(t => t.id === 'smart-agri-02').recipe)
  recipe.entities[0].rot = 0.65
  recipe.entities[0].x += 17
  recipe.entities[0].params.baseY += 2
  const site = buildSceneFromTemplate(recipe, { quality: 'low', themeId: 'day' })
  try {
    site.root.updateMatrixWorld(true)
    const grid = site.models[0], station = grid.userData.pondStation
    const shells = grid.getObjectByName('mitten crabs')
    const water = grid.children.filter(node => node.name === 'water')
    const nets = grid.getObjectsByProperty('name', 'net inspection')
    const lamp = station.parent.getObjectByName('inspection light').children.find(node => node.isPointLight)
    assert.equal(site.buildings.length, recipe.entities.length)
    assert.equal(nets.length, 2)
    assert.equal(water.length, 6)
    assert.equal(shells.count, 22)
    assert.equal(lamp.visible, false)
    const initial = shells.instanceMatrix.array.slice(), pose = nets[0].quaternion.clone()
    site.ctx.themeId = 'night'
    for (const move of site.animators) move(0.016, 2.3)
    assert.equal(lamp.visible, true)
    assert.ok(pose.angleTo(nets[0].quaternion) > 0.01)
    assert.notDeepEqual(shells.instanceMatrix.array, initial)
    const sample = new THREE.Matrix4(), p = new THREE.Vector3()
    const stocked = new Set()
    for (let i = 0; i < shells.count; i++) {
      shells.getMatrixAt(i, sample)
      p.setFromMatrixPosition(sample)
      const cell = water.find(mesh => {
        const { width, height } = mesh.geometry.parameters
        return Math.abs(mesh.position.x - p.x) < width / 2 && Math.abs(mesh.position.z - p.z) < height / 2
      })
      assert.ok(cell && p.y + 0.17 < cell.position.y)
      assert.equal(cell.material, site.lib.mats.pondWater)
      const { shoal, position } = cell.geometry.attributes
      const x = cell.position.x + position.getX(0) - shoal.getX(0)
      const z = cell.position.z - position.getY(0) - shoal.getY(0)
      assert.ok(Math.hypot(x - p.x, z - p.z) < 1.5)
      stocked.add(cell)
    }
    assert.equal(stocked.size, 6)
    for (const aspect of [0.81, 1.6]) {
      const work = pondPose(station, 'pond-work', aspect), macro = pondPose(station, 'pond-crabs', aspect)
      assert.ok(work.target.distanceTo(nets.at(-1).getWorldPosition(p)) < 4)
      assert.ok(macro.target.distanceTo(work.target) > 1)
      assert.ok(macro.position.distanceTo(macro.target) < work.position.distanceTo(work.target))
      shells.getMatrixAt(shells.count - 5, sample)
      assert.ok(macro.target.distanceTo(grid.localToWorld(p.setFromMatrixPosition(sample))) < 0.3)
    }
    const moveCrabs = site.animators.find(fn => fn.kind === 'mitten-crab')
    const far = grid.getObjectByName('distant crabs')
    moveCrabs(0, 3, { position: new THREE.Vector3(0, 500, 0) })
    assert.equal(shells.count, 0)
    assert.equal(far.count, 22)
    moveCrabs(0, 3, pondPose(station, 'pond-crabs', 1.6))
    assert.ok(shells.count >= 5 && shells.count < 22)
    assert.equal(shells.count + far.count, 22)
    assert.equal(site.work.root, station)
    assert.equal(site.work.others.length, 1)
    assert.notEqual(site.work.others[0].operator, site.work.operator)
  } finally { site.dispose() }
})

test('wheel over either crew member approaches that crew and restores the orbit without a preset', () => {
  const camera = new THREE.PerspectiveCamera(38, 1.6, 0.25, 3200)
  const controls = { target: new THREE.Vector3(), minDistance: 1.05 }
  const initial = new THREE.Vector3(0, 16, 104)
  const worker = x => {
    const root = new THREE.Group(), operator = new THREE.Object3D()
    root.position.set(x, 7, -17)
    root.add(operator)
    root.updateMatrixWorld()
    return { root, operator, scale: 2, focus: new THREE.Vector3(0, 1, 0), shot: { target: [1, 0, 0] } }
  }
  const work = { ...worker(-32), others: [worker(30)] }
  const dolly = createWorkDolly(camera, controls)
  const project = () => {
    camera.lookAt(controls.target)
    camera.updateMatrixWorld()
    return projectActivities(work, camera, 1136, 710)
  }
  camera.position.copy(initial)
  assert.equal(dolly.move(project(), 50, 44, -100), false)
  for (const area of project()) {
    const x = (area.left + area.right) / 2, y = (area.top + area.bottom) / 2
    assert.equal(dolly.move(project(), x, y, 80), false)
    for (let i = 0; i < 2; i++) assert.equal(dolly.move(project(), x, y, -800), true)
    assert.ok(controls.target.distanceTo(area.focus) < 0.2)
    assert.ok(camera.position.distanceTo(area.focus) < 8)
    for (let i = 0; i < 2; i++) assert.equal(dolly.move(project(), x, y, 800), true)
    assert.ok(camera.position.equals(initial))
    assert.equal(controls.target.length(), 0)
  }
  work.root.visible = false
  assert.equal(project().length, 1)
  work.others[0].root.visible = false
  assert.equal(project().length, 0)
})

test('a modified or removed host cannot leave a floating work site', () => {
  const recipe = structuredClone(BIM_TEMPLATES.find(t => t.id === 'hazardous-production-01').recipe)
  const before = resolveWorkSite(recipe)
  const { host } = before
  host.params.w *= 0.5
  host.params.d *= 0.7
  host.rot = Math.PI / 2
  const after = resolveWorkSite(recipe)
  assert.equal(after.scale, before.scale * 0.5)
  assert.ok(Math.abs(after.access.x - host.x - before.z * 0.7) < 1e-6)
  assert.ok(Math.abs(after.access.z - host.z + before.x * 0.5) < 1e-6)
  host.pickable = false
  assert.equal(resolveWorkSite(recipe), undefined)
  host.pickable = true
  host.type = 'pipe_rack'
  assert.equal(resolveWorkSite(recipe), undefined)
  recipe.entities = []
  assert.equal(resolveWorkSite(recipe), undefined)
})

test('a short BIM viewport moves the badge below the toolbar, keeping the device anchored', () => {
  const camera = new THREE.OrthographicCamera(-320,320,180,-180,0.1,1000)
  camera.position.z = 80
  camera.updateMatrixWorld()
  const label = Object.assign(new THREE.Object3D(), { element: { style: {} } })
  label.position.y = 120
  label.updateMatrixWorld()
  placeCaptions([], [{label}], camera, 640, 360, [], 82)
  assert.equal(label.element.style.translate, '0px 34px')
  assert.equal(label.position.y, 120)
  placeCaptions([], [{label}], camera, 640, 360, [], 16)
  assert.equal(label.element.style.translate, '')
})

test('stacked rooftop captions make room for the device and each other', () => {
  const camera = new THREE.PerspectiveCamera(34, 1, 0.1, 1000)
  camera.position.z = 80
  camera.updateMatrixWorld()
  const marker = () => Object.assign(new THREE.Object3D(), { element: { style: {} }, userData: { halfWidth: 42 } })
  const roof = marker(), building = marker(), label = marker()
  placeCaptions([roof, building], [{ label }], camera, 640, 640)
  assert.notEqual(roof.element.style.translate, building.element.style.translate)
  assert.equal(label.element.style.translate, undefined)
  building.position.x = 18
  building.updateMatrixWorld()
  placeCaptions([roof, building], [], camera, 640, 640)
  assert.equal(roof.element.style.translate, '')
  assert.equal(building.element.style.translate, '')
  const area = { left: 280, top: 264, right: 360, bottom: 340, pixels: 11 }
  roof.userData.station = true
  placeCaptions([roof], [{ label }], camera, 640, 640, [area])
  assert.ok(label.element.style.translate)
  assert.ok(roof.element.style.translate)
  placeCaptions([roof], [{ label }], camera, 640, 640, [{ ...area, pixels: 120 }])
  assert.equal(roof.element.style.visibility, 'hidden')
  placeCaptions([roof], [{ label }], camera, 640, 640, [])
  assert.equal(roof.element.style.visibility, '')
  assert.equal(label.element.style.translate, '')
})

// Test the real overview before a close-up is ever created. A marker in the
// correct place would not detect an operator hidden behind a roof or a tank.
function assertVisibleWork(site, id, frame) {
  const camera = new THREE.PerspectiveCamera(38, 1104 / 708, 0.25, 3200)
  const pose = site.recipe.camera.overview
  const { position, target } = pose.fit ? frame(camera.aspect, camera.fov)
    : { position: new THREE.Vector3(...pose.pos), target: new THREE.Vector3(...pose.target) }
  camera.position.copy(position)
  camera.lookAt(target)
  camera.updateMatrixWorld()
  const areas = projectActivities(site.work, camera, 1104, 708)
  assert.equal(areas.length, id === 'smart-agri-02' ? 2 : 1, id)
  const surfaces = new Set()
  site.root.traverseVisible(node => {
    if (node.isMesh && node.material.visible && node.material.opacity > 0.3 && !node.userData.selection) surfaces.add(node)
  })
  for (const { work, focus, depth } of areas) {
    const { operator } = work
    const head = operator.getObjectByName('head and headwear')
    const eyes = head ? new THREE.Box3().setFromObject(head, true).getCenter(new THREE.Vector3())
      : operator.localToWorld(new THREE.Vector3(0, 2.7, 0))
    const feet = operator.getWorldPosition(new THREE.Vector3())
    const height = Math.abs(eyes.clone().project(camera).y - feet.clone().project(camera).y) * 354
    assert.ok(height >= 8, id + ' projected height ' + height)
    const obstacles = new Set(surfaces)
    operator.traverse(node => obstacles.delete(node))
    assert.ok(obstacles.size < surfaces.size, id + ' visible worker mesh')
    const near = focus.clone().addScaledVector(camera.getWorldDirection(new THREE.Vector3()), -Math.min(depth, 6.5 * work.scale))
    for (const from of [position, near]) for (const point of [eyes, feet.clone().lerp(eyes, 0.7)]) {
      const ray = point.clone().sub(from)
      const hits = new THREE.Raycaster(from, ray.clone().normalize(), 0.25, ray.length() - 0.08)
        .intersectObjects([...obstacles], false)
      assert.ok(!hits.length, id + ' obstructed by ' + hits[0]?.object.material.name)
    }
  }
}

function assertFraming(site, id) {
  site.root.updateMatrixWorld(true)
  const frame = measureOverview(site)
  assertVisibleWork(site, id, frame)
  const point = new THREE.Vector3()
  for (const [aspect, thumbnail] of [[5 / 3, true], [0.8, false], [1104 / 708, false], [1338 / 840, false]]) {
    const camera = new THREE.PerspectiveCamera(34, aspect, 0.25, 3200)
    const { position, target } = frame(aspect, camera.fov, thumbnail)
    camera.position.copy(position)
    camera.lookAt(target)
    camera.updateMatrixWorld()
    const projection = new THREE.Matrix4().multiplyMatrices(camera.projectionMatrix, camera.matrixWorldInverse)
    let extent = 0
    for (const model of site.models) model.traverseVisible(node => {
      if (!node.isMesh || node.material.visible === false || node.isInstancedMesh) return
      const vertices = node.geometry.attributes.position
      const matrix = new THREE.Matrix4().multiplyMatrices(projection, node.matrixWorld)
      for (let i = 0; i < vertices.count; i += 9) {
        point.fromBufferAttribute(vertices, i).applyMatrix4(matrix)
        extent = Math.max(extent, Math.abs(point.x), Math.abs(point.y))
      }
    })
    assert.ok(extent > 0.45 && extent < 1, id + ' screen extent ' + extent)
  }
}

test('all templates fit the viewport, switch palettes, animate and release owned resources once', async context => {
  mockDocument(context)
  const saved = ['Image','WebGL2RenderingContext'].map(key => [key,globalThis[key]])
  for(const [key] of saved) globalThis[key]=class {}
  context.after(()=>{for(const [key,value] of saved) if(value===undefined) delete globalThis[key]; else globalThis[key]=value})
  context.mock.method(THREE.TextureLoader.prototype,'loadAsync',async (url)=>{
    assert.ok(url.startsWith('/bus/vls-ui/bim-assets/')); return new THREE.Texture()
  })
  for(const template of BIM_TEMPLATES) {
    const site=buildSceneFromTemplate(template,{enableReflectiveWater:true}), resources=new Map(), waters=[]
    const observe=resource=>{
      if(!resource || resources.has(resource)) return
      resources.set(resource,0);resource.addEventListener('dispose',()=>resources.set(resource,resources.get(resource)+1))
    }
    try {
      await Promise.resolve()
      assertFraming(site, template.id)
      if (template.id === 'smart-park-09') {
        assert.equal(site.root.getObjectByName('site canopy'), undefined)
        assert.equal(site.root.getObjectByName('city blocks'), undefined)
      }
      site.root.traverse(node=>{
        observe(node.geometry); if(node.isInstancedMesh) observe(node)
        for(const mat of Array.isArray(node.material)?node.material:[node.material]) observe(mat)
        if(node.isWater) { waters.push(node); observe(node.material.uniforms.mirrorSampler.value.renderTarget) }
      })
      for(const theme of ['day','blueprint','night']) {
        site.lib.updateTheme(theme)
        for(const water of waters) syncWaterTheme(water,theme)
        for(const animate of site.animators) animate(0.1,1.1)
        site.root.updateMatrixWorld(true)
        site.root.traverse(node=>assert.ok(node.matrixWorld.elements.every(Number.isFinite),template.id))
      }
    } finally { site.dispose();site.dispose() }
    assert.equal(site.animators.length,0)
    for(const [resource,count] of resources) assert.equal(count,1,`${template.id}: ${resource.type ?? resource.name}`)
  }
})

test('dam, farmland and meadow share their entire perimeter with the horizon; reservoir discharges to tailwater',()=>{
  for(const id of ['gov-public-10','smart-agri-02','data-energy-04']) {
    const site=buildSceneFromTemplate(BIM_TEMPLATES.find(template=>template.id===id))
    try {
      const horizon=site.root.getObjectByName(`horizon:${site.ctx.surroundingKind}`)
      const boundary=new Map(), vertices=horizon.children[0].geometry.attributes.position
      for(let i=0;i<vertices.count;i++) boundary.set(`${vertices.getX(i)},${vertices.getZ(i)}`,vertices.getY(i))
      const inner=site.terrain.children.find(node=>node.userData.siteGround).geometry.attributes.position
      for(let i=0;i<inner.count;i++) {
        const x=inner.getX(i), z=inner.getZ(i)
        if(Math.abs(x)===200||Math.abs(z)===124) assert.ok(Math.abs(boundary.get(`${x},${z}`)-inner.getY(i))<0.0001,`${id} at ${x},${z}`)
      }
      if(id==='gov-public-10') {
        assert.ok(horizon.getObjectByName('shelter belts').count>=350)
        const levels=site.terrain.children.filter(node=>node.name==='water').map(node=>node.position.y)
        assert.ok(Math.max(...levels)-Math.min(...levels)>20)
      }
    }finally{site.dispose()}
  }
})

test('assembled cutaway is pickable, slices are reversible, and borrowed materials survive disposal', context => {
  mockDocument(context)
  assert.equal(BIM_THEMES.day.bloomStrength, 0)
  assert.equal(BIM_THEMES.day.bloomThreshold, 1)
  const template = BIM_TEMPLATES.find(item => item.mode === 'cutaway' && item.recipe.entities[0].params.baseY < 0)
  const lib = createMaterialLibrary('day'), site = buildSceneFromTemplate(template, { themeId: 'day', lib })
  const building = site.buildings[0], { proxy, levels } = building
  try {
    site.root.updateMatrixWorld(true)
    const center = proxy.getWorldPosition(new THREE.Vector3())
    const ray = new THREE.Raycaster(center.clone().add(new THREE.Vector3(0, 200, 0)), new THREE.Vector3(0, -1, 0))
    assert.equal(ray.intersectObject(proxy, false)[0]?.object, proxy)
    assert.ok(site.buildings.every(item => item.proxy.visible && item.proxy.material === proxy.material && !proxy.material.visible))
    assert.ok(levels.length >= 2 && levels.every(level => !level.roofDefault && level.interiorDefault))
    applyBuildingLevel(building, levels[0].index)
    assert.equal(levels[0].interior.visible, true)
    assert.ok(levels.slice(1).every(level => !level.group.visible))
    assert.ok(proxy.scale.y < 1)
    applyBuildingLevel(building, null)
    assert.equal(proxy.scale.y, 1)
    assert.ok(levels.every(level => level.group.visible && level.roofGroup.visible === level.roofDefault && level.interior.visible === level.interiorDefault))
    let disposed = 0
    lib.mats.concrete.addEventListener('dispose', () => disposed++)
    site.dispose(); site.dispose()
    assert.equal(disposed, 0)
  } finally { site.dispose(); lib.dispose() }
})

test('pin overlay expands clusters, preserves capture across updates, clamps drags and separates clicks', context => {
  mockDocument(context)
  const scene = new THREE.Scene(), controls = { enabled: true }, calls = []
  const layer = createPinLayer({ scene, controls, callbacks: {
    onPinClick: pin => calls.push(pin.deviceId), onClusterClick: id => calls.push(id), onPinDrag: (id, value) => calls.push([id, value]),
  }, rayFor: event => ({ ray: new THREE.Ray(new THREE.Vector3(event.clientX, 40, event.clientY), new THREE.Vector3(0, -1, 0)) }),
  surfaceAt: () => ({ height: 8, floorIndex: 1 }) })
  const pins = [{ deviceId: 'parent', deviceName: 'Gateway', x: 500, y: 310, floorIndex: 1, onlineStatus: 'ONLINE' },
    { deviceId: 'child', deviceName: 'Sensor', x: 500, y: 310, parentDeviceId: 'parent', onlineStatus: 'OFFLINE' }]
  const cluster = { count: 2, pins, x: 500, y: 310, clusterId: 'cls-parent' }, data = { pins, clusters: [cluster], subLinks: [{ id: 'parent->child', online: false }] }
  const labels = () => { const list = []; scene.traverse(node => { if (node.isCSS2DObject) list.push(node) }); return list }
  try {
    layer.setPins(data)
    assert.equal(labels().length, 1)
    labels()[0].element.onclick({ detail: 1 }); assert.equal(calls.pop(), cluster.clusterId)
    cluster.expanded = true; layer.setPins(data)
    const [parent, child] = labels()
    assert.notEqual(parent.parent.position.x, child.parent.position.x)
    const button = parent.element
    const event = (type, x, y) => ({ type, clientX: x, clientY: y, button: 0, pointerId: 1, currentTarget: button, preventDefault() {} })
    layer.setEditMode(true)
    button.onpointerdown(event('pointerdown', 0, 0)); assert.equal(controls.enabled, false)
    button.onpointermove(event('pointermove', 1000, -1000)); layer.setPins(data)
    assert.deepEqual(calls.pop(), ['parent', { x: 975, y: 25, floorIndex: 1 }])
    assert.equal(labels()[0], parent)
    button.onpointerup(event('pointerup', 1000, -1000)); assert.equal(controls.enabled, true)
    assert.deepEqual(calls, [])
    const next = labels()[0].element
    next.onpointerdown({ ...event('pointerdown', 0, 0), currentTarget: next }); next.onpointerup(event('pointerup', 2, 1))
    assert.deepEqual(calls, ['parent'])
  } finally { layer.dispose(); assert.equal(scene.children.length, 0) }
})
