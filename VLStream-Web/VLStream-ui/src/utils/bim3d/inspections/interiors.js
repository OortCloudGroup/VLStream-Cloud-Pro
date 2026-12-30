import { each } from '../primitives/core.js'
import { DetailMesh } from '../primitives/detailMesh.js'
import { bench, cord, disc, enamel, louver, panel, round, rubber, sides, teal } from './tools.js'
import { pot } from './nature.js'
import { kitchenLine } from './catering.js'
import { court, museumInterior, roomReturns, sterileFittings } from './rooms.js'

const rooms = {
  atrium: 'glass', lobby: 'glass', expo: 'glass', station: 'glass', clubhouse: 'glass', civic: 'glass',
  clinic: 'care', ward: 'care', pharmacy: 'care', theatre: 'clean', imaging: 'clean', cleanroom: 'clean', lab: 'clean',
  atelier: 'studio', studio: 'studio', office: 'studio', classroom: 'studio', library: 'studio', community: 'studio',
  training: 'factory', workshop: 'factory', welding: 'factory', textile: 'factory', plant: 'factory', warehouse: 'factory',
  foundry: 'factory', stockyard: 'factory', depot: 'factory', hazmat: 'factory', firehouse: 'factory',
  control: 'screens', security: 'screens', data: 'rack', cinema: 'theatre', auditorium: 'theatre', gym: 'arena',
  garage: 'underground', shelter: 'underground', metro: 'underground', tunnel: 'underground',
  canteen: 'dining', boutique: 'dining', museum: 'dining', hotel: 'dining', archive: 'storage',
  pantry: 'storage', grocery: 'storage', shop: 'storage',
  kitchen: 'kitchen', pass: 'kitchen', washroom: 'kitchen',
  barn: 'farm', coop: 'farm', greenhouse: 'farm', hatchery: 'farm',
}

export function isInterior(place) {
  return Object.hasOwn(rooms, place)
}

function windows(k, w, h, finish = 'steel', y = 0, z = -5.25) {
  k.box(0, h / 2 + y, z, w, h, 0.052, 'glassRoof')
  const panes = Math.round(w / 1.54)
  for (let i = 0; i <= panes; i++) k.box((i / panes - 0.5) * w, h / 2 + y, z, 0.054, h, 0.15, finish)
  for (const v of [0, 0.71, 1]) k.box(0, v * h + y, z, w, 0.069, 0.156, finish)
}

export function shelving(k, x, z, w, kind = 'books', h = 2.15) {
  const wood = kind === 'books', shelf = wood ? 'timber' : 'metal'
  const colors = ['#b76443', '#a9ab92', '#608588', '#324c5a', '#c59859', '#ae7749', '#e3d9ae']
  const rows = wood ? 6 : 4
  for (const s of sides) k.box(x + s * w / 2, h / 2, z, 0.04, h, 0.41, shelf)
  for (let i = 0; i <= rows; i++) {
    const y = 0.045 + i * (h - 0.07) / rows
    k.box(x, y, z, w, 0.034, 0.42, shelf)
    if (!i) continue
    const count = Math.round(w / (wood ? 0.057 : 0.225))
    each(count, (j, u) => {
      if (j === i * 2 && i !== 3) return
      const col = (i + j * 7 + j * j) % colors.length, isCase = kind === 'files'
      const yy = y - (h - 0.07) / rows + 0.018, xx = x + u * (w - 0.053)
      const height = (isCase ? 0.76 : 0.47 + col * 0.057) * h / rows
      k.box(xx, yy + height / 2, z + 0.02, (w - 0.082) / count * 0.924, height, 0.29, isCase ? '#af9369' : colors[col])
      if (isCase || wood) k.box(xx, yy + height * 0.75, z + 0.167, w * 0.57 / count, isCase ? 0.068 : 0.015, 0.006, 'chalk')
    })
  }
}

export function rack(k, x, z, detail = false) {
  k.box(x, 1.04, z, 0.61, 2.08, 0.86, '#202a32')
  for (const s of sides) k.box(x + s * 0.286, 1.03, z + 0.446, 0.024, 2, 0.055, 'steel')
  if (detail) return
  each(17, (i, f) => {
    const y = 1.03 + f * 1.94
    k.box(x, y, z + 0.435, 0.51, 0.097, 0.018, 'rackGrille')
    k.box(x - 0.186, y, z + 0.452, 0.065, 0.048, 0.012, 'ink')
    k.box(x + 0.21, y, z + 0.452, 0.019, 0.009, 0.014, i % 5 ? 'beaconGreen' : 'beaconAmber')
  })
}

