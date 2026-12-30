import { each, TAU } from './core.js'
import { occupant } from './occupants.js'

function coffeeTable(k, x, z, size, height, mat) {
  k.cyl(x, height / 2, z, size * 0.21, size * 0.39, height, 'dark')
  k.cyl(x, height, z, size, size, 0.2, mat, 24)
  k.cyl(x, height + 0.4, z, size * 0.16, size * 0.11, 0.68, 'ivory')
  for (const side of [-1,1]) k.oval(x + side * 0.26, height + 0.94, z, 0.58, 0.28, 0.44, 'leafLight')
}

function lounge(k, x, z, w, d) {
  const table = k.part('waiting area', x, 0.35, z)
  table.box(0, 0.04, 0, w, 0.08, d, 'carpet')
  for (const s of [-1, 1]) {
    table.box(0, 0.62, s * d * 0.31, w * 0.73, 0.97, d * 0.25, 'timber')
    table.box(0, 1.45, s * d * 0.42, w * 0.74, 1.78, 0.61, 'rust')
    each(4, (_, f) => table.box(f * w * 0.72, 1.1, s * d * 0.29, w * 0.173, 0.46, d * 0.18, 'orange'))
  }
  coffeeTable(table, -w * 0.1, 0, d * 0.138, 1.13, 'ivory')
  coffeeTable(table, w * 0.1, 0, d * 0.11, 0.88, 'wood')
}

function pot(k, x, y, z, s) {
  const p = k.part('indoor planter', x, y, z)
  p.parent.scale.setScalar(s)
  p.cyl(0, 0.56, 0, 0.97, 0.74, 1.12, 'trim')
  p.cyl(0, 1.13, 0, 0.88, 0.88, 0.06, 'soil')
  each(9, (i) => {
    const a = i * 2.4, r = 0.69 * (1 + Math.sin(i) * 0.23)
    const leaf = p.oval(Math.cos(a)*r, 1.92 + 0.36 * Math.sin(a * 3), Math.sin(a)*r,
      0.34, 1.13, 0.18, i % 3 ? 'leaf' : 'leafLight')
    leaf.rotation.set(0.72, Math.PI/2 - a, 0, 'YXZ')
  })
}

// Shop windows and covered walks face the central street on both sides.
export function streetShops(base, shell, width, depth, p) {
  const height = p.floorHeight, front = depth * 0.272
  const count = p.bays || Math.round(width / 14), bay = width * 0.96 / count
  const colors = ['#255653', '#a34a32', '#36576c', '#996e3f', '#244357']
  if (p.first) base.box(0, 0.137, depth * 0.411, width, 0.307, depth * 0.43, 'granite')
  each(count, (i, f) => {
    const x = f * width * 0.96
    const k = shell.part('street shop', x, 0, front)
    const color = colors[(i + (p.streetSide < 0 ? 2 : 0)) % colors.length]
    const h = height * 0.88, walk = depth * 0.171
    for (const s of [-1, 1]) {
      k.box(s * bay * 0.48, height / 2, 0.37, 0.58, height, 1.19, 'trim')
      k.box(s * bay * 0.48, height / 2, walk, 0.57, height, 0.69, 'ivory')
    }
    k.box(0, height - 0.17, walk * 0.543, bay, 0.38, walk * 1.18, 'concrete')
    k.box(0, height - 0.352, walk, bay * 0.889, 0.136, 0.146, 'lamp')
    if (!p.first) {
      k.box(0, 0.64, walk, bay * 0.95, 1.23, 0.11, 'glassRoof')
      k.box(0, 1.27, walk, bay * 0.956, 0.11, 0.17, 'metal')
      if (i % 2) {
        k.box(0, 0.342, walk * 0.844, bay * 0.675, 0.61, 0.81, 'timber')
        each(7, (_, u) => k.oval(u * bay * 0.621, 0.755, walk * 0.844, bay * 0.065, 0.46, 0.54, 'leafLight'))
      }
      return
    }
    k.box(0, height * 0.47, 0.54, bay * 0.93, h, 0.361, '#263941')
    for (const s of [-1, 1]) {
      k.box(s * bay * 0.284, 0.658, 1, bay * 0.278, 0.752, 0.61, 'timber')
      k.box(s * bay * 0.284, h * 0.474, 1.383, bay * 0.289, h * 0.652, 0.102, 'glassRoof')
      k.box(s * bay * 0.134, h * 0.471, 1.155, 0.149, h * 0.936, 0.197, 'trim')
      k.box(s * 0.274, 1.45, 0.79, 0.087, 1.56, 0.159, 'stainless')
    }
    k.box(0, h * 0.939, 1.13, bay * 0.933, h * 0.201, 0.91, color)
    const shade = k.part('awning', 0, height * 0.817, walk + 1.73)
    each(7, (stripe, pos) => {
      const mat = i % 3 === 1 && stripe % 2 ? 'ivory' : color
      shade.box(pos * bay * 0.857, 0, 0, bay * 0.123, 0.181, 3.69, mat).rotation.x = 0.255
      shade.box(pos * bay * 0.857, -0.65, 1.77, bay * 0.123, 0.457, 0.102, mat)
    })
    k.surface(1, 1, (u, v) => [(u - 0.5) * bay, 0.355, v * depth * 0.374], 'streetPool')
    if (i % 2) {
      const table = base.part('street table', x + bay * 0.17, 0.32, depth * 0.544)
      coffeeTable(table, 0, 0, 1.136, 1.36, 'wood')
      for (const s of [-1, 1]) table.cyl(s * 1.727, 0.434, 0, 0.6, 0.524, 0.851, 'metal')
    }
    if (i % 3 !== 0) occupant(base, x - bay * 0.223, 0.299, depth * 0.505, i % 2 ? 1.5 : 2.86, 1.404, 'visitor', i)
  })
}

