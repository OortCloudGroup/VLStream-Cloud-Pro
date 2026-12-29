import { BIM_THEMES, floorSlots } from '../bimTemplateCatalog.mjs'
import { deriveSceneGeometry, props as createPropGrid } from './sceneRecipes.mjs'
import { primitiveTypes, propTypes } from './primitives/index.js'

const terrains = ['flat', 'hills', 'valley', 'coast', 'river', 'mountain']
const waters = ['lake', 'river', 'sea']
const particles = ['spillway_cascade', 'aerator_splash', 'fountain_jet', 'flare_steam']
const cameras = ['overview', 'top', 'orbit']
const paletteKeys = ['ground', 'buildingTint', 'glow', 'accent']
const bounds = { x: [-185, 185], z: [-112, 112], w: [3, 240], d: [3, 180], h: [1, 160], baseY: [-20, 40], rot: [-360, 360] }
const isObject = value => !!value && typeof value === 'object' && !Array.isArray(value)
const bounded = (value, min, max, fallback) => Number.isFinite(value) ? Math.max(min, Math.min(max, value)) : fallback
const color = value => typeof value === 'string' && /^#[\da-f]{6}$/i.test(value)
const text = (value, size = 128) => typeof value === 'string' ? value.trim().slice(0, size) : ''
const theme = value => typeof value === 'string' && Object.hasOwn(BIM_THEMES, value) ? value : null

function dimensions(source, defaults) {
  return Object.fromEntries(Object.entries(defaults).map(([key, fallback]) => [key, bounded(source[key], ...bounds[key], fallback)]))
}

function normalizeLevels(levels) {
  if (!Array.isArray(levels)) return []
  return levels.slice(0, 64).map(level => Array.isArray(level) ? { label: level[0], elevation: level[1] } : level)
    .filter(level => Number.isFinite(level?.elevation))
    .sort((left, right) => left.elevation - right.elevation)
    .filter((level, index, all) => !index || level.elevation !== all[index - 1].elevation)
    .map(({ label, elevation }, index) => ({ index, label: text(label) || `${index + 1}F`, elevation }))
}

export function deriveTemplateFromRecipe(baseTemplate, recipe, metaOverride = {}) {
  const copy = structuredClone(recipe)
  const { id, industryId } = baseTemplate
  const name = text(metaOverride.name) || copy.name || baseTemplate.name
  const heroLabel = text(metaOverride.heroLabel) || copy.heroLabel || baseTemplate.heroLabel
  const accent = color(metaOverride.accent) ? metaOverride.accent : copy.accent
  const mode = ['cutaway', 'exterior'].includes(metaOverride.mode) ? metaOverride.mode : copy.mode
  const meta = { id, industryId, name, heroLabel, accent, mode }
  const structures = copy.entities?.length ? copy.entities : structuredClone(baseTemplate.recipe.entities)
  let levels = normalizeLevels(copy.levels)
  let geometry = deriveSceneGeometry(industryId, levels, structures)
  if (!geometry.zones.length) {
    levels = normalizeLevels([{ label: '1F', elevation: structures[0].params.baseY }, ...levels])
    geometry = deriveSceneGeometry(industryId, levels, structures)
  }
  const floors = levels.map(level => ({ ...level, zones: geometry.zones.filter(zone => zone.levelIndex === level.index) }))
  return { ...baseTemplate, ...meta, recipe: { ...copy, ...meta, levels, ...geometry }, floors, slots: floors.flatMap(floorSlots) }
}

const counts = ['barns', 'fans', 'tiers', 'pens', 'lanes', 'vessels', 'rows', 'columns', 'gates', 'paddles', 'docks',
  'bays', 'chargers', 'desks', 'flagpoles', 'lifts', 'cells', 'stalls', 'screens', 'robots', 'windows', 'racks', 'stackers',
  'tables', 'aisles', 'jetBridges', 'aircraft', 'pumps', 'turns', 'tracks', 'parasols', 'transformers', 'insulators',
  'storeys', 'blastDoors', 'drillWindows', 'spans', 'terraces', 'towers', 'roofFans']
const flags = ['helipad', 'cutaway', 'openRoof', 'windows', 'shadeNet', 'roofVents', 'curtain', 'enclosed', 'clock', 'sign',
  'containment', 'feedPipes', 'aquaticGrass', 'farmhouse', 'biofilter', 'drumFilter', 'walkway', 'curvedRows', 'deck',
  'dripLines', 'hotAirFurnace', 'corrugated']

