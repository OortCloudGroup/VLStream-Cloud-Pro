import * as THREE from 'three'
import { Kit, batch, group } from './primitives/core.js'
import { plantTrees } from './vegetation.js'
import { entranceGarden, furnishRoads, perimeterDrive, planter, pool, stationDrives } from './forecourt.js'
import { connectSunkenCourt, demonstrationWalk } from './primitives/campus.js'
import { paintParking, planParking } from './primitives/parking.js'
import { furnishGrounds } from './grounds.js'

function footprint({ x, z, rot = 0, params }) {
  const c = Math.cos(rot), s = Math.sin(rot)
  return (px, pz) => Math.max(
    Math.abs((px - x) * c - (pz - z) * s) - params.w / 2,
    Math.abs((px - x) * s + (pz - z) * c) - params.d / 2,
  )
}

function segment({ x1, z1, x2, z2, w }) {
  const dx = x2 - x1, dz = z2 - z1, length = Math.hypot(dx, dz) || 1
  const ux = dx / length, uz = dz / length
  return {
    length, ux, uz, w, x1, z1,
    gap(x, z) {
      const t = THREE.MathUtils.clamp((x - x1) * ux + (z - z1) * uz, 0, length)
      return Math.hypot(x - x1 - ux * t, z - z1 - uz * t) - w / 2
    },
  }
}

export function parkingPlan(recipe, kind) {
  if (kind === 'studio' || !['flat', 'hills'].includes(recipe.terrain.type)) return planParking(recipe)
  const obstacles = [...recipe.entities, ...(recipe.scenery || [])].filter(e => !e.params.baseY).map(footprint)
  for (const body of recipe.terrain.water || []) obstacles.push(footprint({ ...body, params: body }))
  return planParking(recipe, {
    routes: recipe.roads.map(segment),
    blocked: (x, z, r) => obstacles.some(dist => dist(x, z) < r),
  })
}

