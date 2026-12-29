import { definePrimitive, each, grid, TAU } from './core.js'

function officeWing(floor, roof, inside, x, z, width, depth, height, tint, finish) {
  floor.box(x, 0.16, z, width, 0.32, depth, 'tile')
  const wall = finish || roof.facade(width, height, tint),
    end = finish || roof.facade(depth, height, tint)
  for (const sign of [-1, 1]) {
    roof.box(x, height / 2, z + sign * (depth / 2 - 0.2), width, height, 0.36, wall)
    roof.box(x + sign * (width / 2 - 0.2), height / 2, z, 0.36, height, depth, end)
    if (!finish) {
      // Extruded sun fins at bay boundaries catch the light even at a grazing angle.
      each(Math.max(1, Math.round(width / 4.6)), (_, p) =>
        roof.box(x + p * width, height / 2, z + sign * depth / 2, 0.21, height, 0.72, 'trim'))
      each(Math.max(1, Math.round(depth / 4.6)), (_, p) =>
        roof.box(x + sign * width / 2, height / 2, z + p * depth, 0.72, height, 0.21, 'trim'))
    }
  }
  roof.box(x, height - 0.2, z, width + 0.45, 0.4, depth + 0.45, 'tile')
  const bands = Math.max(1, Math.round(height / 4))
  each(bands, (index) => {
    if (index)
      for (const sign of [-1, 1]) {
        roof.box(x, (height * index) / bands, z + (sign * depth) / 2, width, 0.23, 0.38, 'metal')
        roof.box(x + (sign * width) / 2, (height * index) / bands, z, 0.38, 0.23, depth, 'metal')
      }
  })
  inside.box(x, 1.5, z, Math.min(5, width * 0.15), 3, depth * 0.48, 'ivory')
  grid(2, 3, width * 0.66, depth * 0.62, (dx, dz) => {
    inside.box(x + dx, 0.8, z + dz, Math.min(4, width * 0.13), 0.24, 2, 'wood')
    inside.box(x + dx, 1.5, z + dz, 1.4, 0.85, 0.14, 'display')
    inside.cyl(x + dx, 0.45, z + dz + 1.3, 0.52, 0.5, 0.55, 'dark')
  })
}
function curb(kit, x, y, z, width, depth, finish = 'ivory') {
  for (const sign of [-1, 1]) {
    kit.box(x, y, z + (sign * depth) / 2, width, 0.8, 0.35, finish)
    kit.box(x + (sign * width) / 2, y, z, 0.35, 0.8, depth, finish)
  }
}
function steps(kit, x, z, width, run, height) {
  each(5, (index) =>
    kit.box(
      x,
      ((index + 1) * height) / 10,
      z - (index * run) / 5,
      width,
      ((index + 1) * height) / 5,
      run / 5 + 0.05,
      'concrete',
    ),
  )
}
function building(name, draw) {
  return definePrimitive(name, draw, { building: true, storeyed: true })
}

function openAtrium(p, floor) {
  const { w, d, floorHeight: h } = p
  if (p.first) {
    floor.box(0, 0.16, 0, w, 0.32, d, 'tile')
    floor.box(-w * 0.23, 0.37, 0, w * 0.27, 0.1, d * 0.4, 'carpet')
    floor.box(-w * 0.23, 1.58, -d * 0.08, w * 0.19, 2.45, 3.6, 'timber')
    floor.box(-w * 0.23, 2.89, -d * 0.08, w * 0.2, 0.32, 4, 'trim')
    each(4, (_, f) => {
      floor.box(-w * 0.23 + f * w * 0.17, 3.51, -d * 0.08, 2, 1.13, 0.4, 'display')
      floor.box(-w * 0.23 + f * w * 0.2, 0.95, d * 0.11, w * 0.045, 1.24, d * 0.044, 'cobalt')
    })
  } else {
    floor.box(0, 0, -d * 0.403, w, 0.66, d * 0.17, 'tile')
    floor.box(0, 1.06, -d * 0.318, w * 0.78, 1.6, 0.25, 'glassRoof')
    floor.box(0, 1.93, -d * 0.318, w * 0.78, 0.15, 0.26, 'metal')
    for (const s of [-1, 1]) {
      floor.box(s * w * 0.445, 0, 0, w * 0.11, 0.66, d * 0.64, 'tile')
      floor.box(s * w * 0.39, 1.06, 0, 0.24, 1.6, d * 0.64, 'glassRoof')
      floor.box(s * w * 0.39, 1.93, 0, 0.24, 0.15, d * 0.64, 'metal')
    }
  }
  floor.box(0, h / 2, -d * 0.49, w, h, 0.48, floor.facade(w, h, p.tint))
  each(12, (_, f) => floor.box(f * w, h / 2, -d * 0.48, 0.39, h, 0.67, 'trim'))
  for (const side of [-1, 1]) each(5, (_, f) => {
    floor.cyl(side * w * 0.45, h / 2, f * d * 0.77, 0.84, 0.92, h, 'trim')
  })
}

