import assert from 'node:assert/strict'
import { createHash } from 'node:crypto'
import { readFileSync } from 'node:fs'
import test from 'node:test'
import * as THREE from 'three'
import { proEnglish } from '../src/i18n/proEnglish.js'
import { BIM_TEMPLATES } from '../src/utils/bimTemplateCatalog.mjs'
import { getInspection } from '../src/utils/bim3d/inspections/catalog.mjs'
import { inspectionZoom, locateInspection } from '../src/utils/bim3d/inspections/stage.js'
import { createMaterialLibrary } from '../src/utils/bim3d/materials.js'
import { parkingPlan } from '../src/utils/bim3d/landscaping.js'
import { emptyBays } from '../src/utils/bim3d/primitives/parking.js'
import { railContext } from '../src/utils/bim3d/primitives/railways.js'
import { stationDrives } from '../src/utils/bim3d/forecourt.js'
import { surroundingKind } from '../src/utils/bim3d/environment.js'
import { pierConnection } from '../src/utils/bim3d/primitives/riverfront.js'
import { buildSceneFromTemplate } from '../src/utils/bim3d/sceneBuilder.js'

test('each template has a translated, pickable station, distinct activity and local illustration', () => {
  const actions = new Set(), pictures = new Set()
  for (const { id, recipe } of BIM_TEMPLATES) {
    const entry = getInspection(id)
    assert.ok(entry && recipe.entities.some(m => m.id === entry.entityId && m.pickable), id)
    for (const phrase of [entry.work, entry.detail, entry.back]) assert.ok(proEnglish[phrase], id + ' ' + phrase)
    assert.notEqual(entry.work, entry.detail)
    actions.add(entry.action)
    const webp = readFileSync(new URL('../public/bim-assets/' + entry.image, import.meta.url))
    assert.equal(webp.toString('ascii', 8, 12), 'WEBP', id)
    pictures.add(createHash('sha256').update(webp).digest('hex'))
  }
  assert.equal(actions.size, BIM_TEMPLATES.length)
  assert.equal(pictures.size, BIM_TEMPLATES.length)
  assert.equal(getInspection('missing'), null)
  assert.equal(getInspection('constructor'), null)
})

test('each card has its own three-frame WebP without fetching the full illustration', () => {
  const strips = new Set()
  for (const { id } of BIM_TEMPLATES) {
    const data = readFileSync(new URL('../public/bim-assets/gallery/' + id + '.webp', import.meta.url))
    assert.equal(data.toString('ascii', 0, 4), 'RIFF', id)
    assert.equal(data.toString('ascii', 8, 12), 'WEBP', id)
    const tag = data.toString('ascii', 12, 16)
    assert.ok(['VP8 ', 'VP8X'].includes(tag), id)
    const dimensions = tag === 'VP8X' ? [1 + data.readUIntLE(24, 3), 1 + data.readUIntLE(27, 3)]
      : [data.readUInt16LE(26) & 0x3fff, data.readUInt16LE(28) & 0x3fff]
    assert.deepEqual(dimensions, [480, 3 * 288], id)
    strips.add(createHash('sha256').update(data).digest('hex'))
  }
  assert.equal(strips.size, BIM_TEMPLATES.length)
})

test('vehicles match decks or clear loading bays without modifying the template or user placements', () => {
  for (const { id, recipe } of BIM_TEMPLATES) {
    if (recipe.mode === 'cutaway') continue
    const vehicles = ['parkedTrucks', 'cars', 'aircraft', 'fireTrucks', 'ambulances']
    if (!recipe.props.some(p => vehicles.includes(p.type))) continue
    const snapshot = structuredClone(recipe.props)
    const { props, lots } = parkingPlan(recipe, surroundingKind(recipe))
    assert.deepEqual(recipe.props, snapshot, id)
    for (const [i, p] of props.entries()) {
      if (!vehicles.includes(p.type)) continue
      assert.equal(p.items.length, snapshot[i].items.length)
      for (const [j, point] of p.items.entries()) {
        assert.ok(Number.isFinite(point.y), id + ' ' + p.type)
        if (snapshot[i].items[j].y != null) assert.deepEqual(point, snapshot[i].items[j], id)
      }
    }
    for (const lot of lots) for (const p of lot.items) {
      assert.ok(Math.abs(p.x - lot.x) < lot.w / 2 && Math.abs(p.z - lot.z) < lot.d / 2, id)
      assert.equal(p.y, 0.057)
    }
  }
})