export function reception(p, k) {
  const { w, d, floorHeight: h } = p
  for (const s of [-1,1]) {
    k.box(s * w * 0.375, 0.35, 0, 0.69, 0.05, d * 0.87, 'timber')
    k.box(0, 0.35, s * d * 0.429, w * 0.75, 0.05, 0.62, 'timber')
    k.box(s * w * 0.058, 0.36, d * 0.19, 0.22, 0.07, d * 0.47, 'metal')
    pot(k, s * w * 0.314, 0.38, d * 0.338, 1.47)
    pot(k, s * w * 0.259, 0.4, -d * 0.305, 1.35)
    lounge(k, s * w * 0.161, -d * 0.301, w * 0.14, d * 0.14)
    const door = k.part('revolving door', s * w * 0.146, 0.36, d * 0.439)
    for (const a of [0, Math.PI / 2]) {
      door.box(0, 2.38, 0, 6.69, 4.63, 0.15, 'glassRoof').rotation.y = a + 0.33
      door.box(0, 4.76, 0, 6.9, 0.26, 0.34, 'metal').rotation.y = a + 0.33
    }
    door.ring(0, 4.76, 0, 3.56, 3.56, 0.26, 'dark')
    door.cyl(0, 4.64, 0, 3.49, 3.49, 0.16, 'glassRoof')
    door.cyl(0, 2.36, 0, 0.14, 0.14, 4.75, 'metal')
  }
  each(6, (_, f) => {
    const x = f * w * 0.173
    k.box(x, 1.21, d * 0.245, 1.13, 1.88, 5.3, 'steel')
    k.box(x, 2.21, d * 0.245, 1.19, 0.23, 5.31, 'dark')
    k.box(x, 2.36, d * 0.265, 0.82, 0.09, 0.86, 'beaconGreen')
    k.box(x+0.45, 1.41, d * 0.25, 1.8, 1.76, 0.19, 'glassRoof')
  })
  each(7, (i,f) => occupant(k, (i % 2 ? -0.083 : -0.046) * w + Math.sin(i * 2.6) * w * 0.02,
    0.4, f * d * 0.68, i % 2 ? 0.15 : 3.38, 1.58, 'visitor', i))
  each(3, (i,f) => occupant(k, -w * 0.23 + f*w*0.15, 0.44, -d * 0.025, 3.14, 1.61, 'visitor', i))
  // Suspended brass rings in the double-height section, clear of the escalators.
  each(3, (i) => {
    const r = w * (0.062 - i * 0.011), y = h * (1.5 + i * 0.36)
    k.ring(-w * 0.218, y, 0, r, r, 0.29, 'wood')
    k.ring(-w * 0.218, y - 0.3, 0, r, r, 0.19, 'lamp')
  })
}

function vitrine(k, x, z, yaw, size, i) {
  const v = k.part('display vitrine', x, 0.42, z)
  v.parent.scale.setScalar(size)
  v.parent.rotation.y = yaw
  v.box(0, 0.6, 0, 3.6, 1.2, 3.37, 'timber')
  v.box(0, 1.21, 0, 3.81, 0.21, 3.62, 'dark')
  v.box(0, 2.69, 0, 3.53, 2.75, 3.36, 'guardGlass')
  for (const s of [-1,1]) {
    v.box(0, 4.1, s * 1.66, 3.64, 0.13, 0.12, 'lamp')
    for (const j of [-1,1]) v.box(j * 1.74, 2.67, s * 1.66, 0.1, 2.85, 0.1, 'metal')
  }
  v.cyl(0, 1.86, 0, 0.77, 0.49, 0.97, i%2 ? 'rust' : 'olive')
  v.cyl(0, 2.59, 0, 0.37, 0.77, 0.51, i%2 ? 'rust' : 'olive')
  v.cyl(0, 3.13, 0, 0.43, 0.35, 0.63, i%2 ? 'rust' : 'olive')
  v.ring(0, 3.44, 0, 0.43, 0.43, 0.07, 'wood')
  v.box(0, 1.03, 1.75, 1.63, 0.48, 0.1, 'ivory')
}

