import test from 'node:test'
import assert from 'node:assert/strict'
import { BIM_TEMPLATES } from '../src/utils/bimTemplateCatalog.mjs'
import { applyBimTemplatePatch, buildTemplateSnapshot, deriveTemplateFromRecipe } from '../src/utils/bim3d/bimTemplatePatch.mjs'
import { buildSceneFromTemplate } from '../src/utils/bim3d/sceneBuilder.js'
import { placeDevicesOnBimTemplate } from '../src/utils/bimAutoPlacement.mjs'
import { restoredMessages } from '../src/utils/videoSquareScenes.mjs'

const base = BIM_TEMPLATES[0]
const tower = { type: 'glass_tower', label: '展示楼', x: 21, z: 15, w: 22, d: 14, h: 40, baseY: 3, params: { helipad: true } }
const devices = Array.from({ length: 48 }, (_, index) => ({
  deviceId: `device-${index}`, deviceName: `设备${index}`, category: index % 3 ? 'SENSOR' : 'VIDEO',
  isVideoDevice: index % 3 === 0, parentDeviceId: index % 3 === 2 ? `device-${index - 1}` : null,
  url: 'rtsp://private', token: 'sensitive', videoDevice: { password: 'sensitive' }, shadowReported: { key: 'sensitive' }
}))
const patch = ops => applyBimTemplatePatch(base, { format: 'bim-template-patch-v1', title: '展示园区', summary: '增加展示楼', ops })

test('empty patches are identity operations and all 110 recipes reproduce factory floors, zones and slots', () => {
  assert.equal(BIM_TEMPLATES.length, 110)
  for (const template of BIM_TEMPLATES) {
    for (const empty of [null, {}, { ops: [] }, { ops: 'invalid' }]) {
      const result = applyBimTemplatePatch(template, empty)
      assert.equal(result.template, template)
      assert.deepEqual(result, { template, customized: false, stylePreset: null, view: null, title: template.name, summary: '' })
    }
    const derived = deriveTemplateFromRecipe(template, template.recipe)
    assert.deepEqual(derived, template)
    assert.notEqual(derived.recipe.entities[0].params, template.recipe.entities[0].params)
    const adjusted = applyBimTemplatePatch(template, { ops: [{ op: 'set_theme', stylePreset: 'day' }] })
    assert.equal(placeDevicesOnBimTemplate({ template: adjusted.template, devices }).placedCount, devices.length)
    assert.ok(Buffer.byteLength(JSON.stringify(buildTemplateSnapshot(derived, { devices }))) < 24 * 1024)
  }
})

