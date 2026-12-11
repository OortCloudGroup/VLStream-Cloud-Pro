import { animate, definePrimitive, each, grid, TAU } from './core.js'
import { vehicle, tree } from './props.js'

function room(name, fit) {
  return definePrimitive(
    name,
    (params, shell, roof, inside) => {
      const { w, d, h } = params
      inside.parent.visible = true
      shell.box(0, 0.18, 0, w, 0.36, d, name === 'interior_datacenter' ? 'antiStaticFloor' : 'tile')
      for (const side of [-1, 1]) {
        shell.box(side * w * 0.49, h * 0.13, 0, 0.68, h * 0.26, d, 'ivory')
        shell.box(side * w * 0.49, h * 0.26, 0, 0.87, 0.22, d, 'metal')
      }
      shell.box(0, h * 0.27, -d * 0.49, w, h * 0.54, 0.85, 'ivory')
      shell.box(0, h * 0.54, -d * 0.49, w, 0.25, 1, 'steel')
      shell.box(0, 0.67, d * 0.49, w, 0.94, 0.8, 'concrete')
      fit(params, inside)
    },
    { building: true },
  )
}
function desk(kit, x, z, width = 4, angle = 0) {
  const station = kit.part('workstation', x, 0.35, z)
  station.parent.rotation.y = angle
  station.box(0, 1.44, 0, width, 0.23, 2, 'wood')
  for (const side of [-1, 1]) station.box(side * width * 0.38, 0.72, 0, 0.2, 1.44, 1.55, 'metal')
  station.box(0, 2.13, -0.36, width * 0.46, 0.98, 0.18, 'dark')
  station.box(0, 2.16, -0.25, width * 0.4, 0.75, 0.05, 'display')
  station.box(0, 1, 1.75, 1.45, 0.25, 1.35, 'dark')
  station.box(0, 1.6, 2.35, 1.45, 1.26, 0.24, 'ink')
  station.cyl(0, 0.55, 1.75, 0.18, 0.36, 1, 'metal')
}
function escalator(kit, x, z, run, rise) {
  const width = 3.2
  each(18, (index, pos) =>
    kit.box(
      x,
      ((index + 0.5) * rise) / 36,
      z + pos * run,
      width,
      ((index + 0.5) * rise) / 18,
      run / 18 + 0.07,
      'steel',
    ),
  )
  for (const side of [-1, 1]) {
    kit.rod(
      [x + side * width * 0.52, 0.9, z - run * 0.5],
      [x + side * width * 0.52, rise + 1, z + run * 0.5],
      0.21,
      'metal',
    )
    kit.surface(
      1,
      1,
      (u, v) => [x + side * width * 0.52, 0.2 + u * rise + v * 0.8, z + (u - 0.5) * run],
      'glassRoof',
    )
  }
}
function placeCount(count, cols, width, depth, fn) {
  grid(Math.ceil(count / cols), cols, width, depth, (x, z, row, col) => {
    if (row * cols + col < count) fn(x, z, row, col)
  })
}
export const interior = {
  interior_office: room('interior_office', ({ w, d, h, desks = 14, variant }, kit) => {
    const count = variant === 'meeting' ? Math.min(desks, 8) : desks
    placeCount(count, Math.ceil(Math.sqrt((count * w) / d)), w * 0.66, d * 0.8, (x, z) =>
      desk(kit, x - w * 0.12, z, variant === 'reading' ? 5 : 3.7),
    )
    const x = w * 0.33
    for (const side of [-1, 1]) {
      kit.box(-w * 0.12, h * 0.79, side * d * 0.24, w * 0.49, 0.16, 0.38, 'lamp')
    }
    for (const side of [-1, 1])
      kit.box(x + side * w * 0.115, h * 0.28, -d * 0.16, 0.27, h * 0.54, d * 0.48, 'glassRoof')
    kit.box(x, h * 0.28, -d * 0.39, w * 0.23, h * 0.54, 0.25, 'glassRoof')
    kit.oval(x, 1.8, -d * 0.16, w * 0.082, 0.28, d * 0.13, 'wood')
    each(6, (index) => {
      const angle = (index * TAU) / 6
      kit.cyl(
        x + w * 0.091 * Math.cos(angle),
        1.05,
        -d * 0.16 + d * 0.15 * Math.sin(angle),
        0.78,
        0.51,
        1.2,
        'ink',
      )
    })
    const plant = kit.part('planter', w * 0.34, 0.3, d * 0.32)
    plant.parent.scale.setScalar(0.55)
    tree(plant)
    if (variant === 'escalator') escalator(kit, 0, 0, d * 0.56, h * 0.75)
    if (variant === 'core') {
      kit.box(0, h * 0.32, 0, w * 0.14, h * 0.64, d * 0.26, 'steel')
      kit.box(0, h * 0.24, d * 0.14, w * 0.08, h * 0.45, 0.3, 'dark')
      kit.box(0, h * 0.48, d * 0.14, w * 0.084, 0.24, 0.4, 'beaconCyan')
    }
  }),
  interior_datacenter: room('interior_datacenter', ({ w, d, h, aisles = 4, containment = true }, kit) => {
    kit.box(0, 0.41, 0, w * 0.96, 0.18, d * 0.93, 'antiStaticFloor')
    each(20, (_, pos) => kit.box(pos * w * 0.96, 0.53, 0, 0.08, 0.035, d * 0.93, 'steel'))
    each(12, (_, pos) => kit.box(0, 0.53, pos * d * 0.94, w * 0.96, 0.035, 0.08, 'steel'))
    each(aisles, (aisle, pos) => {
      const x = pos * w * 0.85,
        sw = (w / aisles) * 0.27
      for (const side of [-1, 1]) {
        kit.box(x + side * sw * 0.36, 0.59, 0, 0.34, 0.08, d * 0.82, 'beaconCyan')
        each(7, (index, slot) => {
          const xx = x + side * sw,
            zz = slot * d * 0.77
          kit.box(xx, h * 0.32, zz, sw * 0.83, h * 0.57, d * 0.09, 'ink')
          kit.box(xx,h*0.32,zz+d*0.046,sw*0.73,h*0.51,0.10,'rackGrille')
          kit.box(xx+side*sw*0.25,h*0.32,zz+d*0.047,0.10,h*0.11,0.16,'metal')
          const status = (aisle + index) % 9 === 0 ? 'beaconAmber' : index % 3 ? 'beaconGreen' : 'beaconCyan'
          kit.box(xx - side * sw * 0.25, h * 0.605 + 0.08, zz, 0.37, 0.18, d * 0.074, status)
          kit.box(xx, h * 0.49, zz + d * 0.045, sw * 0.68, 0.29, 0.22, status)
          kit.box(xx + side * sw * 0.43, h * 0.34, zz, 0.15, h * 0.45, d * 0.075, 'steel')
          each(6, (row) => {
            kit.box(xx - side * sw * 0.42, h * (0.13 + row * 0.075), zz, 0.14, 0.19, d * 0.073, 'metal')
            kit.box(
              xx - side * sw * 0.45,
              h * (0.14 + row * 0.075),
              zz + d * 0.024,
              0.17,
              0.15,
              0.44,
              row % 3 ? 'beaconCyan' : status,
            )
          })
        })
      }
      if (containment) {
        kit.box(x, h * 0.65, 0, sw * 1.36, 0.28, d * 0.83, 'glassRoof')
        for(const end of [-1,1]) for(const leaf of [-1,1]) {
          kit.box(x+leaf*sw*0.32,h*0.33,end*d*0.415,sw*0.62,h*0.62,0.18,'glassRoof')
          kit.box(x+leaf*0.12,h*0.33,end*d*0.417,0.09,h*0.62,0.12,'metal')
        }
      }
      for(const [layer,finish] of ['steel','orange'].entries()) {
        const offset=x+sw*1.15, top=h*(0.72+layer*0.11)
        for(const side of [-1,1]) kit.box(offset+side*0.46,top,0,0.13,0.29,d*0.85,finish)
        each(12,(_,pos)=>kit.box(offset,top-0.1,pos*d*0.85,0.95,0.14,0.18,finish))
      }
    })
    each(4, (_, pos) => {
      const unitX = pos * w * 0.84
      kit.box(unitX, h * 0.22, -d * 0.43, w * 0.12, h * 0.42, d * 0.07, 'corrugated')
      kit.box(unitX, h * 0.32, -d * 0.395, w * 0.05, 0.48, 0.22, 'beaconGreen')
    })
  }),
  interior_medical: room('interior_medical', ({ w, d, h, variant = 'surgery', tables = 2, rows = 4 }, kit) => {
    if (['pharmacy', 'dispensing'].includes(variant)) {
      grid(rows, 5, w * 0.85, d * 0.78, (x, z) => {
        kit.box(x, h * 0.28, z, w * 0.125, h * 0.5, 2.5, 'ivory')
        each(5, (_, pos) => {
          kit.box(x, h * (0.3 + pos * 0.42), z + 1.31, w * 0.117, 0.18, 0.14, 'metal')
          kit.box(x + w * 0.033, h * (0.32 + pos * 0.42), z + 1.39, w * 0.033, 0.22, 0.14, 'beaconGreen')
        })
      })
      kit.box(w * 0.38, h * 0.24, d * 0.4, w * 0.16, h * 0.47, d * 0.14, 'industrialWater')
      return
    }
    if (['ct', 'mri', 'imaging'].includes(variant)) {
      const r = Math.min(h * 0.35, d * 0.18)
      const annulus = kit.ring(0, r + 1, -d * 0.05, r, r, r * 0.32, 'ivory')
      annulus.rotation.x = Math.PI / 2
      const trim = kit.ring(0, r + 1, -d * 0.05 + r * 0.29, r * 0.8, r * 0.8, r * 0.073, 'beaconCyan')
      trim.rotation.x = Math.PI / 2
      kit.box(0, 1.05, d * 0.14, 3.2, 1.8, d * 0.32, 'steel')
      kit.box(0, 2.24, d * 0.14, 3.5, 0.48, d * 0.39, 'chalk')
      kit.box(-w * 0.28, h * 0.25, 0, 0.4, h * 0.5, d * 0.76, 'ivory')
      kit.box(-w * 0.28, h * 0.6, 0, 0.3, h * 0.23, d * 0.38, 'glassRoof')
      desk(kit, -w * 0.38, 0)
      return
    }
    placeCount(tables, Math.ceil(tables / 2), w * 0.7, d * 0.59, (x, z) => {
      kit.cyl(x, 1, z, 0.68, 1.3, 1.6, 'steel')
      kit.box(x, 2, z, 2.8, 0.75, 5.7, 'cobalt')
      kit.box(x, 2.4, z - 1.7, 2.35, 0.32, 1.26, 'ivory')
      kit.cyl(x + 2.5, h * 0.38, z - 2, 0.17, 0.29, h * 0.72, 'metal')
      kit.rod([x + 2.5, h * 0.73, z - 2], [x, h * 0.65, z], 0.2, 'metal')
      kit.oval(x, h * 0.63, z, 1.21, 0.3, 1.21, 'ivory')
      kit.ring(x, h * 0.63, z, 1.15, 1.15, 0.16, 'lamp')
      each(5, (index) =>
        kit.oval(
          x + 0.69 * Math.cos((index * TAU) / 5),
          h * 0.61,
          z + 0.69 * Math.sin((index * TAU) / 5),
          0.27,
          0.14,
          0.27,
          'lamp',
        ),
      )
      kit.box(x - 2.6, 2.5, z - 1, 1.28, 1.1, 0.25, 'display')
    })
    if (variant === 'corridor') kit.box(0, h * 0.21, 0, w * 0.78, h * 0.42, 0.45, 'glassRoof')
  }),
  interior_metro: room('interior_metro', ({ w, d, h }, kit) => {
    for (const side of [-1, 1]) {
      kit.box(0, h * 0.13, side * d * 0.27, w * 0.96, h * 0.23, d * 0.25, 'concrete')
      kit.box(0, h * 0.25, side * d * 0.15, w * 0.94, 0.1, 0.6, 'gas')
      kit.box(0, h * 0.25 + 0.05, side * (d * 0.15 + 0.6), w * 0.94, 0.12, 0.32, 'beaconAmber')
      each(16, (_, pos) => {
        kit.box(pos * w * 0.94, h * 0.42, side * d * 0.15, w * 0.046, h * 0.34, 0.26, 'glassRoof')
        kit.box(pos * w * 0.94, h * 0.58, side * d * 0.15, w * 0.048, 0.27, 0.36, 'steel')
        kit.box(pos * w * 0.94, h * 0.58 + 0.18, side * d * 0.15, w * 0.035, 0.14, 0.38, 'beaconCyan')
      })
      kit.box(0, 0.47, side * d * 0.06, w * 0.96, 0.24, 0.3, 'steel')
    }
    kit.box(-w * 0.24, h * 0.73, 0, w * 0.46, 0.62, d * 0.88, 'ivory')
    for (const x of [-w * 0.39, -w * 0.1])
      for (const sign of [-1, 1]) kit.cyl(x, h * 0.36, sign * d * 0.32, 0.62, 0.74, h * 0.72, 'steel')
    for (const side of [-1, 1]) escalator(kit, -w * 0.06 + side * 2, 0, d * 0.65, h * 0.73)
    kit.box(-w * 0.27, h * 0.87, 0, w * 0.16, h * 0.17, 0.38, 'display')
  }),
  interior_garage: room('interior_garage', ({ w, d, h, stalls = 20, bays = 4, blastDoors = 0, variant }, kit) => {
    kit.box(0, 0.41, 0, w * 0.97, 0.18, d * 0.95, 'asphalt')
    const cols = Math.ceil(Math.sqrt((stalls * w) / d))
    placeCount(stalls, cols, w * 0.9, d * 0.83, (x, z, row, col) => {
      const width = (w * 0.9) / cols,
        depth = (d * 0.8) / Math.ceil(stalls / cols)
      for (const sign of [-1, 1]) kit.box(x + sign * width * 0.45, 0.53, z, 0.19, 0.05, depth * 0.7, 'marking')
      kit.box(x, 0.53, z - depth * 0.34, width * 0.88, 0.05, 0.19, 'marking')
      if ((row + col) % 3 === 0) {
        const car = kit.part('parked', x, 0.52, z)
        car.parent.rotation.y = Math.PI / 2
        car.parent.scale.setScalar(Math.min(1.3, width / 3, depth / 6))
        vehicle(car)
        for (const side of [-1, 1]) car.box(2.03, 1.02, side * 0.65, 0.29, 0.17, 0.55, 'lamp')
      }
      if (col % 4 === 0) {
        kit.box(x, 1.7, z - depth * 0.35, 0.8, 2.4, 0.58, 'cobalt')
        kit.box(x, 2.02, z - depth * 0.35 + 0.31, 0.44, 0.66, 0.1, 'beaconCyan')
        kit.box(x, 2.91, z - depth * 0.35, 0.73, 0.14, 0.48, 'beaconGreen')
      }
    })
    each(blastDoors, (_, pos) => kit.box(pos * w * 0.85, h * 0.26, -d * 0.47, w * 0.24, h * 0.48, 0.75, 'hazard'))
    if (variant !== 'surface')
      each(bays, (_, pos) => {
        kit.box(pos * w * 0.89, h * 0.4, 0, 1.36, h * 0.8, 1.36, 'concrete')
        kit.box(pos * w * 0.89, h * 0.8, 0, 0.53, 0.2, d * 0.32, 'lamp')
        kit.box(pos * w * 0.89, 1.6, 0, 1.41, 1.1, 1.41, 'hazard')
      })
  }),
  interior_command: room('interior_command', ({ w, d, h, screens = 12, desks = 10 }, kit) => {
    const cols = Math.ceil(screens / 2)
    const banks = new Map()
    each(screens, (index) => {
      const frac = ((index % cols) + 0.5) / cols - 0.5
      const screen = kit.part(
        'video wall tile',
        frac * w * 0.87,
        h * (index < cols ? 0.43 : 0.73),
        -d * 0.39 + frac ** 2 * d * 0.32,
      )
      screen.parent.rotation.y = -frac * 0.68
      screen.box(0, 0, 0, (w * 0.86) / cols, h * 0.295, 0.65, 'dark')
      screen.box(0, 0, 0.37, (w * 0.83) / cols, h * 0.26, 0.1, 'display')
      each(8, (bar, pos) => {
        const bankId = (index < cols ? 0 : 4) + (index + bar) % 4
        const { x, y, z } = screen.parent.position, yaw = screen.parent.rotation.y
        if (!banks.has(bankId)) banks.set(bankId, kit.moving('telemetry columns', 0, y - h * 0.093, 0))
        const offset = (pos * w * 0.76) / cols, height = h * (0.065 + 0.1 * Math.abs(Math.sin(index + bar)))
        const column = banks.get(bankId).box(x + offset * Math.cos(yaw) + 0.49 * Math.sin(yaw), height / 2,
          z - offset * Math.sin(yaw) + 0.49 * Math.cos(yaw), (w * 0.065) / cols, height, 0.12,
          bar % 5 ? 'beaconCyan' : 'beaconAmber')
        column.rotation.y = yaw
      })
    })
    animate(kit.ctx, 'telemetry', (_, time) => {
      for (const [bankId, bank] of banks) bank.parent.scale.y = 0.73 + 0.27 * Math.sin(time * 2.5 + bankId * 1.6)
    })
    placeCount(desks, Math.ceil(desks / 3), w * 0.76, d * 0.65, (x, z) =>
      desk(
        kit,
        x,
        z + d * 0.15 + (x / w) ** 2 * d * 0.4,
        Math.min(7, (w * 0.65) / Math.ceil(desks / 3)),
        (x / w) * 0.69,
      ),
    )
  }),
  interior_market: room('interior_market', ({ w, d, h, variant = 'stalls', rows = 4, lifts = 2 }, kit) => {
    if (variant === 'oval-atrium' || variant === 'gallery') {
      for (const y of [h * 0.37, h * 0.73]) {
        kit.surface(
          56,
          1,
          (u, v) => [Math.cos(u * TAU) * w * (0.27 + 0.21 * v), y, Math.sin(u * TAU) * d * (0.27 + 0.21 * v)],
          'ivory',
        )
        kit.surface(
          56,
          1,
          (u, v) => [Math.cos(u * TAU) * w * 0.27, y + v * 1.5, Math.sin(u * TAU) * d * 0.27],
          'glassRoof',
        )
        kit.ring(0, y + 1.5, 0, w * 0.27, d * 0.27, 0.23, y < h / 2 ? 'lamp' : 'beaconCyan')
      }
      each(lifts, (_, pos) => {
        kit.box(pos * w * 0.35, h * 0.42, -d * 0.34, 3.4, h * 0.83, 3.4, 'glassRoof')
        kit.box(pos * w * 0.35 + 1.52, h * 0.42, -d * 0.34 + 1.59, 0.26, h * 0.81, 0.28, 'beaconCyan')
      })
      return
    }
    grid(rows, 4, w * 0.84, d * 0.8, (x, z, row, col) => {
      if (variant === 'canteen') {
        desk(kit, x, z, 4.5)
        return
      }
      kit.box(x, 1.02, z, w * 0.15, 1.7, (d / rows) * 0.48, 'wood')
      kit.gable(x, h * 0.49, z, w * 0.17, (d / rows) * 0.56, 0.8, (row + col) % 2 ? 'rust' : 'leaf')
      kit.box(x, h * 0.49, z + (d / rows) * 0.28, w * 0.15, 0.2, 0.32, 'lamp')
      for (const side of [-1, 1]) kit.cyl(x + side * w * 0.069, h * 0.25, z, 0.13, 0.13, h * 0.5, 'metal')
      each(7, (index, pos) =>
        kit.oval(
          x + pos * w * 0.13,
          2,
          z + Math.sin(index) * 0.6,
          0.52,
          0.43,
          0.52,
          (row + index) % 3 ? 'leafLight' : 'steam',
        ),
      )
    })
  }),
}
