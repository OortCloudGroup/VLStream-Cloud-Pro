import test from 'node:test'
import assert from 'node:assert/strict'
import * as THREE from 'three'
import { createMaterialLibrary } from '../src/utils/bim3d/materials.js'
import { applyBuildingLevel, buildSceneFromTemplate } from '../src/utils/bim3d/sceneBuilder.js'
import { createPinLayer } from '../src/utils/bim3d/pinLayer.js'
import { BIM_TEMPLATES, BIM_THEMES } from '../src/utils/bimTemplateCatalog.mjs'
import { createWorldAtmosphere, surroundingKind } from '../src/utils/bim3d/environment.js'
import { createRealisticWater, disposeWater, syncWaterTheme } from '../src/utils/bim3d/waterSystem.js'
import { normalizeImportedModel, parseGlbBuffer, saveCustomGlb, loadStoredGlb, deleteStoredGlb, MAX_GLB_BYTES } from '../src/utils/bim3d/glbImporter.js'
import { siteIndex } from '../src/utils/bim3d/BimSceneEngine.js'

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
      if (kind === 'urban') assert.equal(horizon.getObjectByName('city blocks').count,140)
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

test('all 110 assembled sites switch palettes, advance animations and release owned render resources once', async context => {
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