function extraParams(params) {
  const result = {}
  if (!isObject(params)) return result
  for (const key of counts) if (Number.isInteger(params[key])) result[key] = bounded(params[key], 0, 64)
  for (const key of flags) if (typeof params[key] === 'boolean') result[key] = params[key]
  for (const key of ['variant', 'material', 'tankMaterial']) {
    if (publicText(params[key]) && /^[a-z0-9-]{1,32}$/i.test(params[key])) result[key] = params[key]
  }
  for (const key of ['taper', 'jetHeight', 'tilt', 'bridgeY', 'voidRatio']) {
    if (Number.isFinite(params[key])) result[key] = bounded(params[key], 0.1, ['taper', 'voidRatio'].includes(key) ? 1 : 100)
  }
  if (color(params.color)) result.color = params.color
  return result
}

function editEntity(recipe, operation, sequence) {
  const adding = operation.op === 'add_entity'
  const source = operation.entity ?? operation.patch ?? operation
  if (!isObject(source)) return
  const id = text(operation.id ?? source.id)
  const entities = recipe.entities
  const index = entities.findIndex(entity => id ? entity.id === id : entity.label === operation.matchLabel)
  if (!adding && index < 0) return
  if (!adding && !id && entities.some((item, other) => other !== index && item.label === operation.matchLabel)) return
  if (operation.op === 'remove_entity') {
    if (entities.length > 1) entities.splice(index, 1)
    return
  }
  const previous = adding ? null : entities[index]
  const type = source.primitive ?? source.type ?? previous?.type
  if (!primitiveTypes.includes(type)) return
  const params = { ...previous?.params, ...extraParams(source.params), ...dimensions({ ...source.params, ...source },
    previous ? { w: previous.params.w, d: previous.params.d, h: previous.params.h, baseY: previous.params.baseY } : { w: 24, d: 18, h: 12, baseY: 0 }) }
  const pose = dimensions(source, { x: previous?.x ?? 0, z: previous?.z ?? 0, rot: previous?.rot ?? 0 })
  const entity = { ...previous, type, label: text(source.label) || previous?.label || type, ...pose, params,
    pickable: adding ? source.pickable !== false : previous.pickable }
  if (!adding) {
    entities[index] = entity
    return
  }
  if (entities.length >= 48 || (id && (index >= 0 || cameras.includes(id) || Object.hasOwn(Object.prototype, id)))) return
  entity.id = id || `${recipe.id}-ai-${sequence + 1}`
  while (entities.some(item => item.id === entity.id)) entity.id += '-1'
  entities.push(entity)
}

function addProps(recipe, source) {
  if (!isObject(source) || recipe.props.length >= 48) return
  const type = source.prop ?? source.type
  if (!propTypes.includes(type)) return
  const { x, z } = dimensions(source, { x: 0, z: 0 })
  const columns = Math.round(bounded(source.columns, 1, 64, 1))
  const rows = Math.round(bounded(source.rows, 1, 64, 1))
  const grid = createPropGrid(type, x, z, columns, rows, bounded(source.spacingX, -370, 370, 0), bounded(source.spacingZ, -224, 224, 0))
  grid.items = grid.items.map(item => dimensions(item, { x, z, rot: 0 }))
  const last = grid.items.at(-1)
  grid.area = { x: (x + last.x) / 2, z: (z + last.z) / 2, w: Math.abs(x - last.x) + 4, d: Math.abs(z - last.z) + 4 }
  if (text(source.variant)) grid.variant = text(source.variant)
  recipe.props.push(grid)
}

function removeAt(list, operation, allowedKinds) {
  if (!list) return
  const { index } = operation
  const kind = operation.kind ?? operation.type ?? operation.prop
  if (['kind', 'type', 'prop'].some(key => Object.hasOwn(operation, key)) && !allowedKinds?.includes(kind)) return
  for (let position = list.length - 1; position >= 0; position--) {
    if (index !== undefined && position !== index) continue
    if (kind !== undefined && (list[position].kind ?? list[position].type) !== kind) continue
    list.splice(position, 1)
  }
}