test('rail platforms and depot connections follow actual gaps, with no links to rotated custom buildings', () => {
  const entities = id => BIM_TEMPLATES.find(t => t.id === id).recipe.entities
  const station = entities('transport-hub-02')
  const tracks = station.filter(e => e.type === 'rail_track_train')
  assert.equal(tracks.length, 3)
  for (const e of tracks) {
    const { platform, line } = railContext(e, station)
    assert.ok(platform > 4 && platform <= 11)
    assert.equal(line, tracks.indexOf(e))
  }
  const depot = entities('transport-hub-10')
  const fan = depot.find(e => e.type === 'rail_depot_fan')
  const lead = depot.find(e => e.type === 'rail_track_train')
  const shed = depot.find(e => e.type === 'arch_factory')
  const plan = railContext(fan, depot)
  assert.deepEqual(plan.inlet, [lead.x + lead.params.w / 2 - fan.x, lead.z - fan.z])
  assert.equal(plan.shed.x, shed.x - shed.params.w / 2 - fan.x)
  assert.equal(railContext(fan, [fan, lead, { ...shed, rot: Math.PI / 2 }]).shed, undefined)
  assert.deepEqual(railContext({ ...fan, rot: Math.PI / 2 }, depot), {})
})

test('parking stripes stop at a crossing, and both station lanes require clearance', () => {
  const row = [0, 20, 40].map(x => ({ x, z: 2, rot: -Math.PI / 2 }))
  const lot = { items: row, width: 5, length: 9 }
  const site = { blocked: () => false, routes: [{ gap: x => Math.abs(x - 10) - 3 }] }
  assert.deepEqual(emptyBays(lot, site).map(p => p.x), [25, 30, 35])
  assert.deepEqual(emptyBays({ ...lot, truck: true }, site), [])
  const lanes = []
  const drive = { x: 2, z: 10, width: 95, run: 27, random: () => 0.6,
    routes: [{ gap: () => -1, uz: 0, w: 9 }], path: (...args) => lanes.push(args) }
  const kit = { box: () => new THREE.Object3D(), mesh: () => new THREE.Object3D(), cyl() {} }
  assert.equal(stationDrives(kit, { ...drive, clear: x => x < 10 }), false)
  assert.equal(lanes.length, 0)
  assert.equal(stationDrives(kit, { ...drive, clear: () => true }), true)
  const openings = lanes.filter(lane => lane.at(-1) === 'asphalt')
  assert.equal(openings.length, 2)
  assert.ok(openings[0][0] < 0 && openings[1][0] > 0 && openings.every(lane => lane[3] === 32.5))
})

test('pier openings follow stable model ids and only an adjacent station creates a gap', () => {
  const pier = { id: 'pier', type: 'water_gauge_station', params: { d: 10 }, x: 4, z: 13 }
  const walk = { id: 'walk', type: 'levee_promenade', params: { w: 70, d: 12 }, x: -2, z: 0 }
  assert.deepEqual(pierConnection({ ...walk }, [pier, walk]), { bridgeX: 6 })
  assert.deepEqual(pierConnection({ ...pier }, [pier, walk]), { landingZ: -7 })
  assert.equal(pierConnection(walk, [walk, { ...pier, x: 147 }]), undefined)
  assert.equal(pierConnection(pier, [pier]), undefined)
})

function verifyShots(station, id) {
  const wide = station.pose('work', 16 / 9)
  const tight = station.pose('detail', 16 / 9)
  assert.ok(wide.position.distanceTo(tight.position) > 0.1, id)
  for (const [mode, pose] of [['work', wide], ['detail', tight]]) {
    const { position, target } = station.pose(mode, 0.79)
    assert.ok(target.toArray().every(Number.isFinite) && position.toArray().every(Number.isFinite), id)
    assert.ok(target.distanceTo(pose.target) < 1e-4, id)
    assert.ok(position.distanceTo(target) > pose.position.distanceTo(pose.target), id)
  }
}

function verifyPortraitView(station, section, id) {
  const ratio = 9 / 16
  const zoom = inspectionZoom(ratio)
  assert.equal(inspectionZoom(16 / 9), 1)
  assert.ok(zoom > 0 && zoom < 1)
  section.root.updateMatrixWorld(true)
  for (const mode of ['work', 'detail']) {
    const { position, target } = station.pose(mode, ratio)
    const axis = target.clone().sub(position)
    const distance = axis.length()
    // A ceiling can sit between camera and subject while all matrices
    // remain valid. Check the foreground of each initial line of sight.
    const cameraRay = new THREE.Raycaster(position, axis.normalize(), 0.032, distance * 0.38)
    const blocker = cameraRay.intersectObject(section.root, true)
      .find(({ object }) => object.visible && object.isMesh && !object.material.transparent)
    assert.ok(!blocker, id + ' ' + mode + ' blocked by ' + blocker?.object.name)
    const wide = station.pose(mode, 16 / 9)
    const wideDistance = wide.position.distanceTo(wide.target)
    assert.ok(distance * ratio / zoom >= wideDistance, id + ' ' + mode + ' clipped')
  }
}

