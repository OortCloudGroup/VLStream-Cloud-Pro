import { definePrimitive, each, grid, TAU, animate } from './core.js'
import { panelField } from './energy.js'
import * as THREE from 'three'
import { tree } from './props.js'
import { occupant } from './occupants.js'
import { plantReeds } from '../vegetation.js'
import { pondKeeper } from './pondKeeper.js'
import { stockShoals } from './crabShoals.js'

function monitoringDeck(kit, x, height, z, run, scale) {
  const pier = kit.part('pond service pier', x, height, z)
  pier.parent.scale.setScalar(scale)
  const y = height / scale
  pier.box(0, -0.28, 0, 6, 0.42, 5, 'concrete')
  pier.box(0, 0, 0, 6, 0.16, 5, 'dockBoards')
  const span = run / scale - 2.5
  pier.box(0, -0.15, -2.5 - span / 2, 2, 0.38, span, 'dockBoards')
  const sections = Math.ceil(span / 2.7)
  for (const side of [-1, 1]) {
    const px = side * 2.8
    for (const pz of [-2.3, 2.3]) {
      pier.cyl(px, -y / 2, pz, 0.24, 0.31, y, 'concrete')
      pier.cyl(px, 0.89, pz, 0.043, 0.043, 1.68, 'metal')
      pier.cyl(px, 0.14, pz, 0.16, 0.16, 0.11, 'steel')
    }
    pier.cyl(px, 0.89, 0, 0.043, 0.043, 1.68, 'metal')
    for (const py of [0.82, 1.72]) {
      pier.rod([px, py, -2.3], [px, py, 2.3], 0.043, 'metal')
      pier.rod([side, py, -2.3], [px, py, -2.3], 0.043, 'metal')
    }
    each(Math.ceil(span / 3), (_, f) => pier.cyl(side * 0.8, -y / 2, -2.5 - span * (0.5 + f), 0.14, 0.15, y, 'wood'))
    each(sections + 1, i => {
      const z = -2.5 - span * i / sections
      pier.cyl(side * 0.95, 0.65, z, 0.046, 0.046, 1.31, 'metal', 8)
      pier.cyl(side * 0.95, 0.13, z, 0.073, 0.073, 0.19, 'steel', 8)
    })
    for (const h of [0.63, 1.29]) pier.box(side * 0.95, h, -2.5 - span / 2, 0.083, 0.075, span, 'metal')
  }
  // Hang a life buoy on the far rail, keeping the landing net clear.
  const buoy = pier.part('life buoy', 1.93, 1.08, -2.11)
  buoy.parent.rotation.x = Math.PI / 2
  buoy.ring(0, 0, 0, 0.49, 0.49, 0.112, 'quayOrange')
  each(4, i => {
    const a = i * TAU / 4 + 0.42
    buoy.box(0.49 * Math.cos(a), 0, 0.49 * Math.sin(a), 0.232, 0.226, 0.16, 'ivory').rotation.y = -a
  })
  pier.cyl(-2.8, 1.46, -2.3, 0.1, 0.11, 6.2, 'metal')
  pier.box(-2.8, 3.46, -2.25, 0.82, 1.1, 0.53, 'ivory')
  pier.box(-2.8, 3.46, -1.97, 0.61, 0.81, 0.05, 'trim')
  pier.rod([-2.8, 4.4, -2.3], [-4, 4.4, -2.3], 0.06, 'steel')
  pier.rod([-2.8, 4.45, -2.3], [-1.7, 4.45, -2.3], 0.05, 'steel')
  pier.box(-1.72, 4.3, -2.3, 0.61, 0.19, 0.45, 'lamp')
  pier.surface(1, 1, (u, v) => [(u - 0.5) * 7.4, 0.11, (v - 0.5) * 6.31], 'streetPool')
  pier.rod([-4, 4.4, -2.3], [-4, -y, -2.3], 0.04, 'ink')
  for (const sign of [-1, 1]) pier.cyl(1.62 + sign * 0.47, 0.66, -1.4, 0.08, 0.08, 1.3, 'steel')
  pier.box(1.62, 2, -1.4, 1.36, 1.8, 0.76, 'trim')
  pier.box(1.62, 2, -1, 1.22, 1.64, 0.06, 'ivory')
  pier.box(1.53, 2.31, -0.958, 0.83, 0.48, 0.044, 'ink')
  pier.box(1.53, 2.31, -0.931, 0.72, 0.36, 0.015, 'display')
  each(3, i => pier.oval(1.24 + 0.24 * i, 1.85, -0.935, 0.059, 0.059, 0.039, ['industrialWater', 'gas', 'fire'][i]))
  each(4, i => pier.box(1.5, 1.43 + i * 0.052, -0.962, 0.62, 0.023, 0.024, 'steel'))
  pier.box(2.07, 2, -0.94, 0.07, 0.32, 0.07, 'dark')
  pier.box(1.62, 2.94, -1.4, 1.5, 0.09, 0.96, 'metal')
  pier.rod([1.6, 0.57, 0], [3.75, 0.57, 0], 0.25, 'steel')
  pier.oval(3.75, 0.57, 0, 0.26, 0.26, 0.26, 'steel')
  pier.cyl(3.75, (0.57 - y) / 2, 0, 0.25, 0.25, 0.57 + y, 'steel')
  for (const py of [0.14, 0.24, -0.88]) pier.cyl(3.75, py, 0, 0.36, 0.36, 0.07, 'metal')
  for (const dy of [0.14, 0.24]) each(8, i => {
    const a = TAU * i / 8
    pier.cyl(3.75 + 0.312 * Math.cos(a), dy + 0.044, 0.312 * Math.sin(a), 0.028, 0.028, 0.044, 'ink', 6)
  })
  const probe = pier.part('sample gauge', -3.1, 0, -0.51)
  probe.box(0, 0.25 - y / 2, 0, 0.29, y + 1.76, 0.088, 'ivory')
  each(20, i => probe.box(-0.044, 1.08 - i * 0.097, 0.046, i % 5 ? 0.085 : 0.195, 0.033, 0.013, i % 5 ? 'ink' : 'fire'))
  probe.box(0.17, 0.14, 0, 0.31, 0.052, 0.07, 'steel')
  return pier
}

