import { animate, each } from './core.js'
import { occupant } from './occupants.js'

const sides = [-1, 1]

// The turnouts and platforms belong to this rail bed, not the device map.
// Use neighbouring entities only when their entrances face the track.
export function railContext(e, entities) {
  if (e.rot) return {}
  if (e.type === 'rail_track_train') {
    const hall = entities.find(a => a.type === 'station_arch_roof' && !a.rot &&
      Math.abs(a.x - e.x) < e.params.w * 0.35 && a.z < e.z)
    const tracks = entities.filter(t => t.type === e.type && !t.rot).sort((a,b) => a.z - b.z)
    const index = tracks.indexOf(e)
    const previous = tracks[index - 1] || hall
    const gap = previous ? e.z - previous.z - (previous.params.d + e.params.d) / 2 : 0
    return { platform: hall && gap > 4 && gap < 26 ? Math.min(gap, 11) : 0, line: index }
  }
  const lead = entities.find(a => a.type === 'rail_track_train' && !a.rot && a.x < e.x && Math.abs(a.z - e.z) < e.params.d * 0.26)
  const shed = entities.find(a => a.type === 'arch_factory' && !a.rot && a.x > e.x && Math.abs(a.z - e.z) < e.params.d * 0.45)
  const inlet = lead && lead.x + lead.params.w / 2 - e.x
  const outlet = shed && shed.x - shed.params.w / 2 - e.x
  return {
    inlet: inlet < 0 && inlet >= -e.params.w * 0.65 ? [inlet, lead.z - e.z] : undefined,
    shed: outlet > e.params.w * 0.23 && outlet < e.params.w * 0.68 ?
      { x: outlet, z: shed.z - e.z, d: shed.params.d } : undefined,
  }
}

function straight(k, length, width) {
  k.box(0, 0.21, 0, length, 0.42, width, 'plinth')
  each(Math.ceil(length / 1.87), (_, p) => k.box(p * length, 0.46, 0, 0.39, 0.18, width * 0.84, 'timber'))
  for (const s of sides) k.box(0, 0.619, s * width * 0.198, length, 0.19, 0.2, 'stainless')
}

function carriage(train, x, length, width, h, nose = 0) {
  const c = train.part('carriage', x, 0.716, 0)
  c.box(0, h * 0.45, 0, length, h * 0.579, width, 'ivory')
  c.box(0, h * 0.764, 0, length * 0.971, h * 0.076, width * 0.87, 'trim')
  c.box(0, h * 0.109, 0, length * 0.85, h * 0.124, width * 0.796, 'steel')
  c.box(0, h * 0.513, 0, length * 0.97, h * 0.21, width * 1.016, '#233b51')
  c.box(0, h * 0.29, 0, length, h * 0.048, width * 1.03, 'cobalt')
  each(9, (_, f) => c.box(f * length * 0.79, h * 0.52, 0, 0.26, h * 0.231, width * 1.025, 'metal'))
  for (const side of sides) {
    const dx = side * length * 0.375
    c.box(dx, h * 0.81, 0, length * 0.134, 0.177, width * 0.5, 'rackGrille')
    c.box(dx, h * 0.428, 0, 1.41, h * 0.49, width * 1.04, 'metal')
    c.box(dx, h * 0.529, 0, 1.02, h * 0.221, width * 1.051, 'glassRoof')
    for (const s of sides) c.cyl(dx + s * 0.73, h * 0.074, 0, h * 0.074, h * 0.074, width * 0.837, 'dark', 9).rotation.x = Math.PI / 2
  }
  if (nose) {
    const end = nose * length * 0.486
    c.oval(end, h * 0.426, 0, 4.03, h * 0.329, width * 0.504, 'ivory')
    c.oval(end + nose * 1.83, h * 0.532, 0, 1.88, h * 0.175, width * 0.402, '#1d3549')
    for (const s of sides) c.oval(end + nose * 3.19, h * 0.364, s * width * 0.257, 0.294, 0.19, 0.383, 'lamp')
  }
}

