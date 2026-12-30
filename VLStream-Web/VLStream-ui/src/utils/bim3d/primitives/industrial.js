import { definePrimitive, each, grid, TAU, animate } from './core.js'
import { occupant } from './occupants.js'
import { pressureVessel, tankFittings } from './tankAccess.js'

export function frameHall(kit, width, depth, height, bays = 8, wall = 'corrugated', windows = true) {
  kit.box(0, 0.18, 0, width, 0.36, depth, 'tile')
  for (const sign of [-1, 1]) {
    kit.box(0, height * 0.28, sign * depth * 0.49, width, height * 0.56, 0.45, wall)
    if (windows)
      kit.box(
        0,
        height * 0.72,
        sign * depth * 0.49,
        width * 0.98,
        height * 0.33,
        0.3,
        kit.facade(width, height * 0.33),
      )
    else kit.box(0, height * 0.75, sign * depth * 0.49, width, height * 0.5, 0.4, wall)
    each(bays + 1, (index) =>
      kit.box((index / bays - 0.5) * width, height / 2, sign * depth * 0.49, 0.5, height, 0.7, 'steel'),
    )
    kit.box(0, height * 0.92, sign * depth * 0.49, width, height * 0.09, 0.63, 'trim')
    kit.box(0, height * 0.99, sign * depth * 0.49, width + 0.85, 0.36, 1.34, 'metal')
    if (kit.ctx.surroundingKind === 'studio') {
      kit.box(0, 0.386, sign * depth * 0.397, width * 0.97, 0.05, depth * 0.084, 'plinth')
      kit.box(0, 0.43, sign * depth * 0.35, width * 0.97, 0.05, 0.38, 'gas')
      kit.box(0, height * 0.85, sign * depth * 0.46, width, 0.69, 0.98, 'steam')
      each(bays, (_, f) => {
        kit.box(f * width, height * 0.42, sign * depth * 0.457, 1.05, height * 0.85, 1.16, 'steel')
        kit.box(f * width, 1.34, sign * depth * 0.457, 1.18, 2.32, 1.3, 'hazard')
        kit.box(f * width, height * 0.91, sign * depth * 0.46, width * 0.56 / bays, 0.2, 0.4, 'lamp')
      })
    } else {
      // Protect the metal siding at ground level and frame individual doors.
      kit.box(0, 0.578, sign * (depth * 0.49 + 0.251), width, 1.148, 0.192, 'concrete')
      kit.box(0, height * 0.557, sign * (depth * 0.49 + 0.34), width, 0.252, 0.62, 'metal')
      each(bays, (i, f) => {
        const x = f * width, z = sign * (depth * 0.49 + 0.46)
        kit.box(x, height * 0.526, z, Math.min(4.7, width / bays * 0.37), 0.167, 0.472, 'lamp')
        if (i % 3 === 1) {
          kit.cyl(x - width / bays * 0.479, height / 2, z, 0.179, 0.208, height, 'metal', 10)
          kit.box(x - width / bays * 0.479, 0.813, z, 0.544, 1.737, 0.514, 'hazard')
        }
      })
      kit.box(sign * width / 2, height * 0.45, 0, 0.48, height * 0.9, depth * 0.98, wall)
      kit.box(sign * (width / 2 + 0.28), height * 0.32, 0, 0.36, height * 0.64, depth * 0.37, 'ink')
      kit.box(sign * (width / 2 + 0.47), height * 0.34, 0, 0.22, height * 0.58, depth * 0.34, 'metal')
      kit.box(sign * (width / 2 + 1.3), height * 0.66, 0, 3, 0.31, depth * 0.43, 'steel')
      each(8, (i) => kit.box(sign * (width / 2 + 0.63), height * (i + 1) * 0.073, 0, 0.13, 0.11, depth * 0.34, 'steel'))
    }
  }
}
export function arcCover(roof, width, depth, eave, rise, bays, finish = 'factoryRoof', open = false) {
  const point = (frac, angle) => [
    (frac - 0.5) * width,
    eave + rise * Math.sin(angle * Math.PI),
    -depth * 0.5 * Math.cos(angle * Math.PI),
  ]
  roof.surface(bays, 20, (frac, angle) => point(open ? frac * 0.38 : frac, angle), finish)
  each(bays + 1, (index) => {
    if (open && index > bays * 0.38 && index < bays) return
    each(10, (step) =>
      roof.rod(point(index / bays, step / 10), point(index / bays, (step + 1) / 10), 0.32, 'metal', true),
    )
  })
  for (const end of [0, 1])
    roof.surface(
      1,
      20,
      (vertical, angle) => {
        const [x, y, z] = point(end, angle)
        return [x, eave + (y - eave) * vertical, z]
      },
      'glassRoof',
    )
}
function population(count, width, depth, fn) {
  const cols = Math.ceil(Math.sqrt((count * width) / depth)),
    rows = Math.ceil(count / cols)
  grid(rows, cols, width, depth, (x, z, row, col) => {
    if (row * cols + col < count) fn(x, z, Math.min(width / cols, depth / rows) * 0.38)
  })
}
function hall(name, draw) {
  return definePrimitive(name, draw, { building: true })
}
export const industrial = {
  sawtooth_factory: hall('sawtooth_factory', ({ w, d, h, bays = 7, workBay }, kit, roof, inside) => {
    frameHall(kit, w, d, h * 0.7, bays)
    const span = w / bays
    each(bays, (index) => {
      const x = index * span - w / 2
      const run = workBay && x + span > 0 ? d / 2 : d
      const mid = (run - d) / 2
      roof.surface(1, 1, (u, v) => [x + span * u, h * (0.7 + 0.3 * u), mid + (v - 0.5) * run], 'factoryRoof')
      roof.box(x + span, h * 0.85, mid, 0.26, h * 0.3, run, roof.facade(run, h * 0.3))
      roof.truss([x, h * 0.69, -d * 0.49], [x, h * 0.69, mid + run * 0.49], 1.3, 8, 'steel')
      for (const end of [-1, 1]) {
        const edge = mid + end * run * 0.497
        roof.surface(1, 1, (u, v) => [x + span * u, h * (0.7 + 0.3 * v * u), edge], 'metal')
        roof.rod([x, h * 0.7, edge], [x + span, h, edge], 0.176, 'ivory')
      }
      each(run < d ? 3 : 6, (_, f) => {
        const z = mid + f * run
        roof.rod([x, h * 0.7 + 0.067, z], [x + span, h + 0.067, z], 0.106, 'metal')
      })
      if (kit.ctx.surroundingKind !== 'studio' && index % 2 === 0) {
        const door = kit.part('roller door', x + span * 0.5, 0, d * 0.49 + 0.584)
        const entry = Math.min(11, span * 0.62), head = Math.min(8.6, h * 0.351)
        door.box(0, head / 2, 0, entry, head, 0.46, 'plinth')
        each(10, (i) => door.box(0, (i + 0.5) * head / 10, 0.276, entry * 0.907, head * 0.083, 0.21, 'metal'))
        for (const s of [-1, 1]) door.cyl(s * entry * 0.533, 1.153, 0.69, 0.21, 0.21, 2.336, 'gas', 12)
        door.box(0, head + 0.279, 0.418, entry + 1.55, 0.338, 2.456, 'cobalt')
        door.box(0, head - 0.623, 0.39, entry * 0.82, 0.403, 0.231, 'ink')
        if (!index) occupant(door, entry * 0.33, 0.04, 1.311, 2.168, 1.923, 'technician')
      }
    })
    grid(2, 5, w * 0.85, d * 0.68, (x, z) => inside.box(x, 1, z, 4, 2, 6, 'cobalt'))
  }),
  arch_factory: hall('arch_factory', ({ w, d, h, bays = 8, openRoof, workBay }, kit, roof, inside) => {
    frameHall(kit, w, d, h * 0.54, bays)
    arcCover(roof, w, d, h * 0.54, h * 0.46, bays, 'factoryRoof', openRoof || !!workBay)
    inside.parent.visible = !!openRoof
    if (kit.ctx.surroundingKind === 'studio') {
      for (const side of [-1, 1]) {
        const x = side * w * 0.44
        inside.box(x, 0.4, 0, w * 0.09, 0.075, d * 0.68, 'plinth')
        each(5, (_, f) => {
          const z = f * d * 0.63
          inside.box(x, 0.87, z, w * 0.068, 0.86, d * 0.1, 'metal')
          inside.box(x, 2.31, z, w * 0.061, 2.13, d * 0.087, 'cobalt')
          inside.box(x, 3.42, z, w * 0.063, 0.27, d * 0.09, 'trim')
        })
      }
      return
    }
    grid(3, 6, w * 0.84, d * 0.66, (x, z) => {
      inside.box(x, 0.86, z, 4, 1.7, 3, 'wood')
      inside.box(x, 1.78, z, 3, 0.16, 2.6, 'hazard')
    })
  }),
  clean_plant: hall('clean_plant', ({ w, d, h, roofFans = 4, openRoof, windows, variant }, kit, roof, inside) => {
    if (variant === 'turbine-hall') {
      for (let tier = 0; tier < 3; tier++) {
        const width = w * (1 - tier * 0.1), depth = d * (1 - tier * 0.25)
        const floor = tier * h * 0.3, mid = -tier * d * 0.1, front = mid + depth / 2
        const deck = floor + h * 0.31 + 0.25
        kit.box(0, floor + h * 0.15, mid, width, h * 0.3, depth, 'damConcrete')
        kit.box(0, floor + h * 0.227, front, width * 0.93, h * 0.101, 0.27, kit.facade(width * 0.93, h * 0.101))
        each(14, (i, pos) => {
          const x = pos * width * 0.966
          kit.box(x, floor + h * 0.154, front + 0.196, 0.36, h * 0.302, 0.451, 'concrete')
          if (i % 2 === 0) kit.box(x, floor + h * 0.274, front + 0.45, 1.482, 0.228, 0.31, 'lamp')
        })
        roof.box(0, deck - 0.25, mid, width, 0.5, depth, 'yard')
        roof.box(0, deck - 0.22, front, width, 0.45, 0.29, 'steel')
        // The upper surface of every step doubles as a maintenance walk.
        const opening = w * (1.1 - tier * 0.1) * 0.37
        const sections = tier ? [[-width / 2, opening - 1.29], [opening + 1.29, width / 2]] : [[-width / 2, width / 2]]
        for (const [start, end] of sections) {
          const count = Math.max(1, Math.ceil((end - start) / 3.5))
          each(count + 1, i => roof.box(start + (end - start) * i / count, deck + 0.68, front - 0.166,
            0.125, 1.36, 0.125, 'steel'))
          for (const y of [0.68, 1.36]) roof.box((start + end) / 2, deck + y, front - 0.166,
            end - start, 0.117, 0.132, y > 1 ? 'gas' : 'metal')
        }
        for (const sign of [-1, 1]) {
          const x = sign * (width / 2 + 0.046)
          kit.box(x, floor + h * 0.206, mid, 0.19, h * 0.118, depth * 0.83, 'ink')
          each(9, (_, pos) => kit.box(x, floor + h * 0.205, mid + pos * depth * 0.86, 0.276, h * 0.127, 0.205, 'metal'))
        }
        if (tier === 2) {
          each(6, (_, pos) => {
            const x = pos * width * 0.819
            roof.box(x, deck + 0.46, mid, 5.5, 0.92, 4.24, 'steel')
            roof.fan(x, deck + 1.04, mid, 1.628, 'y')
          })
          for (const s of [-1, 1]) roof.box(0, deck + 0.169, mid + s * 3.06, width * 0.86, 0.33, 0.402, 'metal')
        } else {
          // Access flight on the far end, clear of the inspection bay.
          const rise = h * 0.3, run = d * 0.225, x = width * 0.37
          const steps = Math.ceil(rise / 0.36)
          each(steps, i => roof.box(x, deck + rise * (i + 0.5) / steps, front - run * (i + 0.5) / steps,
            2.635, 0.224, run / steps + 0.073, 'rackGrille'))
          for (const s of [-1, 1]) {
            const edge = x + s * 1.26
            roof.rod([edge, deck, front], [edge, deck + rise, front - run], 0.16, 'steel')
            roof.rod([edge, deck + 1.24, front], [edge, deck + rise + 1.24, front - run], 0.088, 'gas')
            each(5, i => roof.box(edge, deck + rise * i / 4 + 0.61, front - run * i / 4, 0.144, 1.22, 0.144, 'metal'))
          }
        }
      }
      each(5,(_,pos)=>{
        const x=pos*w*0.88
        kit.box(x,1.28,d*0.495,w*0.13,2.55,0.6,'ink')
        kit.box(x,2.72,d*0.495,w*0.15,0.4,1,'concrete')
        each(5,(_,offset)=>kit.box(x+offset*w*0.12,1.28,d*0.507,0.19,2.5,0.21,'steel'))
      })
      return
    }
    frameHall(kit, w * 0.94, d * 0.88, h * 0.85, 8, 'ivory', windows !== 0)
    roof.box(0, h * 0.87, 0, w * 0.97, 0.65, d * 0.93, 'metal')
    each(roofFans, (_, frac) => {
      const x = frac * w * 0.85
      roof.box(x, h * 0.91, 0, (w * 0.58) / roofFans, h * 0.08, d * 0.22, 'steel')
      roof.fan(x, h * 0.97, 0, Math.min(d * 0.09, (w * 0.21) / roofFans), 'y')
    })
    for (const [index, finish] of ['industrialWater', 'steam'].entries())
      kit.rod(
        [-w * 0.46, h * (0.4 + index * 0.16), d * 0.46],
        [w * 0.46, h * (0.4 + index * 0.16), d * 0.46],
        0.52,
        finish,
      )
    roof.parent.visible = !openRoof
    inside.parent.visible = !!openRoof
    grid(2, 5, w * 0.8, d * 0.72, (x, z) =>
      inside.box(x, 1.6, z, 5, 3.2, 4, variant === 'packhouse' ? 'wood' : 'metal'),
    )
  }),
  high_bay_warehouse: hall(
    'high_bay_warehouse',
    ({ w, d, h, docks = 6, racks = 6, stackers = 2, variant }, kit, roof, inside) => {
      frameHall(kit, w, d * 0.85, h, Math.max(docks, 5))
      roof.box(0, h, 0, w, 0.6, d * 0.87, 'factoryRoof')
      each(Math.max(3, Math.round(w / 10)), (_, f) => {
        roof.box(f * w, h + 0.371, 0, 0.172, 0.242, d * 0.861, 'metal')
      })
      for (const s of [-1, 1]) {
        roof.box(0, h + 0.586, s * d * 0.428, w, 0.462, 0.532, 'metal')
        each(Math.max(2, Math.floor(w / 38)), (_, f) => {
          roof.box(f * w, h + 0.731, s * d * 0.229, 8.611, 0.84, 3.657, 'stainless')
          roof.box(f * w, h + 1.173, s * d * 0.229, 7.832, 0.104, 2.633, 'rackGrille')
        })
      }
      each(docks, (_, frac) => {
        const x = frac * w
        kit.box(
          x,
          h * 0.24,
          d * 0.43,
          (w / docks) * 0.53,
          h * 0.46,
          0.6,
          variant === 'retail' ? 'glassRoof' : 'steel',
        )
        kit.box(x, 0.6, d * 0.47, (w / docks) * 0.69, 1.2, d * 0.08, 'hazard')
        kit.box(x, h * 0.469, d * 0.438, (w / docks) * 0.667, 0.427, d * 0.077, 'metal')
        if (variant !== 'retail') {
          each(7, (j) => kit.box(x, h * (0.064 + 0.054 * j), d * 0.43 + 0.376,
            w / docks * 0.499, h * 0.049, 0.166, '#607787'))
          kit.box(x, h * 0.331, d * 0.43 + 0.495, w / docks * 0.452, h * 0.051, 0.125, 'windscreen')
          kit.box(x, h * 0.434, d * 0.439 + 0.237, w / docks * 0.376, 0.186, 0.197, 'lamp')
        }
      })
      each(racks, (_, frac) => {
        const x = frac * w * 0.9
        for (const sign of [-1, 1]) inside.box(x, h * 0.44, sign * d * 0.31, 0.44, h * 0.88, 0.55, 'steam')
        each(4, (index) => {
          inside.box(x, (index + 0.25) * h * 0.19, 0, (w / racks) * 0.75, 0.4, d * 0.65, 'steel')
          inside.box(x, (index + 0.56) * h * 0.19, d * 0.12, (w / racks) * 0.58, h * 0.09, d * 0.24, 'wood')
        })
      })
      each(stackers, (_, frac) => {
        inside.box(frac * w * 0.85, h * 0.39, 0, 0.9, h * 0.78, 1.3, 'gas')
        inside.box(frac * w * 0.85, 0.6, 0, 4, 1.2, 3, 'gas')
      })
    },
  ),
  tank_farm: definePrimitive('tank_farm', ({ w, d, h, vessels = 4, variant }, kit) => {
    kit.box(0, 0.27, 0, w, 0.54, d, 'yard')
    for (const side of [-1, 1]) {
      kit.box(0, 0.95, side * d * 0.49, w, 1.9, 0.65, 'plinth')
      kit.box(side * w * 0.49, 0.95, 0, 0.65, 1.9, d, 'plinth')
    }
    population(vessels, w * 0.92, d * 0.9, (x, z, radius) => {
      if (variant === 'exchanger') {
        kit.rod([x - radius, h * 0.4, z], [x + radius, h * 0.4, z], radius * 0.51, 'metal')
        for (const sign of [-1, 1])
          kit.box(x + sign * radius * 0.6, h * 0.17, z, radius * 0.38, h * 0.34, radius, 'concrete')
        return
      }
      const bottom = Math.min(h * 0.18, 0.52)
      kit.cyl(x, (h * 0.89 + bottom) / 2, z, radius, radius, h * 0.89 - bottom, 'ivory', 40)
      kit.cyl(x, h * 0.92, z, radius * 0.24, radius, h * 0.06, 'metal', 40)
      kit.ring(x, h * 0.88, z, radius * 0.99, radius * 0.99, 0.25, 'gas')
      each(10, (index) => {
        const a = (index * TAU) / 10
        kit.cyl(x + radius * Math.cos(a), h * 0.87 + 1, z + radius * Math.sin(a), 0.1, 0.1, 1.8, 'steel')
      })
      kit.ring(x, h * 0.87 + 1.9, z, radius, radius, 0.12, 'steel')
      if (radius > 3.5 && h >= 8) tankFittings(kit, x, z, radius, h)
    })
  }),
  sphere_tank: definePrimitive('sphere_tank', ({ w, d, h, vessels = 1 }, kit) => {
    for(const sign of [-1,1]) {
      kit.box(sign*w*0.493,0.7,0,0.72,1.4,d,'concrete')
      kit.box(0,0.7,sign*d*0.49,w,1.4,0.72,'concrete')
    }
    population(vessels, w*0.94, d*0.94, (x, z, r) => {
      const radius = Math.min(r, h * 0.36)
      pressureVessel(kit, x, z, radius, h)
      kit.ring(x, h * 0.6, z, radius * 1.03, radius * 1.03, 0.42, 'gas')
      const top=h*0.6+radius
      kit.cyl(x,top,z,radius*0.33,radius*0.33,0.34,'steel')
      kit.ring(x,top+1,z,radius*0.33,radius*0.33,0.10,'metal')
      each(8,index=>kit.cyl(x+Math.cos(index*TAU/8)*radius*0.33,top+0.5,z+Math.sin(index*TAU/8)*radius*0.33,0.07,0.07,1,'metal'))
      each(6, (index) => {
        const point = (a, y) => [x + radius * 0.64 * Math.cos(a), y, z + radius * 0.64 * Math.sin(a)],
          angle = (index * TAU) / 6
        kit.rod(point(angle, 0), point(angle, h * 0.52), 0.57, 'steel')
        kit.cyl(...point(angle, 0.5), 0.98, 1.27, 1.05, 'concrete', 8)
        kit.rod(point(angle, 0.5), point(angle + TAU / 6, h * 0.4), 0.22, 'rust')
        kit.rod(point(angle + TAU / 6, 0.5), point(angle, h * 0.4), 0.22, 'rust')
      })
    })
  }),
  pipe_rack: definePrimitive('pipe_rack', ({ w, d, h, variant }, kit) => {
    if(variant==='penstocks') {
      for(const side of [-1,1]) {
        const axis=side*d*0.24, rise=pos=>h*(0.27+0.65*pos)
        kit.rod([-w/2,rise(0),axis],[w/2,rise(1),axis],d*0.14,'penstock')
        each(11,(_,pos)=>{
          const x=pos*w, y=rise(pos+0.5)
          kit.rod([x-0.15,y,axis],[x+0.15,y,axis],d*0.16,'steel')
          kit.box(x,y*0.45,axis,1.5,y*0.9,d*0.35,'damConcrete')
        })
      }
      return
    }
    const triple=variant==='three-tier'
    const frames = Math.max(3, Math.ceil(w / 19))
    each(frames, (_, frac) => {
      const x = frac * w
      for (const sign of [-1, 1]) {
        const edge = sign * d * 0.42
        kit.box(x, h * 0.47, edge, 0.65, h * 0.94, 0.65, 'steel')
        kit.box(x, 0.54, edge, 1.56, 1.08, 1.5, 'concrete')
        for (const s of [-1, 1]) kit.rod([x, h * 0.65, edge], [x + s * Math.min(3.6, w / frames / 2), h * 0.84, edge], 0.15, 'steel', true)
      }
      for (const y of triple?[0.26,0.55,0.84]:[0.46, 0.88]) kit.box(x, h * y, 0, 0.85, 0.7, d * 0.95, 'metal')
    })
    for (const sign of [-1, 1]) kit.box(0, h * 0.85, sign * d * 0.42, w, 0.54, 0.31, 'steel')
    for (const [index, mat] of ['steam', 'industrialWater', 'gas', 'fire', 'metal', 'steel'].entries()) {
      const z = ((index % 3) - 1) * d * 0.27,
        y = (triple ? 0.32+Math.floor(index/2)*0.29 : index < 3 ? 0.51 : 0.93) * h
      const radius = Math.min(d * 0.07, 0.75)
      kit.rod([-w / 2, y, z], [w / 2, y, z], radius, mat)
      each(frames, (_, p) => kit.rod([w * p - 0.14, y, z], [w * p + 0.14, y, z], radius * 1.14, 'metal'))
    }
  }),
  flare_tower: definePrimitive('flare_tower', ({ w, d, h, variant }, kit) => {
    const corners = [
        [-1, -1],
        [1, -1],
        [1, 1],
        [-1, 1],
      ],
      point = (index, frac) => [
        corners[index % 4][0] * w * (0.42 - frac * 0.32),
        h * frac * 0.86,
        corners[index % 4][1] * d * (0.42 - frac * 0.32),
      ]
    each(4, (side) => {
      kit.rod(point(side, 0), point(side, 1), 0.44, 'steel')
      each(7, (band) => {
        kit.rod(point(side, band / 7), point(side + 1, (band + 1) / 7), 0.24, 'metal')
        kit.rod(point(side, (band + 1) / 7), point(side + 1, band / 7), 0.23, 'metal')
        kit.rod(point(side, band / 7), point(side + 1, band / 7), 0.25, 'steel')
      })
    })
    kit.cyl(0, h * 0.48, 0, 0.8, 1.3, h * 0.96, 'rust')
    if (variant === 'antenna') {
      kit.beacon(0, h, 0)
      kit.cyl(0, h * 0.96, 0, 0.14, 0.35, h * 0.08, 'steel')
    } else {
      const flame = kit.moving('flame', 0, h * 0.96, 0)
      kit.emitter('flare_steam', { y: h, w: w * 0.42, d: d * 0.42, h: h * 0.56 })
      kit.cyl(0, h * 0.94, 0, 1.18, 1.02, h * 0.035, 'steel')
      for (const [i, mat] of ['beaconAmber', 'lamp', 'beaconAmber'].entries()) {
        flame.surface(14, 9, (u, v) => {
          const r = (0.71 + 0.18 * Math.sin(7 * v + i)) * (1 - v ** 1.65)
          return [(i - 1) * 0.52 + v * v * (1 + i * 1.63) + r * Math.cos(TAU * u),
            h * 0.029 * (i + 2.3) * v, 0.21 * Math.sin(9 * v + i) + r * Math.sin(TAU * u)]
        }, mat)
      }
      animate(kit.ctx, 'beacon', (_, time) => {
        flame.parent.scale.y = 1 + Math.sin(time * 11) * 0.18
        flame.parent.rotation.z = -0.12 + 0.07 * Math.sin(time * 7) + 0.05 * Math.sin(time * 13)
      })
    }
  }),
  blast_furnace: definePrimitive('blast_furnace', ({ w, d, h, variant }, kit) => {
    const stack = (x, z, r) => {
      each(8, (index) =>
        kit.cyl(
          x,
          ((index + 0.5) * h) / 8,
          z,
          r * (1 - (index + 1) * 0.064),
          r * (1 - index * 0.064),
          h / 8,
          index % 2 ? 'chalk' : 'rust',
          24,
        ),
      )
      kit.beacon(x, h, z)
    }
    if (variant === 'chimney') {
      stack(0, 0, Math.min(w, d) * 0.32)
      return
    }
    const r = Math.min(w, d) * 0.19
    kit.cyl(-w * 0.18, h * 0.28, 0, r * 1.15, r * 0.76, h * 0.43, 'rust')
    kit.cyl(-w * 0.18, h * 0.58, 0, r * 0.55, r * 1.15, h * 0.24, 'steel')
    kit.ring(-w * 0.18, h * 0.49, 0, r * 1.2, r * 1.2, 0.55, 'gas')
    kit.truss([-w * 0.45, h * 0.05, d * 0.42], [-w * 0.18, h * 0.67, 0], 2.2, 9, 'steam', 0.42)
    each(3, (_, frac) => {
      kit.cyl(w * 0.18, h * 0.27, frac * d * 0.82, r * 0.44, r * 0.44, h * 0.52, 'brick')
      kit.oval(w * 0.18, h * 0.53, frac * d * 0.82, r * 0.44, r * 0.37, r * 0.44, 'metal')
    })
    stack(w * 0.41, -d * 0.31, r * 0.35)
  }),
  cooling_tower: definePrimitive('cooling_tower', ({ w, d, h, cells = 2, variant }, kit) =>
    population(cells, w, d, (x, z, r) => {
      kit.emitter('flare_steam', { x, y: h * 0.96, z, w: r, d: r, h: h * 0.68, flame: false })
      kit.surface(
        32,
        12,
        (u, v) => {
          const radius = r * (variant === 'scrubber' ? 0.65 : 0.62 + 0.4 * (v - 0.64) ** 2 * 2.5)
          return [x + radius * Math.cos(u * TAU), h * (0.1 + 0.84 * v), z + radius * Math.sin(u * TAU)]
        },
        'concrete',
      )
      kit.ring(x, h * 0.94, z, r * 0.74, r * 0.74, 0.51, 'metal')
      kit.fan(x, h * 0.94, z, r * 0.58, 'y')
      each(10, (index) => {
        const a = (index * TAU) / 10
        kit.rod(
          [x + r * Math.cos(a), 0, z + r * Math.sin(a)],
          [x + r * 0.92 * Math.cos(a + 0.13), h * 0.18, z + r * 0.92 * Math.sin(a + 0.13)],
          0.32,
          'steel',
        )
      })
      kit.ring(x, h * 0.97, z, r * 0.48, r * 0.48, 0.2, 'glassRoof')
    }),
  ),
  assembly_line: definePrimitive(
    'assembly_line',
    ({ w, d, h, robots = 3, rows = 1, enclosed, variant = 'assembly' }, kit) => {
      each(rows, (_, frac) => {
        const z = frac * d,
          depth = d / rows
        if (kit.ctx.surroundingKind === 'studio') {
          kit.box(0, 0.41, z, w + 3, 0.08, depth * 1.14, 'plinth')
          for (const side of [-1, 1]) {
            kit.box(0, 0.48, z + side * depth * 0.56, w + 3, 0.06, 0.37, 'gas')
            kit.box(0, h * 0.28, z + side * depth * 0.19, w, 0.28, 0.23, 'metal')
          }
        }
        kit.box(0, h * 0.25, z, w, 0.65, depth * 0.36, 'dark')
        each(14, (_, slot) => {
          const x = slot * w
          kit.rod([x, h * 0.28, z - depth * 0.18], [x, h * 0.28, z + depth * 0.18], 0.24, 'metal')
          kit.box(x, h * 0.12, z, 0.5, h * 0.24, depth * 0.31, 'steel')
        })
        if (enclosed) {
          kit.box(0, h * 0.58, z, w, h * 0.44, depth * 0.42, 'glassRoof')
          kit.truss([-w / 2, h * 0.35, z + depth * 0.22], [w / 2, h * 0.35, z + depth * 0.22], h * 0.4, 14)
        }
        each(5, (index) => {
          const carrier = kit.moving(variant, 0, h * 0.32, z)
          carrier.box(0, 0.42, 0, w * 0.044, 0.84, depth * 0.22, /egg|grain/.test(variant) ? 'wood' : 'cobalt')
          if (/welding|assembly|agv/.test(variant)) carrier.oval(0, 0.9, 0, w * 0.017, 0.72, depth * 0.08, 'metal')
          animate(kit.ctx, 'conveyor', (_, time) => {
            carrier.parent.position.x = (((time * 0.065 + index / 5) % 1) - 0.5) * w * 0.94
          })
        })
        each(robots, (index, pos) => {
          const x = pos * w,
            side = index % 2 ? 1 : -1,
            base = [x, h * 0.15, z + side * depth * 0.39],
            elbow = [x + 1.2, h * 0.85, z + side * depth * 0.32],
            tool = [x + 2.5, h * 0.5, z + side * depth * 0.15]
          kit.cyl(...base, 0.84, 1.2, h * 0.3, 'dark')
          if (kit.ctx.surroundingKind === 'studio') {
            kit.box(base[0], 0.72, base[2], 4, 0.55, 3.6, 'hazard')
            kit.box(x - 4, h * 0.24, base[2], 2.86, h * 0.39, 2.29, 'trim')
            kit.box(x - 4, h * 0.45, base[2], 2.96, 0.38, 2.39, 'steel')
            kit.cyl(...base, 1.06, 1.21, h * 0.18, 'steam')
            kit.cyl(...tool, 0.48, 0.21, 1.36, 'metal')
          }
          kit.rod(base, elbow, 0.56, 'steam')
          kit.rod(elbow, tool, 0.43, 'gas')
          kit.oval(...elbow, 0.72, 0.72, 0.72, 'dark')
        })
      })
    },
  ),
}