function seating(k, type) {
  const isCinema = type === 'cinema'
  const seats = new DetailMesh()
  for (let row = 0; row < 7; row++) {
    const y = row * 0.17, z = -2.3 - row * 0.97
    k.box(0, y - 0.013, z, 16, 0.19, 0.97, 'carpet')
    for (const s of sides) k.box(s * 0.507, y + 0.092, z, 0.115, 0.016, 0.27, 'lamp')
    each(18, (_, f) => {
      const x = f * 11.6 + (row % 2 ? Math.sign(f) * 0.172 : 0)
      if (Math.abs(x) < 0.54) return
      const mat = isCinema ? '#702738' : '#9b4031'
      const edge = isCinema ? '#421d2c' : '#69322b'
      seats.box('#252632', [x, y + 0.275, z], [0.114, 0.38, 0.151])
      seats.box(edge, [x, y + 0.451, z], [0.548, 0.094, 0.48])
      seats.oval(mat, [x, y + 0.501, z + 0.037], [0.281, 0.074, 0.262], -0.046)
      seats.box(edge, [x, y + 0.768, z - 0.222], [0.539, 0.586, 0.11], -0.136)
      seats.profile(mat, [[0.514, 0.231, 0.061], [0.595, 0.273, 0.089], [0.875, 0.281, 0.074],
        [1.035, 0.276, 0.092], [1.096, 0.226, 0.071], [1.118, 0.01, 0.01]]
        .map(([dy, rx, rz]) => [y + dy, rx, rz, z - 0.073 - 0.136 * dy, x]), 14)
      for (const s of sides) {
        const px = x + s * 0.281
        seats.box('#292a2c', [px, y + 0.523, z - 0.013], [0.043, 0.354, 0.377])
        seats.box(isCinema ? '#351b21' : '#ad805a', [px, y + 0.711, z - 0.01], [0.061, 0.042, 0.418])
      }
    })
  }
  seats.mount(k, 'upholstered seats')
  k.box(0, 3.74, -9.057, 18.46, 7.48, 0.23, isCinema ? '#344458' : 'timber')
  if (isCinema) k.box(0, 3.62, -8.91, 12, 4.22, 0.038, '#9cb2be')
  else each(8, (_, f) => k.box(f * 13, 3.75, -8.91, 0.085, 3.11, 0.05, 'lamp'))
}

function serviceHall(k, place, room) {
  const sterile = room === 'clean', doors = place === 'ward' ? 5 : 3
  k.box(0, 2.4, -4.27, 19, 4.8, 0.16, '#e2e7e4')
  k.box(0, 1.04, -4.142, 19, 0.122, 0.09, sterile ? 'steel' : 'timber')
  each(doors, (i, f) => {
    const x = f * 13.25
    k.box(x, 1.26, -4.05, 1.85, 2.52, 0.22, sterile ? '#70a39c' : '#8ea8a8')
    for (const s of sides) {
      k.box(x + s * 0.439, 1.2, -3.919, 0.859, 2.4, 0.065, sterile ? '#9ac1be' : enamel)
      k.box(x + s * 0.441, 1.54, -3.879, 0.421, 0.66, 0.02, '#476e7a')
      k.box(x + s * 0.118, 1.124, -3.815, 0.036, 0.45, 0.062, 'metal')
    }
    k.box(x, 2.64, -4, 0.61, 0.124, 0.082, 'beaconGreen')
  })
  if (!sterile) {
    for (const x of [-2.8, 3.4]) {
      bench(k, x, -2.89, 2.43, 0.51, 0.462, 'timber')
      k.box(x, 0.67, -3.12, 2.4, 0.432, 0.092, '#559a98')
      pot(k, x + 1.57, 0, -2.93, 0.65)
    }
  } else sterileFittings(k, place)
}

