import { each } from './core.js'
import { panelField } from './energy.js'
import { occupant } from './occupants.js'

// The demonstration plot uses the enclosed lawn between the teaching block
// and the charger access road. Share its limits with terrain grading, parking
// and the footpath builder. A moved building or a new user object takes priority.
export function solarPlot(recipe) {
  if (recipe.id !== 'smart-park-09') return
  const hall = recipe.entities.find(e => e.type === 'slab_building')
  if (!hall || hall.rot || !recipe.entities.some(e => e.params.chargers)) return
  const { x } = hall, front = hall.z + hall.params.d / 2
  const roads = recipe.roads
  const across = roads.filter(r => r.z1 === r.z2 && r.z1 > front && (r.x1 - x) * (r.x2 - x) < 0)
    .sort((a, b) => a.z1 - b.z1)
  if (across.length < 2) return
  const top = across[0].z1 + across[0].w / 2 + 1.6, bottom = across[1].z1 - across[1].w / 2 - 1.6
  const z = (top + bottom) / 2, d = bottom - top
  const edges = roads.filter(r => r.x1 === r.x2 && (r.z1 - z) * (r.z2 - z) < 0)
  if (!edges.some(r => r.x1 < x) || !edges.some(r => r.x1 > x)) return
  const w = 2 * Math.min(63, ...edges.map(r => Math.abs(r.x1 - x) - r.w / 2 - 2))
  if (w < 79 || d < 35 || d > 64) return
  for (const e of [...recipe.entities, ...(recipe.scenery || [])]) {
    const r = Math.hypot(e.params.w, e.params.d) / 2
    if (Math.abs(e.x - x) < (w / 2 + (e.rot ? r : e.params.w / 2)) &&
        Math.abs(e.z - z) < (d / 2 + (e.rot ? r : e.params.d / 2))) return
  }
  return { x, z, params: { w, d } }
}

export function demonstrationWalk(kit, plot, { path, planter, pool, random }) {
  const { x, z, params: { w, d } } = plot
  const half = d / 2
  const k = kit.part('solar demonstration walk', x, 0, z)
  path(x, z - half, x, z + half, 10, 0.17, 'granite')
  path(x - w / 2, z, x + w / 2, z, 5.4, 0.145, 'tile')
  for (const s of [-1, 1]) {
    const cx = s * (w / 4 + 2)
    k.box(s * 4.64, 0.18, 0, 0.35, 0.06, d, 'plinth')
    // A low solar test bed on one side, a shaded teaching terrace on the other.
    const array = k.part('ground-mounted demonstration array', cx, 0, -d * 0.238)
    const width = w * 0.396, depth = d * 0.275
    panelField(array, { w: width, d: depth, h: 3.55, rows: 2, columns: Math.ceil(width / 6.5), tilt: 22 })
    pool(array, 0, -0.075, 0, width * 1.48, depth * 1.52, 'contact')
    planter(k, cx, -half + 2.12, width * 0.95, 2.4, random)
    const seat = k.part('shaded rest area', cx, 0, d * 0.219)
    const length = Math.min(29, width * 0.82)
    seat.box(0, -0.04, 0, length + 6, 0.38, 9.4, 'granite')
    each(4, (_, f) => {
      const px = f * length
      seat.box(px, 1.83, -1.5, 0.25, 3.47, 0.31, 'metal')
      seat.rod([px, 2.54, -1.5], [px, 3.45, 2.26], 0.092, 'steel')
      seat.box(px, 3.53, 0, 0.18, 0.25, 6.3, 'trim').rotation.x = 0.089
      seat.box(px, 0.35, 0.2, length / 5.7, 0.41, 0.72, 'plinth')
      seat.box(px, 0.64, 0.2, length / 5.4, 0.18, 0.85, 'timber')
      seat.box(px, 3.28, 1.73, 2.75, 0.09, 0.16, 'lamp')
    })
    each(9, (_, f) => seat.box(f * length, 3.73, 0, length / 9 - 0.085, 0.17, 6, 'solarPanel').rotation.x = 0.089)
    for (const side of [-1, 1]) seat.box(0, 3.67 + side * 0.27, -side * 3, length, 0.23, 0.18, 'trim')
    pool(seat, 0, 0.19, 1, length * 1.24, 11)
    planter(k, cx, half - 2.3, width * 0.74, 2.48, random)
    for (const t of [-0.37, -0.14, 0.15, 0.38]) {
      const px = s * 5.5
      k.cyl(px, 1.98, d * t, 0.076, 0.16, 4.2, 'metal')
      k.box(px, 4.2, d * t, 1.27, 0.12, 1.8, 'solarPanel').rotation.x = 0.27
      k.box(px - 0.48 * s, 3.81, d * t, 1.15, 0.13, 0.4, 'lamp')
      pool(k, s * 3.7, 0.23, d * t, 11, 13)
    }
    // Interpretation panels have a physical sample, no simulated readings.
    const stand = k.part('solar cell sample', s * 3.64, 0.16, -7)
    stand.parent.rotation.y = -s * 0.7
    stand.box(0, 0.91, 0, 1.9, 1.86, 0.27, 'ivory')
    stand.box(0, 1.21, 0.15, 1.72, 1.03, 0.06, 'solarPanel')
    stand.box(0, 0.45, 0.15, 1.72, 0.14, 0.06, 'cobalt')
    occupant(k, s * 2.36, 0.17, -5.76, s * 2.42, 1, s > 0 ? 'technician' : 'visitor', 1)
  }
}

export function connectSunkenCourt(recipe, kit, { path, planter, pool, random }) {
  const tower = recipe.entities.find(e => e.type === 'twin_towers_bridge')
  const court = recipe.entities.find(e => e.params.sunken)
  if (!tower || !court || tower.rot || court.rot || Math.abs(tower.x - court.x) > 1) return
  const start = tower.z + tower.params.d / 2
  if (start + 12 > court.z - court.params.d / 2) return
  for (const sign of [-1, 1]) {
    const end = court.z + court.params.d / 2
    const x = court.x + sign * (court.params.w / 2 + 6)
    const road = recipe.roads.find(r => r.z1 === r.z2 && r.z1 > end && (r.x1 - x) * (r.x2 - x) < 0)
    const finish = road ? road.z1 - road.w / 2 : end
    path(x, start, x, finish, 10.8, 0.148, 'granite')
    path(x, court.z, court.x + sign * (court.params.w / 2), court.z, 10, 0.159, 'granite')
    const middle = (start + court.z - court.params.d / 2) / 2
    path(tower.x, middle, x, middle, 6.2, 0.121, 'tile')
    for (const t of [0.21, 0.44, 0.75, 0.91]) {
      const z = start + t * (finish - start)
      const light = x + sign * 4.83
      kit.cyl(light, 1.76, z, 0.114, 0.17, 3.47, 'metal')
      kit.cyl(light, 3.74, z, 0.23, 0.23, 0.75, 'lamp')
      pool(kit, x, 0.21, z, 16, 17)
    }
    for (const offset of [-6, 6]) planter(kit, tower.x + sign * 20, middle + offset, 32, 3.1, random)
    const bed = kit.part('sunken court outer planting', x + sign * 8.2, 0, court.z)
    bed.parent.rotation.y = Math.PI / 2
    planter(bed, 0, 0, court.params.d, 3.86, random)
    occupant(kit, x + sign * 1.13, 0.151, middle - 2, Math.PI, 1.07, 'visitor', 1)
  }
}
