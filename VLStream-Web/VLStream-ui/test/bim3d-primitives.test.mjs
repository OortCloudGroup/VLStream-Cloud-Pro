import assert from 'node:assert/strict'
import test from 'node:test'
import * as THREE from 'three'
import { SCENE_RECIPES } from '../src/utils/bim3d/sceneRecipes.mjs'
import { BIM_TEMPLATES } from '../src/utils/bimTemplateCatalog.mjs'
import { createMaterialLibrary } from '../src/utils/bim3d/materials.js'
import { createPinLayer } from '../src/utils/bim3d/pinLayer.js'
import {
  primitives,
  props,
  buildEntity,
  buildProps,
  buildTerrainAndWater,
  disposeGeometry,
} from '../src/utils/bim3d/primitives/index.js'

test('all catalog recipes construct finite geometry, independently selectable storeys and instanced props', () => {
  const painter = new Proxy(
    { createLinearGradient: () => ({ addColorStop() {} }) },
    { get: (object, key) => object[key] || (() => {}) },
  )
  const previous = globalThis.document
  globalThis.document = { createElement: () => ({ getContext: () => painter }) }
  try {
    const unique = (items) => [...new Set(items)].sort()
    assert.equal(BIM_TEMPLATES.length, SCENE_RECIPES.length)
    assert.deepEqual(
      Object.keys(primitives).sort(),
      unique(SCENE_RECIPES.flatMap((recipe) => recipe.entities.map((entity) => entity.type))),
    )
    assert.deepEqual(
      Object.keys(props).sort(),
      unique(SCENE_RECIPES.flatMap((recipe) => recipe.props.map((spec) => spec.type))),
    )
    const motions = new Set()
    for (const recipe of SCENE_RECIPES) {
      const library = createMaterialLibrary(),
        callbacks = [],
        context = { mats: library.mats, addAnimator: (fn) => callbacks.push(fn) },
        root = new THREE.Group()
      try {
        for (const entity of recipe.entities) {
          const model = buildEntity(entity, context, recipe)
          root.add(model)
          assert.equal(model.userData.entityId, entity.id)
          assert.equal(model.position.y, entity.params.baseY)
          if (entity.type === 'port_gantry_quay') {
            const trolley = model.getObjectByName('spreader trolley')
            const move = callbacks.filter((fn) => fn.kind === 'gantry-trolley').at(-1)
            move(0, 0)
            assert.ok(trolley.position.z > entity.params.d / 2)
            const berth = recipe.props.find((spec) => spec.variant === 'container-ship').items.find((item) => item.x === entity.x)
            assert.ok(Math.abs(entity.z + trolley.position.z - berth.z) < 1)
            move(0, Math.PI / 0.28)
            assert.ok(trolley.position.z < 0)
            assert.equal(trolley.position.x, 0)
          }
          const building = model.userData.buildingData
          if (!building) continue
          if (entity.levels.length)
            assert.deepEqual(
              building.levels.map((level) => level.index),
              entity.levels,
              entity.id,
            )
          for (const level of building.levels) {
            assert.equal(level.group.parent, model)
            assert.equal(level.interior.parent, level.group)
            assert.equal(level.roofGroup.parent, level.group)
            assert.ok(level.height > 0)
          }
        }
        for (const spec of recipe.props) {
          const model = buildProps(spec, context)
          assert.ok(model.children.length)
          assert.ok(model.children.every((node) => node.isInstancedMesh && node.count === spec.items.length))
          root.add(model)
        }
        root.add(buildTerrainAndWater(recipe, context))
        for (const callback of callbacks) {
          callback(0.016, 1.7)
          motions.add(callback.kind)
        }
        root.updateMatrixWorld()
        root.traverse((node) => {
          if (node.geometry) {
            node.geometry.computeBoundingSphere()
            assert.ok(Number.isFinite(node.geometry.boundingSphere.radius), recipe.id)
          }
        })
        const facade = library.facadeMaterial(35)
        const materials = [...Object.values(library.mats), facade]
        const snapshot = () => materials.map((mat) => [mat.color.toArray(), mat.emissive.toArray(), mat.emissiveIntensity, mat.map?.uuid, mat.emissiveMap?.uuid, mat.transparent, mat.opacity, mat.depthWrite])
        library.updateTheme('day')
        const day = snapshot()
        const fixtures = ['lamp', 'beaconGreen', 'beaconCyan', 'beaconAmber', 'display'].map(name => library.mats[name])
        assert.ok(fixtures.every(mat => mat.emissiveIntensity <= 0.1 && !mat.wireframe))
        library.updateTheme('night')
        assert.equal(library.mats.beaconGreen.emissive.getHexString(), '34d399')
        assert.ok(library.mats.display.emissiveIntensity >= 2.4 && library.mats.display.emissiveIntensity <= 3)
        assert.ok(library.mats.glassRoof.opacity < 0.3 && library.mats.glassRoof.emissiveIntensity <= 0.24)
        assert.equal(library.mats.glassRoof.emissive.getHexString(), '38bdf8')
        assert.ok(library.mats.terrain.color.equals(new THREE.Color('#ffffff').multiplyScalar(0.46).lerp(new THREE.Color('#233e63'), 0.22)))
        assert.ok(library.mats.lamp.emissiveIntensity >= 3.5 && facade.emissiveIntensity >= 1.8)
        library.updateTheme('blueprint')
        assert.ok(fixtures.every(mat => mat.emissiveIntensity === 0 && mat.wireframe))
        assert.equal(facade.color.getHexString(), '0f3b82')
        assert.ok(facade.transparent)
        root.traverse((node) => {
          if (node.userData.blueprint) assert.equal(node.visible, !node.userData.selection)
        })
        library.updateTheme('day')
        assert.deepEqual(snapshot(), day)
        assert.ok(facade.map?.isCanvasTexture)
        root.traverse((node) => {
          if (node.userData.blueprint) assert.equal(node.visible, false)
        })
      } finally {
        disposeGeometry(root)
        library.dispose()
      }
    }
    assert.ok(SCENE_RECIPES.flatMap((recipe) => recipe.dynamics).every((name) => motions.has(name)))
  } finally {
    if (previous === undefined) delete globalThis.document
    else globalThis.document = previous
  }
})

