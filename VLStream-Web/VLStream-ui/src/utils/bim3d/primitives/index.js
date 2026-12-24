import { buildings } from './buildings.js'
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
  if (siteLinks && entity.type === 'feed_silo') params.feedTarget = feedingEndpoint(entity, recipe.entities || [])
  const model = buildPrimitive(entity.type, params, ctx)
  model.position.x = entity.x
  model.position.z = entity.z
  model.rotation.y = entity.rot || 0
  return model
}
export { props, propTypes, buildProps } from './props.js'
export { buildTerrainAndWater } from './landscape.js'
export { disposeGeometry } from './core.js'
