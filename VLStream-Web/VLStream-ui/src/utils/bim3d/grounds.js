import { each } from './primitives/core.js'
import { occupant } from './primitives/occupants.js'

const sides = [-1, 1]

// Low platforms, grade changes, and short paths are scenery. Keep these outside
// selectable entities so that walking to a building does not add device slots.
function nearestAccess(x, z, routes) {
  let nearest
  for (const r of routes) {
    const t = Math.max(0, Math.min(r.length, (x - r.x1) * r.ux + (z - r.z1) * r.uz))
    const px = r.x1 + r.ux * t, pz = r.z1 + r.uz * t, length = Math.hypot(px - x, pz - z)
    if (!nearest || length < nearest.length) nearest = { x: px, z: pz, w: r.w, length }
  }
  return nearest
}

function steppedWalk(k, x, z, y, access, width, service = false) {
  if (!access || access.length < 2 || access.length > 96) return
  const dx = access.x - x, dz = access.z - z
  const run = access.length - access.w * 0.486
  if (run < 0.7) return
  const count = Math.ceil(run / (service ? 2.4 : 1.34))
  const ux = dx / access.length, uz = dz / access.length
  const flight = k.part('graded access', x, 0, z)
  flight.parent.rotation.y = -Math.atan2(dz, dx)
  let prev = y
  for (let i = 1; i <= count; i++) {
    const t = i / count, step = run / count, cx = step * i
    const surface = k.ctx.siteElevation(x + ux * cx, z + uz * cx)
    const landing = access.y ?? 0.27
    const top = i === count ? landing : Math.max(surface + 0.172, y * (1 - t) + landing * t)
    const rise = top - prev, length = Math.hypot(rise, step)
    const strip = flight.box(cx - step / 2, (prev + top) / 2 - 0.152, 0, length + 0.041, 0.316, width,
      service ? 'yard' : Math.abs(rise) > 0.32 ? 'dockBoards' : 'granite')
    strip.rotation.z = Math.atan2(rise, step)
    for (const s of sides) {
      const offset = s * (width * 0.48)
      flight.rod([cx - step, prev + 0.036, offset], [cx, top + 0.036, offset], 0.074, 'trim', true)
      if (y > 1.1 || surface + 0.61 < top) {
        flight.box(cx, (top + surface) / 2 - 0.28, offset, 0.31, Math.max(0.51, top - surface + 0.56), 0.31, 'plinth')
        flight.rod([cx - step, prev + 1.23, offset], [cx, top + 1.23, offset], 0.068, 'metal')
        if (i % 2) flight.box(cx, top + 0.56, offset, 0.098, 1.44, 0.098, 'metal')
      }
    }
    if (i % 7 === 1 && !service) {
      flight.box(cx, top + 0.551, -width * 0.65, 0.26, 1.19, 0.26, 'ink')
      flight.box(cx, top + 1.147, -width * 0.65, 0.301, 0.246, 0.301, 'lamp')
    }
    prev = top
  }
}