function barns(
  { w, d, h, barns = 1, fans = 4, curtain, pens = 10, cutaway, tiers = 1, rows = 2, workBay },
  kit,
  roof,
  inside,
  kind,
) {
  each(barns, (index, frac) => {
    const z = frac * d,
      width = w * 0.95,
      depth = (d / barns) * 0.79,
      eave = h * 0.67,
      open = kind === 'cattle',
      slice = (cutaway || (workBay && open)) && index === barns - 1
    kit.box(0, 0.25, z, width, 0.5, depth, 'concrete')
    const postCount = Math.max(6, Math.round(width / 11))
    const inFeedingBay = px => slice && workBay && px > workBay.x - workBay.scale * 1.72 &&
      px < workBay.x + workBay.scale * 5.24
    each(Math.max(2, Math.floor(width / 23)), (_, f) => {
      const edge = z + depth / 2, x = width * f
      if (inFeedingBay(x)) return
      kit.box(x, eave * 0.86, edge + 0.38, 2.8, 0.31, 0.76, 'metal')
      kit.box(x, eave * 0.852 - 0.15, edge + 0.42, 2.29, 0.17, 0.66, 'lamp')
      kit.surface(1, 1, (u, v) => [x + (u - 0.5) * 14, 0.096, edge + 1.28 + (v - 0.5) * 9], 'streetPool')
    })
    for (const side of [-1, 1]) {
      const edge = z + side * depth * 0.49
      kit.box(0, open ? 0.72 : eave * 0.24, edge, width, open ? 1.44 : eave * 0.48, 0.4, 'ivory')
      if (!open && !(workBay && slice && side > 0)) {
        kit.box(0, eave * 0.68, edge, width, eave * 0.44, 0.42, curtain ? 'cobalt' : 'corrugated')
        each(postCount * 2, (_, offset) =>
          kit.box(
            offset * width,
            eave * 0.68,
            edge + 0.22 * side,
            0.14,
            eave * 0.47,
            0.34,
            curtain ? 'wood' : 'metal',
          ),
        )
      }
      each(postCount + 1, (post) =>
        kit.box((post / postCount - 0.5) * width, eave * 0.5, edge, 0.36, eave, 0.4, 'steel'),
      )
      kit.rod([-width * 0.5, eave, edge], [width * 0.5, eave, edge], 0.27, 'metal')
    }
    for (const side of [-1, 1]) kit.box(side * width * 0.49, eave * 0.5, z, 0.5, eave, depth, 'ivory')
    const coverWidth = slice ? width * 0.44 : width,
      coverX = slice ? -width * 0.28 : 0
    roof.gable(coverX, eave, z, coverWidth, depth * 1.06, h - eave, open ? 'metal' : 'factoryRoof')
    roof.box(coverX, h + 0.12, z, coverWidth * 0.83, 0.48, depth * 0.11, open ? 'glassRoof' : 'metal')
    if(kind==='pig') {
      roof.box(coverX,h+0.48,z,coverWidth*0.74,0.75,depth*0.10,'glassRoof')
      roof.gable(coverX,h+0.85,z,coverWidth*0.76,depth*0.15,0.5,'factoryRoof')
    }
    each(postCount, (_, pos) => {
      if (slice && workBay && pos > -0.06) return
      const x = pos * width
      kit.rod([x, eave, z - depth * 0.5], [x, h, z], 0.18, 'metal')
      kit.rod([x, h, z], [x, eave, z + depth * 0.5], 0.18, 'metal')
    })
    const rad = Math.min(eave * 0.31, depth / (fans * 2.35))
    each(fans, (_, pos) => {
      const fanZ = z + pos * depth * 0.91
      kit.box(width * 0.495, eave * 0.52, fanZ, 0.62, rad * 2.37, rad * 2.37, 'dark')
      kit.fan(width * 0.5 + 0.38, eave * 0.52, fanZ, rad, 'x')
    })
    const equipment = slice || open || kind === 'layer' ? kit : inside
    const barrier = (y, pz, h, d, mat) => {
      if (!slice || !workBay) return equipment.box(0, y, pz, width * 0.88, h, d, mat)
      const start = -width * 0.44, end = Math.max(start, workBay.x - workBay.scale * 1.72)
      if (end > start) equipment.box((start + end) / 2, y, pz, end - start, h, d, mat)
    }
    if (!open) {
      for (const side of [-1, 1]) {
        if (!slice || !workBay || side < 0) kit.box(0, eave * 0.89, z + side * depth * 0.49, width * 0.89, eave * 0.09, 0.48, 'glassRoof')
        barrier(eave * 0.82, z + side * depth * 0.25, 0.18, 0.36, 'lamp')
      }
    }
    const lanes = kind === 'cattle' ? rows : 2
    each(lanes, (_, lane) => {
      const penZ = z + lane * depth * 0.82
      barrier(0.64, penZ, 0.47, 0.7, 'metal')
      each(tiers, (tier) => {
        const y = tier * ((eave * 0.76) / tiers)
        each(pens, (_, pos) => {
          const x = pos * width * 0.88
          if (inFeedingBay(x)) return
          for (const dy of [0.72, 1.45])
            equipment.rod([x, y + dy, penZ - depth * 0.14], [x, y + dy, penZ + depth * 0.14], 0.12, 'steel')
          equipment.cyl(x, y + 0.85, penZ + depth * 0.14, 0.11, 0.11, 1.7, 'metal')
        })
        if (slice && workBay) barrier(y + 1.25, penZ + depth * 0.14, 0.26, 0.26, 'steel')
        else equipment.rod([-width * 0.46, y + 1.25, penZ + depth * 0.14],
          [width * 0.46, y + 1.25, penZ + depth * 0.14], 0.13, 'steel')
      })
    })
    if (kind === 'layer') kit.box(width * 0.46, 1, z + depth * 0.28, width * 0.09, 0.65, depth * 0.36, 'gas')
  })
}
function bank(kit, x, z, width, depth, height) {
  const topW = width * 0.6,
    topD = depth * 0.6
  kit.surface(
    1,
    1,
    (u, v) => [
      x + (u - 0.5) * (width > depth ? width : topW),
      height,
      z + (v - 0.5) * (width > depth ? topD : depth),
    ],
    'bankTurf',
  )
  if (width > depth) {
    for (const side of [-1, 1])
      kit.surface(1, 1, (u, v) => [x + (u - 0.5) * width, height * v, z + side * depth * (0.5 - v * 0.2)], 'soil')
  } else
    for (const side of [-1, 1])
      kit.surface(1, 1, (u, v) => [x + side * width * (0.5 - v * 0.2), height * v, z + (u - 0.5) * depth], 'soil')
}
export const agriculture = {
  pig_barn: definePrimitive('pig_barn', (params, kit, roof, inside) => barns(params, kit, roof, inside, 'pig'), {
    building: true,
  }),
  free_stall_barn: definePrimitive(
    'free_stall_barn',
    (params, kit, roof, inside) => barns(params, kit, roof, inside, 'cattle'),
    { building: true },
  ),
  layer_house: definePrimitive(
    'layer_house',
    (params, kit, roof, inside) => barns(params, kit, roof, inside, 'layer'),
    { building: true },
  ),
  feed_silo: definePrimitive('feed_silo', ({ w, d, h, vessels = 3, feedPipes = true, feedTarget }, kit) => {
    const radius = Math.min(w * 0.21, (d / vessels) * 0.39)
    each(vessels, (_, pos) => {
      const z = pos * d,
        x = -w * 0.16
      kit.cyl(x, h * 0.59, z, radius, radius, h * 0.48, 'corrugated', 28)
      kit.cyl(x, h * 0.25, z, radius, radius * 0.12, h * 0.23, 'metal', 28)
      kit.cyl(x, h * 0.89, z, radius * 0.12, radius, h * 0.16, 'ivory', 28)
      for (const side of [-1, 1])
        for (const leg of [-1, 1])
          kit.rod(
            [x + side * radius * 0.67, 0, z + leg * radius * 0.63],
            [x + side * radius * 0.67, h * 0.45, z + leg * radius * 0.63],
            0.3,
            'metal',
          )
      each(4, (index) => kit.ring(x, h * (0.38 + index * 0.13), z, radius, radius, 0.16, 'steel'))
      if (feedPipes) {
        const end = feedTarget?.(x, z) || [w * 0.48, h * 0.58, z],
          elbow = [x + (end[0] - x) * 0.56, Math.max(h * 0.55, end[1]), z + (end[2] - z) * 0.56]
        kit.rod([x, h * 0.15, z], elbow, 0.52, 'metal')
        kit.rod(elbow, end, 0.45, 'steel')
        kit.cyl(elbow[0], elbow[1] / 2, elbow[2], 0.17, 0.25, elbow[1], 'metal')
      }
    })
  }),
  manure_lagoon: definePrimitive('manure_lagoon', ({ w, d, h }, kit) => {
    kit.box(0, 0.16, 0, w, 0.32, d, 'earth')
    for (const sign of [-1, 1]) {
      bank(kit, 0, sign * d * 0.47, w, d * 0.07, h)
      bank(kit, sign * w * 0.47, 0, w * 0.07, d, h)
      kit.surface(
        1,
        1,
        (u, v) => [(u - 0.5) * w * 0.94, h * (0.23 + 0.74 * v), sign * d * (0.39 + v * 0.064)],
        'ink',
      )
      kit.surface(
        1,
        1,
        (u, v) => [sign * w * (0.39 + v * 0.064), h * (0.23 + 0.74 * v), (u - 0.5) * d * 0.94],
        'ink',
      )
    }
    kit.water(0, h * 0.35, 0, w * 0.82, d * 0.82)
    each(3, (_, pos) => {
      kit.ring(pos * w * 0.74, h * 0.4, 0, 2, 2, 0.36, 'rust')
      kit.cyl(pos * w * 0.74, h * 0.48, 0, 0.52, 0.66, 0.7, 'industrialWater')
    })
  }),
  disinfection_gate: definePrimitive('disinfection_gate', ({ w, d, h, variant }, kit) => {
    kit.box(0, 0.18, 0, w, 0.36, d, 'concrete')
    kit.box(-w * 0.15, 0.4, 0, w * 0.51, 0.38, d * 0.94, variant === 'weighbridge' ? 'steel' : 'water')
    for (const sign of [-1, 1]) {
      kit.box(-w * 0.15 + sign * w * 0.28, h * 0.45, 0, w * 0.045, h * 0.9, d * 0.22, 'steel')
      kit.box(-w * 0.15 + sign * w * 0.27, 1, 0, 0.4, 1.5, d * 0.29, 'hazard')
    }
    kit.box(-w * 0.15, h * 0.91, 0, w * 0.62, h * 0.14, d * 0.3, 'cobalt')
    each(6, (_, pos) => kit.cyl(-w * 0.15 + pos * w * 0.5, h * 0.81, 0, 0.12, 0.26, 0.35, 'beaconCyan'))
    kit.box(w * 0.34, h * 0.33, 0, w * 0.24, h * 0.66, d * 0.66, 'ivory')
    kit.box(w * 0.34, h * 0.38, d * 0.34, w * 0.13, h * 0.47, 0.2, 'glassRoof')
  }),
  crab_pond_grid: definePrimitive(
    'crab_pond_grid',
    ({ w, d, h, rows = 2, columns = 3, aquaticGrass = true }, kit) => {
      const width = w / columns,
        depth = d / rows,
        dy = Math.max(0.65, h * 0.8)
      const reeds = [], shoals = []
      grid(rows, columns, w, d, (x, z, row, col) => {
        const waterY = dy * 0.4
        const bottom = Math.min(0.32, waterY - 0.25)
        kit.box(x, bottom / 2, z, width * 0.98, bottom, depth * 0.98, aquaticGrass ? 'crabPondBottom' : 'earth')
        const deck = width > 36 && depth > 26 && ((row === 0 && col === 0) || (row === rows - 1 && col === columns - 1))
        const pierX = -Math.min(10, width * 0.23), pierZ = -2
        // Keep each gangway tied to its bank and the submerged shoal in
        // front of the net even on a resized pond.
        const scale = Math.min(1.92, depth / 25, width / 27)
        const shallow = deck ? { x: pierX - 3.25 * scale, z: pierZ + 6.2 * scale }
          : width > 15 && depth > 18 ? { x: 0, z: 6 - depth * 0.46 } : null
        if (shallow) shoals.push({ x: x + shallow.x, y: waterY, z: z + shallow.z, deck })
        kit.water(x, waterY, z, width * 0.96, depth * 0.96, false, shallow)
        const side = z + depth * 0.33
        kit.box(x, dy + 0.26, side, width * 0.77, 0.36, 1.45, 'boardwalk')
        for (const end of [-1,1]) {
          const post=x+end*width*0.36
          kit.box(post,dy+1.12,side+0.6,0.24,1.55,0.24,'wood')
          kit.box(post,dy+2,side+0.6,0.6,0.64,0.6,'lamp')
          kit.surface(1, 1, (u, v) => [post + (u - 0.5) * 13, dy + 0.57, side + (v - 0.5) * 1.5], 'streetPool')
          kit.surface(1, 1, (u, v) => [post + (u - 0.5) * 7, waterY + 0.042, side - 1.1 + (v - 0.5) * 8], 'streetPool')
        }
        each(10, (_, pos) => {
          kit.box(x + pos * width * 0.77, dy + 0.48, side, 0.13, 0.07, 1.43, 'rust')
          for (const sign of [-1, 1])
            kit.cyl(x + pos * width * 0.77, dy * 0.56, side + sign * 0.59, 0.16, 0.22, dy * 1.15, 'wood')
        })
        kit.box(x + width * 0.36, dy + 0.22, z + depth * 0.39, 1.6, 0.37, depth * 0.18, 'wood')
        if (deck) {
          const pier = monitoringDeck(kit, x + pierX, dy + 0.45, z + pierZ, depth * 0.5 + pierZ, scale)
          const drop = (dy + 0.45 - waterY) / scale
          pondKeeper(pier, drop, col === 0 ? 3.6 : 0)
          // Keep the inspection point attached to the deck when a patch
          // rotates, resizes or relocates the entire pond.
          kit.parent.userData.pondStation = pier.moving('pond station', 0, -drop, 0).parent
        }
        if (aquaticGrass) {
          const margin = (along, across, phase, horizontal, sign) => {
            const inset = Math.min(across * 0.04, 2.2)
            each(Math.ceil(along * 0.84), (i, pos) => {
              const a = pos * along * 0.926
              // Uneven patches at the waterline, with clear landings.
              if (horizontal && (sign < 0 && deck && Math.abs(a - pierX) < scale + 1 ||
                sign > 0 && Math.abs(a - width * 0.36) < 2)) return
              const patch = Math.cos(i * 0.41 + phase) + Math.sin(i * 0.91 - phase * 0.72)
              if (patch < (horizontal && sign < 0 ? -1.19 : 0.19)) return
              const b = (across * 0.5 - inset - patch * 0.47) * sign
              const s = 0.83 + patch * 0.23
              reeds.push([x + (horizontal ? a : b), dy * 0.32, z + (horizontal ? b : a), s])
              if (patch > 0.86) reeds.push([x + (horizontal ? a : b + sign), dy * 0.78, z + (horizontal ? b + sign : a), s])
            })
          }
          for (const side of [-1, 1]) {
            margin(width, depth, col * 8 + row * 3 + side, true, side)
            margin(depth, width, row * 7 + col + side * 2, false, side)
          }
        }
      })
      stockShoals(kit, shoals, aquaticGrass ? reeds : null)
      plantReeds(kit.parent, kit.mats, reeds)
      for (let col = 0; col <= columns; col++)
        bank(kit, (col / columns - 0.5) * w, 0, Math.min(width * 0.08, 4.4), d, dy)
      for (let row = 0; row <= rows; row++)
        bank(kit, 0, (row / rows - 0.5) * d, w, Math.min(depth * 0.08, 4.4), dy)
    },
  ),
  paddle_aerator: definePrimitive('paddle_aerator', ({ w, d, h, paddles = 2 }, kit) => {
    kit.emitter('aerator_splash', { y: h * 0.215, w, d, h: h * 0.87 })
    for (const sign of [-1, 1]) {
      const x = sign * w * 0.393
      kit.oval(x, h * 0.27, 0, w * 0.076, h * 0.22, d * 0.49, 'cobalt')
      kit.box(x, h * 0.43, 0, w * 0.1, 0.14, d * 0.63, 'cobalt')
      kit.box(0, h * 0.48, sign * d * 0.24, w * 0.84, 0.17, 0.22, 'metal')
      for (const px of [x, sign * w * 0.116]) {
        kit.box(px, h * 0.52, 0, 0.2, 0.16, d * 0.56, 'metal')
        kit.box(px, h * 0.58, 0, 0.3, 0.42, 0.49, 'dark')
        kit.cyl(px, h * 0.64, 0, 0.27, 0.27, 0.38, 'steel').rotation.z = Math.PI / 2
      }
    }
    kit.rod([-w * 0.43, h * 0.62, 0], [w * 0.43, h * 0.62, 0], 0.115, 'metal')
    kit.box(0, 1.66, 0, 1.94, 0.32, 3.97, 'steel')
    kit.box(0, 2.05, 0, 1.45, 0.81, 1.49, 'cobalt')
    kit.cyl(0, 2.91, 0, 0.69, 0.72, 1.26, 'cobalt', 24)
    each(18, (i) => {
      const a = TAU * i / 18
      kit.box(Math.sin(a) * 0.72, 2.91, Math.cos(a) * 0.72, 0.054, 1.05, 0.14, 'cobalt').rotation.y = a
    })
    kit.cyl(0, 3.61, 0, 0.69, 0.78, 0.21, 'cobalt')
    kit.cyl(0, 3.74, 0, 0.53, 0.53, 0.06, 'rackGrille')
    kit.box(0.74, 2.88, 0.23, 0.5, 0.49, 0.64, 'cobalt')
    each(paddles, (_, pos) => {
      const rotor = kit.moving('paddle drum', pos * w * 0.98, h * 0.62, 0)
      each(8, (index) => {
        const blade = rotor.part('scoop')
        blade.parent.rotation.x = (index * TAU) / 8
        blade.box(0, h * 0.19, 0, 0.23, h * 0.36, 0.15, 'cobalt')
        blade.box(0, h * 0.38, 0, w * 0.152, h * 0.22, 0.11, 'cobalt')
        blade.box(0, h * 0.49, 0.09, w * 0.152, 0.074, 0.28, 'industrialWater')
      })
      animate(kit.ctx, 'paddle-aerator', (_, time) => {
        rotor.parent.rotation.x = time * 8
      })
    })
  }),
  escape_fence: definePrimitive('escape_fence', ({ w, d, h }, kit) => {
    const gate = w * 0.495
    const rise = h * 0.54
    const entry = kit.part('pond access', gate, 0, 0)
    entry.box(0, rise - 0.08, 0, 3.46, 0.18, 4.9, 'concrete')
    for (const side of [-1, 1]) {
      entry.cyl(0, h * 0.61, side * 2.26, 0.18, 0.21, h * 1.22, 'steel')
      entry.box(0, h * 1.23, side * 2.26, 0.52, 0.26, 0.52, 'lamp')
      entry.rod([1.67, rise + 1.19, side * 2.11], [10.2, 1.51, side * 2.11], 0.086, 'metal')
      each(5, i => {
        const x = 1.67 + 8.53 * i / 4
        const y = rise + (0.32 - rise) * i / 4
        entry.cyl(x, y + 0.57, side * 2.11, 0.067, 0.076, 1.23, 'steel')
      })
    }
    entry.surface(1, 1, (u, v) => [1.68 + u * 9.52, rise + (0.31 - rise) * u, (v - 0.5) * 4.65], 'concrete')
    entry.box(0, h * 0.99, 0, 0.16, 0.14, 4.6, 'metal')
    entry.rod([0, rise, -2.21], [0, h * 0.99, 2.21], 0.077, 'metal')
    for (const sign of [-1, 1]) {
      const ridge = (x,z,width,depth) => each(5,(index)=>kit.box(x,h*(0.15+index*0.17),z,width,0.055,depth,'dark'))
      ridge(0, sign * d * 0.495, w, 0.24)
      ridge(sign * w * 0.495, 0, 0.24, d)
      each(Math.ceil(w/3),(_,pos)=>kit.rod([pos*w,0,sign*d*0.495],[pos*w+0.7,h*0.85,sign*d*0.495],0.045,'dark'))
      each(Math.ceil(d/3),(_,pos)=>kit.rod([sign*w*0.495,0,pos*d],[sign*w*0.495,h*0.85,pos*d+0.7],0.045,'dark'))
      for(const inset of [0,0.55]) {
        kit.box(0,h*0.87,sign*(d*0.495-inset),w,0.08,0.09,'dark')
        kit.box(sign*(w*0.495-inset),h*0.87,0,0.09,0.08,d,'dark')
      }
      each(Math.ceil(w / 8), (_, pos) =>
        kit.cyl(w * pos, h * 0.47, sign * d * 0.495, 0.16, 0.2, h * 0.94, 'steel'),
      )
      each(Math.ceil(d / 8), (_, pos) =>
        kit.cyl(sign * w * 0.495, h * 0.47, d * pos, 0.16, 0.2, h * 0.94, 'steel'),
      )
    }
  }),
  water_buoy: definePrimitive('water_buoy', ({ w, d, h, variant }, kit) => {
    const r = Math.min(w, d) * 0.4
    kit.cyl(0, h * 0.22, 0, r * 0.92, r, h * 0.24, 'steam', 20)
    kit.ring(0, h * 0.29, 0, r, r, 0.14, 'gas')
    kit.cyl(0, h * 0.58, 0, 0.13, 0.24, h * 0.7, 'metal')
    kit.box(0, h * 0.75, 0, r * 1.55, 0.12, r * 0.9, 'solarPanel').rotation.x = 0.32
    kit.beacon(0, h, 0, 0.23)
    kit.cyl(0, 0, 0, 0.32, 0.18, h * 0.34, 'dark')
    if (variant === 'weather')
      each(3, (index) => {
        const angle = (TAU * index) / 3
        kit.rod(
          [0, h * 0.92, 0],
          [r * 0.64 * Math.cos(angle), h * 0.92, r * 0.64 * Math.sin(angle)],
          0.08,
          'steel',
        )
        kit.oval(r * 0.64 * Math.cos(angle), h * 0.92, r * 0.64 * Math.sin(angle), 0.23, 0.15, 0.23, 'dark')
      })
  }),
  rotary_parlor: definePrimitive(
    'rotary_parlor',
    ({ w, d, h, stalls = 24 }, kit, roof, inside) => {
      const r = Math.min(w, d) * 0.47
      kit.cyl(0, 0.4, 0, r, r, 0.8, 'tile', 48)
      const carousel = inside.moving('rotating milking deck', 0, 1, 0)
      inside.parent.visible = true
      carousel.ring(0, 0, 0, r * 0.68, r * 0.68, r * 0.12, 'steel')
      each(stalls, (index) => {
        const a = (index * TAU) / stalls
        carousel.rod(
          [r * 0.56 * Math.cos(a), 1, r * 0.56 * Math.sin(a)],
          [r * 0.79 * Math.cos(a + 0.045), 1.6, r * 0.79 * Math.sin(a + 0.045)],
          0.2,
          'metal',
        )
        if (!(index % 3))
          kit.cyl(r * 0.9 * Math.cos(a), h * 0.42, r * 0.9 * Math.sin(a), 0.36, 0.44, h * 0.84, 'steel')
      })
      animate(kit.ctx, 'milking-platform', (_, time) => {
        carousel.parent.rotation.y = time * 0.07
      })
      roof.surface(
        32,
        6,
        (u, v) => [
          Math.cos(u * TAU) * r * (1 - v * 0.9),
          h * (0.75 + 0.24 * v),
          Math.sin(u * TAU) * r * (1 - v * 0.9),
        ],
        'glassRoof',
      )
    },
    { building: true },
  ),
  silage_bunker: definePrimitive('silage_bunker', ({ w, d, h, bays = 3 }, kit) => {
    kit.box(0, 0.2, 0, w, 0.4, d, 'plinth')
    kit.box(0, h * 0.45, -d * 0.48, w, h * 0.9, 0.8, 'concrete')
    for (let i = 0; i <= bays; i++) kit.box((i / bays - 0.5) * w, h * 0.5, 0, 0.85, h, d, 'concrete')
    each(bays, (_, pos) => {
      kit.oval(pos * w, 0.45, 0, (w / bays) * 0.46, h * 0.72, d * 0.44, 'olive')
      each(4, (_, stripe) =>
        kit.surface(
          12,
          1,
          (u, v) => [
            pos * w + (v - 0.5) * 0.42 + ((stripe * w) / bays) * 0.7,
            0.5 + h * 0.65 * Math.sin(u * Math.PI),
            -Math.cos(u * Math.PI) * d * 0.4,
          ],
          'ink',
        ),
      )
    })
  }),
  venlo_greenhouse: definePrimitive(
    'venlo_greenhouse',
    ({ w, d, h, spans = 6, roofVents, shadeNet, workBay }, kit, roof, inside) => {
      kit.box(0, 0.18, 0, w, 0.36, d, 'earth')
      const openSpan = x => workBay && Math.abs(x - workBay.x - 5) < 24
      grid(6, spans, w, d, (x, z) => {
        if (openSpan(x) && z > workBay.z - 15) return
        inside.box(x, 0.66, z, (w / spans) * 0.65, 1.13, (d / 6) * 0.8, 'leaf')
        kit.cyl(x - (w / spans) * 0.48, h * 0.34, z, 0.22, 0.22, h * 0.68, 'metal')
      })
      inside.parent.visible = true
      for (const sign of [-1, 1]) {
        kit.box(0, h * 0.34, sign * d * 0.49, w, h * 0.68, 0.2, 'greenhouseGlass')
        kit.box(sign * w * 0.49, h * 0.34, 0, 0.2, h * 0.68, d, 'greenhouseGlass')
      }
      each(spans, (index, pos) => {
        const strip = roof.part('Venlo span', pos * w, 0, 0)
        strip.parent.rotation.y = Math.PI / 2
        if (openSpan(pos * w)) {
          strip.gable(d * 0.218, h * 0.68, 0, d * 0.564, w / spans, h * 0.3, 'greenhouseGlass')
          return
        }
        strip.gable(0, h * 0.68, 0, d, w / spans, h * 0.3, 'greenhouseGlass')
        each(7, (_, frac) => {
          const x = frac * d
          for (const side of [-1, 1])
            strip.rod([x, h * 0.68, ((side * w) / spans) * 0.5], [x, h * 0.98, 0], 0.21, 'metal')
        })
        if (roofVents)
          strip.box(
            d * 0.21,
            h * 0.98,
            (-w / spans) * 0.085,
            d * 0.37,
            0.18,
            (w / spans) * 0.21,
            'glassRoof',
          ).rotation.x = -0.48
        if (shadeNet && index % 3 === 0) strip.box(0, h, 0, d * 0.62, 0.12, (w / spans) * 0.29, 'olive')
      })
    },
    { building: true },
  ),
  ras_tank_hall: definePrimitive(
    'ras_tank_hall',
    ({ w, d, h, rows = 3, columns = 4, tankMaterial, biofilter, drumFilter }, kit, roof, inside) => {
      kit.box(0, 0.18, 0, w, 0.36, d, 'tile')
      inside.parent.visible = true
      for (const sign of [-1, 1]) {
        kit.box(0, h * 0.17, sign * d * 0.49, w, h * 0.34, 0.7, 'ivory')
        kit.box(sign * w * 0.49, h * 0.17, 0, 0.7, h * 0.34, d, 'ivory')
      }
      grid(rows, columns, w * 0.78, d * 0.9, (x, z) => {
        x -= w * 0.075
        const r = Math.min((w * 0.78) / columns, (d * 0.9) / rows) * 0.38
        inside.cyl(
          x,
          h * 0.22,
          z,
          r,
          r * 0.91,
          h * 0.44,
          tankMaterial === 'fiberglass' ? 'industrialWater' : 'cobalt',
          32,
        )
        inside.water(x, h * 0.45, z, r * 1.93, r * 1.93, true)
        for (const side of [-1, 1]) {
          inside.cyl(x + side * r * 0.66, h * 0.445, z + side * r * 0.21, r * 0.085, r * 0.085, h * 0.006, 'beaconCyan')
        }
        inside.ring(x, h * 0.46, z, r, r, 0.35, 'metal')
        inside.ring(x, h * 0.47, z, r * 0.46, r * 0.4, 0.13, 'glassRoof')
        inside.rod([x, h * 0.28, z + r], [x, h * 0.28, z + r * 1.32], 0.38, 'industrialWater')
      })
      each(rows, (_, pos) => {
        const pipeZ = pos * d * 0.9 + d / (rows * 2.6)
        inside.rod(
          [-w * 0.46, 1, pipeZ],
          [w * 0.38, 1, pipeZ],
          0.48,
          'industrialWater',
        )
        inside.box(w * 0.30, 1.7, pipeZ, 2.1, 2.7, 1.4, 'steel')
        inside.box(w * 0.30, 2.85, pipeZ + 0.69, 1.55, 0.34, 0.24, 'beaconGreen')
      })
      if (biofilter) {
        inside.box(w * 0.39, h * 0.27, -d * 0.17, w * 0.12, h * 0.54, d * 0.33, 'olive')
        inside.box(w * 0.39, h * 0.42, -d * 0.005, w * 0.045, h * 0.09, 0.24, 'display')
        inside.box(w * 0.39, h * 0.55, -d * 0.04, w * 0.062, 0.24, 0.42, 'beaconGreen')
      }
      if (drumFilter) inside.rod([w * 0.39, h * 0.32, 0], [w * 0.39, h * 0.32, d * 0.32], w * 0.046, 'metal')
    },
    { building: true },
  ),
  fishery_pv: definePrimitive('fishery_pv', (params, kit) => {
    const { w, d, h, walkway } = params
    kit.water(0, 0.24, 0, w, d)
    panelField(kit, { ...params, w: w * 0.94, d: d * 0.91 })
    if (walkway) {
      kit.box(0, h * 0.36, 0, w * 0.98, 0.45, 1.7, 'wood')
      kit.rod([-w * 0.49, h * 0.36 + 1.2, 0.8], [w * 0.49, h * 0.36 + 1.2, 0.8], 0.14, 'gas')
    }
  }),
  tea_terrace: definePrimitive('tea_terrace', ({ w, d, h, terraces = 6, curvedRows = true }, kit) => {
    const depth = d / terraces, rise = h / terraces
    const curve = u => curvedRows ? depth * (0.17 * Math.sin(u * TAU + 1.41) + 0.09 * Math.sin(u * TAU * 2)) : 0
    const levelAt = (u, i) => Math.max(0, terraces - i - 0.5) * rise *
      (0.13 + 0.87 * Math.sin(Math.PI * u) ** 0.59) - 0.068
    const axis = 0.615, centre = (axis - 0.5) * w
    const lane = Math.min(0.03, 2.31 / w)
    each(terraces, (i, pos) => {
      const z = pos * d
      const at = (u, offset) => z + curve(u) + offset * depth
      // Close all sides and roll the row ends down into the embankment.
      kit.surface(60, 3, (u, v) => [(u - 0.5) * w, levelAt(u, i), at(u, v * 0.88 - 0.5)], 'soil')
      kit.surface(60, 3, (u, v) => [(u - 0.5) * w, levelAt(u, i + v), at(u, 0.38 + v * 0.12)], 'grass')
      if (!i) kit.surface(60, 2, (u, v) => [(u - 0.5) * w, -1 + (1 + levelAt(u, i)) * v, at(u, -0.5)], 'earth')
      for (const side of [0, 1]) {
        kit.surface(6, 1, (u, v) => [(side - 0.5) * w, -1 + (1 + levelAt(side, i)) * v, at(side, u - 0.5)], 'grass')
        const from = side ? axis + lane : 0.033, to = side ? 0.966 : axis - lane
        each(3, (j, row) => {
          const hedge = (u, v) => {
            const t = from + u * (to - from)
            const round = Math.sin(Math.PI * v) ** 0.61 * Math.min(1, Math.min(u, 1 - u) * 44)
            const crown = 1.82 + 0.17 * Math.sin(t * 126 + i + j) + 0.12 * Math.cos(t * 196 + 4 * v)
            return [(t - 0.5) * w, levelAt(t, i) + 0.03 + round * crown, at(t, -0.045 + row * 0.832 + (v - 0.5) * 0.226)]
          }
          kit.surface(side ? 45 : 62, 8, hedge, (i + j) % 3 === 0 ? 'leaf' : 'leafLight')
          // Picked shoots break the perfectly smooth edge of a model hedge.
          each(side ? 22 : 33, (q, f) => {
            const [x, y, pz] = hedge(f + 0.5, 0.5 + Math.sin(q * 17 + j) * 0.164)
            const leaves = kit.mesh(new THREE.IcosahedronGeometry(1, 0), q % 3 ? '#63823c' : '#7b993e', x, y - 0.197, pz)
            leaves.scale.set(1.57 + Math.sin(q + i) * 0.39, 0.37, 1.19)
            leaves.rotation.y = Math.sin(q * 2.1) * 0.57
          })
        })
      }
      const y = levelAt(axis, i)
      each(10, (step, f) => {
        const top = y - Math.max(0, (step - 6) / 4) * (y - levelAt(axis, i + 1))
        kit.box(centre, top - 0.162, at(axis, f), lane * w * 2.04, 0.571, depth / 10 + 0.02, 'earth')
      })
      if (i % 2 === 0 && Math.abs(at(axis, 0) - (kit.ctx.workSite?.z ?? Infinity)) > 10) {
        const group = kit.part('tea pickers', centre, y + 0.134, at(axis, 0))
        occupant(group, -1.6, 0, 0, -1.5, 1.69, 'visitor', i + 1)
        group.cyl(-1.6, 2.99, 0, 0.16, 0.72, 0.54, '#b88d4b')
        group.cyl(-0.6, 0.52, 0.52, 0.72, 0.61, 1.05, 'timber')
        group.cyl(-0.6, 1.036, 0.52, 0.638, 0.631, 0.102, 'leaf')
      }
    })
  }),
  orchard_grid: definePrimitive('orchard_grid', ({ w, d, h, rows = 6, columns = 8, dripLines, workBay }, kit) => {
    kit.surface(1, 1, (u, v) => [(u - 0.5) * w, h * 0.2 * v, (v - 0.5) * d], 'grass')
    grid(rows, columns, w * 0.91, d * 0.92, (x, z, row, col) => {
      if (workBay && Math.hypot(x - workBay.x, z - workBay.z) < 10) return
      const plant = kit.part('fruit tree', x, h * 0.2 * (z / d + 0.5), z)
      plant.parent.scale.setScalar(Math.min(h * 0.1, (w / columns) * 0.13, (d / rows) * 0.13))
      tree(plant)
      each(4, (index) =>
        plant.oval(
          Math.cos(index * 2 + row) * 2,
          4.85 + index * 0.24,
          Math.sin(index * 2 + col) * 2,
          0.32,
          0.36,
          0.32,
          'steam',
        ),
      )
    })
    if (dripLines)
      each(rows, (_, pos) =>
        kit.rod(
          [-w * 0.49, h * 0.2 * (pos + 0.5) + 0.15, pos * d * 0.92 + 1],
          [w * 0.49, h * 0.2 * (pos + 0.5) + 0.15, pos * d * 0.92 + 1],
          0.23,
          'steel',
        ),
      )
  }),
  grain_dryer_tower: definePrimitive('grain_dryer_tower', ({ w, d, h, towers = 3, hotAirFurnace }, kit) => {
    each(towers, (_, pos) => {
      const x = pos * w * 0.88,
        wide = (w / towers) * 0.66
      kit.box(x, h * 0.49, -d * 0.14, wide, h * 0.76, d * 0.33, 'corrugated')
      each(6, (index) => kit.box(x, h * (0.2 + index * 0.106), -d * 0.14, wide * 1.03, 0.53, d * 0.35, 'cobalt'))
      kit.gable(x, h * 0.87, -d * 0.14, wide * 1.06, d * 0.38, h * 0.1, 'metal')
      kit.cyl(x, h * 0.41, d * 0.17, wide * 0.19, wide * 0.19, h * 0.25, 'steel')
      kit.cyl(x, h * 0.2, d * 0.17, wide * 0.19, 0.45, h * 0.18, 'metal')
      kit.rod([x, h * 0.54, d * 0.17], [x, h * 0.61, 0], 0.73, 'steam')
      kit.box(x + wide * 0.56, h * 0.49, -d * 0.12, 1.4, h * 0.98, 1.6, 'steel')
    })
    if (hotAirFurnace) {
      kit.box(0, h * 0.16, d * 0.34, w * 0.61, h * 0.32, d * 0.23, 'brick')
      kit.gable(0, h * 0.32, d * 0.34, w * 0.63, d * 0.25, 1.4, 'rust')
      kit.cyl(w * 0.23, h * 0.4, d * 0.33, 0.6, 1, h * 0.64, 'metal')
    }
  }),
}
