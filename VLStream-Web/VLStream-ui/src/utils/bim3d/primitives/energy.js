import { definePrimitive, each, grid, animate, TAU } from './core.js'

export function panelField(kit, { w, d, h, rows = 4, columns = Math.max(3, Math.round(w / 9)), tilt = 22 }) {
  const width = (w / columns) * 0.94,
    depth = (d / rows) * 0.8,
    angle = (tilt * Math.PI) / 180
  grid(rows, columns, w, d, (x, z) => {
    const upright = Math.max(h * 0.55, depth * Math.sin(angle) * 0.57)
    kit.box(x, upright / 2, z, 0.42, upright, 0.46, 'metal')
    kit.rod([x, upright * 0.48, z], [x, upright + depth * 0.22 * Math.sin(angle), z - depth * 0.36], 0.19, 'steel')
    const panel = kit.box(x, upright, z, width, 0.26, depth, 'solarPanel')
    panel.rotation.x = angle
    for (const sign of [-1, 1]) {
      kit.box(x + sign * width / 2, upright, z, 0.09, 0.31, depth, 'trim').rotation.x = angle
      kit.box(x, upright - sign * depth * Math.sin(angle) / 2, z + sign * depth * Math.cos(angle) / 2,
        width, 0.28, 0.09, 'trim').rotation.x = angle
    }
  })
  kit.box(-w * 0.46, h * 0.22, d * 0.45, Math.min(4, w * 0.12), h * 0.44, Math.min(2, d * 0.12), 'ivory')
}
function cells(kit, { w, d, h, cells: count = 4 }, fn) {
  const cols = Math.ceil(count / 2),
    rows = Math.ceil(count / cols)
  kit.box(0, 0.15, 0, w, 0.3, d, 'plinth')
  grid(rows, cols, w, d, (x, z, row, col) => {
    if (row * cols + col >= count) return
    const width = w / cols,
      depth = d / rows
    kit.water(x, h * 0.66, z, width * 0.91, depth * 0.85)
    for (const side of [-1, 1]) {
      kit.box(x, h * 0.45, z + side * depth * 0.46, width, h * 0.9, 0.7, 'concrete')
      kit.box(x + side * width * 0.47, h * 0.45, z, 0.7, h * 0.9, depth, 'concrete')
    }
    kit.box(x, h * 0.9, z + depth * 0.43, width, 0.38, 1.5, 'metal')
    kit.rod(
      [x - width * 0.49, h * 0.98, z + depth * 0.44],
      [x + width * 0.49, h * 0.98, z + depth * 0.44],
      0.14,
      'gas',
    )
    fn(x, z, width, depth)
  })
}
export const energy = {
  solar_array: definePrimitive('solar_array', (params, kit) => panelField(kit, params)),
  wind_turbine: definePrimitive('wind_turbine', ({ w, d, h, ridgeLift = 0 }, kit) => {
    if (ridgeLift) { kit=kit.part('ridge foundation',0,ridgeLift,0); h-=ridgeLift }
    const radius = Math.min(w * 0.49, h * 0.3),
      hub = h - radius
    kit.cyl(0, 0.45, 0, w * 0.13, w * 0.15, 0.9, 'concrete')
    kit.cyl(0, 0.16, 0, w * 0.26, w * 0.27, 0.32, 'paving', 28)
    kit.box(0, 2, w * 0.061, w * 0.053, 2.6, 0.36, 'steel')
    for (const t of [0.2, 0.47, 0.73]) {
      const r = w * (0.065 - t * 0.04)
      kit.cyl(0, hub * t, 0, r, r, 0.14, 'metal')
    }
    kit.cyl(0, hub * 0.5, 0, w * 0.024, w * 0.064, hub, 'chalk', 24)
    kit.oval(0, hub, 0, w * 0.058, w * 0.055, d * 0.14, 'ivory')
    const rotor = kit.moving('three-blade rotor', 0, hub, d * 0.12)
    rotor.oval(0, 0, 0.3, w * 0.046, w * 0.046, w * 0.072, 'chalk')
    each(3, (index) => {
      const blade = rotor.part('twisted airfoil')
      blade.parent.rotation.z = (TAU * index) / 3
      const foil = (u, v) => {
        const chord = radius * (0.06 + 0.16 * Math.sin(Math.PI * Math.sqrt(v))) * (1 - v * 0.72)
        return [
          (u - 0.42) * chord + radius * v * v * 0.079,
          v * radius,
          (0.5 - u) * chord * (1 - v) * 0.62 + Math.sin(u * Math.PI) * chord * 0.14,
        ]
      }
      blade.surface(4, 14, foil, 'chalk')
      blade.surface(3, 2, (u, v) => {
        const [x, y, z] = foil(u, 0.88 + v * 0.07)
        return [x, y, z + 0.035]
      }, 'fire')
    })
    animate(kit.ctx, 'wind-turbine', (_, time) => {
      rotor.parent.rotation.z = time * 0.72
    })
    kit.beacon(0, hub + w * 0.055, 0, 0.36)
  }),
  substation_bay: definePrimitive(
    'substation_bay',
    ({ w, d, h, transformers = 2, insulators = 12, variant, lightning }, kit) => {
      kit.box(0, 0.25, 0, w, 0.5, d, 'tile')
      if(lightning) for(const side of [-1,1]) {
        for(const rail of [0.85,1.65]) {
          kit.box(0,rail,side*d*0.48,w,0.12,0.12,'steel');kit.box(side*w*0.48,rail,0,0.12,0.12,d,'steel')
        }
        each(10,(_,pos)=>{kit.cyl(pos*w,1,side*d*0.48,0.12,0.14,2,'steel');kit.cyl(side*w*0.48,1,pos*d,0.12,0.14,2,'steel')})
        kit.cyl(side*w*0.47,h*0.55,side*d*0.46,0.07,0.39,h*1.1,'metal')
      }
      each(transformers, (_, frac) => {
        const x = frac * w * 0.89,
          wide = (w * 0.63) / transformers
        kit.box(x, h * 0.25, 0, wide, h * 0.46, d * 0.4, 'steel')
        each(11, (_, fin) => {
          for (const sign of [-1, 1])
            kit.box(x + fin * wide, h * 0.25, sign * d * 0.23, wide * 0.045, h * 0.4, d * 0.09, 'metal')
        })
        each(3, (_, offset) => {
          const px = x + wide * offset
          kit.cyl(px, h * 0.62, 0, 0.26, 0.39, h * 0.32, 'dark')
          each(5, (index) => kit.cyl(px, h * (0.5 + index * 0.052), 0, 0.62, 0.4, 0.27, 'ivory'))
        })
      })
      for (const sign of [-1, 1]) {
        kit.rod([-w * 0.47, 0, sign * d * 0.38], [-w * 0.47, h * 0.91, sign * d * 0.38], 0.52, 'metal', true)
        kit.rod([w * 0.47, 0, sign * d * 0.38], [w * 0.47, h * 0.91, sign * d * 0.38], 0.52, 'metal', true)
        kit.truss([-w * 0.47, h * 0.87, sign * d * 0.38], [w * 0.47, h * 0.87, sign * d * 0.38], h * 0.1, 11)
        each(Math.ceil(insulators / 2), (_, frac) => {
          const x = frac * w * 0.9
          each(4, (index) =>
            kit.cyl(x, h * (0.79 + index * 0.025), sign * d * 0.38, 0.42, 0.28, 0.16, 'glassRoof'),
          )
        })
        kit.rod([-w * 0.48, h * 0.77, sign * d * 0.38], [w * 0.48, h * 0.77, sign * d * 0.38], 0.17, 'metal')
      }
      kit.box(
        -w * 0.38,
        h * 0.23,
        -d * 0.34,
        w * 0.18,
        h * 0.44,
        d * 0.22,
        variant === 'regulator' ? 'gas' : 'ivory',
      )
    },
  ),
  bess_container: definePrimitive('bess_container', ({ w, d, h, rows = 1, columns = 1, variant }, kit) =>
    grid(rows, columns, w, d, (x, z) => {
      const width = (w / columns) * 0.87,
        depth = (d / rows) * 0.78
      kit.box(x, h * 0.085, z, width * 1.04, h * 0.17, depth * 1.04, 'plinth')
      kit.box(x, h * 0.53, z, width, h * 0.75, depth, 'corrugated')
      kit.box(x, h * 0.92, z, width * 1.02, 0.32, depth * 1.04, 'ivory')
      each(4, (_, frac) => {
        kit.box(x + frac * width * 0.87, h * 0.55, z + depth * 0.505, width * 0.17, h * 0.41, 0.2, 'dark')
        each(4, (index) =>
          kit.box(
            x + frac * width * 0.87,
            h * (0.4 + 0.1 * index),
            z + depth * 0.52,
            width * 0.17,
            0.15,
            0.25,
            'metal',
          ),
        )
      })
      kit.box(x, h * 0.24, z + depth * 0.51, width * 0.87, 0.5, 0.23, 'hazard')
      kit.box(x + width * 0.42, h * 0.78, z + depth * 0.52, 0.45, 0.5, 0.25, 'beaconCyan')
      if (variant === 'inverter') kit.cyl(x, h * 0.98, z, depth * 0.21, depth * 0.23, 0.5, 'steel')
    }),
  ),
  circular_clarifier: definePrimitive('circular_clarifier', ({ w, d, h }, kit) => {
    const r = Math.min(w, d) * 0.48
    kit.cyl(0, h * 0.23, 0, r, r * 0.96, h * 0.46, 'concrete', 64)
    kit.water(0, h * 0.5, 0, r * 1.93, r * 1.93, true)
    kit.ring(0, h * 0.53, 0, r, r, h * 0.09, 'ivory')
    kit.ring(0, h * 0.53, 0, r * 0.9, r * 0.9, 0.32, 'metal')
    const bridge = kit.moving('radial scraper', 0, h * 0.62, 0)
    bridge.box(r * 0.46, 0, 0, r * 0.94, 0.45, 1.7, 'metal')
    bridge.truss([0, 0.1, 0.8], [r, 0.1, 0.8], h * 0.22, 10, 'gas')
    kit.cyl(0, h * 0.53, 0, r * 0.075, r * 0.09, h * 0.7, 'steel')
    animate(kit.ctx, 'sludge-bridge', (_, time) => {
      bridge.parent.rotation.y = time * 0.14
    })
  }),
  aeration_basin: definePrimitive('aeration_basin', (params, kit) =>
    cells(kit, params, (x, z, w, d) => {
      for (let phase = 0; phase < 3; phase++) {
        const bubbles = kit.moving('diffuser plume', x, params.h * 0.68, z)
        each(10, (index) => {
          const angle = index * 2.4 + phase
          bubbles.oval(
            Math.sin(angle) * w * 0.27,
            0,
            Math.cos(angle * 1.3) * d * 0.31,
            0.32,
            0.24,
            0.33,
            'glassRoof',
          )
        })
        animate(kit.ctx, 'aeration', (_, time) => {
          const cycle = (time * 0.65 + phase / 3) % 1
          bubbles.parent.position.y = params.h * (0.6 + 0.23 * cycle)
          bubbles.parent.scale.y = 0.5 + cycle
        })
      }
    }),
  ),
  filter_basin: definePrimitive('filter_basin', (params, kit) => {
    const { h, gates = 4, variant } = params
    if (variant !== 'sluice') {
      cells(kit, params, (x, z, width, depth) => {
        each(4, (_, frac) =>
          kit.rod(
            [x - width * 0.44, h * 0.71, z + frac * depth * 0.77],
            [x + width * 0.44, h * 0.71, z + frac * depth * 0.77],
            0.32,
            'industrialWater',
          ),
        )
      })
      return
    }
    const w = params.d, d = params.w, bay = w/gates, lip = -d*0.17, run = d*0.63, crest = h*0.68
    kit = kit.part('cross-river gates'); kit.parent.rotation.y = -Math.PI / 2
    kit.box(0,crest/2,lip-d*0.11,w,crest,d*0.22,'damConcrete')
    const chute = (fraction) => crest*(1-fraction*fraction)
    kit.emitter('spillway_cascade', { y: crest+0.45, z: lip, w, d:run, h:crest+0.39 })
    each(gates + 1, (index) => {
      const x = (index / gates - 0.5) * (w-bay*0.14)
      kit.box(x,h*0.405,lip,bay*0.15,h*0.81,d*0.50,'damConcrete')
      kit.oval(x,h*0.39,lip+d*0.24,bay*0.075,h*0.39,d*0.12,'damConcrete')
      kit.box(x,h*0.81,lip+d*0.235,1.15,0.55,0.6,'lamp')
    })
    each(gates, (_, frac) => {
      const center=frac*w
      kit.surface(1,20,(u,v)=>[center+(u-0.5)*bay,chute(v),lip+run*v],'damConcrete')
      kit.surface(4,22,(u,v)=>[center+(u-0.5)*bay*(0.63+v*0.14),chute(v)+0.22+0.12*Math.sin(u*19+v*27),lip+run*v],'whitewater')
      for(const side of [-1,1]) kit.surface(16,1,(u,v)=>[center+side*bay*0.49,chute(u)*v,lip+run*u],'damConcrete')
      kit.box(center,h*0.73,lip-d*0.06,bay*0.80,h*0.075,0.85,'steel')
      kit.surface(1,12,(u,v)=>[center+(u-0.5)*bay*0.64,chute(v)+0.48,lip+run*v],'streetPool')
      for(let step=0;step<5;step++) kit.box(center,0.1,lip+run+step*0.75,bay*0.96,0.55-step*0.09,0.8,'damConcrete')
    })
    const deck=h*0.82
    kit.box(0,deck,lip,w,0.95,d*0.19,'asphalt')
    for(const side of [-1,1]) {
      const edge=lip+side*d*0.09
      kit.box(0,deck+1.65,edge,w,0.18,0.16,'steel')
      each(7,(_,pos)=>{
        kit.cyl(pos*w*0.96,deck+2,edge,0.18,0.25,3.4,'steel')
        kit.box(pos*w*0.96,deck+3.7,edge,1.45,0.55,0.75,'lamp')
      })
      each(28,(_,pos)=>kit.box(pos*w,deck+1,edge,0.14,1.2,0.14,'steel'))
      kit.box(0,deck+0.56,lip+side*d*0.073,w,0.15,0.2,'metal')
      for(const end of [-1,1]) kit.rod([w*(0.17+0.065*end),deck+0.55,lip+side*d*0.073],[w*(0.17+0.05*end),h*0.98,lip+side*d*0.058],0.55,'gas',true)
      kit.truss([w*0.10,h*0.95,lip+side*d*0.058],[w*0.24,h*0.95,lip+side*d*0.058],1.2,7,'gas',0.23)
    }
    kit.box(w*0.18,h*0.98,lip,3.2,1.5,d*0.15,'gas')
    each(12,(_,pos)=>kit.box(pos*w,deck+0.5,lip,3.2,0.04,0.15,'marking'))
  }),
  grain_silo: definePrimitive('grain_silo', ({ w, d, h, rows = 2, columns = 3, corrugated = true }, kit) => {
    grid(rows, columns, w * 0.88, d, (x, z) => {
      const r = Math.min((w * 0.88) / columns, d / rows) * 0.44
      kit.cyl(x, h * 0.43, z, r, r, h * 0.77, corrugated ? 'corrugated' : 'metal', 32)
      kit.cyl(x, h * 0.89, z, 0.4, r, h * 0.17, 'metal', 32)
      each(5, (index) => kit.ring(x, h * (0.12 + index * 0.15), z, r, r, 0.17, 'steel'))
    })
    each(rows, (_, frac) => kit.truss([-w * 0.44, h * 0.94, frac * d], [w * 0.46, h * 0.94, frac * d], 1.4, 12))
    kit.box(w * 0.46, h * 0.49, 0, w * 0.065, h * 0.98, d * 0.12, 'steel')
    kit.box(w * 0.46, h, 0, w * 0.09, 1.3, d * 0.17, 'ivory')
  }),
}