function factory(k, place, farm) {
  const height = farm ? 4.18 : 5.8
  const glass = place === 'greenhouse'
  k.box(0, 0.362, -7.22, 25, 0.724, 0.171, 'concrete')
  windows(k, 25, height - 0.65, 'metal', 0.72, -7.22)
  each(7, (i, f) => {
    const x = f * 24
    k.box(x, height / 2, -6.94, 0.176, height, 0.27, 'steel')
    k.truss([x, height - 0.31, -7.22], [x, height - 0.31, 6], 0.42, 14, 'steel', 0.035)
    if (farm && !glass && place !== 'hatchery' && i % 2) k.fan(x + 1.57, 2.06, -6.79, 0.83)
    if (glass) k.box(x, height + 0.1, -0.04, 3.38, 0.045, 14.4, 'greenhouseGlass')
  })
  if (!farm) {
    for (const z of [-1.65, -3.36]) k.box(0, 0.006, z, 22, 0.007, 0.057, '#e8b543')
    for (const x of [-4.56, 2.86]) {
      k.box(x, 4.66, -5.93, 6.98, 0.43, 0.31, '#d6922e')
      k.box(x, 4.36, -5.98, 1.21, 0.46, 0.76, '#47596a')
      k.box(x, 1.31, -5.31, 3.62, 2.62, 1.04, 'corrugated')
      for (const side of sides) {
        k.box(x + side * 1.64, 1.3, -4.72, 0.29, 2.6, 0.24, '#426888')
        louver(k, x + side * 1.19, 0.77, -4.758, 0.43, 0.87)
      }
      k.box(x, 1.57, -4.74, 1.87, 1.16, 0.2, '#304651')
    }
  }
}

// Unlabelled schematic illustrations avoid suggesting a live feed or process reading.
function controlWall(k, action) {
  const map = action === 'terrain', process = action === 'interlock'
  const fascia = k.part('control wall', 0, 1.89, -4.66)
  fascia.box(0, 0, 0, 11.85, 2.17, 0.109, '#152934')
  if (process || map) {
    const colors = map ? ['#547d86', '#638e90', '#6e9d92'] : ['#54818d', '#93b1a4', '#61adba']
    each(4, (r, v) => each(8, (c, u) => {
      const x = u * 10.62, y = 1.69 * v
      if (map) {
        const ell = fascia.oval(x, y, 0.065 + 0.007 * r, 0.452 + Math.sin(r + c) * 0.216, 0.244, 0.01, colors[(c + r) % 3])
        ell.rotation.z = Math.cos(r + c)
      } else {
        const tint = colors[(r + c) % 3]
        fascia.box(x, y, 0.082, 1.354, 0.022, 0.009, tint)
        fascia.box(x + 0.43, y + 0.109, 0.081, 0.026, 0.274, 0.009, tint)
        if ((r + c) % 3) {
          round(fascia, x, y, 0.101, 0.266, 0.297, 0.043, 0.021, tint)
          fascia.box(x, y + 0.047, 0.126, 0.166, 0.036, 0.008, rubber)
        } else disc(fascia, x, y, 0.087, 0.106, 0.036, tint)
      }
    }))
    if (map) {
      each(6, (i, f) => {
        const path = Array.from({ length: 14 }, (_, j) => [j * 0.844 - 5.489, f * 1.517 + Math.sin(i + j * 0.645) * 0.326, 0.13])
        cord(fascia, path, i === 2 ? 0.053 : 0.014, i === 2 ? '#419ccc' : '#b7cbc3')
        disc(fascia, ...path[i + 3], 0.067, 0.032, '#e7b36c')
      })
    }
  } else {
    each(7, (i, u) => each(2, (j, v) => {
      const pane = fascia.part('camera diagram', u * 11.72, v * 2.067, 0.058)
      pane.box(0, 0, 0, 1.633, 0.98, 0.012, (i + j) % 3 ? '#73939d' : '#80979d')
      pane.box(0, -0.311, 0.009, 1.633, 0.362, 0.008, '#4a6266')
      each(3, (c, f) => {
        const height = 0.239 + Math.abs(Math.sin(i + j * 3.234 + c * 31.086)) * 0.358
        pane.box(f * 1.398, height / 2 - 0.195, 0.018, 0.413, height, 0.008, (i + c) % 2 ? '#315169' : '#4b6d7f')
        each(3, (_, t) => pane.box(f * 1.398, height * (t + 0.5) - 0.195, 0.026, 0.374, 0.046, 0.008, '#8dabac'))
      })
      pane.box(0.222 * Math.sin(i + j), -0.362, 0.019, 0.37, 0.242, 0.009, '#324653')
      pane.box(-0.64, 0.409, 0.009, 0.214, 0.045, 0.016, '#d2ded6')
    }))
  }
}