export function museum(p, k) {
  const { w, d, floorHeight: h } = p
  k.box(0, h/2, -d*0.476, w, h, 0.96, 'timber')
  k.box(-w*0.49, h/2, 0, 0.88, h, d*0.965, 'concrete')
  each(12, (i,f) => {
    k.box(f*w, h*0.5, -d*0.46, w*0.078, h*0.86, 0.39, i % 2 ? 'wood' : 'rackGrille')
    if (p.first) k.box(f*w, h*0.87, -d*0.45, w*0.059, 0.21, 0.31, 'lamp')
  })
  if (!p.first) return
  k.box(0, 0.14, 0, w, 0.28, d, 'granite')
  k.box(-w*0.165, 0.34, -d*0.038, w*0.51, 0.09, d*0.56, 'carpet')
  for (const s of [-1, 1]) {
    each(4, (i,f) => {
      const x = (-0.17+f*0.58)*w, z = s*d*0.232
      vitrine(k, x, z, s > 0 ? Math.PI : 0, 1.51, i + s)
      occupant(k,x+1.4,0.43,z-s*5.8,s > 0 ? -0.27 : 2.87,1.48,'visitor',i)
    })
  }
  k.box(-w*0.16, 1.22, 0, w*0.29, 1.66, d*0.21, 'timber')
  k.box(-w*0.16, 2.11, 0, w*0.31, 0.24, d*0.23, 'ivory')
  // A bronze carriage model displayed on a long raised plinth.
  const display = k.part('carriage', -w*0.16, 2.32, 0)
  for (const s of [-1,1]) {
    const z = s*3.74
    display.ring(-3, 3.3, z, 3.21, 3.21, 0.27, 'olive').rotation.x = Math.PI / 2
    each(10, (i) => {
      const a = i * TAU / 10
      display.rod([-3, 3.3, z], [-3+Math.cos(a)*3.2, 3.3+Math.sin(a)*3.2, z], 0.14, 'wood')
    })
    display.box(6.1, 3.23, s*1.16, 12.4, 0.41, 0.46, 'wood')
  }
  display.box(-3, 3.42, 0, 9.71, 0.81, 6.7, 'olive')
  display.box(-7.52, 5.19, 0, 0.62, 3.66, 6.7, 'wood')
  each(3, (i,f) => {
    k.box(-w*0.446, 4.45, f*d*0.74, 1.05, 8.9, d*0.161, 'dark')
    k.box(-w*0.439, 4.68, f*d*0.74, 0.5, 7.31, d*0.143, i % 2 ? 'rust' : 'wood')
  })
}

export function gallery(k, w, h, d) {
  k.box(0, 0.4, 0, w * 0.903, 0.065, d * 0.88, 'timber')
  k.box(0, 0.46, 0, w * 0.67, 0.063, d * 0.68, 'granite')
  for (const side of [-1,1]) {
    each(5, (i, f) => {
      const x = f * w * 0.82
      const wall = k.part('hanging panel', x, 0.56, -side * d * 0.394)
      if (side < 0) wall.parent.rotation.y = Math.PI
      wall.box(0, h*0.192, 0, w*0.15, h*0.387, 0.7, 'ivory')
      wall.box(0, h*0.213, 0.48, w*0.092, h*0.253, 0.32, 'dark')
      wall.box(0, h*0.213, 0.7, w*0.085, h*0.214, 0.14, i%2 ? 'olive' : 'wood')
      wall.box(0, h*0.356, 0.95, w*0.116, 0.23, 0.28, 'lamp')
    })
    each(3, (i,f) => {
      const x = f*w*0.78, z = side*d*0.167
      vitrine(k, x, z, 0, 1.38, i)
      occupant(k, x+4, 0.49, z - 2, -0.88, 1.34, 'visitor', i)
    })
  }
  k.box(0, 1.19, 0, w*0.34, 1.47, 2.4, 'timber')
}