test('offline glass replaces an uploaded fallback without reassigning its texture source', async t => {
  const saved = ['Image', 'document'].map(key => [key, globalThis[key]])
  globalThis.document = {}
  globalThis.Image = class {}
  t.after(() => {
    for (const [key, value] of saved) {
      if (value === undefined) delete globalThis[key]
      else globalThis[key] = value
    }
  })
  const texture = new THREE.Texture()
  t.mock.method(THREE.TextureLoader.prototype, 'loadAsync', async () => texture)
  const lib = createMaterialLibrary('day')
  try {
    const wall = lib.facadeMaterial(34, undefined, 12)
    const fallback = wall.map, source = fallback.source
    let disposed = 0
    fallback.addEventListener('dispose', () => { disposed++ })
    lib.updateTheme('blueprint')
    await lib.whenReady()
    assert.equal(wall.map, null)
    assert.equal(fallback.source, source)
    assert.equal(disposed, 1)
    lib.updateTheme('night')
    assert.notEqual(wall.map, fallback)
    assert.equal(wall.map.source, texture.source)
    assert.equal(wall.map.repeat.x, fallback.repeat.x * 2)
    assert.equal(wall.map.repeat.y, fallback.repeat.y * 2)
    const second = lib.facadeMaterial(34, undefined, 12)
    assert.equal(second.map.source, texture.source)
    assert.notEqual(second.map, wall.map)
    lib.releaseFacade(wall)
    assert.equal(disposed, 1)
  } finally {
    lib.dispose()
  }
})

test('inspections are lazy, animate in world space and preserve the scene and device targets', () => {
  const lib = createMaterialLibrary('day')
  try {
    for (const { id, recipe } of BIM_TEMPLATES) {
      const entry = getInspection(id)
      if (entry.action === 'pond') continue
      const scene = new THREE.Scene(), root = new THREE.Group()
      const anchor = new THREE.Group()
      anchor.userData = { entityId: entry.entityId, pickable: true }
      anchor.position.set(8, 5, -17)
      root.rotation.y = Math.PI / 3
      root.position.set(-3, 6, 9)
      root.add(anchor)
      scene.add(root)
      const ctx = { mats: lib.mats, themeId: 'day', quality: 'high', enableReflectiveWater: false }
      const site = { recipe, root, models: [new THREE.Group(), anchor], ctx }
      const station = locateInspection(site)
      assert.equal(station?.anchor, anchor, id)
      assert.ok(station.marker.every(Number.isFinite), id)
      assert.equal(scene.children.length, 1)
      assert.equal(anchor.children.length, 0)
      const section = station.open(scene)
      try {
        assert.ok(!root.visible && section.root.visible, id)
        assert.ok(section.root.position.distanceTo(anchor.getWorldPosition(new THREE.Vector3())) < 1e-4, id)
        verifyShots(station, id)
        verifyPortraitView(station, section, id)
        assert.ok(section.animators.length > 1, id)
        for (const [i, theme] of ['day', 'night', 'blueprint'].entries()) {
          section.paint(theme, new THREE.Vector3(0, 1, 0))
          section.update(0.05, 2.46 * i, new THREE.PerspectiveCamera())
          section.root.updateMatrixWorld(true)
          section.root.traverseVisible(mesh => {
            if (!mesh.isMesh) return
            assert.ok(mesh.geometry.attributes.position.count && mesh.material, id)
            assert.ok(mesh.matrixWorld.elements.every(Number.isFinite), id + ' ' + mesh.name)
          })
        }
        station.close()
        assert.ok(root.visible && !section.root.visible)
        assert.equal(station.open(scene), section)
        station.close()
        assert.equal(site.models.length, 2)
        assert.equal(anchor.children.length, 0)
        anchor.userData.pickable = false
        assert.equal(locateInspection(site), null, id)
        site.models.pop()
        assert.equal(locateInspection(site), null, id)
      } finally {
        station.dispose()
      }
      assert.equal(section.animators.length, 0)
      assert.deepEqual(scene.children, [root])
    }
  } finally {
    lib.dispose()
  }
})

test('the original pond cameras still focus on the live pond and require no separate stage', () => {
  const site = buildSceneFromTemplate(BIM_TEMPLATES.find(t => t.id === 'smart-agri-02'))
  try {
    site.models.reverse()
    const station = locateInspection(site)
    assert.equal(station.entry.image, 'pond-inspection.webp')
    assert.equal(station.open, undefined)
    assert.ok(station.anchor.isObject3D)
    verifyShots(station, 'pond')
    assert.equal(site.root.visible, true)
  } finally {
    site.dispose()
  }
})