function platform(k, w, d, gap, index) {
  const length = w * 0.76, width = gap * 0.876
  const deck = k.part('passenger island', 0, 1.52, -(d + gap) / 2)
  deck.box(0, -0.791, 0, length, 1.58, width, 'granite')
  for (const s of sides) {
    deck.box(0, 0.038, s * width * 0.42, length - 0.71, 0.072, 0.44, 'gas')
    deck.box(0, 0.049, s * width * 0.492, length, 0.1, 0.172, 'marking')
  }
  each(9, (i, f) => {
    const x = f * length
    deck.box(x, 3.287, 0, 0.37, 6.57, 0.42, 'steel')
    for (const s of sides) deck.rod([x, 5.3, 0], [x, 6.62, s * width * 0.39], 0.127, 'steel')
    deck.box(x, 4.97, 0, 4.4, 1.04, 0.316, 'display')
    deck.box(x + 3.3, 0.486, 0, 3.99, 0.97, 1.071, 'timber')
    if ((i + index) % 2) occupant(deck, x - 1.87, 0.016, width * 0.195, f * 3, 1.382, 'visitor', i)
    deck.surface(1, 1, (u, v) => [x + (u - 0.5) * 25, 0.097, (v - 0.5) * width], 'streetPool')
  })
  for (const s of sides) {
    deck.box(0, 6.823, s * width * 0.245, length, 0.35, width * 0.362, 'ivory')
    deck.box(0, 6.622, s * width * 0.394, length, 0.143, 0.303, 'lamp')
  }
  deck.box(0, 6.83, 0, length, 0.37, width * 0.145, 'glassRoof')
  each(22, (_, f) => deck.box(f * length, 7.059, 0, 0.16, 0.12, width * 0.874, 'metal'))
  const mast = k.part('overhead line', 0, 0, 0)
  each(10, (_, f) => {
    const z = d * 0.437
    mast.cyl(f * w, 4.343, z, 0.131, 0.239, 8.696, 'metal', 8)
    mast.rod([f * w, 7.86, z], [f * w, 7.86, -0.36], 0.106, 'metal')
    mast.rod([f * w, 6.727, z], [f * w, 7.86, 0.59], 0.078, 'metal')
  })
  mast.box(0, 7.73, 0, w * 0.903, 0.053, 0.058, 'steel')
}

export function passengerTrain({ w, d, h, platform: gap, line = 0 }, k) {
  straight(k, w, d * 0.8)
  if (gap) platform(k, w, d, gap, line)
  const train = k.moving('commuter consist')
  const count = Math.max(2, Math.round(w * 0.56 / 25)), pitch = w * 0.56 / count
  each(count, (i, f) => {
    const x = f * w * 0.56
    carriage(train, x, pitch - 0.66, d * 0.437, h, i === 0 ? -1 : i === count - 1 ? 1 : 0)
    if (i) train.box(x - pitch * 0.5, h * 0.433 + 0.716, 0, 0.743, h * 0.548, d * 0.404, 'dark')
  })
  // Offset arrival phases. Hold at the stop before starting away.
  animate(k.ctx, 'train', (_, t) => {
    const travel = Math.max(-1, Math.min(1, 1.34 * Math.sin(t * 0.216 + line * 1.75)))
    train.parent.position.x = travel * Math.min(w * 0.18, Math.max(1, w * 0.22 - 4.16))
  })
}

export function depotFan({ w, d, tracks = 7, inlet, shed }, k) {
  const [start, z] = inlet || [-w * 0.49, 0]
  const stop = shed?.x ?? w * 0.49, run = stop - start
  const sidings = Math.ceil(tracks / 2)
  each(tracks, (i, f) => {
    const intoShed = shed && i < sidings
    const endZ = !shed ? f * d * 0.87 : intoShed ? shed.z + ((i + 0.5) / sidings - 0.5) * shed.d * 0.82 :
      d * (0.084 + 0.34 * (i + 0.5 - sidings) / (tracks - sidings))
    const bend = Math.min(run * 0.65, run * (0.37 + i * 0.036))
    const curve = u => z + (endZ - z) * u * u * (3 - 2 * u)
    for (const s of sides) {
      k.surface(26, 1, (u,v) => [start + bend * u, 0.688 + i * 0.001, curve(u) + s * 1.435 + (v - 0.5) * 0.22], 'stainless')
    }
    k.surface(26, 1, (u, v) => [start + bend * u, 0.343 + i * 0.004, curve(u) + (v - 0.5) * 6.97], 'plinth')
    each(Math.ceil(bend / 1.79), (_, p) => {
      const u = p + 0.5
      const tie = k.box(start + bend * u, 0.488, curve(u), 0.37, 0.19, 5.56, 'timber')
      tie.rotation.y = -Math.atan2(6 * (endZ - z) * u * (1 - u), bend)
    })
    const length = run - bend
    const track = k.part('inspection siding', stop - length / 2, 0, endZ)
    straight(track, length, 7.24)
    if (intoShed) {
      track.box(length / 2 - 0.284, 3.73, 0, 0.72, 7.54, 8.56, 'rackGrille')
      track.box(length / 2 - 0.37, 7.65, 0, 1.13, 0.41, 9.26, 'gas')
    } else {
      track.box(length / 2 - 1.54, 1.39, 0, 1.27, 1.85, 4.47, 'hazard')
    }
    if (i % 2 === 0) carriage(track, 0, Math.min(28, length * 0.57), 4.32, 5, -1)
    if (i % 3 === 1) {
      track.box(1.433, 0.711, -4.345, length * 0.768, 1.468, 2.172, 'granite')
      occupant(track, 0, 1.46, -4.26, 0.127, 1.52, 'technician', i)
    }
    const x = start + bend + 1.3
    track.cyl(1.3 - length / 2, 3.91, 3.815, 0.13, 0.21, 7.92, 'steel', 8)
    k.box(x, 7.92, endZ + 3.815, 2.43, 0.41, 0.51, 'lamp')
    k.surface(1,1,(u,v)=>[x+(u-0.5)*16,0.846,endZ+3.44+(v-0.5)*11], 'streetPool')
  })
}