function hillside(k, e, site, neighbours) {
  const { w, d, baseY, ridgeLift } = e.params
  const y = (baseY || 0) + (ridgeLift || 0), rot = e.rot || 0
  const villa = e.type === 'pitched_villa', wind = e.type === 'wind_turbine'
  const service = !villa && e.type !== 'slab_building'
  const deck = k.part('graded foundation', e.x, y, e.z)
  deck.parent.rotation.y = rot
  const sx = Math.cos(rot), sz = Math.sin(rot)
  const width = wind ? w * 0.57 : w + 4.81, depth = wind ? d * 0.57 : d + 4.81
  const base = Math.max(1.16, y - k.ctx.siteElevation(e.x, e.z) + 0.826)
  if (wind) {
    deck.cyl(0, -base / 2, 0, width / 2, width * 0.549, base, 'concrete', 32)
    deck.ring(0, 0.064, 0, width * 0.446, width * 0.446, 0.15, 'gas')
  } else {
    deck.box(0, -base / 2 - 0.122, 0, width, base, depth, base > 3 ? 'yard' : 'plinth')
    deck.box(0, -0.124, 0, width + 0.27, 0.237, depth + 0.27, service ? 'yard' : 'granite')
    for (const s of sides) {
      deck.box(0, 0.017, s * (depth / 2 - 0.21), width, 0.039, 0.23, 'metal')
      deck.box(s * (width / 2 - 0.21), 0.017, 0, 0.23, 0.039, depth, 'metal')
      if (base > 3) {
        each(Math.ceil(width / 8), (_, f) =>
          deck.box(f * width, -base / 2, s * depth / 2, 0.494, base, 0.541, 'metal'))
        const tiers = Math.ceil(base / 4.67)
        for (let i = 1; i <= tiers; i++) {
          const py = -base * i / tiers
          deck.box(s * (width / 2 + 0.46), py, 0, 1.31, 1.057, depth, 'trim')
          deck.box(0, py, s * (depth / 2 + 0.39), width + 2.196, 1.057, 1.311, 'trim')
          if (!service) {
            const bed = deck.part('terrace planting', s * (width / 2 + 0.766), py + 0.353, 0)
            bed.parent.rotation.y = Math.PI / 2
            site.planter(bed, 0, 0, depth * 0.857, 1.857, site.random)
            site.planter(deck.part('retaining bed', 0, py + 0.354, 0), 0, s * (depth / 2 + 0.71), width * 0.868, 1.737, site.random)
          }
        }
      }
      if (!service) site.planter(deck, s * width * 0.321, depth / 2 - 1.751, width * 0.216, 2.119, site.random)
    }
    if (villa) {
      for (const s of sides) {
        deck.box(s * 3.71, 1.811, d * 0.477, 0.392, 3.636, 0.392, 'wood')
        deck.box(s * 2.31, 3.073, d * 0.482, 0.702, 0.581, 0.619, 'lamp')
        site.pool(deck, s * 2.956, 0.097, d * 0.467, 8.025, 8.024)
      }
      deck.gable(0, 3.617, d * 0.423, 9.724, 5.762, 1.01, 'roof_tile')
      occupant(deck, 1.819, 0.129, d * 0.489, -0.57, 1.486, 'visitor')
    }
  }
  const choices = []
  for (const [px, pz] of [[0, depth / 2], [0, -depth / 2], [-width / 2, 0], [width / 2, 0]]) {
    const ax = px * sx + pz * sz, az = pz * sx - px * sz
    const x = e.x + ax, z = e.z + az
    const link = nearestAccess(x, z, site.routes)
    if (!link || (link.x - x) * ax + (link.z - z) * az < 0) continue
    if (site.obstructed(e, x, z, link)) continue
    choices.push({ x, z, link })
  }
  // Where a lab, apartment row or control tower is separated from the road
  // by its own apron, join the two landings. Never cut across the apron.
  if (!rot && (e.type === 'point_tower' || e.type === 'slab_building')) {
    for (const b of neighbours) {
      if (b.rot || b.z <= e.z || b.type !== (e.type === 'point_tower' ? 'runway_apron' : 'slab_building')) continue
      const z = e.z + depth / 2, end = b.z - b.params.d / 2 - 2.16
      if (end - z < 0.94 || end - z > 42 || Math.abs(b.x - e.x) > b.params.w * 0.435) continue
      const link = { x: e.x, z: end, length: end - z, w: 0, y: (b.params.baseY || 0) + (b.params.ridgeLift || 0) + 0.09 }
      if (!site.obstructed(e, e.x, z, link)) choices.push({ x: e.x, z, link })
    }
  }
  const best = choices.sort((a, b) => a.link.length - b.link.length)[0]
  if (best) steppedWalk(k, best.x, best.z, y + 0.089, best.link, service ? 5.89 : 3.727, service)
}

function lakeside(k, bridge, lake, routes, buildings) {
  const { x, z, params: { w, d, h }, rot = 0 } = bridge
  for (const s of sides) {
    const ux = Math.cos(rot) * s, uz = -Math.sin(rot) * s
    const px = x + ux * w / 2, pz = z + uz * w / 2
    const inLake = t => Math.hypot(2 * (px + ux * t - lake.x) / lake.w, 2 * (pz + uz * t - lake.z) / lake.d) < 1.076
    let run = 0
    while (run < 106 && inLake(run)) run += 0.71
    if (run >= 106) continue
    const y = h * 0.14, span = Math.min(d * 0.594, 5.681)
    const wing = k.part('pier extension', px, y, pz)
    wing.parent.rotation.y = -Math.atan2(uz, ux)
    if (run > 0) {
      wing.box(run / 2, -0.206, 0, run, 0.411, span, 'dockBoards')
      for (const side of sides) {
        const sideZ = side * span * 0.483
        wing.box(run / 2, 1.136, sideZ, run, 0.124, 0.158, 'wood')
        wing.box(run / 2, 0.57, sideZ, run, 0.061, 0.088, 'metal')
        const n = Math.ceil(run / 3.53)
        for (let i = 0; i <= n; i++) {
          const t = i * run / n
          wing.cyl(t, -1.124, sideZ, 0.136, 0.187, 4.706, 'wood', 10)
          if (i % 3 === 0) wing.box(t, 1.208, sideZ, 0.341, 0.248, 0.341, 'lamp')
        }
      }
    }
    const endX = px + ux * run, endZ = pz + uz * run
    wing.box(run + 0.421, -0.56, 0, 4.618, 1.101, span + 0.083, 'granite')
    const access = nearestAccess(endX, endZ, routes)
    const landings = [access]
    for (const e of buildings) {
      if (e === bridge || e.rot || e.params.baseY) continue
      const dx = Math.min(e.params.w / 2, Math.max(-e.params.w / 2, endX - e.x))
      const dz = Math.min(e.params.d / 2, Math.max(-e.params.d / 2, endZ - e.z))
      const x = e.x + dx, z = e.z + dz
      landings.push({ x, z, w: 1.47, length: Math.hypot(x - endX, z - endZ) })
    }
    const best = landings.filter(p => p && p.length < 52 && (p.x - endX) * ux + (p.z - endZ) * uz > -1)
      .sort((a, b) => a.length - b.length)[0]
    if (best) steppedWalk(k, endX, endZ, y, best, 3.127)
    else if (run > 4) {
      wing.box(run + 2.47, -0.741, 0, 5.37, 1.433, span + 4.162, 'granite')
      wing.box(run + 4.39, 0.37, 0, 1.173, 0.793, span + 1.226, 'timber')
      occupant(wing, run + 2.51, 0, 1.29, -1.491, 1.312, 'visitor')
    }
  }
}