function cameraPose(source, previous) {
  const pose = { ...previous }
  for (const key of ['pos', 'target']) {
    const vector = source?.[key]
    if (Array.isArray(vector) && vector.length === 3 && vector.every(Number.isFinite)) {
      delete pose.fit
      pose[key] = vector.map(value => bounded(value, -2000, 2000))
    }
  }
  return pose
}

function sceneView(source) {
  const view = {}
  const { cameraPreset, activeFloorIndex, focusEntity } = source
  if (cameras.includes(cameraPreset)) view.cameraPreset = cameraPreset
  if (activeFloorIndex === null || (Number.isInteger(activeFloorIndex) && activeFloorIndex >= 0)) view.activeFloorIndex = activeFloorIndex
  if (focusEntity === null || text(focusEntity)) view.focusEntity = text(focusEntity) || null
  return view
}

export function applyBimTemplatePatch(baseTemplate, patch) {
  if (!Array.isArray(patch?.ops) || !patch.ops.length || (patch.templateId && patch.templateId !== baseTemplate.id)) {
    return { template: baseTemplate, customized: false, stylePreset: null, view: null, title: baseTemplate.name, summary: '' }
  }
  const recipe = structuredClone(baseTemplate.recipe)
  let stylePreset = theme(patch.stylePreset), view = isObject(patch.view) ? sceneView(patch.view) : null
  for (const [sequence, operation] of patch.ops.entries()) {
    if (!isObject(operation)) continue
    switch (operation.op) {
      case 'set_theme':
        stylePreset = theme(operation.stylePreset ?? operation.theme ?? operation.value) ?? stylePreset
        break
      case 'set_meta': {
        const meta = operation.meta ?? operation
        if (text(meta.name)) recipe.name = text(meta.name)
        if (text(meta.heroLabel)) recipe.heroLabel = text(meta.heroLabel)
        if (['cutaway', 'exterior'].includes(meta.mode)) recipe.mode = meta.mode
        if (color(meta.accent)) recipe.accent = recipe.palette.accent = meta.accent
        break
      }
      case 'update_palette': {
        const palette = operation.palette ?? operation
        for (const key of paletteKeys) if (color(palette[key])) recipe.palette[key] = palette[key]
        if (color(palette.accent)) recipe.accent = palette.accent
        break
      }
      case 'add_entity': case 'update_entity': case 'remove_entity':
        editEntity(recipe, operation, sequence)
        break
      case 'update_levels': {
        const levels = normalizeLevels(operation.levels)
        if (levels.length) recipe.levels = levels.map(level => ({ ...level, elevation: bounded(level.elevation, -200, 1000) }))
        break
      }
      case 'update_terrain': {
        const type = operation.terrain?.type ?? operation.terrain ?? operation.type
        if (terrains.includes(type)) recipe.terrain.type = type
        break
      }
      case 'add_water': {
        const source = operation.water ?? operation
        const kind = source.kind ?? source.type
        if (!waters.includes(kind) || recipe.terrain.water.length >= 32) break
        const rect = dimensions(source, { x: 0, z: 0, w: 24, d: 16 })
        const body = { kind, ...rect, radius: Math.min(rect.w, rect.d) / 2 }
        if (Number.isFinite(source.level)) body.level = bounded(source.level, -200, 200)
        recipe.terrain.water.push(body)
        break
      }
      case 'remove_water': removeAt(recipe.terrain.water, operation, waters); break
      case 'add_road': {
        const source = operation.road ?? operation
        const start = dimensions({ x: source.x1, z: source.z1 }, { x: 0, z: 0 })
        const end = dimensions({ x: source.x2, z: source.z2 }, { x: 0, z: 0 })
        if ((start.x === end.x && start.z === end.z) || recipe.roads.length >= 64) break
        recipe.roads.push({ x1: start.x, z1: start.z, x2: end.x, z2: end.z, w: bounded(source.w, 3, 240, 6), traffic: source.traffic === true })
        break
      }
      case 'remove_road': removeAt(recipe.roads, operation); break
      case 'add_props': addProps(recipe, operation.props ?? operation); break
      case 'remove_props': removeAt(recipe.props, operation, propTypes); break
      case 'add_particle': {
        const source = operation.particle ?? operation
        const kind = source.kind ?? source.type
        if (!particles.includes(kind) || recipe.particles?.length >= 24) break
        if (!recipe.particles) { recipe.particles = []; recipe.additiveParticles = true }
        const emitter = { kind, ...dimensions(source, { x: 0, z: 0, w: 20, d: 20, h: 20 }), y: bounded(source.y, -200, 1000, 0) }
        if (color(source.color)) emitter.color = source.color
        if (Number.isFinite(source.count)) emitter.count = Math.round(bounded(source.count, 1, 4096))
        if (Number.isFinite(source.scale)) emitter.scale = bounded(source.scale, 0.1, 8)
        if (typeof source.flame === 'boolean') emitter.flame = source.flame
        recipe.particles.push(emitter)
        break
      }
      case 'remove_particle': removeAt(recipe.particles, operation, particles); break
      case 'set_camera': {
        const camera = operation.camera ?? operation
        const preset = operation.preset ?? 'overview'
        if (cameras.includes(preset)) recipe.camera[preset] = cameraPose(camera.overview ?? camera, recipe.camera[preset])
        break
      }
      case 'set_view': view = { ...view, ...sceneView(operation.view ?? operation) }; break
    }
  }
  const template = deriveTemplateFromRecipe(baseTemplate, recipe)
  return { template, customized: true, stylePreset, view, title: text(patch.title, 128) || template.name, summary: text(patch.summary, 1000) }
}