test('ordered entity changes, floors, metadata, camera and theme are isolated from the original catalog', () => {
  const original = structuredClone(BIM_TEMPLATES)
  const ops = [
    { op: 'set_theme', stylePreset: 'day' },
    { op: 'set_meta', name: '园区二期', heroLabel: '展示中心', id: 'fake', industryId: 'fake' },
    { op: 'update_palette', buildingTint: '#12ABef', accent: '#102030', glow: 'red' },
    { op: 'add_entity', entity: tower },
    { op: 'update_entity', matchLabel: tower.label, patch: { h: 16, params: { taper: 0.9 } } },
    { op: 'update_entity', id: base.recipe.entities[0].id, patch: { x: 44, label: '主楼' } },
    { op: 'remove_entity', id: base.recipe.entities[1].id },
    { op: 'update_levels', levels: [{ label: '首层', elevation: 0 }, { label: '中庭', elevation: 3 }, { label: '顶楼', elevation: 19 }] },
    { op: 'set_camera', preset: 'orbit', pos: [80, 32, 80], target: [21, 6, 15] },
    { op: 'set_view', cameraPreset: 'orbit', activeFloorIndex: 1, focusEntity: '主楼' }
  ]
  const result = patch(ops)
  const { template, view, stylePreset, title, summary } = result
  const { recipe, slots } = template
  assert.ok(result.customized)
  assert.deepEqual([template.id, template.industryId, template.name, template.heroLabel], [base.id, base.industryId, '园区二期', '展示中心'])
  assert.deepEqual([title, summary, stylePreset], ['展示园区', '增加展示楼', 'day'])
  assert.deepEqual(recipe.palette, { ...base.recipe.palette, accent: '#102030', buildingTint: '#12ABef' })
  assert.equal(recipe.entities[0].x, 44)
  assert.ok(!recipe.entities.some(entity => entity.id === base.recipe.entities[1].id))
  const added = recipe.entities.at(-1)
  assert.ok(added.id && added.id === patch(ops).template.recipe.entities.at(-1).id)
  assert.deepEqual(added.levels, [1])
  assert.deepEqual(added.params, { w: 22, d: 14, h: 16, baseY: 3, helipad: true, taper: 0.9 })
  assert.ok(slots.some(slot => slot.zoneLabel === tower.label && slot.floorIndex === 1))
  assert.equal(new Set(slots.map(slot => slot.slotId)).size, slots.length)
  assert.deepEqual(view, { cameraPreset: 'orbit', activeFloorIndex: 1, focusEntity: '主楼' })
  assert.deepEqual(recipe.camera.orbit.pos, [80, 32, 80])
  assert.equal(recipe.camera.orbit.autoRotateSpeed, base.recipe.camera.orbit.autoRotateSpeed)
  const overrides = { 'device-0': { x: 235, y: 146, floorIndex: 1, zoneLabel: '手动' } }
  const placement = placeDevicesOnBimTemplate({ template, devices, overrides })
  assert.equal(placement.placedCount, devices.length)
  assert.equal(placement.pins[0].placementMode, 'OVERRIDE')
  assert.equal(placement.pins[0].zoneLabel, '手动')
  assert.ok(placement.subLinks.length > 0)
  assert.deepEqual(BIM_TEMPLATES, original)
})

test('terrain, water, road, props and additive particles build with native emitters and support removal', () => {
  const ops = [
    { op: 'update_terrain', type: 'hills' },
    { op: 'add_water', water: { kind: 'lake', x: -90, z: 30, w: 41, d: 33, level: 0.2 } },
    { op: 'add_road', road: { x1: 0, z1: 75, x2: 80, z2: 96, traffic: true, w: 8 } },
    { op: 'add_props', props: { type: 'streetLights', x: 1, z: 66, columns: 4, rows: 2, spacingX: 7, spacingZ: -12 } },
    { op: 'add_particle', particle: { kind: 'flare_steam', x: 2, y: 9, z: 3 } }
  ]
  const { template } = patch(ops)
  const { recipe } = template
  assert.equal(recipe.terrain.type, 'hills')
  assert.equal(recipe.terrain.water.at(-1).level, 0.2)
  assert.equal(recipe.roads.at(-1).traffic, true)
  assert.equal(recipe.props.at(-1).items.length, 8)
  assert.deepEqual(recipe.props.at(-1).items.at(-1), { x: 22, z: 54, rot: 0 })
  const scene = buildSceneFromTemplate(template, { quality: 'low' })
  try {
    assert.ok(scene.animators.some(animator => animator.kind === 'flare_steam'))
    assert.ok(scene.animators.some(animator => animator.kind === 'fountain_jet'))
  } finally { scene.dispose() }
  const removed = patch([...ops,
    { op: 'remove_water', index: recipe.terrain.water.length - 1 }, { op: 'remove_road', index: recipe.roads.length - 1 },
    { op: 'remove_props', index: recipe.props.length - 1 }, { op: 'remove_particle', kind: 'flare_steam' }
  ]).template.recipe
  assert.deepEqual(removed.terrain.water, base.recipe.terrain.water)
  assert.deepEqual(removed.roads, base.recipe.roads)
  assert.deepEqual(removed.props, base.recipe.props)
  assert.deepEqual(removed.particles, [])
})