// These details live outside the recipe, so they can never become pick targets,
// add device slots, change a floor, or affect the footprint of an imported GLB.
export function buildLandscaping(recipe, ctx) {
  const root = group(null, 'site landscaping'), kit = new Kit(ctx, root)
  const { terrain, industryId, entities, roads } = recipe
  const indoor = ctx.surroundingKind === 'studio', urban = ctx.surroundingKind === 'urban'
  const farm = industryId === 'smart-agri'
  const service = ['industrial-mfg', 'wastewater', 'data-energy', 'smart-construction', 'hazardous-production', 'gas-station', 'transport-hub'].includes(industryId)
  const flat = terrain.type === 'flat'
  const chargingSite = recipe.id === 'smart-park-09'
  const footprints = [...entities, ...(recipe.scenery || [])].map(footprint)
  const access = ctx.workSite?.access
  if (access) footprints.push((x, z) => Math.hypot(x - access.x, z - access.z) - access.radius)
  const water = (terrain.water || []).map(body => footprint({ ...body, params: body }))
  const routes = roads.map(segment), walks = [], trees = []
  const { props, lots } = ctx.parking ?? parkingPlan(recipe, ctx.surroundingKind)
  const equipment = props.flatMap(prop => prop.items)
  let seed = terrain.elevationSeed >>> 0
  const random = () => (seed = (Math.imul(seed, 1664525) + 1013904223) >>> 0) / 4294967296
  const wet = (x, z, gap) => water.some(dist => dist(x, z) < gap)
  function path(x1, z1, x2, z2, w, y, material) {
    const route = segment({ x1, z1, x2, z2, w })
    walks.push(route)
    const strip = kit.box((x1 + x2) / 2, y - 0.18, (z1 + z2) / 2, route.length, 0.36, w, material)
    strip.rotation.y = -Math.atan2(z2 - z1, x2 - x1)
  }
  function plant(x, z, size) {
    const pad = 0.44 * size
    if (Math.abs(x) > 198 || Math.abs(z) > 122 || wet(x, z, pad + 1) ||
      footprints.some(dist => dist(x, z) < pad + 2) ||
      routes.some(r => r.gap(x, z) < pad + 0.8) || walks.some(r => r.gap(x, z) < 1.5) ||
      equipment.some(item => Math.hypot(item.x - x, item.z - z) < pad + 2)) return
    if (trees.length >= 10 || z > 58) return
    const y = ctx.siteElevation(x, z)
    if (y < -0.45) return
    trees.push([x, y, z, size, size * (0.97 + 0.36 * random()), size, random() * Math.PI])
  }
  for (const [index, entity] of entities.entries()) {
    const { x, z, rot, params: { w, d, baseY } } = entity
    const entry = ['glass_tower', 'slab_building', 'podium_hall', 'pitched_villa', 'high_bay_warehouse',
      'point_tower', 'twin_towers_bridge', 'u_courtyard_building', 'colonnade_hall', 'dome_hall', 'curved_arena'].includes(entity.type)
    const paved = flat || (chargingSite && entity.type !== 'wind_turbine')
    if (indoor || (paved && baseY === 0 && !wet(x, z, Math.min(w, d) / 2))) {
      const pad = kit.part('apron', x, baseY, z)
      pad.parent.rotation.y = rot
      const rim = indoor ? 1.2 : farm ? 4 : service ? 7.5 : entry ? 8.5 : 4
      pad.box(0, -0.24 - index * 0.008, 0, w + rim * 2, 0.46, d + rim * 2, indoor ? 'ink' : service || farm ? 'yard' : 'granite')
      const contact = new THREE.PlaneGeometry(w * 1.6, d * 1.6).rotateX(-Math.PI / 2)
      pad.mesh(contact, 'contact', 0, 0.018, 0)
      if (indoor) {
        pad.box(0, -1.04, 0, w + 1.96, 1.37, d + 1.96, 'plinth')
        pad.box(0, -1.79, 0, w + 1.38, 0.28, d + 1.38, 'ink')
        pool(pad, 0, ctx.studioBase - baseY + 0.043, 0, w * 1.67, d * 1.72, 'contact')
        for (const side of [-1, 1]) {
          pad.box(0, -0.53, side*(d/2 + 1), w + 1.96, 0.097, 0.12, 'crownLed')
          pad.box(side*(w/2 + 1), -0.53, 0, 0.12, 0.097, d + 1.96, 'crownLed')
          pad.box(0, 0.04, side * (d / 2 + 0.65), w + 1.6, 0.12, 0.15, 'metal')
          pad.box(side * (w / 2 + 0.65), 0.04, 0, 0.15, 0.12, d + 1.4, 'metal')
        }
      } else if (entry && !farm && !service && w > 24) {
        // Keep the doorway open. Low planting beds and stone seat walls are
        // confined to the two ends of the apron, clear of the equipment.
        const bed = Math.min(w * 0.18, 14)
        for (const side of [-1, 1]) {
          const bx = side * (w - bed) / 2, bz = d / 2 + 3.2
          const px = x + bx * Math.cos(rot) + bz * Math.sin(rot)
          const pz = z + bz * Math.cos(rot) - bx * Math.sin(rot)
          if (routes.some(r => r.gap(px, pz) < bed / 2) || wet(px, pz, 3) ||
            footprints.some((gap, i) => i !== index && gap(px, pz) < bed / 2)) continue
          entranceGarden(pad.part('seat wall', bx, 0, bz), w, d, random)
        }
        for (const side of [-1, 1]) {
          pad.box(0, 0.008, side * (d / 2 + rim - 0.46), w + 2 * rim - 0.88, 0.045, 0.33, 'plinth')
          pad.box(side * (w / 2 + rim - 0.46), 0.008, 0, 0.33, 0.045, d + 2 * rim - 0.88, 'plinth')
        }
      } else if (service && w > 18 && d > 14) {
        for (const side of [-1, 1]) {
          pad.box(side * (w / 2 + 2), 0.006, 0, 0.23, 0.036, d + 4, 'gas')
          pad.box(0, 0.006, side * (d / 2 + 2), w + 4, 0.036, 0.23, 'gas')
          if (entry) pad.box(side * w * 0.39, 0.03, d / 2 + 3, w * 0.21, 0.065, 3, 'hazard')
        }
      }
      if (entry && !indoor) {
        pool(pad, 0, 0.29, d / 2 + 3.4, Math.min(38, w), 17)
        for (const side of [-1,1]) {
          pool(pad, side * w * 0.5, 0.1, 0, 11, Math.min(40, d))
          pad.box(side * w * 0.5, 0.09, 0, 0.26, 0.16, d * 0.94, 'lamp')
        }
      }
    }
    if (!paved || indoor || baseY !== 0 || rot || !routes.length) continue
    if (farm && (entity.type === 'disinfection_gate' || recipe.id === 'smart-agri-02')) continue
    // Connect the front and, where applicable, side doors to a real road. Don't
    // cut through a neighbouring structure, water or a below-ground courtyard.
    for (const [nx, nz] of [[0, 1], [-1, 0], [1, 0], [0, -1]]) {
      const ax = x + nx * w / 2, az = z + nz * d / 2
      let run = service ? 68 : 82
      let connected = false
      for (const route of routes) {
        const cross = nx * route.uz - nz * route.ux
        if (Math.abs(cross) < 0.6) {
          // A drive can approach the door head on and end short of the apron.
          // Use the nearer end, not the intersection of two infinite lines.
          const dir = nx * route.ux + nz * route.uz
          const along = dir > 0 ? 0 : route.length
          const dx = route.x1 + along * route.ux - ax, dz = route.z1 + along * route.uz - az
          const t = dx * nx + dz * nz
          if (Math.abs(dir) > 0.94 && t >= 4 && t < run && Math.abs(dx * nz - dz * nx) < route.w * 0.43) {
            run = t
            connected = true
          }
          continue
        }
        const t = ((route.x1 - ax) * route.uz - (route.z1 - az) * route.ux) / cross
        if (t < 4 || t >= run || route.gap(ax + nx * t, az + nz * t) > 0) continue
        run = t
        connected = true
      }
      if (!connected) continue
      const unoccupied = (px, pz, gap) => !wet(px, pz, gap) &&
        !footprints.some((dist, i) => i !== index && dist(px, pz) < gap)
      if (industryId === 'gas-station' && nz === 1 &&
        ['fuel_canopy_islands', 'solar_array', 'sanitation_transfer_station'].includes(entity.type) &&
        stationDrives(kit, { x: ax, z: az, width: w, run, routes, path, clear: unoccupied, random })) break
      let clear = true
      for (let distance = 0; distance < run; distance += 2) {
        const px = ax + distance * nx, pz = az + distance * nz
        if (!unoccupied(px, pz, 3)) { clear = false; break }
      }
      if (!clear) continue
      const span = Math.min(nx ? d : w, farm ? 6.2 : service ? 11 : nz === 1 ? 12 : 4.6)
      path(ax, az, ax + run * nx, az + run * nz, span, 0.04 + 0.01 * nx, farm ? 'yard' : service ? 'asphalt' : 'tile')
      if (nz === 1 && entry && !service && !farm) for (const sign of [-1, 1]) {
        const px = ax + sign * (span / 2 - 0.6)
        path(px, az, px, az + run, 0.27, 0.072, 'plinth')
      }
      if (service || farm || nz === 1) break
    }
  }
  if (!indoor) {
    const site = { path, planter, pool, random }
    furnishGrounds(kit, recipe, { ...site, routes,
      obstructed: (entity, x, z, end) => {
        for (let t = 0; t < end.length; t += 2) {
          const px = x + (end.x - x) * t / end.length, pz = z + (end.z - z) * t / end.length
          if (wet(px, pz, 1) || footprints.some((gap, i) => entities[i] !== entity && gap(px, pz) < 1.8)) return true
        }
        return false
      },
    })
    for (const lot of lots) {
      paintParking(kit, lot, { ...site, routes,
        blocked: (x, z, r) => wet(x, z, r) || footprints.some(dist => dist(x, z) < r) })
      footprints.push(footprint({ ...lot, params: lot }))
    }
    if (ctx.solarPlot) {
      footprints.push(footprint(ctx.solarPlot))
      demonstrationWalk(kit, ctx.solarPlot, site)
    }
    if (flat) connectSunkenCourt(recipe, kit, site)
    if (urban && flat && routes.length) perimeterDrive(kit)
    furnishRoads(kit, recipe, { routes, walks, footprints, wet, equipment, service, random })
    for (const [index, route] of routes.entries()) {
      const { ux, uz, w, x1, z1, length } = route
      if (roads[index].mountain || w > 26) continue
      if ((flat || chargingSite) && !farm) {
        const width = service || chargingSite ? 1.6 : 3.1
        const walk = kit.part('sidewalk', x1 + ux * length / 2, 0, z1 + uz * length / 2)
        walk.parent.rotation.y = -Math.atan2(uz, ux)
        for (const side of [-1, 1]) {
          walk.box(0, 0, side * (w + width) / 2, length, 0.39, width, 'tile')
          walk.box(0, 0.11, side * (w / 2 + 0.13), length, 0.27, 0.25, 'trim')
        }
        // Continue outward-facing exits to the nearest perimeter street.
        if (urban && flat) for (const end of [0, length]) {
          const x = x1 + ux * end, z = z1 + uz * end, sign = end ? 1 : -1
          const dx = sign * ux, dz = sign * uz
          const tx = dx ? (Math.sign(dx) * 211 - x) / dx : Infinity
          const tz = dz ? (Math.sign(dz) * 150 - z) / dz : Infinity
          const run = Math.min(tx, tz)
          if (run <= 0 || run > 143 || routes.some(r => r !== route && r.gap(x, z) < 0)) continue
          let free = true
          for (let t = 0; t <= run; t += 3) {
            const px = x + dx * t, pz = z + dz * t
            if (wet(px, pz, w / 2) || footprints.some(gap => gap(px, pz) < w / 2 - 0.3)) { free = false; break }
          }
          if (!free) continue
          path(x, z, x + run * dx, z + run * dz, w + width * 2, 0.124, 'tile')
          path(x, z, x + run * dx, z + run * dz, w, 0.27, 'asphalt')
          for (let t = 4; t < run - 4; t += 7) {
            kit.box(x + dx * t, 0.299, z + dz * t, 3, 0.04, 0.2, 'marking').rotation.y = -Math.atan2(dz, dx)
          }
        }
      }
      if (farm || service || !urban || !flat || equipment.length > 20) continue
      const margin = -(w / 2 + 6)
      for (let t = 7; t < length - 4; t += 22) {
        plant(x1 + ux * t - uz * margin, z1 + uz * t + ux * margin, 4.3 + random() * 1.7)
      }
    }
    plantTrees(root, ctx.mats, trees, 'site canopy')
  }
  if (chargingSite) {
    const canopy = entities.find(entity => entity.type === 'toll_canopy' && entity.params.chargers)
    if (canopy && !canopy.rot) {
      const { x, z, params: { w, d, chargers } } = canopy
      const lane = z + d / 2
      path(x - w / 2 - 5, lane + 5, x + w / 2 + 2, lane + 5, 12, 0.14, 'asphalt')
      for (let i = 0; i < chargers; i++) {
        const px = x + ((i + 0.5) / chargers - 0.5) * w
        kit.box(px, 0.16, lane + 4.8, 3.5, 0.06, 0.16, 'marking')
      }
    }
  }
  batch(root, ctx, false)
  return root
}