export function interior(k, place, action) {
  const room = rooms[place]
  const floor = {
    studio: 'timber', glass: 'granite', kitchen: 'tile', factory: 'concrete', arena: 'timber',
    screens: 'carpet', theatre: 'timber', rack: 'antiStaticFloor', underground: 'concrete', farm: 'concrete',
  }[room] || 'tile'
  k.box(0, -0.083, 0, 45, 0.166, 45, floor)
  const tw = ['theatre', 'arena', 'glass', 'factory', 'farm'].includes(room) ? 5.9 : 3.72
  roomReturns(k, room, tw)
  // Baffles and strips leave open spans for tall equipment and high-angle shots.
  each(5, (i, f) => {
    const x = f * 11
    k.box(x, tw, -2.32, 0.22, 0.086, 11, 'metal')
    k.box(x, tw - 0.058, -2.32, 0.165, 0.023, 10.97, 'lamp')
  })
  if (place === 'museum') museumInterior(k)
  else if (room === 'factory' || room === 'farm') factory(k, place, room === 'farm')
  else if (room === 'care' || room === 'clean') serviceHall(k, place, room)
  else if (room === 'theatre') seating(k, place)
  else if (room === 'rack' || room === 'screens') {
    k.box(0, 2.25, -5, 18, 4.5, 0.18, '#45586a')
    if (room === 'rack') {
      each(17, (_, u) => rack(k, u * 11, -3.7))
      for (const z of [-1.34, -3.14]) k.box(0, 0.008, z, 18, 0.01, 0.045, '#4b96b2')
    } else {
      controlWall(k, action)
      bench(k, -0.68, -2.41, 7.8, 0.75, 0.77, 'timber', 'dark')
      each(5, (i, f) => {
        panel(k, f * 7.55, 1.08, -2.57, 0.69, 0.41, i % 2 ? 'steel' : 'ink', ['signal','plan','cameras'][i % 3])
        disc(k, f * 7.55, 0.852, -2.57, 0.034, 0.178, 'steel', 'y')
      })
    }
  } else if (room === 'kitchen') {
    kitchenLine(k, place, action)
    if (place === 'pass') windows(k, 9, 1.79, 'ink', 1.09, -1.93)
  } else if (room === 'storage' || place === 'library') {
    k.box(0, 2, -4.25, 18, 4, 0.138, '#e3ded4')
    const kind = place === 'library' ? 'books' : place === 'archive' || place === 'pantry' ? 'files' : 'goods'
    each(7, (_, f) => shelving(k, f * 12, -3.57, 1.71, kind, 2.42))
  } else if (room === 'underground') {
    k.box(0, 1.75, -5, 25, 3.5, 0.2, 'concrete')
    k.box(0, 1.22, -4.879, 25, 0.414, 0.049, place === 'metro' ? teal : '#d9ad52')
    each(5, (_, f) => {
      const x = f * 19.21
      k.box(x, 1.83, -3.94, 0.61, 3.66, 0.61, 'concrete')
      k.box(x, 0.53, -3.94, 0.655, 0.82, 0.655, 'hazard')
      k.box(x, 0.004, -2.48, 0.081, 0.008, 4.88, 'marking')
    })
    for (const y of [2.86, 3.04, 3.22]) disc(k, 0, y, -3.54, 0.071, 24, y === 3.04 ? 'fire' : 'metal', 'x')
  } else {
    const gl = room === 'glass'
    windows(k, 22, gl || room === 'arena' ? 7.6 : 3.84)
    k.box(0, -0.205, -21, 54, 0.4, 32, 'granite')
    if (place === 'atelier') k.box(-4.35, 2.23, -4.91, 5.83, 4.46, 0.12, 'brick')
    if (gl) {
      for (const x of [-6, -1.84, 2.42, 6]) disc(k, x, 3.54, -4.58, 0.206, 7.08, 'ivory', 'y')
      k.box(0, 3.68, -4.58, 24, 0.296, 2.66, 'ivory')
    }
    if (room === 'arena') court(k)
    if (room === 'studio' || room === 'dining') {
      each(4, (_, f) => {
        const x = f * 9.4
        bench(k, x, -3.1, 1.9, 0.83, 0.771, 'timber', 'dark')
        for (const side of sides) {
          k.box(x + side * 0.53, 0.46, -2.315, 0.49, 0.104, 0.478, '#84563e')
          k.box(x + side * 0.53, 0.686, -2.097, 0.49, 0.44, 0.085, '#8a5f48')
          disc(k, x + side * 0.53, 0.218, -2.315, 0.044, 0.436, 'metal', 'y')
        }
        if (place === 'office' || place === 'studio') panel(k, x, 1.047, -3.4, 0.69, 0.42)
        pot(k, x + 0.683, 0.771, -3.3, 0.227)
      })
    }
    if (room !== 'arena') {
      pot(k, -2.86, 0, -3.33, 0.73)
      pot(k, 2.32, 0, -4.08, 0.61)
    }
  }
}
