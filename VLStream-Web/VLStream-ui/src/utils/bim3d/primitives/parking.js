// Bring independent vehicle props and the surfaces under them into the same
// coordinate system. Geometry added here never becomes a building or a device.
export function standOnDeck(item, deck, aircraft) {
  const dx = item.x - deck.x, dz = item.z - deck.z
  const c = Math.cos(deck.rot || 0), s = Math.sin(deck.rot || 0)
  const x = dx * c - dz * s, z = dx * s + dz * c
  if (Math.abs(x) >= deck.params.w / 2 || Math.abs(z) >= deck.params.d * (aircraft ? 0.9 : 0.5)) return
  // The circular ramp occupies the eastern half. Map the garage row into
  // the rectangular deck, keeping the original order and service aisle.
  if (deck.type === 'spiral_garage') return { x: x * 0.45 - deck.params.w * 0.22, z }
  return { x, z }
}

function deckVehicle(item, deck, type) {
  const aircraft = type === 'aircraft', { params, rot = 0 } = deck
  if (deck.type === 'spiral_garage') {
    const p = standOnDeck(item, deck, false)
    return { ...item, x: deck.x + p.x * Math.cos(rot) + p.z * Math.sin(rot),
      z: deck.z + p.z * Math.cos(rot) - p.x * Math.sin(rot),
      y: (params.baseY || 0) + 0.5, scale: item.scale ?? 1.45, rot: rot - Math.PI / 2 }
  }
  const parking = params.variant === 'surface'
  const scale = item.scale ?? (aircraft ? 2.23 : parking ? 1.57 : type === 'ambulances' ? 1.43 : 1)
  return { ...item, scale, rot: aircraft && !item.rot ? rot + Math.PI / 2 : item.rot,
    y: (params.baseY || 0) + (aircraft ? 0.42 : parking ? 0.54 : 0.31) }
}

function extents(items) {
  const x = items.map(p => p.x), z = items.map(p => p.z)
  return { left: Math.min(...x), right: Math.max(...x), back: Math.min(...z), front: Math.max(...z) }
}

// Keep the row together. A few recipes leave too little space between a
// vehicle centre and its loading dock, so test short offsets normal to the row.
function parkingRow(items, type, { blocked, routes }, parallel = false) {
  const { left, right, back, front } = extents(items)
  const across = right - left >= front - back
  const facesZ = parallel ? !across : across
  const truck = type !== 'cars', scale = truck ? 1.42 : 1.56
  const length = truck ? 13.07 : 8.46, width = truck ? 5.88 : 4.71
  const dx = (facesZ ? width : length) / 2, dz = (facesZ ? length : width) / 2
  const rot = facesZ ? -Math.PI / 2 : left < 0 ? Math.PI : 0
  const w = right - left + dx * 2 + 4.6, d = front - back + dz * 2 + 4.6
  const safe = p => {
    for (const sx of [-1, 1]) for (const sz of [-1, 1]) {
      const x = p.x + sx * dx, z = p.z + sz * dz
      if (blocked(x, z, 0.36) || routes.some(r => r.gap(x, z) < 0.47)) return false
    }
    return !blocked(p.x, p.z, 1) && !routes.some(r => r.gap(p.x, p.z) < 1)
  }
  const offsets = [0, 2, -2, 4, -4, 6, -6, 8, -8, 10, -10, 12, -12]
  for (const u of offsets) for (const v of [0, 2, -2, 3, -3, 4, -4]) {
    const mx = across ? v : u, mz = across ? u : v
    const row = items.map(item => ({ ...item, x: item.x + mx, z: item.z + mz, y: 0.057, rot, scale }))
    if (parallel && row.some((p, i) => row.slice(0, i).some(q => Math.abs(p.x - q.x) < 2 * dx && Math.abs(p.z - q.z) < 2 * dz))) return
    if (!row.every(safe)) continue
    return { items: row, x: (left + right) / 2 + mx, z: (back + front) / 2 + mz, w, d, length, width, truck }
  }
}

export function planParking(recipe, site) {
  const lots = []
  const props = recipe.props.map(prop => {
    if (!['cars', 'aircraft', 'ambulances', 'parkedTrucks', 'fireTrucks'].includes(prop.type)) return prop
    const aircraft = prop.type === 'aircraft'
    const decks = recipe.entities.filter(e => aircraft ? e.type === 'airport_terminal'
      : e.type === 'toll_canopy' || (prop.type === 'cars' && e.type === 'spiral_garage') ||
        (e.type === 'interior_garage' && e.params.variant === 'surface'))
    const candidates = []
    const items = prop.items.map(item => {
      if (item.y != null || item.baseY != null) return item
      const deck = decks.find(e => standOnDeck(item, e, aircraft))
      if (deck) return deckVehicle(item, deck, prop.type)
      if (site && !aircraft && !item.rot && item.scale == null) candidates.push(item)
      return item
    })
    if (!candidates.length) return { ...prop, items }
    const lot = parkingRow(candidates, prop.type, site) || parkingRow(candidates, prop.type, site, true)
    if (!lot) return { ...prop, items }
    lots.push(lot)
    const aligned = new Map(candidates.map((p, i) => [p, lot.items[i]]))
    return { ...prop, items: items.map(p => aligned.get(p) || p) }
  })
  return { lots, props }
}

