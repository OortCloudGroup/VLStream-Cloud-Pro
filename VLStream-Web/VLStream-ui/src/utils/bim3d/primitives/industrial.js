import { definePrimitive, each, grid, TAU, animate } from './core.js'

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
  each(bays + 1, (index) =>
    each(10, (step) =>
      roof.rod(point(index / bays, step / 10), point(index / bays, (step + 1) / 10), 0.32, 'metal', true),
    ),
  )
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
  sawtooth_factory: hall('sawtooth_factory', ({ w, d, h, bays = 7 }, kit, roof, inside) => {
    frameHall(kit, w, d, h * 0.7, bays)
    const span = w / bays
    each(bays, (index) => {
      const x = index * span - w / 2
      roof.surface(1, 1, (u, v) => [x + span * u, h * (0.7 + 0.3 * u), (v - 0.5) * d], 'factoryRoof')
      roof.box(x + span, h * 0.85, 0, 0.26, h * 0.3, d, roof.facade(d, h * 0.3))
      roof.truss([x, h * 0.69, -d * 0.49], [x, h * 0.69, d * 0.49], 1.3, 8, 'steel')
    })
    grid(2, 5, w * 0.85, d * 0.68, (x, z) => inside.box(x, 1, z, 4, 2, 6, 'cobalt'))
  }),
  arch_factory: hall('arch_factory', ({ w, d, h, bays = 8, openRoof }, kit, roof, inside) => {
    frameHall(kit, w, d, h * 0.54, bays)
    arcCover(roof, w, d, h * 0.54, h * 0.46, bays, 'factoryRoof', openRoof)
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
    if (variant==='turbine-hall') {
      for (let tier=0;tier<3;tier++) {
        const width=w*(1-tier*0.10),depth=d*(1-tier*0.25),bottom=tier*h*0.30
        kit.box(0,bottom+h*0.15,-tier*d*0.10,width,h*0.30,depth,'damConcrete')
        kit.box(0,bottom+h*0.23,depth/2-tier*d*0.10,width*0.91,h*0.08,0.25,kit.facade(width * 0.91, h * 0.08))
        each(9,(_,pos)=>kit.box(pos*width*0.85,bottom+h*0.23,depth/2-tier*d*0.10+0.17,width*0.055,h*0.062,0.19,'lamp'))
        roof.box(0,bottom+h*0.31,-tier*d*0.10,width,0.5,depth,'metal')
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
    kit.box(0, 0.27, 0, w, 0.54, d, 'tile')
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
      kit.cyl(x, h * 0.46, z, radius, radius, h * 0.86, 'ivory', 32)
      kit.cyl(x, h * 0.91, z, radius * 0.24, radius, h * 0.08, 'metal', 32)
      kit.ring(x, h * 0.88, z, radius * 0.99, radius * 0.99, 0.25, 'gas')
      each(10, (index) => {
        const a = (index * TAU) / 10
        kit.cyl(x + radius * Math.cos(a), h * 0.87 + 1, z + radius * Math.sin(a), 0.1, 0.1, 1.8, 'steel')
      })
      kit.ring(x, h * 0.87 + 1.9, z, radius, radius, 0.12, 'steel')
      each(18, (index) => {
        const a = index * 0.14
        const step = kit.box(
          x + (radius + 0.45) * Math.cos(a),
          h * (0.08 + (0.8 * index) / 18),
          z + (radius + 0.45) * Math.sin(a),
          1.4,
          0.18,
          Math.max(1, radius * 0.16),
          'steel',
        )
        step.rotation.y = -a
      })
      kit.rod([x, h * 0.17, z + radius], [x, h * 0.17, z + radius + 1.9], 0.58, 'steam')
      for(const extension of [0.35,1.65]) kit.rod([x,h*0.17,z+radius+extension],[x,h*0.17,z+radius+extension+0.18],0.84,'metal')
    })
  }),
  sphere_tank: definePrimitive('sphere_tank', ({ w, d, h, vessels = 1 }, kit) => {
    for(const sign of [-1,1]) {
      kit.box(sign*w*0.493,0.7,0,0.72,1.4,d,'concrete')
      kit.box(0,0.7,sign*d*0.49,w,1.4,0.72,'concrete')
    }
    population(vessels, w*0.94, d*0.94, (x, z, r) => {
      const radius = Math.min(r, h * 0.36)
      kit.oval(x, h * 0.6, z, radius, radius, radius, 'metal')
      kit.ring(x, h * 0.6, z, radius * 1.03, radius * 1.03, 0.42, 'gas')
      const top=h*0.6+radius
      kit.cyl(x,top,z,radius*0.33,radius*0.33,0.34,'steel')
      kit.ring(x,top+1,z,radius*0.33,radius*0.33,0.10,'metal')
      each(8,index=>kit.cyl(x+Math.cos(index*TAU/8)*radius*0.33,top+0.5,z+Math.sin(index*TAU/8)*radius*0.33,0.07,0.07,1,'metal'))
      each(6, (index) => {
        const point = (a, y) => [x + radius * 0.64 * Math.cos(a), y, z + radius * 0.64 * Math.sin(a)],
          angle = (index * TAU) / 6
        kit.rod(point(angle, 0), point(angle, h * 0.52), 0.57, 'steel')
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
    each(7, (_, frac) => {
      const x = frac * w
      for (const sign of [-1, 1]) kit.box(x, h * 0.47, sign * d * 0.42, 0.65, h * 0.94, 0.65, 'steel')
      for (const y of triple?[0.26,0.55,0.84]:[0.46, 0.88]) kit.box(x, h * y, 0, 0.85, 0.7, d * 0.95, 'metal')
    })
    for (const [index, mat] of ['steam', 'industrialWater', 'gas', 'fire', 'metal', 'steel'].entries()) {
      const z = ((index % 3) - 1) * d * 0.27,
        y = (triple ? 0.32+Math.floor(index/2)*0.29 : index < 3 ? 0.51 : 0.93) * h
      kit.rod([-w / 2, y, z], [w / 2, y, z], Math.min(d * 0.07, 0.75), mat)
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
      flame.oval(0, 0, 0, w * 0.12, h * 0.07, d * 0.12, 'beaconAmber')
      flame.oval(0.4, h * 0.035, 0, w * 0.06, h * 0.06, d * 0.06, 'lamp')
      animate(kit.ctx, 'beacon', (_, time) => {
        flame.parent.scale.y = 1 + Math.sin(time * 11) * 0.18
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