test('3D markers survive theme, distance, status and cluster changes without losing their floor binding', (context) => {
  const element = () => ({ style: { setProperty() {} }, setAttribute() {}, append() {}, remove() {} })
  const previous = globalThis.document
  globalThis.document = { createElement: element, createElementNS: element }
  context.after(() => { if (previous) globalThis.document = previous; else delete globalThis.document })
  const scene = new THREE.Scene(), camera = new THREE.PerspectiveCamera(), surfaceCalls = []
  const layer = createPinLayer({ scene, callbacks: {}, surfaceAt: (...args) => {
    surfaceCalls.push(args); return { height: args[3] ? 28 : 3, floorIndex: args[2] }
  } })
  context.after(() => layer.dispose())
  const pins = [
    { deviceId: 'main', x: 420, y: 310, floorIndex: 1 },
    { deviceId: 'sub', parentDeviceId: 'main', x: 550, y: 345, floorIndex: 1 },
    { deviceId: 'off', parentDeviceId: 'main', x: 520, y: 240, floorIndex: 1, onlineStatus: 'OFFLINE' },
  ]
  layer.setPins({ pins, selectedId: 'main', subLinks: [{ id: 'main->sub', online: true }, { id: 'main->off', online: false }] })
  const root = scene.children[0], [main, sub, off] = root.children.filter(node => node.isGroup)
  const part = (group, role) => group.children.find(node => node.material?.userData.role === role)
  const beam = part(main, 'beam'), alpha = beam.geometry.attributes.color
  assert.equal(alpha.itemSize, 4)
  assert.equal(Math.min(...alpha.array), 0); assert.equal(Math.max(...alpha.array), 1)
  assert.ok(beam.scale.y >= 18 && part(sub, 'beam').scale.y <= 16)
  assert.ok(part(main, 'selection') && !part(sub, 'selection'))
  assert.ok(main.position.y > 28 && surfaceCalls.every(call => call[2] === 1 && call[3]))
  const night = beam.material.color.clone()
  assert.ok(Math.max(...night.toArray()) > 1 && beam.material.blending === THREE.AdditiveBlending)
  for (const id of ['day', 'blueprint']) {
    layer.setTheme(id); assert.equal(beam.material.blending, THREE.NormalBlending)
  }
  layer.setTheme('night'); assert.ok(beam.material.color.equals(night))
  const links = root.children.filter(node => node.geometry?.type === 'TubeGeometry')
  assert.equal(links.length, 2)
  const dashed = links[1].geometry
  assert.equal(dashed.index.count, dashed.parameters.tubularSegments * dashed.parameters.radialSegments * 3)
  const sparks = root.children.filter(node => node.material?.userData.role === 'spark')
  assert.equal(sparks.length, 3)
  camera.position.copy(main.position); layer.update(0, camera)
  const near = main.scale.x, start = sparks[0].position.clone(), offlineRing = part(off, 'outer')
  const offlineScale = offlineRing.scale.x, offlineAlpha = offlineRing.material.opacity
  camera.position.z += 900; layer.update(0.5, camera)
  assert.ok(main.scale.x > near && !sparks[0].position.equals(start))
  assert.ok(part(main, 'inner').scale.x > 2.9 && part(main, 'outer').scale.x < 4.5)
  assert.equal(offlineRing.scale.x, offlineScale); assert.equal(offlineRing.material.opacity, offlineAlpha)
  layer.setLevel(1); assert.equal(surfaceCalls.at(-1)[3], false)
  layer.setPins({ pins, selectedId: 'sub', clusters: [{ clusterId: 'pair', count: 2, x: 500, y: 300, pins: pins.slice(0, 2) }] })
  const cluster = root.children[0]
  assert.equal(part(cluster, 'beam').material.userData.color, '#34d399')
  assert.ok(part(cluster, 'beam').scale.x > beam.scale.x && part(cluster, 'selection'))
  layer.reset(); assert.equal(root.children.length, 0)
})
