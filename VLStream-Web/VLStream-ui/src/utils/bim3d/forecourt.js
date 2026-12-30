import * as THREE from 'three'
import { each } from './primitives/core.js'
import { vehicle } from './primitives/props.js'

// The main L-shaped approach roads often end just outside a building. Close
// the exits on the flat shoulder of the horizon, before the land starts to rise.
export function perimeterDrive(k) {
  const rx = 211, rz = 150, turn = 22
  for (const side of [-1, 1]) {
    for (const [yaw, extent, offset] of [[0, rx, rz], [Math.PI / 2, rz, rx]]) {
      const road = k.part('perimeter road', yaw ? side * offset : 0, 0, yaw ? 0 : side * offset)
      road.parent.rotation.y = yaw
      const length = 2 * (extent - turn)
      road.box(0, -0.04, 0, length, 0.38, 16, 'granite')
      road.box(0, 0.04, 0, length, 0.34, 10, 'asphalt')
      for (const edge of [-1, 1]) road.box(0, 0.228, edge * 4.72, length, 0.028, 0.16, 'marking')
      each(Math.round(length / 8), (_, f) => road.box(f * length, 0.235, 0, 3.6, 0.033, 0.17, 'marking'))
      each(Math.floor(length / 33), (_, f) => {
        road.cyl(f * length, 3.83, side * 5.6, 0.114, 0.21, 7.6, 'metal', 6)
        road.box(f * length, 7.63, side * 4.6, 0.55, 0.22, 2.4, 'lamp')
        pool(road, f * length, 0.36, side * 2, 22, 16)
      })
    }
    for (const sign of [-1, 1]) {
      const corner = k.part('radius', side * (rx - turn), 0, sign * (rz - turn))
      const arc = (r, width, y, mat) => corner.surface(18, 1, (u, v) => {
        const theta = u * Math.PI / 2, radius = r + width * (v - 0.5)
        return [side * radius * Math.cos(theta), y, sign * radius * Math.sin(theta)]
      }, mat)
      arc(turn, 16, 0.15, 'granite')
      arc(turn, 10, 0.21, 'asphalt')
      for (const edge of [-1, 1]) arc(turn + edge * 4.72, 0.16, 0.228, 'marking')
    }
  }
}

// Measured in the same metres as the recipe. Ground decals are occluded by
// raised kerbs and vehicles and share the theme's two unlit footprint maps.
export function pool(kit, x, y, z, w, d, finish = 'streetPool') {
  kit.mesh(new THREE.PlaneGeometry(w, d).rotateX(-Math.PI / 2), finish, x, y, z)
}

export function planter(k, x, z, w, depth, random) {
  k.box(x, 0.21, z, w, 0.48, depth, 'plinth')
  k.box(x, 0.48, z, w + 0.1, 0.14, depth + 0.08, 'trim')
  k.box(x, 0.56, z, w - 0.36, 0.14, depth - 0.36, 'soil')
  // Low clipped planting, leaving the view of entrances and equipment open.
  const count = Math.ceil(w / 1.55)
  each(count, (i, f) => {
    const crown = k.mesh(new THREE.IcosahedronGeometry(1, 1), i % 3 ? 'leaf' : 'leafLight',
      x + f * (w - 0.36), 0.84, z + (random() - 0.5) * depth * 0.16)
    crown.scale.set(w / count * 0.73, 0.35 + 0.36 * random(), depth * 0.41)
    crown.rotation.y = 0.47 * random()
  })
}

