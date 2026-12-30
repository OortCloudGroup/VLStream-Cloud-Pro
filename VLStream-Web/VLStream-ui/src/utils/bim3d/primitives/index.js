import { buildings } from './buildings.js'
import { pierConnection } from './riverfront.js'
import { railContext } from './railways.js'
import { standOnDeck } from './parking.js'
import { industrial } from './industrial.js'
import { energy } from './energy.js'
import { transport } from './transport.js'
import { agriculture } from './agriculture.js'
import { interior } from './interior.js'
import { landscape } from './landscape.js'
import { safetyOps } from './safetyOps.js'

export const primitives = Object.freeze({
  ...buildings,
  ...industrial,
  ...energy,
  ...transport,
  ...agriculture,
  ...interior,
  ...landscape,
  ...safetyOps,
})
export const primitiveTypes = Object.freeze(Object.keys(primitives))
export function buildPrimitive(type, params, ctx) {
  const build = primitives[type]
  if (!Object.hasOwn(primitives, type)) throw new RangeError(`Unknown BIM primitive: ${type}`)
  return build(params, ctx)
}
function feedingEndpoint(source, buildings) {
  const barns = buildings.filter((candidate) =>
    ['pig_barn', 'layer_house', 'free_stall_barn'].includes(candidate.type),
  )
  if (!barns.length) return undefined
  return (x, z) => {
    const cosine = Math.cos(source.rot),
      sine = Math.sin(source.rot),
      wx = source.x + x * cosine + z * sine,
      wz = source.z - x * sine + z * cosine
    let closest = Infinity,
      point
    for (const barn of barns) {
      const c = Math.cos(barn.rot),
        s = Math.sin(barn.rot),
        dx = wx - barn.x,
        dz = wz - barn.z,
        localX = Math.max(-barn.params.w * 0.47, Math.min(barn.params.w * 0.47, dx * c - dz * s)),
        count = barn.params.barns || 1
      for (let index = 0; index < count; index++) {
        const localZ = ((index + 0.5) / count - 0.5) * barn.params.d,
          bx = barn.x + localX * c + localZ * s,
          bz = barn.z - localX * s + localZ * c,
          distance = Math.hypot(bx - wx, bz - wz)
        if (distance < closest) {
          closest = distance
          point = [
            (bx - source.x) * cosine - (bz - source.z) * sine,
            barn.params.baseY + barn.params.h * 0.59 - source.params.baseY,
            (bx - source.x) * sine + (bz - source.z) * cosine,
          ]
        }
      }
    }
    return point
  }
}
export function buildEntity(entity, ctx, recipe = {}, siteLinks = true) {
  const params = {
    ...entity.params,
    entityId: entity.id,
    label: entity.label,
    pickable: entity.pickable,
    tint: recipe.palette?.buildingTint,
    levels: recipe.levels?.filter((level) => entity.levels?.includes(level.index)),
  }
  const work = ctx.workSite
  if (work && entity === work.host) params.workBay = work
  // The two production lines are independently selectable machines. Open
  // the roof only on the hall that actually contains the machine.
  if (work?.host.type === 'assembly_line' && ['arch_factory', 'sawtooth_factory'].includes(entity.type) &&
    Math.abs(entity.x - work.host.x) < params.w / 2 && Math.abs(entity.z - work.host.z) < params.d / 2) {
    params.workBay = work
  }
  if (siteLinks && entity.type === 'feed_silo') params.feedTarget = feedingEndpoint(entity, recipe.entities || [])
  if (entity.type === 'colonnade_hall' && ['retail-commerce', 'residential-community'].includes(recipe.industryId)) {
    params.streetSide = params.w > params.d ? -Math.sign(entity.z) || 1 : -Math.sign(entity.x) || 1
  }
  if (siteLinks && ['rail_depot_fan', 'rail_track_train'].includes(entity.type))
    Object.assign(params, railContext(entity, recipe.entities || []))
  if (siteLinks && (entity.type === 'slab_building' || entity.type === 'point_tower')) {
    // Reserve roofs for real recipe entities such as solar arrays and helipads.
    // A neighbouring building on a higher terrace still needs its own roof.
    params.roofOccupied = (recipe.entities || []).some(e => e !== entity &&
      e.params.baseY >= (params.baseY || 0) + params.h - 0.5 &&
      Math.abs(e.x - entity.x) < (params.w + e.params.w) / 2 &&
      Math.abs(e.z - entity.z) < (params.d + e.params.d) / 2)
  }
  if (siteLinks && ['water_gauge_station', 'levee_promenade'].includes(entity.type))
    Object.assign(params, pierConnection(entity, recipe.entities || []))
  // Existing parked vehicles are independent props. Reuse their centres for
  // the painted bays and gates instead of drawing a second fleet on top.
  const airport = entity.type === 'airport_terminal'
  if (siteLinks && (airport || entity.type === 'spiral_garage' || (entity.type === 'interior_garage' && params.variant === 'surface'))) {
    params.stands = (recipe.props || []).filter(p => p.type === (airport ? 'aircraft' : 'cars'))
      .flatMap(p => p.items).map(p => standOnDeck(p, entity, airport)).filter(Boolean)
  }
  const model = buildPrimitive(entity.type, params, ctx)
  model.position.x = entity.x
  model.position.z = entity.z
  model.rotation.y = entity.rot || 0
  return model
}
export { props, propTypes, buildProps } from './props.js'
export { buildTerrainAndWater } from './landscape.js'
export { disposeGeometry } from './core.js'
