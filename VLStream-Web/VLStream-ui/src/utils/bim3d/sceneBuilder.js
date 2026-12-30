import * as THREE from 'three'
import { solarPlot } from './primitives/campus.js'
import { createMaterialLibrary } from './materials.js'
import { buildEntity, buildProps, buildTerrainAndWater, disposeGeometry } from './primitives/index.js'
import { buildSurroundingContext, surroundingKind } from './environment.js'
import { createParticleEmitter } from './particleSystem.js'
import { buildLandscaping, parkingPlan } from './landscaping.js'
import { resolveWorkSite } from './inspections/workSites.js'
import { mountActivity } from './inspections/onSite.js'

function openUndergroundFootprints(terrain, entities) {
  const basements = entities.filter(entity => entity.params.baseY < 0)
  if (!basements.length) return
  terrain.traverse(mesh => {
    if (!mesh.userData.siteGround) return
    const geometry = mesh.geometry, vertices = geometry.attributes.position, indices = geometry.index.array, kept = []
    for (let offset = 0; offset < indices.length; offset += 3) {
      const [first, second, third] = indices.subarray(offset, offset + 3)
      const centerX = (vertices.getX(first) + vertices.getX(second) + vertices.getX(third)) / 3
      const centerZ = (vertices.getZ(first) + vertices.getZ(second) + vertices.getZ(third)) / 3
      if (!basements.some(({ x, z, rot, params }) => {
        const dx = centerX - x, dz = centerZ - z, cos = Math.cos(rot), sin = Math.sin(rot)
        return Math.abs(dx * cos - dz * sin) < params.w / 2 && Math.abs(dx * sin + dz * cos) < params.d / 2
      })) kept.push(first, second, third)
    }
    geometry.setIndex(kept)
  })
}

export function applyBuildingLevel(building, index) {
  const { levels, proxy, outline } = building
  for (const level of levels) {
    level.group.visible = index == null || level.index <= index
    level.roofGroup.visible = (index == null || level.index < index) && level.roofDefault
    level.interior.visible = level.index === index || level.interiorDefault
  }
  const visible = levels.filter(level => level.group.visible)
  const fullHeight = proxy.geometry.parameters.height
  const height = index == null || !levels.length ? fullHeight : visible.reduce((top, level) => Math.max(top, level.bottom + level.height), 0)
  for (const node of [proxy, outline]) { node.position.y = height / 2; node.scale.y = height / fullHeight }
  proxy.visible = height > 0
  return height
}

export function buildSceneFromTemplate(templateOrRecipe, options = {}) {
  const { themeId = 'night', quality = 'high', lib = null, sunDir } = options
  const recipe = templateOrRecipe.recipe ?? templateOrRecipe
  const library = lib ?? createMaterialLibrary(themeId)
  const root = new THREE.Group(), buildings = [], animators = [], facades = []
  const ctx = { mats: library.mats, themeId, quality, sunDir, surroundingKind: surroundingKind(recipe),
    workSite: resolveWorkSite(recipe),
    industryId: recipe.industryId, solarPlot: solarPlot(recipe),
    enableReflectiveWater: options.enableReflectiveWater ?? (quality !== 'low' && typeof document !== 'undefined' && !lib),
    explicitParticles: Array.isArray(recipe.particles) && !recipe.additiveParticles, registerFacade: mat => facades.push(mat), addAnimator: fn => animators.push(fn) }
  const pickMaterial = new THREE.MeshBasicMaterial({ visible: false })
  if (ctx.surroundingKind === 'studio') {
    // Start below the lowest cut plane. A terrain cutout snapped to four-metre
    // grid triangles leaves jagged teeth around rotated platforms and garages.
    ctx.studioBase = Math.min(0, ...recipe.entities.map(e => e.params.baseY || 0)) - 2.1
  }
  let disposed = false
  function dispose() {
    if (disposed) return
    disposed = true
    disposeGeometry(root)
    pickMaterial.dispose()
    if (lib) for (const mat of facades) lib.releaseFacade?.(mat)
    facades.length = 0
    if (!lib) library.dispose()
    animators.length = 0
  }
  try {
    ctx.parking = parkingPlan(recipe, ctx.surroundingKind)
    const terrain = buildTerrainAndWater(recipe, ctx)
    root.add(terrain)
    if (ctx.surroundingKind !== 'studio') openUndergroundFootprints(terrain, recipe.entities)
    root.add(buildSurroundingContext(recipe, ctx))
    const landscaping = buildLandscaping(recipe, ctx)
    root.add(landscaping)
    for (const structure of recipe.scenery || []) root.add(buildEntity({ ...structure, pickable: false }, ctx, recipe))
    for (const spec of recipe.particles || []) root.add(createParticleEmitter(spec.kind ?? spec.type, spec, ctx))
    const models = recipe.entities.map(entity => {
      const model = buildEntity(entity, ctx, recipe)
      root.add(model)
      if (entity.pickable && !model.userData.buildingData) {
        const { w, d, h } = entity.params
        const proxy = new THREE.Mesh(new THREE.BoxGeometry(w, h, d), pickMaterial)
        const outline = library.makeBlueprintOutline(proxy.geometry, '#facc15')
        proxy.position.y = h / 2
        outline.position.copy(proxy.position)
        outline.userData.selection = true
        outline.visible = false
        model.add(proxy, outline)
        model.userData.buildingData = { buildingId: entity.id, label: entity.label, levels: [], proxy, outline }
      }
      return model
    })
    for (const prop of ctx.parking.props) {
      if (prop.exteriorOnly && ctx.surroundingKind === 'studio') continue
      root.add(buildProps(prop, ctx))
    }
    if (recipe.mode === 'cutaway') {
      for (const level of models[0]?.userData.buildingData?.levels || []) {
        level.roofGroup.visible = false
        level.interior.visible = true
      }
    }
    root.traverse(node => {
      const data = node.userData.buildingData
      if (!data) return
      data.proxy.visible = true
      data.proxy.material = pickMaterial
      for (const level of data.levels) {
        level.roofDefault = level.roofGroup.visible
        level.interiorDefault = level.interior.visible
      }
      buildings.push(data)
    })
    const work = mountActivity(ctx, models)
    return { root, lib: library, ctx, recipe, terrain, landscaping, models, buildings, animators, work, dispose }
  } catch (error) {
    dispose()
    throw error
  }
}