// Two one-way drives run to the same frontage road. Check the outer edges
// before drawing either one, since the user can move the shop or the tanker.
export function stationDrives(kit, { x, z, width, run, routes, path, clear, random }) {
  const offset = width * 0.271, span = Math.min(15.6, width * 0.167)
  const road = routes.find(r => Math.abs(r.uz) < 0.02 && [-1, 1].every(s =>
    r.gap(x + s * (offset + span / 2), z + run) <= 0))
  if (!road || width < 54 || run < 17 || !clear(x, z + run * 0.52, 4.2)) return false
  for (let t = 0; t < run; t += 2) {
    if (!clear(x - offset, z + t, span / 2 + 1) || !clear(x + offset, z + t, span / 2 + 1)) return false
  }
  const end = z + run - road.w / 2, mid = (end + z + 5) / 2
  for (const side of [-1, 1]) {
    const px = x + side * offset
    path(px, z + 0.4, px, end, span + 1.5, 0.262, 'yard')
    path(px, z + 0.4, px, end, span, 0.293, 'asphalt')
    kit.box(px, 0.324, mid, 0.54, 0.051, 5.45, 'marking')
    for (const sign of [-1, 1]) {
      kit.box(px + sign * 0.83, 0.329, mid - side * 1.83, 0.57, 0.061, 2.64, 'marking').rotation.y = sign * side * 0.68
      kit.box(px + sign * (span / 2 - 0.34), 0.323, (end + z + 1) / 2, 0.21, 0.047, end - z - 2, 'marking')
    }
    pool(kit, px, 0.403, mid, span * 1.3, 20)
  }
  const island = offset * 2 - span - 5
  if (clear(x, mid, island / 2)) {
    planter(kit, x, mid, island, 4.4, random)
    for (const s of [-1, 1]) {
      const px = x + s * (island / 2 - 1.23)
      kit.cyl(px, 3.71, mid, 0.14, 0.23, 7.42, 'steel', 8)
      kit.box(px + s * 1.58, 7.45, mid, 3.51, 0.32, 0.77, 'lamp')
    }
  }
  return true
}

function layBy(k, { count, truck, ambulance, random, side }) {
  const bay = truck ? 4.6 : 3.1, depth = truck ? 11 : 6.2
  const total = count * bay, length = total + 6
  k.box(0, -0.085, 0, length, 0.41, depth + 4.6, 'plinth')
  k.box(0, 0.006, 0, length - 0.5, 0.27, depth + 4.1, 'asphalt')
  k.box(0, 0.17, -side * (depth / 2 + 1.1), total, 0.05, 0.16, 'marking')
  each(count + 1, (_, f) => k.box(f * (count + 1) * bay, 0.17, -side * 0.85, 0.13, 0.052, depth + 0.5, 'marking'))
  let parked = 0
  each(count, (i, f) => {
    const x = f * total
    k.box(x, 0.23, -side * (depth / 2 + 0.3), bay * 0.58, 0.17, 0.27, 'hazard')
    if (i && (random() < 0.26 || (truck && parked >= 2))) return
    const paint = ['ivory', 'steel', 'ink', 'cobalt', 'chalk', 'fire'][Math.floor(random() * 6)]
    const v = k.part('service bay', x + (random() - 0.5) * 0.26, 0.16, -side * 0.79)
    v.parent.rotation.y = side * (random() > 0.78 && !truck ? 1 : -1) * Math.PI / 2
    vehicle(v, truck ? 'parkedTrucks' : ambulance && !i ? 'ambulances' : 'cars', paint)
    pool(v, 0, 0.04, 0, truck ? 12 : 7, 4.5, 'contact')
    parked++
  })
  for (const sign of [-1, 1]) {
    const x = sign * (total / 2 + 1.36)
    if (truck) {
      k.box(x, 0.18, 0, 1.1, 0.08, depth - 0.5, 'hazard')
      k.cyl(x, 0.84, -side * depth * 0.48, 0.18, 0.18, 1.5, 'gas')
    } else {
      const bed = k.part('kerb island', x, 0.06, -side * 0.96)
      bed.parent.rotation.y = Math.PI / 2
      planter(bed, 0, 0, depth, 2.2, random)
    }
    k.cyl(x, 3.16, -side * depth / 2, 0.09, 0.17, 6.4, 'metal')
    k.box(x, 6.39, -side * (depth / 2 - 0.49), 0.52, 0.24, 1.4, 'lamp')
    pool(k, x - 2 * sign, 0.211, -side, 14, 13)
  }
}