function publicText(value, size = 128) {
  return /(?:\w+:\/\/|www\.|data:|bearer\s|token|password|secret|api[_-]?key|密钥|密码|令牌|eyJ[\w-]+\.)/i.test(text(value)) ? '' : text(value, size)
}

function numericFields(source, keys) {
  return Object.fromEntries(keys.filter(key => Number.isFinite(source?.[key])).map(key => [key, source[key]]))
}

export function buildTemplateSnapshot(effectiveTemplate, { stylePreset, devices = [] } = {}) {
  const { recipe, id, industryId, industryName, name, heroLabel, mode } = effectiveTemplate
  const snapshot = {
    id, name: publicText(name), industryId, industryName: publicText(industryName), heroLabel: publicText(heroLabel), mode,
    stylePreset: theme(stylePreset) || 'night',
    palette: Object.fromEntries(paletteKeys.filter(key => color(recipe.palette[key])).map(key => [key, recipe.palette[key]])),
    terrain: { type: recipe.terrain.type, water: recipe.terrain.water.map(body => ({
      kind: body.kind, ...numericFields(body, ['x', 'z', 'w', 'd', 'level'])
    })) },
    levels: recipe.levels.map(level => ({ index: level.index, label: publicText(level.label), elevation: level.elevation })),
    entities: recipe.entities.map(entity => {
      const size = numericFields(entity.params, ['w', 'd', 'h', 'baseY'])
      return { id: publicText(entity.id), type: entity.type, label: publicText(entity.label),
        ...numericFields(entity, ['x', 'z', 'rot']), ...size, params: { ...size, ...extraParams(entity.params) } }
    }),
    roads: recipe.roads.map(road => ({ ...numericFields(road, ['x1', 'z1', 'x2', 'z2', 'w']), traffic: !!road.traffic })),
    props: recipe.props.map(group => ({ type: group.type, count: group.items.length, area: numericFields(group.area, ['x', 'z', 'w', 'd']) })),
    particles: (recipe.particles || []).map(item => ({ kind: item.kind ?? item.type, ...numericFields(item, ['x', 'y', 'z', 'w', 'd', 'h']) })),
    camera: { overview: cameraPose(recipe.camera.overview) },
    devicesSummary: devices.filter(Boolean).slice(0, 24).map(device => ({
      name: publicText(device.deviceName || device.name, 64), category: publicText(device.category, 32) || (device.isVideoDevice ? 'VIDEO' : 'OTHER')
    }))
  }
  const encoder = new TextEncoder()
  const oversized = () => encoder.encode(JSON.stringify(snapshot)).length >= 24 * 1024
  for (const list of [snapshot.devicesSummary, snapshot.props, snapshot.roads, snapshot.particles, snapshot.terrain.water, snapshot.levels, snapshot.entities]) {
    if (!oversized()) break
    while (list.length > 1 && oversized()) list.length = Math.ceil(list.length / 2)
  }
  return snapshot
}