function approach(lot, { routes, blocked, path }) {
  const { x, z, w, d, truck } = lot
  const width = truck ? 7.35 : 5.54
  let best
  for (const s of [-1, 1]) for (const f of [-0.42, 0, 0.42]) {
    const exits = [[x + s * (w / 2 - 2), z + f * (d - width)], [x + f * (w - width), z + s * (d / 2 - 2)]]
    for (const [px, pz] of exits) for (const route of routes) {
      const t = Math.max(0, Math.min(route.length, (px - route.x1) * route.ux + (pz - route.z1) * route.uz))
      const ex = route.x1 + route.ux * t, ez = route.z1 + route.uz * t
      const length = Math.hypot(ex - px, ez - pz)
      if (length > 106 || length >= (best?.length ?? Infinity)) continue
      if (length < route.w * 0.5) return
      let clear = true
      for (let i = 0; i < length; i += 2) {
        if (blocked(px + (ex - px) * i / length, pz + (ez - pz) * i / length, width / 2)) { clear = false; break }
      }
      if (clear) best = { px, pz, ex, ez, length }
    }
  }
  if (best) path(best.px, best.pz, best.ex, best.ez, width, 0.054, truck ? 'yard' : 'asphalt')
}

// Unoccupied bays have markings but no extra vehicles. Treat each row of a
// hospital or residential lot separately and leave crossings completely clear.
export function emptyBays({ items, truck, width, length }, { routes, blocked }) {
  if (truck) return []
  const empty = []
  for (const p of items) {
    const across = Math.abs(Math.cos(p.rot)) < 0.01
    const along = across ? 'x' : 'z', row = across ? 'z' : 'x'
    const q = items.filter(item => item[row] === p[row] && item[along] > p[along])
      .sort((a, b) => a[along] - b[along])[0]
    if (!q) continue
    const gap = q[along] - p[along]
    const count = Math.min(7, Math.floor(gap / width) - 1)
    for (let i = 0; i < count; i++) {
      const item = { ...p, [along]: (q[along] + p[along]) / 2 + (i - (count - 1) / 2) * width }
      const clear = (x, z) => !blocked(x, z, 0.4) && routes.every(r => r.gap(x, z) > 0.6)
      if (clear(item.x, item.z) && [-1, 1].every(s => [-1, 1].every(t =>
        clear(item.x + s * (across ? width : length) / 2, item.z + t * (across ? length : width) / 2)))) empty.push(item)
    }
  }
  return empty
}

function turningAisle(k, lot, site) {
  const { x, z, w, d, items, truck } = lot
  if (truck || Math.min(w, d) > 14 || Math.max(w, d) < 23) return
  const across = w > d
  const direction = across || Math.cos(items[0].rot) > 0 ? 1 : -1
  const center = (across ? z : x) + direction * ((across ? d : w) / 2 + 1.93)
  const span = across ? w : d, depth = 6.25
  const at = u => across ? [x + u, center] : [center, z + u]
  for (let t = -span / 2; t < span / 2; t += 2) if (site.blocked(...at(t), depth / 2)) return
  site.path(...at(-span / 2), ...at(span / 2), depth, 0.049, 'asphalt')
  const [cx, cz] = at(0)
  const drive = k.part('parking aisle', cx, 0.087, cz)
  if (!across) drive.parent.rotation.y = -Math.PI / 2
  for (let t = -span / 2 + 3; t < span / 2 - 1; t += 6.4) {
    if (site.routes.some(r => r.gap(...at(t)) < 5)) continue
    drive.box(t, 0, (across ? direction : -direction) * 2.88, 5.65, 0.046, 0.146, 'marking')
  }
  return { x: cx, z: cz, w: across ? span : depth, d: across ? depth : span }
}

export function paintParking(k, lot, site) {
  const { x, z, w, d, items, width, length, truck } = lot
  k.box(x, -0.196, z, w, 0.483, d, truck ? 'yard' : 'asphalt')
  const vacant = emptyBays(lot, site)
  for (const item of [...items, ...vacant]) {
    const bay = k.part('bay', item.x, 0.071, item.z)
    bay.parent.rotation.y = item.rot
    for (const s of [-1, 1]) {
      bay.box(0, 0, s * width / 2, length, 0.033, 0.164, 'marking')
      bay.box(-length * 0.48, 0, s * 0.417 * width, 0.159, 0.036, 0.18 * width, 'marking')
      bay.box(-length * 0.451, 0.14, s * 0.29 * width, 0.327, 0.253, 1.062, 'hazard')
    }
    if (items.includes(item)) site.pool(bay, 0, 0.044, 0, length * 1.33, width * 1.33, 'contact')
  }
  const aisle = turningAisle(k, lot, site)
  approach(aisle || lot, site)
}