test('bad types, duplicate labels and malformed operations cannot corrupt the 3D recipe', () => {
  const { template, stylePreset } = patch([
    null, {}, { op: 'unknown' }, { op: 'add_entity', entity: { type: 'constructor' } },
    { op: 'update_entity', matchLabel: '总部主塔', patch: { type: 'fake', x: 80 } },
    { op: 'add_props', props: { type: '__proto__' } }, { op: 'add_particle', particle: { kind: 'invalid' } },
    { op: 'remove_props', type: null }, { op: 'remove_water', type: 'lava' }, { op: 'remove_road', index: -1 },
    { op: 'update_terrain', type: 'fake' }, { op: 'add_water', water: { kind: 'lava' } },
    { op: 'set_theme', stylePreset: 'constructor' }, { op: 'set_camera', preset: 'overview', pos: [0, NaN, 0] },
    { op: 'add_entity', entity: { ...tower, label: '总部主塔', x: 999, z: -1111, w: 1, d: 300, h: 500, baseY: -30 } },
    { op: 'remove_entity', matchLabel: '总部主塔' }
  ])
  const { recipe } = template
  assert.equal(stylePreset, null)
  assert.deepEqual(recipe.terrain, base.recipe.terrain)
  assert.deepEqual(recipe.entities.slice(0, -1), base.recipe.entities)
  assert.deepEqual(recipe.props, base.recipe.props)
  assert.deepEqual(recipe.roads, base.recipe.roads)
  assert.deepEqual(recipe.camera, base.recipe.camera)
  assert.equal(recipe.particles, undefined)
  const { x, z, params } = recipe.entities.at(-1)
  assert.deepEqual([x, z, params.w, params.d, params.h, params.baseY], [185, -112, 3, 180, 160, -20])
  buildSceneFromTemplate(template, { quality: 'low' }).dispose()
})

test('deleting the last entity and disjoint floor edits cannot strand devices', () => {
  const { template } = patch([...base.recipe.entities.map(({ label }) => ({ op: 'remove_entity', matchLabel: label })),
    { op: 'update_levels', levels: [{ label: '高层', elevation: 99 }] }])
  assert.equal(template.recipe.entities.length, 1)
  assert.equal(placeDevicesOnBimTemplate({ template, devices }).placedCount, devices.length)
  assert.equal(applyBimTemplatePatch(base, { templateId: 'other', ops: [{ op: 'set_meta', name: 'other' }] }).template, base)
})

test('snapshot is bounded by UTF-8 bytes and only exposes safe scene data and 24 device labels', () => {
  const { template } = patch([{ op: 'add_entity', entity: { ...tower, params: { secret: 'private', url: 'https://private', variant: 'token-private' } } }])
  const snapshot = buildTemplateSnapshot(template, { stylePreset: 'blueprint', devices: [{ deviceName: 'rtsp://private?token=value' }, ...devices] })
  assert.equal(snapshot.stylePreset, 'blueprint')
  assert.equal(snapshot.devicesSummary.length, 24)
  assert.deepEqual(snapshot.devicesSummary[1], { name: '设备0', category: 'VIDEO' })
  assert.equal(snapshot.entities.at(-1).w, tower.w)
  assert.ok(snapshot.props.every(group => !('items' in group)))
  assert.doesNotMatch(JSON.stringify(snapshot), /private|sensitive|token|secret|password|deviceId|videoDevice|shadowReported|url|:\/\//i)
  template.recipe.entities = Array.from({ length: 120 }, () => ({ ...template.recipe.entities[0], label: '超'.repeat(140) }))
  assert.ok(Buffer.byteLength(JSON.stringify(buildTemplateSnapshot(template, { devices }))) < 24 * 1024)
})

test('template log preserves turn summaries, edit counts and model after an undo', () => {
  const messages = restoredMessages({ scene: { templateId: base.id, log: [
    { kind: 'generate', prompt: '加树', summary: '增加两排树', edit: 'patch', edits: 2, model: 'demo' }, { kind: 'undo' }
  ] } })
  assert.equal(messages[1].summary, '增加两排树')
  assert.deepEqual(messages[1].meta, { edit: 'patch', edits: 2, model: 'demo' })
  assert.equal(messages[2].role, 'system')
  const fallback = restoredMessages({ scene: { templateId: base.id, prompt: '加树', summary: '增加两排树', lastOpsCount: 2, generatedWith: 'demo' } })
  assert.deepEqual(fallback[1], messages[1])
})