export function furnishRoads(kit, recipe, { routes, walks, footprints, wet, equipment, service, random }) {
  // Group parking off existing roads. There is no additional road grid and
  // no standing vehicle or light may be placed inside a working envelope.
  const { industryId, terrain, id } = recipe
  const industrial = industryId === 'industrial-mfg' || ['smart-park-04', 'smart-park-05', 'retail-commerce-05'].includes(id)
  const parking = !['smart-agri', 'smart-water', 'gas-station', 'hazardous-production', 'smart-construction'].includes(industryId)
  const onGrade = terrain.type === 'flat' || id === 'smart-park-09'
  if (!onGrade || industryId === 'smart-agri') return
  const occupied = []
  let lots = 0
  for (const r of [...routes].sort((a,b) => b.length - a.length)) {
    const { ux, uz, length, x1, z1, w } = r
    if (length < 34 || w > 26) continue
    const angle = -Math.atan2(uz, ux)
    const locate = (t, n) => [x1 + ux * t - uz * n, z1 + uz * t + ux * n]
    // Keep lights at the actual carriageway, including at night on low-end GPUs.
    for (let t = 12; t < length - 4; t += 24) {
      const [x, z] = locate(t, 0)
      if (!wet(x, z, 1.5) && !footprints.some(gap => gap(x, z) < 1))
        pool(kit, x, 0.41, z, 13 + w * 0.8, 12 + w * 0.45)
    }
    const limit = parking && !service ? 3 : 1
    if (!parking || lots >= limit) continue
    const truck = industrial && lots === 0, count = truck ? 5 : Math.min(10, Math.floor((length - 20) / 3.1))
    if (count < 4) continue
    const span = count * (truck ? 4.6 : 3.1) + 6, depth = truck ? 15.6 : 10.8
    function clear(x, z) {
      return Math.abs(x) < 189 && Math.abs(z) < 111 && !wet(x, z, 3)
        && !footprints.some(gap => gap(x, z) < 4)
        && !routes.some(route => route !== r && route.gap(x, z) < 3.3)
        && !walks.some(route => route.gap(x, z) < 2.1)
        && !occupied.some(gap => gap(x, z) < 4)
        && !equipment.some(p => Math.hypot(p.x - x, p.z - z) < 2.9)
        && Math.abs(kit.ctx.siteElevation(x,z) + 0.2) < 0.27
    }
    for (const side of [-1, 1]) {
      if (lots >= limit) break
      const edge = w / 2 + (service || id === 'smart-park-09' ? 1.5 : 3)
      for (let t = 5 + span / 2; t < length - span / 2 - 4; t += 8) {
        let empty = true
        for (let a = -span / 2; a < span / 2 + 1; a += 2.5) {
          for (let b = 0; b <= depth; b += 2.4)
            if (!clear(...locate(t + a, side * (edge + b)))) { empty = false; break }
          if (!empty) break
        }
        if (!empty) continue
        const [x, z] = locate(t, side * (edge + depth / 2))
        const k = kit.part('lay-by', x, 0, z)
        k.parent.rotation.y = angle
        // A shallow dropped crossing over the sidewalk leads to the bays.
        k.box(0, 0.137, -side * (depth / 2 + (edge - w / 2) / 2), span - 0.5, 0.26, edge - w / 2 + 0.44, 'asphalt')
        layBy(k, { count, truck, ambulance: industryId === 'healthcare' && !lots, random, side: -side })
        occupied.push((px, pz) => Math.max(Math.abs((px-x)*ux + (pz-z)*uz) - span / 2, Math.abs((pz-z)*ux - (px-x)*uz) - depth / 2))
        lots++
        break
      }
    }
  }
  footprints.push(...occupied)
}

export function entranceGarden(k, w, d, random) {
  const bed = Math.min(w * 0.18, 14)
  planter(k, 0, 0, bed, 2.62, random)
  k.box(0, 0.46, 1.86, bed - 1, 0.2, 0.85, 'timber')
  k.box(0, 0.17, 1.84, bed - 1.8, 0.44, 0.54, 'concrete')
  k.box(0, 0.36, 2.22, bed - 1.18, 0.075, 0.075, 'lamp')
  pool(k, 0, 0.11, 2, bed + 4, Math.min(11, d * 0.6))
}