export function arcade(k, w, d, h) {
  const shops = 20, rx = w*0.403, rz = d*0.403
  for (const [level,y] of [[0, 0.42], [1, h*0.37], [2, h*0.73]]) {
    const top = level === 2 ? h*0.215 : h*0.295
    const radius = level ? 0.455 : 0.427
    if (level) {
      k.ring(0, y-0.34, 0, w*0.27, d*0.27, 0.41, 'timber')
      k.ring(0, y-0.26, 0, w*0.48, d*0.48, 0.37, 'metal')
    }
    each(shops, (i) => {
      if (i === 0 || i === shops - 1 || (level !== 2 && i === 15)) return
      const a = TAU*i/shops, c = Math.cos(a), s = Math.sin(a)
      const width = Math.hypot(rx*s,rz*c) * TAU / shops * 0.92
      const shop = k.part('open shop front', c*rx, y, s*rz)
      shop.parent.rotation.y = Math.atan2(-c/rx,-s/rz)
      const accent = ['cobalt','wood','rust','dark','olive','timber'][(i+level*2)%6]
      shop.box(0, top/2, -2.2, width, top, 0.55, accent)
      shop.box(0, top*0.46, -1.83, width*0.86, top*0.76, 0.32, 'dark')
      shop.box(0, 0.09, 0, width, 0.16, 5.2, 'timber')
      shop.box(0, top*0.94, 0, width, 0.56, 5.6, accent)
      shop.box(0, top*0.84, 2.71, width*0.85, 0.19, 0.28, 'lamp')
      for (const side of [-1,1]) {
        shop.box(side*width*0.46,top*0.47,0,0.53,top*0.94,4.7,'trim')
        shop.box(side*width*0.33,top*0.38,2.21,width*0.22,top*0.7,0.19,'glassRoof')
        shop.box(side*width*0.29,0.66,0.68,width*0.2,1.07,1.55,'ivory')
        shop.box(side*width*0.29,1.6,0.68,width*0.14,0.87,0.74,accent)
      }
      if (i % 5 === 1) {
        const front = radius - 0.128
        occupant(k, w*front*c, y+0.05, d*front*s, -a-0.4, 1.54, 'visitor', level+i)
      }
    })
  }
  k.box(0, 0.433, 0, w*0.32, 0.089, d*0.32, 'timber')
  k.cyl(0, 0.75, 0, 11, 11.7, 0.96, 'plinth', 40)
  k.cyl(0, 1.25, 0, 10.4, 10.4, 0.17, 'industrialWater', 40)
  k.ring(0, 1.47, 0, 10.7, 10.7, 0.29, 'lamp')
  each(5, (i) => {
    const a = i*TAU/5
    const ribbon = k.part('brass sculpture', 0, 1.29, 0)
    ribbon.parent.rotation.y = a
    ribbon.ring(3.15, 4.01, 0, 3.52, 4.11, 0.57, i % 2 ? 'wood' : 'metal').rotation.x = 1.12
    pot(k, w*0.213*Math.sin(a), 0.45, d*0.224*Math.cos(a), 1.39)
    occupant(k, 15*Math.cos(a+0.4), 0.54, 15*Math.sin(a+0.4), a, 1.67, 'visitor', i)
  })
}

export function platform(k, w, d, h) {
  for (const side of [-1,1]) {
    const z = side * d * 0.284
    each(7, (i,f) => {
      const x = f * w * 0.89
      k.box(x,h*0.57,z,1.27,h*0.66,1.82,'metal')
      k.box(x,h*0.44,z,1.36,h*0.095,1.93,side > 0 ? 'rust' : 'cobalt')
      k.box(x,h*0.922,z,6.58,0.33,1.93,'metal')
      k.box(x,h*0.899,z-side*1.08,5.63,0.22,0.32,'lamp')
      if (i === 3) return
      const bench = k.part('platform seating', x+3.9, h*0.25+0.04,z+side*1.05)
      bench.box(0,0.86,0,5.5,0.25,1.5,'metal')
      bench.box(0,1.4,side*0.62,5.5,1.19,0.28,'cobalt')
      for (const s of [-1,1]) bench.box(s*2.1,0.39,0,0.35,0.8,1.2,'steel')
      occupant(k, x+2.2, h*0.25+0.09, z-side*2.21, i%2 ? 0.56 : -2.03, 1.56, 'visitor', i)
    })
    each(4, (i,f) => {
      const sx = f * w * 0.97
      k.box(sx, h*0.79, side*d*0.214, 10.2, 1.56, 0.33, 'dark')
      k.box(sx, h*0.79, side*d*0.214+0.19, 8.87, 0.67, 0.13, i%2 ? 'beaconAmber' : 'display')
    })
    k.box(0, h*0.254+0.05, side*d*0.206, w*0.95, 0.06, 0.61, 'gas')
  }
}