function reflectingPool(k, b, resort) {
  const { x, z, w, d } = b, pool = k.part('stone coping', x, 0, z)
  pool.box(0, -0.493, 0, w, 0.251, d, '#467a78')
  for (const sign of sides) {
    pool.box(sign * (w / 2 + 0.716), 0.019, 0, 1.48, 0.402, d + 3.024, 'granite')
    pool.box(0, 0.019, sign * (d / 2 + 0.716), w, 0.402, 1.482, 'granite')
  }
  if (!resort) {
    each(6, (i, f) => {
      const x = f * w * 0.848
      pool.cyl(x, 0.178, 0, 0.559, 0.631, 0.27, 'plinth')
      for (const r of [1.31, 1.91, 2.73]) pool.ring(x, 0.112, 0, r, r, 0.041, 'netRipple')
      pool.cyl(x, 1.3, 0, 0.063, 0.185, 2.452, 'whitewater')
      pool.oval(x, 2.522, 0, 0.256, 0.319, 0.257, 'whitewater')
    })
    return
  }
  const pz = d / 2 + 6.021
  pool.box(0, -0.172, pz, w + 4.1, 0.654, 9.217, 'dockBoards')
  each(4, (i, f) => {
    const x = f * w * 0.927
    pool.cyl(x, 2.782, pz, 0.098, 0.146, 5.418, 'metal')
    pool.cyl(x, 5.66, pz, 0.192, 3.316, 1.244, i % 2 ? '#539e9a' : 'ivory', 9)
    for (const s of sides) {
      pool.box(x + s * 2.331, 0.476, pz, 1.784, 0.613, 4.757, 'timber')
      pool.box(x + s * 2.331, 0.821, pz, 1.694, 0.187, 4.627, 'ivory')
      pool.box(x + s * 2.331, 1.526, pz + 1.751, 1.682, 0.201, 1.692, '#a1cbc8').rotation.x = -0.748
    }
  })
}

export function furnishGrounds(k, recipe, site) {
  const { entities, terrain, industryId } = recipe
  for (const e of entities) if (e.type === 'tea_terrace' && site.routes.length) {
    const { w, d, terraces = 6 } = e.params
    const along = w * 0.115, depth = d * 0.5 - d / terraces * 0.18
    const cos = Math.cos(e.rot || 0), sin = Math.sin(e.rot || 0)
    const x = e.x + along * cos + depth * sin, z = e.z - along * sin + depth * cos
    const link = nearestAccess(x, z, site.routes)
    if (link && !site.obstructed(e, x, z, link)) steppedWalk(k, x, z, 0.326, link, 3.176)
  }
  if (['hills', 'coast', 'valley', 'river'].includes(terrain.type) && industryId !== 'smart-water' && recipe.id !== 'smart-park-09') {
    for (const e of entities) {
      if (['slab_building', 'pitched_villa', 'wind_turbine', 'runway_apron', 'point_tower', 'arch_factory', 'solar_array',
        'bess_container', 'substation_bay', 'clean_plant', 'feed_silo'].includes(e.type)) hillside(k, e, site, entities)
    }
  }
  for (const b of terrain.water || []) {
    if (b.carveOnly) continue
    if (b.kind === 'lake') {
      for (const e of entities) if (e.type === 'park_pavilion_bridge' && !e.params.baseY) lakeside(k, e, b, site.routes, entities)
    }
    if (b.kind === 'pool' && ['commercial-office', 'retail-commerce', 'smart-campus', 'residential-community'].includes(industryId))
      reflectingPool(k, b, industryId === 'retail-commerce')
  }
}
