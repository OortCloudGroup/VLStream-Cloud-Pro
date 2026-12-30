import * as THREE from 'three'
import { definePrimitive, each, TAU, animate } from './core.js'
import { arcCover, frameHall } from './industrial.js'
import { vehicle, aircraft } from './props.js'
import { tunnelApproach } from './portals.js'
import { spiralGarage } from './garages.js'
import { depotFan, passengerTrain } from './railways.js'

export const transport = {
  station_arch_roof: definePrimitive(
    'station_arch_roof',
    ({ w, d, h, workBay }, kit, roof, inside) => {
      frameHall(kit, w, d * 0.77, h * 0.47, 10, 'ivory')
      arcCover(roof, w, d * 0.81, h * 0.47, h * 0.53, 12, 'glassRoof', !!workBay)
      for (const side of [-1, 1]) {
        roof.box(0, h * 0.34, side * d * 0.43, w * 0.95, 0.5, d * 0.15, 'metal')
        each(9, (_, pos) => kit.cyl(pos * w, h * 0.17, side * d * 0.47, 0.4, 0.55, h * 0.34, 'steel'))
      }
      each(7, (_, pos) => inside.box(pos * w * 0.78, 1, 0, 2.8, 2, d * 0.6, 'tile'))
    },
    { building: true },
  ),
  airport_terminal: definePrimitive(
    'airport_terminal',
    ({ w, d, h, gates = 5, jetBridges = 5, aircraft: planes = 0, stands }, kit, roof, inside) => {
      kit.box(0, 0.3, 0, w, 0.6, d, 'asphalt')
      const head = roof.part('headhouse', 0, 0, -d * 0.23)
      head.box(0, h * 0.42, 0, w * 0.9, h * 0.8, d * 0.37, kit.facade(w, h * 0.8))
      arcCover(head, w * 0.95, d * 0.43, h * 0.79, h * 0.2, 9, 'metal')
      each(gates, (_, pos) => {
        const finger = roof.part('passenger pier', pos * w * 0.84, 0, 0)
        finger.parent.rotation.y = pos * 0.57
        finger.box(0, h * 0.28, d * 0.09, w / (gates * 2.5), h * 0.48, d * 0.46, kit.facade(d * 0.46, h * 0.48))
        finger.box(0, h * 0.53, d * 0.09, w / (gates * 2.35), 0.55, d * 0.48, 'ivory')
      })
      // Follow the independent stand plan where the site already provides
      // aircraft. Otherwise use the requested number of bays on the apron.
      const remote = !!stands?.length
      const layout = remote ? stands : Array.from({ length: planes }, (_, i) =>
        ({ x: ((i + 0.5) / planes - 0.5) * w * 0.94, z: d * 0.56 }))
      kit.box(0, 0.06, d * 0.597, w * 1.03, 0.69, d * 0.448, 'plinth')
      kit.box(0, 0.24, d * 0.749, w * 1.035, 0.44, 11, 'asphalt')
      kit.box(0, 0.482, d * 0.749, w * 1.035, 0.055, 0.28, 'gas')
      for (const s of [-1, 1]) {
        kit.box(s * w * 0.494, 0.25, d * 0.859, 9.6, 0.47, d * 0.337, 'asphalt')
        kit.box(s * w * 0.494, 0.502, d * 0.859, 0.28, 0.04, d * 0.337, 'gas')
        each(6, (_, t) => {
          kit.box(s * w * 0.473, 0.52, d * 0.857 + t * d * 0.262, 0.41, 0.21, 0.48, 'beaconCyan')
        })
      }
      each(jetBridges, (i, pos) => {
        const dock = layout[i], x = pos * w * 0.85, z = d * 0.266
        const dx = dock ? dock.x - 1.63 - x : 3.7, dz = dock ? dock.z - 9.3 - z : d * 0.15
        const distance = Math.hypot(dx, dz)
        const bay = roof.part('telescopic bridge', x, 0, z)
        bay.parent.rotation.y = Math.atan2(dx, dz)
        bay.box(0, 4.31, distance / 2, 2.51, 2.37, distance, 'corrugated')
        bay.box(0, 4.44, distance / 2, 2.58, 0.95, distance, 'dark')
        bay.cyl(0, 2.39, distance * 0.76, 0.43, 0.43, 4.4, 'steel')
        bay.box(0, 4.22, distance, 2.8, 2.4, 2, 'metal')
      })
      layout.forEach(({ x, z }, i) => {
        if (!remote) {
          const plane = kit.part('parked aircraft', x, 0.42, z)
          plane.parent.rotation.y = Math.PI / 2
          plane.parent.scale.setScalar(Math.min(2.23, w * 0.054 / planes))
          aircraft(plane)
        }
        kit.box(x, 0.619, z - 1.5, 0.25, 0.045, 28.5, 'gas')
        for (const side of [-1, 1]) {
          kit.box(x + side * 16.18, 0.616, z, 0.2, 0.04, 26, 'marking')
          kit.box(x + side * 12, 0.616, z + 12.9, 8.54, 0.04, 0.21, 'marking')
        }
        const service = kit.part('luggage train', x + 7.51, 0.67, z - 10)
        vehicle(service, 'cars', 'gas')
        each(3, j => {
          const px = 4.23 + j * 3.16
          service.box(px, 0.51, 0, 2.7, 0.33, 1.86, 'metal')
          service.box(px, 1.12, 0, 2.36, 1.14, 1.63, j === i ? 'orange' : 'ivory')
          service.rod([px - 1.74, 0.45, 0], [px - 1.06, 0.45, 0], 0.09, 'steel')
          for (const s of [-1,1]) service.cyl(px, 0.34, s * 0.83, 0.33, 0.33, 0.22, 'dark').rotation.x = Math.PI / 2
        })
      })
      each(gates, (_, pos) => inside.box(pos * w * 0.8, 1, -d * 0.23, (w / gates) * 0.54, 2, 3, 'wood'))
    },
    { building: true },
  ),
  runway_apron: definePrimitive('runway_apron', ({ w, d, h, baseY, variant }, kit) => {
    if (baseY > 2 || variant === 'helipad' || variant === 'drone') {
      const radius = Math.min(w, d) * 0.46
      kit.cyl(0, h * 0.44, 0, radius, radius, h * 0.88, 'asphalt', 48)
      kit.ring(0, h * 0.92, 0, radius * 0.84, radius * 0.84, 0.29, 'gas')
      for (const sign of [-1, 1])
        kit.box(sign * radius * 0.22, h * 0.95, 0, radius * 0.09, 0.16, radius * 0.83, 'lamp')
      kit.box(0, h * 0.95, 0, radius * 0.45, 0.16, radius * 0.09, 'lamp')
      each(12, (index) =>
        kit.oval(
          radius * 0.94 * Math.cos((index * TAU) / 12),
          h,
          radius * 0.94 * Math.sin((index * TAU) / 12),
          0.38,
          0.25,
          0.38,
          'beaconCyan',
        ),
      )
      return
    }
    kit.box(0, h * 0.5, 0, w, h, d, 'asphalt')
    each(12, (_, frac) => kit.box(frac * w, h + 0.04, 0, w * 0.04, 0.08, 0.42, 'marking'))
    for (const sign of [-1, 1]) {
      kit.box(0, h + 0.04, sign * d * 0.4, w * 0.98, 0.08, 0.31, 'gas')
      each(7, (_, frac) =>
        kit.box(sign * w * 0.44, h + 0.05, frac * d * 0.76, w * 0.055, 0.09, d * 0.055, 'marking'),
      )
    }
  }),
  rail_track_train: definePrimitive('rail_track_train', passengerTrain),
  port_gantry_quay: definePrimitive('port_gantry_quay', ({ w, d, h }, kit) => {
    kit.box(0, 1, 0, w, 2, d, 'concrete')
    const halfSpan = w * 0.18, beamY = h * 0.71, mastZ = d * 0.12, seaward = d * 0.92, landside = -d * 0.44
    for (const railZ of [-d * 0.24, mastZ]) {
      kit.box(0, 2.15, railZ, w, 0.3, 0.65, 'steel')
      kit.truss([-halfSpan, beamY, railZ], [halfSpan, beamY, railZ], h * 0.08, 6, 'fire', 0.48)
      for (const side of [-1, 1]) {
        const x = side * halfSpan
        kit.box(x, 2.8, railZ, 4, 1, 1.5, 'dark')
        kit.rod([x, 3, railZ], [x, beamY, railZ], 1.15, 'fire', true)
      }
    }
    each(5, (_, frac) => kit.cyl(frac * w, 2.45, d * 0.47, 0.54, 0.77, 0.9, 'ink'))
    kit.box(0,2.055,d*0.422,w*0.96,0.09,0.5,'hazard')
    for (const side of [-1,1]) {
      const x=side*w*0.43,z=-d*0.43,top=2+h*0.47
      kit.cyl(x,(top+2)/2,z,0.3,0.56,top-2,'steel')
      kit.box(x,top,z,4.7,0.5,1,'metal')
      for(const offset of [-1.5,1.5]) kit.box(x+offset,top-0.24,z+0.23,1.4,0.55,1.1,'lamp')
      kit.surface(1,1,(u,v)=>[x+(u-0.5)*w*0.25,2.065,z+v*d*0.28],'streetPool')
    }
    each(9,(_,pos)=>{
      kit.box(pos*w,1.0,d*0.50,1.9,2.2,1.1,'ink')
      kit.box(pos*w,2.05,d*0.50,2.4,0.23,1.2,'hazard')
    })
    for (const x of [-halfSpan, halfSpan]) {
      kit.truss([x, beamY, landside], [x, beamY, seaward], h * 0.085, 18, 'quayOrange', 0.55)
      kit.rod([x, beamY, mastZ], [x, h, mastZ], 0.9, 'fire', true)
      for (const anchor of [landside, seaward * 0.62, seaward])
        kit.rod([x, h, mastZ], [x, beamY + h * 0.085, anchor], 0.24, 'metal')
      kit.oval(x, h + 0.4, mastZ, 0.42, 0.42, 0.42, 'beaconRed')
    }
    for (const end of [landside, seaward]) kit.rod([-halfSpan, beamY, end], [halfSpan, beamY, end], 0.5, 'fire')
    kit.rod([-halfSpan, h, mastZ], [halfSpan, h, mastZ], 0.58, 'fire')
    const trolley = kit.moving('spreader trolley', 0, beamY, d * 0.74)
    trolley.box(0, 0, 0, halfSpan * 2, 1.4, 3.5, 'gas')
    for (const side of [-1, 1]) trolley.rod([side * 3, 0, 0], [side * 3, -h * 0.32, 0], 0.13, 'metal')
    trolley.box(0, -h * 0.32, 0, 8, 0.55, 3.4, 'gas')
    trolley.box(0, -h * 0.32 - 1.5, 0, 7.7, 2.8, 3.2, 'rust')
    animate(kit.ctx, 'gantry-trolley', (_, time) => {
      trolley.parent.position.z = d * (0.2 + 0.54 * Math.cos(time * 0.28))
    })
  }),
  mountain_tunnel: definePrimitive('mountain_tunnel', ({ w, d, h }, kit) => {
    const r = Math.min(w * 0.18, h * 0.38),
      wall = h * 0.23,
      shape = new THREE.Shape()
    shape.moveTo(-w / 2, 0)
    shape.lineTo(-w * 0.48, h * 0.35)
    shape.lineTo(-w * 0.3, h * 0.77)
    shape.lineTo(-w * 0.08, h)
    shape.lineTo(w * 0.16, h * 0.84)
    shape.lineTo(w * 0.32, h * 0.88)
    shape.lineTo(w * 0.49, h * 0.38)
    shape.lineTo(w / 2, 0)
    for (const sign of [1, -1]) {
      const center = sign * w * 0.22
      shape.lineTo(center + r, 0)
      shape.lineTo(center + r, wall)
      shape.absarc(center, wall, r, 0, Math.PI, false)
      shape.lineTo(center - r, 0)
    }
    shape.closePath()
    const geo = new THREE.ExtrudeGeometry(shape, { depth: d * 0.86, bevelEnabled: false, curveSegments: 16 })
    const uv = geo.attributes.uv
    for (let i = 0; i < uv.count; i++) uv.setXY(i, uv.getX(i) / 15, uv.getY(i) / 15)
    kit.mesh(geo, 'rock', 0, 0, -d * 0.43)
    tunnelApproach(kit, { w, d, h, wall, r })
    for (const sign of [-1, 1]) {
      const center = sign * w * 0.22
      kit.box(center, 0.15, 0, r * 1.95, 0.3, d, 'asphalt')
      for (const end of [-1, 1]) {
        const z = end * d * 0.435
        each(16, (index) => {
          const pt = (step) => [
            center + r * Math.cos((step * Math.PI) / 16),
            wall + r * Math.sin((step * Math.PI) / 16),
            z,
          ]
          kit.rod(pt(index), pt(index + 1), 0.72, 'concrete')
        })
        for (const side of [-1, 1]) kit.box(center + side * r, wall / 2, z, 1.4, wall, 2, 'concrete')
      }
      for (const side of [-1, 1]) kit.box(center + side * r * 0.83, 0.38, 0, 0.2, 0.15, d, 'lamp')
    }
  }),
  spiral_garage: definePrimitive('spiral_garage', spiralGarage, { building: true }),
  rail_depot_fan: definePrimitive('rail_depot_fan', depotFan),
  toll_canopy: definePrimitive('toll_canopy', ({ w, d, h, lanes, chargers, pumps, bays, variant }, kit) => {
    const count = lanes || chargers || pumps || bays || 4
    kit.box(0, 0.12, 0, w, 0.24, d, 'asphalt')
    if (kit.ctx.industryId === 'healthcare') {
      // An open drive-through canopy, clear of stretchers and ambulances.
      kit.box(0, 0.21, -d * 0.344, w, 0.44, d * 0.32, 'granite')
      kit.box(0, h * 0.91, -d * 0.152, w, 0.42, d * 0.93, 'ivory')
      kit.box(0, h * 0.9, d * 0.311, w, 0.97, 0.27, 'fire')
      kit.box(0, h * 0.82, d * 0.312, w, 0.12, 0.29, 'lamp')
      each(8, (i, f) => {
        const x = f * w
        kit.box(x, h * 0.95, -d * 0.153, w * 0.116, 0.25, d * 0.75, 'glassRoof')
        kit.box(x, h * 0.93, -d * 0.153, 0.25, 0.57, d * 0.93, 'metal')
        kit.cyl(x, h * 0.45, -d * 0.31, 0.29, 0.42, h * 0.89, 'metal')
        kit.rod([x, h * 0.58, -d * 0.31], [x, h * 0.92, d * 0.216], 0.2, 'steel')
        if (i % 2 === 0) kit.box(x, 0.305, d * 0.405, 6.42, 0.09, 2.11, 'hazard')
        kit.box(x, h * 0.87, 0, w * 0.094, 0.19, 0.27, 'lamp')
      })
      for (const x of [-w * 0.396, w * 0.396]) {
        kit.box(x, h * 0.97, d * 0.19, 4.14, 4.14, 0.54, 'ivory')
        kit.box(x, h * 0.97, d * 0.19 + 0.31, 3.04, 1, 0.29, 'beaconRed')
        kit.box(x, h * 0.97, d * 0.19 + 0.31, 1, 3.04, 0.29, 'beaconRed')
      }
      return
    }
    each(count, (_, frac) => {
      const x = frac * w
      kit.box(x, 0.43, chargers ? -d * 0.05 : 0, (w / count) * 0.33, 0.64, d * (chargers ? 0.58 : 0.83), 'ivory')
      kit.box(x, h * 0.45, 0, 0.8, h * 0.9, 1, 'steel')
      kit.box(
        x,
        h * 0.17,
        d * 0.18,
        (w / count) * 0.22,
        h * 0.28,
        1.5,
        pumps ? 'steam' : chargers ? 'cobalt' : 'metal',
      )
      kit.box(x, h * 0.21, d * 0.18 + 0.8, (w / count) * 0.15, h * 0.1, 0.15, 'display')
      kit.box(x, h * 0.79, d * 0.26, 1, 0.38, 0.5, 'beaconCyan')
      if (chargers || pumps) {
        const bay = w / count
        for (const side of [-1, 1]) {
          kit.box(x + side * bay * 0.43, 0.27, d * 0.23, 0.14, 0.05, d * 0.51, 'marking')
          kit.cyl(x + side * bay * 0.16, 0.93, d * 0.25, 0.14, 0.17, 1.4, 'gas')
        }
        kit.rod([x + 0.25, h * 0.25, d * 0.18 + 0.8], [x + 0.71, 0.93, d * 0.25], 0.08, 'ink')
      }
    })
    if (variant === 'sawtooth')
      each(count, (index) =>
        kit.surface(
          1,
          1,
          (u, v) => [((index + u) * w) / count - w / 2, h * (0.85 + u * 0.15), (v - 0.5) * d * 0.72],
          'factoryRoof',
        ),
      )
    else kit.box(0, h * 0.9, 0, w, 0.8, d * 0.7, 'metal')
    kit.box(0, h * 0.86, d * 0.35, w, 0.48, 0.38, 'gas')
    if (chargers) each(count, (_, frac) => {
      for (const side of [-1, 1]) kit.box(frac * w, h * 0.9 + 0.54, side * d * 0.16, w / count * 0.96, 0.2, d * 0.29, 'solarPanel')
      kit.box(frac * w, h * 0.9 - 0.43, d * 0.25, w / count * 0.72, 0.15, 0.35, 'lamp')
    })
    if (variant === 'blast-door') kit.box(0, h * 0.43, -d * 0.3, w * 0.66, h * 0.78, 1, 'hazard')
  }),
}