function towerFront(kit, x, width, depth, height, entry) {
  for (const side of [-1,1]) for (const end of [-1,1])
    kit.box(x+side*width*0.499,height/2,end*depth*0.499,0.31,height,0.34,'crownLed')
  if (!entry) return
  const front=depth*0.5, clear=Math.min(6.2,height*0.8)
  kit.box(x,clear/2,front+0.5,width*0.62,clear,1.5,'glassRoof')
  kit.box(x,0.12,front+1.7,width*0.76,0.24,4.8,'paving')
  kit.box(x,clear,front+1.9,width*0.70,0.34,4,'trim')
  kit.box(x,clear-0.24,front+3.6,width*0.68,0.10,0.14,'lamp')
  each(8,(_,pos)=>kit.box(x+pos*width*0.68,clear/2,front+1.26,0.15,clear,0.25,'dark'))
  for (const sign of [-1,1]) kit.box(x+sign*width*0.31,clear/2,front+3.45,0.37,clear,0.46,'trim')
}

export const buildings = {
  glass_tower: building('glass_tower', (p, floor, roof, inside) => {
    const taper = p.taper ?? 0.82,
      parts = Math.max(1, Math.ceil(p.floorHeight / 15))
    each(parts, (index) => {
      const y = (index * p.floorHeight) / parts,
        ratio = 1 - ((1 - taper) * (p.floorBase + y)) / p.h,
        width = p.w * ratio * (p.variant === 'book' ? 0.8 : 1),
        depth = p.d * ratio,
        sub = roof.part('terrace', 0, y, 0),
        height = p.floorHeight / parts
      officeWing(index ? sub : floor, sub, inside, 0, 0, width, depth, height, p.tint)
      towerFront(sub,0,width,depth,height,p.first && !index)
      if (p.material === 'glass' || p.variant === 'lift')
        sub.box(width * 0.4, height / 2, 0, width * 0.16, height, depth * 1.05, 'glassRoof')
      if (p.variant === 'led')
        each(6, (_, frac) => sub.box(frac * width, height / 2, depth * 0.505, 0.45, height, 0.24, 'beaconCyan'))
      if (index === parts - 1) curb(sub, 0, height, 0, width, depth, p.last ? 'crownLed' : 'ivory')
    })
    if (p.last) {
      const size = p.w * taper
      if (p.helipad) {
        const radius=Math.min(size,p.d*taper)*0.19, center=-size*0.27, top=p.floorHeight+0.33
        roof.ring(center,top,0,radius,radius,0.22,'marking')
        for (const side of [-1,1]) roof.box(center+side*radius*0.33,top,0,0.5,0.15,radius,'marking')
        roof.box(center,top,0,radius*0.66,0.15,0.5,'marking')
      }
      const mechanical = roof.part('rooftop plant', p.helipad ? size * 0.18 : 0, p.floorHeight, 0)
      mechanical.box(0, 1.1, 0, size * 0.48, 2.2, p.d * 0.31, 'steel')
      for (const side of [-1, 1]) each(5, (i) => {
        mechanical.box(0, i * 0.44 + 0.32, side * p.d * 0.157, size * 0.49, 0.16, 0.25, 'trim')
        mechanical.box(side * size * 0.243, i * 0.44 + 0.32, 0, 0.25, 0.16, p.d * 0.31, 'trim')
      })
      each(3, (_, frac) => {
        const x = frac * size * 0.45, r = Math.min(size * 0.06, p.d * 0.09)
        mechanical.box(x, 2.55, 0, r * 2.35, 0.7, r * 2.3, 'trim')
        mechanical.cyl(x, 2.97, 0, r, r, 0.17, 'dark', 20)
        mechanical.cyl(x, 3.06, 0, r * 0.26, r * 0.26, 0.19, 'metal')
      })
      if (p.spire || p.variant !== 'cube') {
        roof.cyl(0, p.floorHeight + p.h * 0.035, 0, 0.14, 0.5, p.h * 0.07, 'metal')
        roof.beacon(0, p.floorHeight + p.h * 0.07, 0)
      }
    }
  }),
  twin_towers_bridge: building('twin_towers_bridge', (p, floor, roof, inside) => {
    for (const sign of [-1, 1]) {
      const x = p.w * sign * 0.3
      officeWing(floor, roof, inside, x, 0, p.w * 0.31, p.d, p.floorHeight, p.tint)
      towerFront(roof,x,p.w*0.31,p.d,p.floorHeight,p.first)
      if (p.last) curb(roof, x, p.floorHeight, 0, p.w * 0.31, p.d, 'crownLed')
    }
    const bridge = p.bridgeY ?? p.h * 0.55
    if (bridge >= p.floorBase && bridge < p.floorBase + p.floorHeight) {
      const y = bridge - p.floorBase
      roof.box(0, y, 0, p.w * 0.32, 4, p.d * 0.28, 'glassRoof')
      for (const sign of [-1, 1])
        roof.truss(
          [-p.w * 0.16, y - 2, sign * p.d * 0.14],
          [p.w * 0.16, y - 2, sign * p.d * 0.14],
          4,
          7,
          'ivory',
          0.27,
        )
    }
  }),
  u_courtyard_building: building('u_courtyard_building', (p, floor, roof, inside) => {
    const wing = p.w * 0.18,
      back = p.d * 0.25
    officeWing(floor, roof, inside, 0, -(p.d - back) / 2, p.w, back, p.floorHeight, p.tint)
    for (const sign of [-1, 1])
      officeWing(floor, roof, inside, (sign * (p.w - wing)) / 2, back / 2, wing, p.d - back, p.floorHeight, p.tint)
    if (p.first) {
      floor.box(0, 0.1, 0, p.w * 0.63, 0.2, p.d * 0.68, 'tile')
      roof.box(0, 3, p.d * 0.38, p.w * 0.25, 0.6, 5, 'glassRoof')
      for (const sign of [-1, 1]) roof.cyl(sign * p.w * 0.11, 1.5, p.d * 0.4, 0.3, 0.3, 3, 'metal')
    }
    if (p.variant === 'ring')
      officeWing(floor, roof, inside, 0, p.d * 0.39, p.w * 0.64, p.d * 0.22, p.floorHeight, p.tint)
    if (p.last)
      each(
        6,
        (_, frac) =>
          (roof.box(
            frac * p.w * 0.86,
            p.floorHeight + 0.55,
            -p.d * 0.37,
            p.w * 0.12,
            0.5,
            back * 0.6,
            'solarPanel',
          ).rotation.x = 0.13),
      )
  }),
  podium_hall: building('podium_hall', (p, floor, roof, inside) => {
    if (floor.ctx.surroundingKind === 'studio' && p.voidRatio) return openAtrium(p, floor)
    if (p.variant === 'pantry') {
      const { w, d, h } = p
      floor.box(0, 0.16, 0, w, 0.32, d, 'timber')
      floor.box(0, h * 0.5, -d * 0.48, w, h, 0.58, 'trim')
      floor.box(0, 1.23, -d * 0.39, w * 0.92, 2, d * 0.17, 'dark')
      floor.box(0, 2.31, -d * 0.39, w * 0.93, 0.21, d * 0.18, 'ivory')
      for (const s of [-1, 1]) {
        floor.box(s * w * 0.31, 3.1, -d * 0.4, 2.9, 1.6, 2.6, 'steel')
        floor.box(s * w * 0.31, 3.1, -d * 0.35, 2.12, 1.18, 0.13, 'ink')
      }
      each(3, (_, f) => {
        const x = f * w * 0.89
        floor.cyl(x, 1.18, 2.6, 0.35, 0.76, 1.8, 'metal')
        floor.cyl(x, 2.14, 2.6, 3.04, 3.04, 0.23, 'ivory')
        each(4, (i) => floor.cyl(x + 4.3 * Math.cos(i * TAU / 4), 1, 2.6 + 4.3 * Math.sin(i * TAU / 4), 1.23, 1.13, 1.37, 'cobalt'))
      })
      return
    }
    const height = p.floorHeight,
      depth = p.d * (1 - (p.voidRatio || 0.25) * 0.5)
    if (p.variant === 'crescent') {
      each(7, (index, frac) =>
        officeWing(
          floor,
          roof,
          inside,
          frac * p.w,
          (frac * frac - 0.12) * p.d,
          p.w / 7,
          depth * 0.72,
          height,
          p.tint,
        ),
      )
    } else
      officeWing(
        floor,
        roof,
        inside,
        0,
        -p.d * 0.1,
        p.w * 0.9,
        depth,
        height,
        p.tint,
        p.material === 'glass' ? 'glassRoof' : null,
      )
    if (p.openRoof) roof.parent.visible = false
    if (p.first) {
      steps(floor, 0, p.d * 0.49, p.w * (p.variant === 'stairs' ? 0.88 : 0.48), p.d * 0.22, Math.min(2, p.h * 0.2))
      floor.box(0, height * 0.55, p.d * 0.34, p.w * 0.64, 0.5, p.d * 0.22, 'glassRoof')
      each(p.bays || 4, (_, frac) =>
        floor.cyl(frac * p.w * 0.67, height * 0.27, p.d * 0.39, 0.32, 0.32, height * 0.54, 'metal'),
      )
      each(p.parasols || 0, (_, frac) => {
        floor.cyl(frac * p.w, 1.3, p.d * 0.45, 0.12, 0.12, 2.6, 'wood')
        floor.cyl(frac * p.w, 2.9, p.d * 0.45, 0, 2.5, 0.8, 'steam', 8)
      })
      each(p.docks || 0, (_, frac) =>
        floor.box(frac * p.w, height * 0.24, p.d * 0.33, p.w / (p.docks * 1.5), height * 0.46, 0.6, 'steel'),
      )
      each(p.flagpoles || 0, (_, frac) => {
        const x = frac * p.w * 0.65
        floor.cyl(x, 4, p.d * 0.48, 0.09, 0.16, 8, 'metal')
        floor.box(x + 1.2, 7.25, p.d * 0.48, 2.4, 1.4, 0.12, 'fire')
      })
      if (p.sign === 'cross') {
        floor.box(0, height * 0.75, p.d * 0.36, 4, 1, 0.3, 'fire')
        floor.box(0, height * 0.75, p.d * 0.36, 1, 4, 0.3, 'fire')
      }
    }
  }),
  slab_building: building('slab_building', (p, floor, roof, inside) => {
    officeWing(floor, roof, inside, 0, 0, p.w * 0.96, p.d * 0.88, p.floorHeight, p.color)
    const count = Math.max(1, Math.round(((p.storeys || p.h / 3.6) * p.floorHeight) / p.h))
    each(count, (index) =>
      each(6, (_, frac) => {
        const y = ((index + 0.35) * p.floorHeight) / count
        roof.box(frac * p.w, y, p.d * 0.46, p.w * 0.12, 0.4, p.d * 0.11, 'ivory')
        roof.box(frac * p.w, y + 0.55, p.d * 0.5, p.w * 0.12, 0.8, 0.2, 'glassRoof')
      }),
    )
    if (p.last) roof.box(0, p.floorHeight + 1, 0, p.w * 0.15, 2, p.d * 0.32, 'steel')
  }),
  point_tower: building('point_tower', (p, floor, roof, inside) => {
    const height = p.floorHeight
    officeWing(floor, roof, inside, 0, 0, p.w * 0.79, p.d * 0.83, height, p.color)
    for (const sign of [-1, 1])
      each(5, (_, frac) => roof.box(frac * p.w * 0.86, height / 2, sign * p.d * 0.43, 0.55, height, 1, 'ivory'))
    each(p.lifts || 0, (_, frac) =>
      roof.box(p.w * 0.42, height / 2, frac * p.d, 1.5, height, p.d / (p.lifts * 1.45), 'glassRoof'),
    )
    each(p.drillWindows || 0, (_, frac) =>
      roof.box(frac * p.w * 0.82, height * 0.6, p.d * 0.44, p.w * 0.08, height * 0.28, 0.35, 'dark'),
    )
    if (p.last && p.clock) {
      roof.oval(0, height * 0.78, p.d * 0.45, p.w * 0.15, p.w * 0.15, 0.4, 'chalk')
      roof.rod([0, height * 0.78, p.d * 0.47], [0, height * 0.78 + p.w * 0.11, p.d * 0.47], 0.22, 'ink')
      roof.rod([0, height * 0.78, p.d * 0.47], [p.w * 0.08, height * 0.78, p.d * 0.47], 0.24, 'ink')
    }
  }),
  pitched_villa: building('pitched_villa', (p, floor, roof, inside) => {
    const h = p.floorHeight * (p.last ? 0.62 : 1)
    officeWing(floor, roof, inside, 0, 0, p.w * 0.86, p.d * 0.76, h, '#dfd4bc',p.farmhouse ? 'ivory' : undefined)
    if (p.farmhouse) each(4,(_,pos)=>roof.box(pos*p.w*0.8,h*0.52,p.d*0.385,p.w*0.11,h*0.45,0.3,'dark'))
    if (p.farmhouse && p.first) for (const side of [-1,1]) {
      floor.box(side*p.w*0.12,h*0.65,p.d*0.40,0.85,1.05,0.72,'lamp')
      floor.box(side*p.w*0.12,h*0.65+0.6,p.d*0.40,1.1,0.19,0.95,'wood')
    }
    if (p.last) {
      roof.gable(0, h, 0, p.w * 0.98, p.d * 0.91, p.floorHeight - h, 'roof_tile')
      each(3, (_, frac) => {
        roof.box(frac * p.w * 0.85, h + 0.6, p.d * 0.21, 3, 2.6, 2.2, 'ivory')
        roof.gable(frac * p.w * 0.85, h + 1.9, p.d * 0.21, 4, 3, 1.3, 'dark')
      })
    }
    if (p.deck && p.first) floor.box(0, 0.32, p.d * 0.43, p.w * 0.8, 0.64, p.d * 0.14, 'wood')
  }),
  old_brick_plant: building('old_brick_plant', (p, floor, roof, inside) => {
    const height = p.floorHeight * (p.last ? 0.73 : 1)
    officeWing(floor, roof, inside, 0, 0, p.w, p.d * 0.92, height, null, 'brick')
    each(p.bays || 8, (_, frac) => {
      for (const sign of [-1, 1]) {
        roof.box(
          frac * p.w,
          height * 0.54,
          sign * p.d * 0.465,
          (p.w / (p.bays || 8)) * 0.65,
          height * 0.46,
          0.3,
          'dark',
        )
        roof.box(
          frac * p.w,
          height * 0.57,
          sign * p.d * 0.47,
          (p.w / (p.bays || 8)) * 0.56,
          height * 0.32,
          0.38,
          'glassRoof',
        )
      }
    })
    if (p.last) {
      roof.gable(0, height, 0, p.w * 1.01, p.d, p.floorHeight - height, 'steel')
      roof.box(0, p.floorHeight, 0, p.w * 0.84, 1.6, p.d * 0.13, 'glassRoof')
      roof.gable(0, p.floorHeight + 0.8, 0, p.w * 0.86, p.d * 0.16, 1, 'metal')
    }
  }),
  colonnade_hall: building('colonnade_hall', (p, floor, roof, inside) => {
    const height = p.floorHeight
    officeWing(floor, roof, inside, 0, -p.d * 0.09, p.w * 0.86, p.d * 0.7, height * 0.88)
    each(p.columns || p.bays || 8, (_, frac) => {
      const x = frac * p.w * 0.93
      roof.cyl(x, height * 0.43, p.d * 0.35, 0.68, 0.95, height * 0.85, 'ivory')
      roof.cyl(x, height * 0.83, p.d * 0.35, 1.32, 1.05, 0.7, 'chalk')
    })
    roof.box(0, height * 0.87, p.d * 0.35, p.w * 0.97, 1.1, p.d * 0.22, 'ivory')
    if (p.last) {
      const pediment = roof.part('pediment', 0, height * 0.9, p.d * 0.32)
      pediment.parent.rotation.y = Math.PI / 2
      pediment.gable(0, 0, 0, p.d * 0.23, p.w * 0.98, height * 0.13, 'concrete')
    }
    if (p.first) steps(floor, 0, p.d * 0.5, p.w * 0.94, p.d * 0.19, 2)
  }),
  dome_hall: building('dome_hall', (p, floor, roof, inside) => {
    const height = p.floorHeight,
      wall = p.last ? height * 0.42 : height,
      drum = roof.cyl(0, wall / 2, 0, p.w * 0.46, p.w * 0.47, wall, 'ivory', 48)
    drum.scale.z = p.d / p.w
    floor.box(0, 0.18, 0, p.w * 0.68, 0.36, p.d * 0.69, 'tile')
    inside.cyl(0, 0.65, 0, p.w * 0.25, p.w * 0.26, 1.3, 'wood')
    if (!p.last) return
    const dome = (u, v) => {
      const theta = u * TAU * (p.variant === 'fan' ? 0.74 : 1),
        rad = Math.cos(v * Math.PI * 0.5)
      return [
        Math.cos(theta) * p.w * 0.48 * rad,
        wall + Math.sin(v * Math.PI * 0.5) * (height - wall),
        Math.sin(theta) * p.d * 0.48 * rad,
      ]
    }
    roof.surface(40, 12, dome, p.material === 'glass' ? 'glassRoof' : p.color || 'metal')
    each(16, (index) =>
      each(7, (step) => roof.rod(dome(index / 16, step / 7), dome(index / 16, (step + 1) / 7), 0.24, 'ivory')),
    )
    roof.ring(0, height - 0.12, 0, p.w * 0.075, p.d * 0.075, 0.35, 'metal')
  }),
  curved_arena: building('curved_arena', (p, floor, roof, inside) => {
    const height = p.floorHeight,
      wall = height * (p.last ? 0.62 : 1)
    officeWing(floor, roof, inside, 0, 0, p.w * 0.87, p.d * 0.82, wall, p.tint)
    if (!p.last) return
    const surface = (u, v) => [
      (u - 0.5) * p.w,
      wall + height * (0.13 + 0.19 * Math.sin(v * Math.PI) + 0.09 * Math.sin((u * 2 + v) * Math.PI)),
      (v - 0.5) * p.d,
    ]
    const bays = p.variant === 'faceted' ? 6 : 22
    roof.surface(bays, p.variant === 'faceted' ? 4 : 14, surface, p.color || 'metal')
    each(11, (index) =>
      each(8, (step) =>
        roof.rod(
          surface(index / 10, step / 8),
          surface(index / 10, (step + 1) / 8),
          0.27,
          p.variant === 'shell' ? 'ivory' : 'steel',
        ),
      ),
    )
  }),
}
