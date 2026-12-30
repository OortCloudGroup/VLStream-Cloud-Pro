import * as THREE from 'three'
import { animate, definePrimitive, each, grid, TAU } from './core.js'
import { vehicle } from './props.js'
import { occupant } from './occupants.js'
import { riversideWalk, telemetryPier } from './riverfront.js'
import { spillwayFlow } from './spillway.js'

const sides = [-1, 1],
  yellow = '#ffb313',
  red = '#e22b28',
  blue = '#1465bd',
  teal = '#00998a'
function line(kit, mat, r, ...points) {
  for (let i = 1; i < points.length; i++) kit.rod(points[i - 1], points[i], r, mat)
}
function rail(kit, x, y, z, length, side = false, mat = yellow) {
  const run = kit.part('guardrail', x, y, z)
  if (side) run.parent.rotation.y = TAU / 4
  for (const dy of [1, 2]) run.box(0, dy, 0, length, 0.22, 0.23, mat)
  each(Math.ceil(length / 4), (_, p) => run.box(p * length, 1, 0, 0.26, 2, 0.26, mat))
}
function cone(kit, x, z, y = 0) {
  kit.box(x, y + 0.2, z, 2, 0.4, 2, 'dark')
  kit.cyl(x, y + 1.55, z, 0.2, 0.9, 2.7, 'quayOrange')
  kit.cyl(x, y + 1.65, z, 0.48, 0.65, 0.6, 'chalk')
}
function cabinet(kit, x, z, h = 8, w = 5) {
  kit.box(x, h / 2, z, w, h, 3, 'metal')
  kit.box(x, h * 0.65, z + 1.54, w * 0.81, h * 0.46, 0.2, 'display')
  kit.box(x, h * 0.67, z + 1.68, w * 0.58, 0.38, 0.12, 'beaconCyan')
  each(3, (i) => kit.box(x + (i - 1) * w * 0.22, h * 0.25, z + 1.61, 0.54, 0.54, 0.22, i ? 'beaconGreen' : red))
}
function station(name, draw, room = false) {
  return definePrimitive(
    name,
    (params, shell, roof, inside) => {
      const { w, h, d } = params
      const open = room && params.cutaway !== false
      inside.parent.visible = open
      const kit = (open ? inside : shell).part(name + ' equipment')
      kit.parent.scale.set(w / 60, h / 18, d / 40)
      if (open) {
        kit.box(0, 0.1, 0, 60, 0.4, 40, 'tile')
        kit.box(0, 6, -19.5, 60, 12, 1, 'tile')
        kit.box(0, 9, -18.9, 60, 1, 0.2, teal)
        for (const sign of sides) {
          kit.box(sign * 29.5, 2, 0, 1, 4, 40, 'ivory')
          kit.box(sign * 29.5, 4, 0, 1, 0.35, 40, teal)
          kit.box(sign * 16, 12, -17, 24, 0.45, 1, 'lamp')
        }
        const lights = kit.moving('work lighting', 0, 16, 1)
        lights.parent.add(new THREE.PointLight(0xfff6e6, 460, 55, 1.65))
      }
      draw(kit, params, open)
    },
    { building: true },
  )
}
const crane = definePrimitive(
  'tower_crane',
  ({ w, h, d, reverse }, kit) => {
    const rise = h * 0.8,
      leg = Math.min(w, d) * 0.15
    kit.box(0, 0.7, 0, leg * 4, 1.4, leg * 4, 'concrete')
    for (const sign of sides) {
      kit.truss([-leg, 0, sign * leg], [leg, 0, sign * leg], rise, 1, yellow, 0.35)
      each(12, (i) => {
        const a = (i * rise) / 12,
          b = a + rise / 12
        for (const dir of sides) {
          line(kit, yellow, 0.22, [dir * leg, a, sign * leg], [-dir * leg, b, sign * leg])
          line(kit, yellow, 0.22, [sign * leg, a, dir * leg], [sign * leg, b, -dir * leg])
        }
        kit.box(0, a, sign * leg, leg * 2, 0.38, 0.38, yellow)
      })
    }
    const jib = kit.moving('slewing frame', 0, rise, 0),
      span = h * 0.67
    jib.box(-span * 0.15, 0, 0, span * 0.3 + 6, 1.5, 6, yellow)
    for (const s of sides) {
      jib.truss([-span * 0.31, 0, s * 1.4], [span, 0, s * 1.4], 2.8, 17, yellow, 0.32)
      line(jib, 'dark', 0.18, [-span * 0.3, 3, s], [0, h * 0.18, s], [span * 0.92, 3, s])
      line(jib, yellow, 0.42, [-3, 0, s], [0, h * 0.18, s], [3, 0, s])
    }
    each(4, (i) => jib.box(-span * 0.26, 1.6 + i * 1.3, 0, 5, 1.2, 5, 'plinth'))
    jib.box(3, -1.6, 3, 5, 4, 3, yellow)
    jib.box(3, -1, 3.1, 5.1, 2.3, 3.1, 'display')
    jib.beacon(0, h * 0.18, 0, 1)
    const trolley = jib.moving('lifting block')
    for (const s of sides) line(trolley, 'ink', 0.16, [s, 0, 0], [s, -rise * 0.47, 0])
    trolley.box(0, -rise * 0.47, 0, 3.8, 3, 2, 'hazard')
    trolley.ring(0, -rise * 0.47 - 2, 0, 1, 1, 0.3, 'ink').rotation.x = TAU / 4
    animate(kit.ctx, 'crane', (_, time) => {
      jib.parent.rotation.y = (reverse ? Math.PI : 0) + 0.25 + 0.26 * Math.sin(time * 0.15)
      trolley.parent.position.x = span * (0.65 + 0.22 * Math.sin(time * 0.34))
    })
  },
  { building: true },
)
const scaffold = station('scaffold_building', (kit, { floors = 5, steel }) => {
  const step = 16 / floors
  each(floors, (i) => {
    const y = i * step
    kit.box(0, y + 0.14, -2, 54, 0.28, 30, 'concrete')
    grid(3, 6, 60, 42, (x, z) => {
      kit.box(x, y + step / 2, z - 2, 0.85, step, 0.85, steel ? 'cobalt' : 'plinth')
      if (!i) kit.cyl(x, 16.8, z - 2, 0.15, 0.15, 1.6, 'rust')
    })
    for (const sign of sides) {
      const z = -2 + sign * 16
      kit.box(0, y + step * 0.3, z, 56, 0.12, 0.25, 'steel')
      each(8, (n, p) => {
        const x = p * 56
        line(kit, 'metal', 0.13, [x - 3.5, y, z], [x + 3.5, y + step, z])
        if (!steel && (n + i) % 4) kit.box(x, y + step * 0.32, z - 0.25, 6.9, step * 0.56, 0.15, '#119669')
      })
      kit.box(sign * 28, y + step * 0.36, -2, 0.25, step * 0.62, 32, steel ? 'steel' : '#168579')
    }
  })
  for (const s of sides) {
    each(9, (i) => kit.box(-28 + i * 7, 8, -2 + s * 16, 0.28, 16, 0.28, 'metal'))
    each(6, (i) => kit.box(28 * s, 8, -18 + i * 6.4, 0.32, 16, 0.32, 'metal'))
    kit.box(s * 0.6, 9, 16, 0.42, 18, 0.5, 'dark')
    const cage = kit.moving('hoist', s * 3.6, 0, 16.5)
    cage.box(0, 0, 0, 5.7, 2.7, 4.7, red)
    cage.box(0, 0.2, 0, 5.8, 1.3, 4.8, 'dark')
    each(6, (_, p) => cage.box(p * 5.6, 0.2, 2.45, 0.21, 1.4, 0.2, yellow))
    cage.box(0, -1, 2.4, 5.6, 0.42, 0.2, 'hazard')
    animate(kit.ctx, 'hoist', (_, t) => {
      cage.parent.position.y = 8.6 + s * 6.7 * Math.cos(t * 0.36)
    })
  }
  if (steel)
    each(6, (_, p) => {
      for (const s of sides) kit.truss([p * 60, 15, -2 + s * 15], [p * 60, 17, -2], 0.9, 5, blue, 0.18)
    })
})
const pit = definePrimitive(
  'deep_excavation_pit',
  ({ w, d, baseY }, kit) => {
    const depth = -baseY
    kit.box(0, 0, 0, w, 0.4, d, 'earth')
    for (const s of sides) {
      for (const side of [false, true]) {
        const edge = kit.part('soldier piles')
        if (side) edge.parent.rotation.y = TAU / 4
        const length = side ? d : w,
          z = (s * (side ? w : d)) / 2
        each(3, (i) =>
          edge.box(
            0,
            (depth * (3 - i)) / 6,
            z - s * (i * 3 + 1),
            length - 6 * i,
            (depth * (3 - i)) / 3,
            3,
            'damConcrete',
          ),
        )
        each(Math.floor(length / 4), (_, p) =>
          edge.cyl(p * length, depth / 2, z - s * 2.4, 0.76, 0.76, depth, 'plinth'),
        )
        edge.box(0, depth, z, length, 0.6, 4, 'hazard')
        rail(edge, 0, depth, z, length)
      }
      for (const dir of sides)
        for (const offset of [13, 22])
          line(
            kit,
            'rust',
            0.8,
            [s * (w / 2 - offset), depth - 0.4, dir * (d / 2 - 2)],
            [s * (w / 2 - 2), depth - 0.4, dir * (d / 2 - offset)],
          )
    }
    each(14, (i) =>
      kit.box(
        -w * 0.23,
        ((i + 1) * depth) / 28,
        -d / 2 + 21 - i * 1.45,
        7,
        ((i + 1) * depth) / 14,
        1.55,
        'metal',
      ),
    )
    kit.box(w * 0.22, 0.36, 3, 15, 0.6, 12, 'industrialWater')
    kit.cyl(w * 0.22, 1.6, 3, 2, 2, 3, blue)
    line(kit, blue, 0.55, [w * 0.22, 2, 3], [w * 0.22, depth + 1, 3], [w * 0.5, depth + 1, 3])
    if (w > 150)
      each(5, (_, p) =>
        line(kit, 'rust', 0.8, [p * w * 0.74, depth - 1, -d * 0.47], [p * w * 0.74, depth - 1, d * 0.47]),
      )
  },
  { building: true },
)
const gate = station('site_gate_wash', (kit) => {
  for (const sign of sides) {
    kit.box(sign * 5, 0.1, 3, 2, 0.16, 30, 'dark')
    each(8, (i) => kit.oval(sign * 7, 1.1, i * 3 - 8, 0.35, 0.65, 0.45, 'beaconCyan'))
  }
  for (const s of sides) {
    kit.box(s * 10, 8, 0, 2, 16, 3, blue)
    kit.box(s * 20, 4, -2, 20, 8, 1, 'corrugated')
    each(10, (i) => kit.box(s * (11 + i * 2), 4, -1.4, 1.9, 8, 0.35, blue))
    kit.box(s * 20, 1, -1, 20, 1, 0.45, 'hazard')
    kit.box(s * 8, 0.52, 3, 1, 1, 30, 'concrete')
  }
  kit.box(0, 15, 0, 24, 5, 4, blue)
  each(7, (_, p) => kit.box(p * 20, 15, 2.1, 1.9, 2, 0.3, 'chalk'))
  kit.box(0, 0.12, 3, 15, 0.22, 30, 'industrialWater')
  each(15, (i) => kit.box(0, 0.3, i * 2 - 11, 14, 0.18, 0.38, 'metal'))
  kit.box(17, 4.5, 5, 10, 9, 9, 'ivory')
  kit.box(17, 6, 5, 10.2, 3.5, 9.2, 'display')
  kit.box(17, 9, 5, 11, 1, 10, blue)
  each(3, (i) => {
    kit.box(13 + i * 4, 2, 13, 1.3, 4, 5, 'steel')
    kit.box(14 + i * 4, 2, 13, 3, 0.38, 0.5, 'beaconGreen')
  })
})
const yard = station('rebar_material_yard', (kit) => {
  for (const s of sides) {
    each(4, (_, p) => kit.box(-9 + p * 46, 6, -5 + s * 12, 0.7, 12, 0.7, 'cobalt'))
    kit.truss([-29, 10, -5 + s * 12], [11, 10, -5 + s * 12], 2, 9, 'cobalt', 0.3)
  }
  kit.gable(-9, 12, -5, 42, 27, 5, 'factoryRoof')
  each(3, (i) => {
    kit.box(17 + i * 5, 1, -6, 2, 2, 23, 'wood')
    each(6, (n) =>
      line(
        kit,
        i ? 'steel' : 'rust',
        0.69,
        [17 + i * 5 + (n % 3) * 1.3, 2.6 + Math.floor(n / 3) * 1.45, -17],
        [17 + i * 5 + (n % 3) * 1.3, 2.6 + Math.floor(n / 3) * 1.45, 6],
      ),
    )
  })
  each(6, (i) => kit.box(16, 0.6 + i, 14, 20, 0.8, 8, 'wood'))
  kit.box(-9, 2, 4, 29, 4, 5, 'steel')
  kit.cyl(-4, 5, 4, 2.6, 2.6, 0.6, 'metal').rotation.x = TAU / 4
  each(5, (i) => cone(kit, -27 + i * 6, 14))
})
function foam(kit, x, y, z, width, length) {
  const froth = kit.moving('turbulence', x, y, z)
  // Several short, broken currents instead of an evenly spaced sine wave.
  const unit = i => Math.abs(Math.sin(i * 43.58 + x * 1.42) * 283.725) % 1
  each(138, i => {
    const run = unit(i * 3 + 1), branch = (i % 5 + 0.5) / 5
    const u = branch + (unit(i * 7) - 0.5) * (0.098 + run * 0.184) + Math.sin(49 * branch + run * 7) * 0.043
    const drop = froth.mesh(new THREE.IcosahedronGeometry(1, 0), i % 4 ? 'whitewater' : 'netRipple',
      (u - 0.5) * width * 0.91, 0.02 + unit(i + 2) * 0.062, (run - 0.5) * length * 0.952)
    const size = (0.37 + unit(i * 7 + 1)) * (1 - 0.58 * run)
    drop.scale.set(size * width * 0.034, 0.072 + size * 0.094, size * 0.081 * length)
    drop.rotation.y = 0.27 * Math.sin(i * 3.49)
  })
  animate(kit.ctx, 'aeration', (_, time) => {
    froth.parent.position.z = z + Math.sin(time * 2.8 + x) * 0.46
    froth.parent.scale.y = 1.08 + 0.38 * Math.cos(time * 5.43 + x)
    froth.parent.scale.x = 1 + Math.sin(2.51 * time + z) * 0.032
  })
}
const gauge = station('water_gauge_station', (kit, params) => {
  if (!params.flood) return telemetryPier(kit, params)
  for (const sign of sides) {
    kit.box(20 * sign, 3, 0, 2, 6, 40, 'damConcrete')
    rail(kit, sign * 20, 6, 0, 40, true)
    kit.box(sign * 11, 0.32, 0, 1, 0.12, 40, 'marking')
    kit.box(sign * 25, 4, -10, 6, 8, 9, 'concrete')
  }
  kit.box(0, 9, -10, 60, 2, 12, 'asphalt')
  kit.box(0, 8, -3.9, 60, 1.5, 0.4, 'hazard')
  rail(kit, 0, 10, -4, 60)
  kit.box(0, 10.1, -10, 60, 0.2, 0.45, 'marking')
  kit.box(0, 0.126, 0, 60, 0.252, 40, 'asphalt')
  kit.water(0, 0.276, -5, 37.7, 28)
  kit = kit.part('roadside gauge', -15, 0, 8)
  kit.parent.scale.set(0.5, 0.92, 0.48)
  kit.cyl(0, -1, 1, 6, 8, 5, 'damConcrete')
  kit.box(0, 4, -9, 9, 0.7, 22, 'rackGrille')
  for (const s of sides) {
    rail(kit, s * 4, 4, -9, 21, true)
    kit.box(s * 3, 2, -16, 0.6, 5, 0.6, 'steel')
  }
  each(10, (i) => {
    kit.box(0, i * 1.6 + 0.8, 5, 5, 1.6, 2, i % 2 ? 'chalk' : red)
    each(4, (n) => kit.box(-1.5, i * 1.6 + 0.2 + n * 0.4, 6.04, n ? 1 : 2, 0.1, 0.15, 'dark'))
  })
  kit.box(0, 16.4, 5, 7, 0.6, 3, 'beaconAmber')
  line(kit, 'steel', 0.45, [0, 4, -6], [0, 15, -6], [8, 15, -6])
  kit.box(0, 16, -6, 14, 0.5, 7, 'solarPanel').rotation.x = 0.42
  kit.oval(8, 14, -6, 1.7, 1, 1.7, 'chalk')
  kit.oval(8, 13.4, -6, 1, 1, 1, 'ink')
  kit.cyl(-3, 6, -10, 1.7, 1, 4, 'metal')
})
const dam = station('spillway_dam', (kit, { gates = 4 }) => {
  const span = 54 / gates
  kit.box(0, 6, -13, 60, 12, 12, 'damConcrete')
  kit.box(0, 0.4, 3, 60, 1, 33, 'concrete')
  each(gates + 1, (i) => {
    const x = -27 + i * span
    kit.box(x, 7, -5, 3, 14, 15, 'concrete')
    kit.cyl(x, 7, 2, 1.5, 1.5, 14, 'concrete')
    line(kit, 'damConcrete', 1.4, [x, 12, 0], [x, 1, 16])
  })
  spillwayFlow(kit, gates)
  each(gates, (_, p) => {
    const x = p * 54
    const gate = kit.part('radial gate', x, 9, -5)
    gate.cyl(0, 0, 0, 4, 4, span - 3, '#1a5b8b', 36).rotation.z = TAU / 4
    each(4, (row) => {
      const a = row * 0.31 - 0.39
      gate.box(0, 4 * Math.sin(a), 4 * Math.cos(a), span - 3.1, 0.093, 0.18, '#204664').rotation.x = -a
    })
    each(Math.round(span * 0.48), (_, offset) => {
      gate.cyl(offset * (span - 3), 0, 0, 4.08, 4.08, 0.107, '#4685a1', 36).rotation.z = TAU / 4
    })
    kit.box(x, 12, -1, span - 3, 0.43, 2, 'steel')
    for (const s of sides) {
      const sx = x + s * (span / 2 - 2.75)
      kit.cyl(sx, 10.6, -0.71, 0.18, 0.18, 3.74, 'gas')
      kit.cyl(sx, 8.6, -0.71, 0.105, 0.105, 1.24, 'stainless')
      kit.cyl(sx, 8.08, -0.86, 0.26, 0.26, 0.68, 'steel').rotation.x = Math.PI / 2
    }
    for (const side of sides) {
      const px = x + side * (span - 4.6) / 2
      kit.box(px, 11.7, -3.72, 0.29, 5.78, 0.31, 'steel')
      kit.cyl(px, 14.2, -4.23, 0.65, 0.65, 1.15, 'metal').rotation.z = TAU / 4
      kit.box(px, 14.88, -4.2, 0.48, 0.23, 0.6, 'lamp')
    }
    kit.box(x, 14.12, -4.23, span - 5.12, 0.23, 0.26, 'metal')
  })
  for (const side of sides) {
    const px = side * 28.15
    kit.cyl(px, 15.13, -10.1, 0.11, 0.21, 3.82, 'metal')
    kit.box(px, 17.1, -9.67, 0.54, 0.23, 1.46, 'lamp')
  }
  each(11, (_, f) => kit.box(f * 60, 13.48, -7, 2.94, 0.04, 0.1, 'marking'))
  kit.box(0, 13, -7, 60, 0.8, 8, 'asphalt')
  for (const z of [-11, -3]) rail(kit, 0, 13, z, 60, false, 'metal')
  kit.box(19, 15, -7, 13, 4, 7, 'ivory')
  kit.box(19, 15.6, -7, 13.2, 1.9, 7.2, 'windscreen')
  each(8, (_, p) => kit.box(19 + p * 14.8, 15.62, -7, 0.13, 2.2, 7.28, 'trim'))
  each(5, (_, p) => kit.box(19, 15.62, -7 + p * 8.8, 13.32, 2.2, 0.11, 'trim'))
  for (const s of sides) {
    const roof = kit.part('standing seam roof', 19, 17.58, -7 + s * 2.26)
    roof.parent.rotation.x = s * 0.172
    roof.box(0, 0, 0, 15, 0.31, 4.67, '#285979')
    each(19, (_, p) => roof.box(p * 15, 0.17, 0, 0.08, 0.095, 4.65, '#407397'))
  }
})
const outfall = station('drainage_outfall', (kit) => {
  kit.box(0, 7, -13, 48, 14, 12, 'damConcrete')
  kit.box(0, 5, -6.8, 24, 10, 1, 'ink')
  rail(kit, 0, 14, -8, 48)
  for (const s of sides) {
    kit.box(20 * s, 5, 2, 3, 10, 26, 'concrete').rotation.y = s * 0.61
    line(kit, 'metal', 0.55, [s * 14, 13, -8], [s * 27, 8, 12])
  }
  each(15, (_, p) => line(kit, 'steel', 0.34, [p * 23, 10, -6], [p * 23, 0, -3]))
  kit.box(0, 0.55, 4, 23, 0.8, 20, 'water')
  kit.box(0, 14.12, -13, 46, 0.38, 7.99, 'rackGrille')
  for (const s of sides) {
    const rack = kit.part('screen hoist', s * 13, 14.29, -10.31)
    rack.box(0, 0.64, 0, 3.26, 1.37, 3.14, 'plinth')
    rack.cyl(0, 1.79, 0, 0.96, 0.96, 3.1, 'steel').rotation.z = TAU / 4
    rack.box(0, 2.75, 0, 3.61, 0.31, 3.18, 'gas')
    rack.box(0, 2.09, 1.51, 1.24, 0.2, 0.31, 'lamp')
    kit.box(s * 21, 12.5, -7.02, 0.31, 1.14, 0.31, 'lamp')
    for (const f of [-1,1]) line(kit, 'steel', 0.108, [s * 13, 16, -9], [s * 10 + f * 0.93, 10, -5.35])
  }
  for (const y of [3.15, 6.93, 9.71]) kit.box(0, y, -3 - y * 0.308, 23, 0.36, 0.51, 'metal')
  foam(kit, 0, 1, 6, 23, 16)
  each(26, (i, p) => {
    const z = 18 - 19 * p * p
    kit.rod([55 * p - 1.11, 0.6, z + p * 0.74], [55 * p + 1.11, 0.6, z - p * 0.74], 0.17, 'ink')
    kit.cyl(55 * p, 0.47, z, 0.63, 0.63, 1.79, i % 5 ? 'quayOrange' : 'ivory').rotation.z = Math.PI / 2
  })
})
const levee = station('levee_promenade', riversideWalk)
function channel(kit, uv) {
  kit.box(0, 2, 0, 60, 4, 40, 'concrete')
  kit.box(0, 4.1, 0, 57, 0.3, 38, 'water')
  for (const s of sides) {
    rail(kit, 29 * s, 6.05, 0, 39.8, true, 'metal')
    kit.box(29 * s, 6, 0, 1.91, 0.15, 40, 'plinth')
    for (const f of [-1,1]) {
      kit.cyl(28.96 * s, 8.79, f * 17, 0.172, 0.223, 5.47, 'steel')
      kit.box(28.96 * s, 11.5, f * 17, 1.64, 0.291, 1.09, 'lamp')
    }
  }
  each(4, (i) => kit.box(-29 + i * 19.3, 3, 0, 1.6, 6, 40, 'concrete'))
  each(3, (_, p) => {
    const x = p * 58
    if (uv) {
      for (const s of sides) kit.box(x + s * 6, 5, 9, 2, 2, 10, 'concrete').rotation.y = -s * 0.4
      each(7, (_, f) => kit.box(x + f * 14, 4.6, -9, 0.86, 0.9, 15, 'beaconCyan'))
      kit.box(x, 5.4, -10, 15, 0.65, 2, blue)
      kit.cyl(x, 6, 0, 0.45, 0.45, 5, 'metal')
    } else {
      each(14, (_, f) => line(kit, 'metal', 0.34, [x + f * 16, 4, -15], [x + f * 16, 13, -5]))
      kit.box(x, 13, -5, 17, 1.8, 2, teal)
      line(kit, 'steel', 1.3, [x - 7, 13, -5], [x + 7, 16, -7])
      foam(kit, x, 4.45, 11, 16, 16)
    }
  })
  kit.box(0, 7, 0, 60, 0.64, 5, 'rackGrille')
  for (const z of [-2, 2]) rail(kit, 0, 7, z, 60)
  if (uv) {
    kit.box(19, 7, 11, 16, 1, 15, 'steel')
    kit.box(19, 12, 11, 15, 10, 14, 'glassRoof')
    kit.box(19, 17, 11, 16, 0.9, 15, blue)
    cabinet(kit.part('telemetry', 19, 7, 11), 0, 0)
    line(kit, 'metal', 0.4, [19, 7, 11], [19, 7, 0], [19, 4, 0])
  }
}
const sludge = station(
  'sludge_dewatering_hall',
  (kit) => {
    for (const x of [-17, 5]) {
      kit.box(x, 3, 4, 15, 5, 18, teal)
      kit.box(x, 6, 4, 14, 1, 17, 'dark')
      each(8, (i) => line(kit, 'metal', 0.83, [x - 7, 7, i * 2 - 3], [x + 7, 7, i * 2 - 3]))
      kit.cyl(x, 13, -10, 6, 1, 6, 'metal')
      kit.cyl(x, 16, -10, 6, 6, 2, 'steel')
      for (const s of sides) kit.box(x + s * 5, 7, -10, 0.5, 14, 0.5, 'steel')
      line(kit, 'metal', 1.25, [x + 8, 2, 12], [x + 8, 11, -10], [x, 11, -10])
    }
    cabinet(kit, 23, 11)
    kit.cyl(22, 7, -10, 5, 5, 14, 'ivory')
    each(4, (i) => kit.ring(22, 2 + i * 3, -10, 5, 5, 0.36, teal))
    line(kit, 'steel', 1, [22, 14, -10], [22, 16, -10], [11, 16, -10])
  },
  true,
)
const dosing = station(
  'chemical_dosing_room',
  (kit, params, open) => {
    if (!open) {
      kit.gable(0, 16, -8, 60, 23, 2, 'factoryRoof')
      kit.box(0, 15.8, 4, 60, 0.5, 1, 'lamp')
    }
    kit.box(0, 0.45, 0, 58, 0.5, 37, 'concrete')
    for (const s of sides) {
      kit.box(s * 28, 1, 0, 1, 2, 37, yellow)
      kit.box(0, 1, s * 18, 57, 2, 1, yellow)
    }
    ;[blue, teal, 'quayOrange'].forEach((color, i) => {
      const x = i * 16 - 19
      kit.cyl(x, 8, -8, 6.7, 6.7, 14, 'ivory', 28)
      kit.oval(x, 15, -8, 6.7, 1.4, 6.7, 'metal')
      for (const y of [3, 10, 13]) kit.cyl(x, y, -8, 6.85, 6.85, 1.6, color, 28)
      kit.box(x, 7, -1.2, 5, 2, 0.3, color)
      kit.box(x, 1.4, 10, 11, 1, 7, 'steel')
      line(kit, color, 0.6, [x, 4, -2], [x, 4, 10], [x, 2, 10])
      for (const s of sides) kit.cyl(x + s * 3, 3.4, 10, 1.7, 1.7, 3, color)
      line(kit, 'metal', 0.45, [x - 4, 4, 10], [x + 4, 4, 10])
    })
    cabinet(kit, 23, 9, 11, 7)
    if (!open) {
      kit.box(0, 8, -19, 60, 16, 1, 'corrugated')
      for (const s of sides) kit.box(s * 29, 8, 0, 1, 16, 40, 'steel')
    }
  },
  true,
)
function bins(kit, x, z) {
  ;[teal, blue, red, 'ink'].forEach((color, i) => {
    const bin = kit.part('pedal bin', x + i * 3.6, 0, z)
    bin.box(0, 1.8, 0, 3, 3.6, 3, color)
    bin.box(0, 3.8, 0, 3.3, 0.5, 3.3, 'dark')
    bin.box(0, 0.45, 1.65, 1.5, 0.3, 0.55, 'metal')
    bin.box(0, 2, 1.55, 1, 0.8, 0.1, 'chalk')
  })
}
const street = station('commercial_street_block', (kit, { market, workBay, w: width }) => {
  kit.box(0, 0.2, 0, 60, 0.4, 40, 'paving')
  each(market ? 3 : 4, (i, p) => {
    const x = p * 60,
      w = market ? 19.7 : 14.8,
      h = i % 2 ? 13 : 17,
      color = [red, teal, yellow, blue][i]
    kit.box(x, h / 2, -9, w, h, 21, i % 2 ? 'brick' : 'ivory')
    kit.box(x, h, -9, w, 0.7, 22, 'metal')
    kit.box(x, h + 1, -11, 5, 2, 4, 'steel')
    kit.box(x, 3, 1.6, w - 1, 5, 0.4, 'display')
    kit.box(x, 7, 2, w, 2.6, 1, color)
    each(5, (_, f) => {
      kit.box(x + f * w * 0.8, 7, 2.6, 1, 1, 0.2, 'lamp')
      kit.box(x + f * w, 3, 2, 0.28, 5, 0.2, 'metal')
    })
    grid(i % 2 ? 1 : 2, 4, w * 0.95, 7, (dx, dz) =>
      kit.box(x + dx, h - 2.6 - (i % 2 ? 0 : 1.6) + dz, 1.6, w * 0.18, 2.4, 0.4, 'display'),
    )
    each(12, (n, f) => {
      kit.box(x + f * w, 5, 4, w / 12, 0.35, 4.8, n % 2 ? color : 'ivory').rotation.x = 0.3
    })
    if (workBay?.entry.action === 'stalls' && Math.abs(x * width / 60 - workBay.x) < 9) return
    if (i) {
      kit.cyl(x, 6, 11, 0.5, 5, 2, color, 10)
      kit.cyl(x, 3, 11, 0.19, 0.19, 6, 'steel')
      kit.cyl(x, 2, 11, 3, 3, 0.38, 'wood')
      for (const s of sides) kit.cyl(x + s * 3.6, 1, 11, 1, 1, 2, color)
    } else bins(kit, x - 5, 11)
  })
  each(14, (i, p) => {
    kit.cyl(p * 60, 1.6, 17, 0.48, 0.55, 2.5, 'dark')
    kit.cyl(p * 60, 2.4, 17, 0.5, 0.5, 0.33, 'lamp')
    if (i % 3 === 0) each(6, (j) => kit.box(p * 60 + j * 0.55, 0.45, 19, 0.4, 0.1, 1.6, 'ink'))
  })
})
const intersection = station('urban_intersection_plaza', (kit) => {
  for (const side of sides)
    for (const sign of sides) {
      kit.box(side * 24, 0.45, sign * 15, 12, 0.36, 10, 'paving')
      kit.box(side * 24, 0.68, sign * 10.4, 12, 0.3, 0.4, 'ivory')
    }
  kit.box(0, 0.15, 0, 60, 0.3, 40, 'asphalt')
  for (const s of sides) {
    each(10, (_, p) => {
      kit.box(s * 15, 0.34, p * 19, 5, 0.1, 1, 'marking')
      kit.box(p * 22, 0.34, s * 12, 1.25, 0.1, 3, 'marking')
    })
    each(4, (i) => kit.box(s * (19 + i * 3), 0.35, 0, 2, 0.1, 0.21, yellow))
    line(kit, 'dark', 0.32, [s * 19, 0, s * 12], [s * 19, 13, s * 12], [s * 2, 13, s * 12])
    kit.box(s * 6, 12, s * 12, 7, 3, 1, 'ink')
    each(3, (i) =>
      kit.oval(
        s * 6 + i * 2 - 2,
        12,
        s * 12 + 0.56,
        0.83,
        1,
        0.35,
        ['beaconRed', 'beaconAmber', 'beaconGreen'][i],
      ),
    )
    kit.box(s * 24, 5, -16, 9, 6, 1, 'glassRoof')
    for (const dir of sides) kit.box(s * 24 + dir * 4, 4, -16, 0.4, 8, 0.5, 'metal')
    kit.box(s * 24, 8, -16, 10, 0.5, 2, blue)
    each(3, (i) => {
      kit.cyl(s * (21 + i * 3), 2, 14, 1.3, 1.3, 3.6, 'quayOrange')
      kit.cyl(s * (21 + i * 3), 2, 14, 1.35, 1.35, 0.8, 'chalk')
    })
    kit.cyl(s * 7, 0.4, 4, 2, 2, 0.2, 'ink')
    kit.cyl(s * 7 + (s > 0 ? 2 : 0), s > 0 ? 1.5 : 0.57, 4, 1.9, 1.9, 0.24, 'steel').rotation.z =
      s > 0 ? 0.58 : 0
  }
  cone(kit, 4, 5, 0.4)
})
const roadwork = station('roadwork_enclosure', (kit, { hot }) => {
  kit.box(0, 0.25, 0, 60, 0.5, 40, 'asphalt')
  kit.box(-4, 0.55, 0, 36, 0.24, 22, 'soil')
  each(6, (i) => kit.oval(-14 + i * 3, 1, Math.sin(i) * 4, 7, 4 + (i % 3), 6, 'earth'))
  for (const s of sides) {
    each(7, (i, p) => {
      const x = p * 56
      kit.box(x, 3, s * 15, 7.8, 6, 1, i % 2 ? yellow : blue)
      kit.box(x, 1, s * 15, 7.8, 1, 1.1, 'hazard')
      if (i % 2) {
        const flash = kit.moving('flash', x, 6.6, s * 15)
        flash.oval(0, 0, 0, 0.9, 1, 0.9, 'beaconAmber')
        animate(kit.ctx, 'warning', (_, t) => {
          flash.parent.visible = Math.sin(t * 5 + i) > -0.35
        })
      }
      cone(kit, x, 18 * s, 0.5)
    })
    each(4, (_, p) => kit.box(s * 28, 3, p * 29, 1, 6, 7, 'cobalt'))
  }
  each(5, (i) => {
    const x = 10 + (i % 3) * 5 + (i > 2 ? 2.5 : 0),
      y = i > 2 ? 7 : 3
    line(kit, 'plinth', 2.45, [x, y, -10], [x, y, 9])
    line(kit, 'ink', 2, [x, y, 9], [x, y, 9.15])
  })
  if (hot) vehicle(kit.part('fire tender', 0, 0.6, 9), 'fireTrucks')
})
function bays(kit, { wash, blast }) {
  const color = blast ? red : wash ? blue : teal
  kit.box(0, 0.2, 0, 60, 0.4, 40, 'concrete')
  kit.box(0, 8, -18, 60, 16, 2, 'steel')
  kit.box(0, 16, -6, 60, 1.2, 27, 'factoryRoof')
  kit.box(0, 15, 7, 60, 3, 1, color)
  kit.box(0, 13, 7, 60, 0.55, 1, 'lamp')
  each(4, (i) => kit.box(-29 + i * 19.3, 8, -6, 1.6, 16, 25, 'ivory'))
  each(3, (i, p) => {
    const x = p * 58
    kit.box(x, 11, 6, 17.5, 4, 1, 'corrugated')
    kit.box(x, 0.5, 9, 17, 0.2, 2, 'hazard')
    kit.box(x, 8.8, 6, 17.4, 0.52, 1, color)
    if (blast) {
      kit.box(x, 17, -5, 12, 1.1, 9, 'metal').rotation.x = 0.2
      kit.cyl(x, 17, -14, 1, 1, 5, 'steel')
      kit.cyl(x, 19, -14, 1.45, 1.45, 1, red)
      kit.box(x, 1, 3, 14, 1, 9, 'wood')
      grid(2, 4, 14, 8, (dx, z, row, col) => {
        kit.cyl(x + dx, 4, 3 + z, 1.54, 1.54, 5, (col + i) % 2 ? red : blue)
        kit.ring(x + dx, 5, 3 + z, 1.55, 1.55, 0.15, 'metal')
      })
    } else if (wash) {
      for (const s of sides) each(9, (n) => kit.cyl(x + s * 5, n + 0.6, 4, 2.3, 2.3, 1, n % 2 ? teal : blue))
      const car = kit.part('wash lane', x, 0.5, 5)
      car.parent.rotation.y = TAU / 4
      car.parent.scale.setScalar(2)
      vehicle(car)
    } else {
      kit.box(x, 3, -1, 14, 6, 13, teal)
      kit.box(x, 4, 5.6, 11, 3, 0.4, 'dark')
      bins(kit, x - 5, 15)
    }
  })
  if (!blast) {
    kit.box(0, 11, 10, 60, 0.65, 6, 'glassRoof')
    each(15, (_, p) => kit.cyl(p * 58, 10, 12, 0.22, 0.6, 1.5, 'beaconCyan'))
  }
}
const tower = station('distillation_unit', (kit) => {
  for (const sign of sides) line(kit, 'steel', 0.48, [sign * 16, 1, 8], [sign * 16, 4, 8], [sign * 16, 4, 0])
  grid(2, 4, 58, 29, (x, z) => kit.box(x, 7, z, 0.72, 14, 0.82, 'ink'))
  each(4, (i) => {
    const y = i * 3.5 + 2
    for (const s of sides) {
      kit.box(0, y, s * 14, 48, 0.46, 4, 'steel')
      rail(kit, 0, y, s * 16, 48, false, yellow)
      kit.truss([s * 22, y, -14], [s * 22, y, 14], 3.4, 5, 'steel', 0.27)
    }
  })
  each(3, (i, p) => {
    const x = p * 48,
      h = 17 - i * 2
    kit.cyl(x, h / 2, 0, 5, 5, h, 'metal', 24)
    kit.oval(x, h, 0, 5, 0.9, 5, 'metal')
    each(10, (n) => kit.ring(x, (n * h) / 10, 0, 5, 5, 0.2, n % 3 ? 'steel' : yellow))
    line(kit, 'metal', 0.65, [x, h, 0], [x, 18, -8], [x + 8, 18, -8], [x + 8, 1, -8])
    kit.beacon(x, h + 1, 0, 0.7)
    line(kit, 'ivory', 2, [x - 6, 5, 8], [x + 6, 5, 8])
    each(16, (n) => {
      kit.box(x + 6, n, 5, 2, 0.15, 0.25, yellow)
      if (n % 2 === 0) kit.ring(x + 6, n, 5, 1.5, 1.5, 0.17, yellow)
    })
    for (const s of sides) kit.box(x + 6 + s, 8, 5, 0.2, 16, 0.2, yellow)
  })
})
function tanker(kit, z) {
  kit.box(0, 2, z, 40, 1, 8, 'ink')
  kit.box(15, 5, z, 9, 8, 8, red)
  kit.box(15, 7, z, 9.2, 3, 8.2, 'display')
  kit.box(15, 9, z, 9, 0.6, 8, 'ivory')
  line(kit, 'metal', 4, [-18, 6, z], [9, 6, z])
  for (const x of [-18, 9]) kit.oval(x, 6, z, 2, 4, 4, 'metal')
  for (const s of sides) {
    kit.box(-5, 6, z + s * 4, 28, 1, 0.3, 'quayOrange')
    kit.box(-4, 6, z + s * 4.3, 3, 3, 0.3, 'quayOrange').rotation.z = TAU / 8
    for (const x of [-16, -11, 6, 15]) {
      line(kit, 'ink', 2, [x, 2, z + s * 3], [x, 2, z + s * 4.5])
      line(kit, 'metal', 1, [x, 2, z + s * 4.5], [x, 2, z + s * 4.7])
    }
  }
  each(4, (i) => {
    kit.ring(i * 7 - 15, 6, z, 4, 4, 0.25, 'steel').rotation.z = TAU / 4
    kit.cyl(i * 7 - 15, 10, z, 1, 1, 0.55, 'steel')
  })
  kit.box(-25, 3, z, 1, 6, 1, yellow)
  kit.ring(-25, 4, z + 1, 1.6, 1.6, 0.5, red).rotation.x = TAU / 4
}
const loading = station('hazmat_loading_rack', (kit) => {
  kit.box(0, 0.1, 0, 60, 0.2, 40, 'rackGrille')
  for (const s of sides) {
    tanker(kit, s * 12)
    kit.box(s * 15, 8, 0, 1, 16, 1, 'steel')
    rail(kit, 0, 8, s * 3, 38)
    line(kit, 'metal', 0.65, [s * 6, 8, 0], [s * 6, 15, 0], [0, 15, s * 7], [-1, 13, s * 12], [-1, 10, s * 12])
    kit.oval(0, 15, s * 7, 1, 1, 1, yellow)
  }
  kit.box(0, 8, 0, 40, 0.7, 7, 'steel')
  kit.gable(0, 16, 0, 41, 10, 2, 'factoryRoof')
  line(kit, teal, 0.6, [24, 0, 0], [24, 11, 0], [27, 11, 0])
  kit.cyl(27, 10, 0, 1, 2, 1, teal)
  kit.cyl(26, 4, 0, 2, 0.7, 1, teal)
})
function bench(kit, x, z, w = 16) {
  kit.box(x, 4, z, w, 0.6, 7, 'stainless')
  kit.box(x, 1, z, w, 0.3, 7, 'stainless')
  grid(2, 2, (w - 2) * 2, 11, (dx, dz) => kit.box(x + dx, 2, z + dz, 0.5, 4, 0.5, 'metal'))
  if (w > 9) {
    const n = Math.round(w / 5.3)
    each(n, (_, p) => {
      kit.box(x + p * w, 2.42, z + 2.97, w / n - 0.18, 2.45, 0.56, 'metal')
      kit.box(x + p * w, 3.12, z + 3.33, 2.13, 0.14, 0.18, 'ink')
    })
  }
}
function sink(kit, x, z, count) {
  each(count, (i) => {
    const cx = x + i * 8
    bench(kit, cx, z, 8)
    kit.box(cx, 4.35, z, 7, 0.23, 6, 'stainless')
    kit.box(cx, 4.5, z, 6, 0.16, 5, 'industrialWater')
    line(kit, 'metal', 0.28, [cx, 4, z - 3], [cx, 8, z - 3], [cx, 8, z], [cx, 7, z])
  })
}
function shelves(kit, x, z, width, rows = 3) {
  grid(2, 2, width * 2, 12, (dx, dz) => kit.box(x + dx, 5.5, z + dz, 0.4, 11, 0.4, 'steel'))
  each(rows, (row) => {
    const y = 1 + row * 3.5
    kit.box(x, y, z, width, 0.45, 6, 'metal')
    each(4, (i, p) => {
      const cx = x + p * width
      kit.box(cx, y + 1.48, z, width * 0.22, 2.4, 5, [teal, 'orange', 'olive', red, blue][(i + row) % 5])
      kit.box(cx, y + 1.7, z + 2.55, width * 0.1, 0.55, 0.1, 'ivory')
    })
  })
}
const kitchen = station(
  'commercial_kitchen_hall',
  (kit, { variant }) => {
    const prep = variant === 'prep',
      hotel = variant === 'hotel',
      central = variant === 'central'
    kit.box(15, 7, -18.5, 23, 7, 0.65, 'display')
    kit.box(15, 4, -16, 24, 0.6, 5, 'metal')
    each(6, (_, p) => each(4, j => kit.cyl(15 + p * 21, 4.54 + j * 0.283, -15, 1.3, 1.03, 0.312, 'ivory')))
    kit.box(15, 8.8, -17.9, 23, 0.25, 0.26, 'lamp')
    if (!prep) {
      const z = hotel ? 0 : -12,
        x = hotel ? 0 : -11,
        w = hotel ? 26 : 32
      bench(kit, x, z, w)
      each(hotel ? 3 : 4, (_, p) => {
        const cx = x + p * w
        kit.cyl(cx, 4.65, z, 3, 2, 0.65, 'ink')
        kit.ring(cx, 5.2, z, 2.55, 2.55, 0.5, 'beaconAmber')
        kit.cyl(cx, 5.8, z, 2.65, 1.3, 1.3, 'dark')
        line(kit, 'wood', 0.27, [cx, 6, z + 2], [cx + 1, 6.5, z + 4])
      })
      occupant(kit, x - 5, 0.312, z + 5.28, Math.PI, 4.1, 'chef')
      kit.box(x, 11, z, w + 1, 1.5, 9, 'stainless')
      kit.box(x, 12, z, w - 3, 1, 6, 'metal')
      for (const sign of sides) {
        kit.box(x + sign * w * 0.29, 15, z, 5, 6, 4, 'metal')
        kit.box(x + sign * w * 0.23, 10.2, z + 4, w * 0.42, 0.35, 0.5, 'lamp')
      }
      each(16, (_, p) => kit.box(x + w * p, 11, z + 4.55, 0.34, 1, 0.15, 'ink'))
    }
    sink(kit, prep || hotel ? -23 : 21, prep || hotel ? -12 : -4, prep ? 3 : 1)
    const islands = prep ? [-5, 6, 16] : hotel ? [12] : central ? [0, 11] : [4]
    for (const z of islands)
      for (const x of [-16, 4]) {
        bench(kit, x, z, 18)
        each(3, (i, p) => {
          kit.box(x + p * 17, 4.5, z, 4, 0.42, 4, i ? 'wood' : teal)
          each(7, (j, f) => {
            const tone = i === 2 ? '#c98c44' : i ? j % 2 ? '#768c31' : '#91b544' : j % 2 ? '#cd3824' : '#ffa83c'
            kit.oval(x + p * 17 + f * 2.91, 5 + (j % 2) * 0.164, z + Math.sin(j * 4.14) * 0.914, 0.526, 0.44, i ? 0.759 : 0.523, tone)
          })
          kit.box(x + p * 17 + 2.74, 4.431, z, 0.62, 0.173, 2.52, 'metal')
          kit.box(x + p * 17 + 2.74, 4.421, z + 1.76, 0.28, 0.247, 1.13, 'ink')
        })
      }
    occupant(kit, -14.7, 0.32, islands[0] + 5.396, 3.24, 4.1, 'chef', 1)
    occupant(kit, 4.99, 0.32, islands[0] - 5.15, -0.214, 4.08, 'chef')
    if (prep || central) occupant(kit, 10.12, 0.32, islands.at(-1) - 5.236, 0.238, 4.32, 'chef', 1)
    for (const x of [-23.74, 2.53, 22.83]) kit.box(x, 0.324, 0, 0.602, 0.049, 37.4, 'rackGrille')
    bins(kit, 16, 14)
    if (central) shelves(kit, 21, 4, 12)
  },
  true,
)
const washroom = station(
  'kitchen_wash_sterilize',
  (kit) => {
    sink(kit, -23, -11, 3)
    each(3, (i) => {
      const x = 5 + i * 9
      kit.box(x, 7, -13, 8.7, 14, 9, 'metal')
      kit.box(x, 7, -8.4, 7, 11, 0.4, 'display')
      each(5, (n) => {
        kit.box(x, 3 + n * 2, -8, 6, 0.23, 0.25, i === 2 ? 'lamp' : 'beaconCyan')
        kit.cyl(x, 3.6 + n * 2, -8, 1, 1, 0.8, i === 2 ? 'orange' : 'chalk')
      })
      kit.box(x, 7, -7.6, 7, 11, 0.24, 'glassRoof')
    })
    bench(kit, -8, 6, 36)
    each(24, (_, p) => kit.box(-8 + p * 36, 4.5, 6, 0.6, 0.6, 7, 'steel'))
    kit.box(-9, 11, 6, 15, 2, 9, 'metal')
    for (const s of sides) kit.box(-9, 7, 6 + s * 4, 15, 6, 0.8, 'steel')
    kit.box(-9, 9, 10.5, 10, 1, 0.2, 'beaconCyan')
    shelves(kit, 20, 3, 12)
    each(10, (i) => (kit.cyl(-24 + i * 0.52, 6, 6, 2, 2, 0.36, 'chalk').rotation.z = TAU / 4))
    occupant(kit, -21.47, 0.32, 11.17, 3.34, 4.52, 'chef', 1)
    occupant(kit, 4.23, 0.32, -2.01, 3.037, 4.1, 'chef')
    each(4, (_, p) => each(5, j => kit.cyl(5.69 + p * 8.66, 5.121 + 0.32 * j, 6.43, 1.032, 0.94, 0.331, 'ivory', 14)))
    bins(kit, 15, 15)
  },
  true,
)
const pantry = station(
  'kitchen_cold_pantry',
  (kit) => {
    for (const x of [-15, 15]) {
      kit.box(x, 8, -16, 28, 16, 6, 'ivory')
      kit.box(x, 7, -12.9, 20, 14, 0.5, 'steel')
      each(10, (_, p) => kit.box(x + p * 19, 7, -12.4, 1.8, 13, 0.5, x < 0 ? 'metal' : 'glassRoof'))
      kit.box(x + 6, 7, -12, 1, 5, 0.8, 'chalk')
      kit.box(x, 1.5, -10, 21, 3, 0.52, 'metal')
    }
    for (const z of [-3, 10]) shelves(kit, -14, z, 26)
    shelves(kit, 15, -3, 22)
    bench(kit, 15, 12)
    occupant(kit, 9, 0.32, 6.61, 0.11, 4.41, 'chef')
    occupant(kit, -10.764, 0.32, 1.779, 2.941, 4.41, 'technician', 1)
    kit.box(15, 5, 12, 9, 1, 6, 'steel')
    cabinet(kit, 24, 9, 7, 4)
  },
  true,
)
function firePoint(kit, x, z) {
  kit.box(x, 2, z, 7, 4, 5, red)
  kit.box(x, 4, z, 7.4, 0.5, 5.5, yellow)
  for (const dx of [6, 8]) {
    kit.cyl(x + dx, 2, z, 1, 1, 4, red)
    kit.box(x + dx, 4, z, 1.6, 0.55, 0.5, 'dark')
  }
}
const canopy = station('fuel_canopy_islands', (kit, { brand = red, lanes = 3 }) => {
  each(3, (i) => (kit.box(17 + 2 * i, 16, 15.15, 1.2, 1.1, 0.25, 'lamp').rotation.z = -0.32))
  for (const sign of sides) {
    kit.box(0, 17.4, sign * 14, 57, 0.3, 0.45, brand)
    kit.box(sign * 28, 17.4, 0, 0.45, 0.3, 28, brand)
  }
  kit.box(0, 0.1, 0, 60, 0.2, 40, 'yard')
  kit.box(0, 15, 0, 57, 0.9, 29, 'ivory')
  kit.box(0, 16, 0, 58, 1.6, 30, brand)
  kit.box(0, 16.6, 0, 58.1, 0.23, 30.1, 'lamp')
  kit.box(0, 17, 0, 57, 0.6, 29, 'stainless')
  for (const s of sides) {
    kit.box(s * 25.421, 17.42, 0, 3.11, 0.22, 26.33, 'metal')
    for (const z of [-10.21, 10.21]) {
      kit.box(s * 24.52, 17.84, z, 4.22, 1.07, 2.38, 'metal')
      kit.box(s * 24.52, 18.441, z, 3.61, 0.17, 1.85, 'rackGrille')
    }
  }
  each(17, (_, f) => kit.box(f * 46, 17.39, 0, 0.141, 0.177, 26.92, 'metal'))
  each(6, (_, p) => kit.box(p * 53, 14.45, 0, 0.75, 0.22, 25, 'lamp'))
  each(lanes, (i, p) => {
    const x = p * 48
    kit.box(x, 0.55, 0, 5, 0.8, 21, 'concrete')
    kit.cyl(x, 8, 0, 1, 1, 15, 'metal')
    for (const s of sides) {
      const z = s * 6
      kit.box(x, 4, z, 4, 6, 2.6, 'ivory')
      kit.box(x, 6.7, z, 4, 0.9, 3, brand)
      kit.box(x, 5, z, 3, 1.5, 2.8, 'display')
      kit.box(x, 5, z + 1.44, 2, 0.36, 0.2, 'beaconCyan')
      for (const dir of sides) {
        line(
          kit,
          'ink',
          0.17,
          [x + dir * 2, 6, z],
          [x + dir * 3, 2, z],
          [x + dir * 2, 2, z],
          [x + dir * 2, 4, z],
        )
        kit.box(x + dir * 2, 4, z, 0.44, 1, 1, dir > 0 ? teal : red)
        kit.cyl(x + dir * 1.6, 2, s * 9, 0.37, 0.37, 3, yellow)
      }
    }
    for (const s of sides) {
      kit.box(x + s * 2.53, 0.898, 0, 0.176, 0.248, 21, yellow)
      kit.box(x, 0.265, s * 11.48, 5.08, 0.104, 1.52, 'hazard')
      const px = x + 6.23
      kit.box(px, 0.25, s * 14.82, 0.343, 0.068, 3.352, 'marking')
      for (const v of sides) kit.box(px + v * 0.444, 0.256, s * 14.02, 0.339, 0.072, 1.53, 'marking').rotation.y = v * 0.718
      kit.box(px + s * 3.394, 0.243, 0, 0.165, 0.079, 26.432, 'marking')
      kit.mesh(new THREE.PlaneGeometry(12.2, 19).rotateX(-Math.PI / 2), 'streetPool', px, 0.309, s * 6)
    }
    const car = kit.part('waiting car', x + 6.182, 0.217, i % 2 ? -4 : 8.76)
    car.parent.scale.setScalar(1.94)
    car.parent.rotation.y = TAU / 4
    vehicle(car, 'cars', ['#375776', 'ivory', '#923539'][i % 3])
    occupant(kit, x + 3.18, 0.233, i % 2 ? -2 : 7.518, 1.63, 2.08, 'technician', i)
  })
  kit.box(-26, 8, 17, 7, 16, 2, brand)
  each(3, (i) => {
    kit.box(-26, 6 + i * 3, 18.1, 6, 2.4, 0.25, 'ink')
    each(4, (_, p) => kit.box(-26 + p * 5, 6 + i * 3, 18.3, 0.65, 1.25, 0.2, 'beaconGreen'))
  })
})
const unloading = station('fuel_unloading_bay', (kit) => {
  kit.box(0, 0.1, 0, 60, 0.28, 40, 'yard')
  tanker(kit, -8)
  each(4, (_, p) => {
    kit.cyl(p * 50, 0.6, 10, 5, 5, 0.8, 'steel')
    kit.cyl(p * 50, 1, 10, 4, 4, 0.55, 'dark')
    kit.ring(p * 50, 1.25, 10, 3, 3, 0.26, yellow)
    kit.box(p * 50, 1.35, 10, 4, 0.3, 0.65, 'metal')
  })
  each(4, (i) => {
    kit.cyl(-27 + i * 3, 8, -17, 0.63, 0.63, 16, 'metal')
    kit.cyl(-27 + i * 3, 16, -17, 1.2, 1.2, 2, red)
  })
  kit.box(-21, 2, 2, 5, 4, 4, blue)
  const hose = new THREE.CatmullRomCurve3(
    [
      [-19, 5, -6],
      [-24, 1, -3],
      [-26, 1, 4],
      [-21, 4, 2],
    ].map((point) => new THREE.Vector3(...point)),
  )
  kit.mesh(new THREE.TubeGeometry(hose, 20, 0.52, 8, false), 'ink')
  firePoint(kit, 20, 2)
})
const store = station(
  'cstore_station_house',
  (kit, params, open) => {
    if (open) {
      shelves(kit, -15, -10, 22)
      shelves(kit, -15, 3, 22)
      bench(kit, 11, 8, 18)
      cabinet(kit, 15, 8, 8)
      bench(kit, 9, -12, 16)
      grid(2, 3, 16, 7, (x, y) => kit.box(9 + x, 9 + y, -16, 5, 3, 0.54, 'display'))
      cabinet(kit, 24, -14, 11, 7)
      firePoint(kit, 19, 15)
    } else {
      kit.box(-7, 7, -3, 44, 14, 29, 'ivory')
      kit.box(-7, 6, 11.6, 42, 11, 0.5, '#284555')
      kit.box(-7, 0.21, 14.82, 44, 0.47, 6.67, 'granite')
      each(9, (i, p) => {
        const x = -7 + p * 44
        kit.box(x, 6, 12.01, 4.78, 10.92, 0.15, 'glassRoof')
        kit.box(x - 2.398, 6, 12, 0.31, 11, 0.5, 'metal')
        kit.box(x, 9.81, 12.13, 4.84, 0.31, 0.25, 'lamp')
        if (i === 4) {
          for (const v of sides) kit.box(x + v * 0.32, 3.1, 12.26, 0.17, 2.72, 0.18, 'steel')
        } else {
          kit.box(x, 4.29, 12.29, 4.87, 0.34, 0.26, 'ivory')
          kit.box(x, 1.01, 12.19, 4.91, 1.25, 0.31, 'steel')
        }
      })
      occupant(kit, -11.57, 0.448, 14.9, 1.82, 1.84, 'visitor', 2)
      occupant(kit, -7.21, 0.448, 15.4, -2.78, 1.83, 'technician', 3)
      kit.box(-7, 13, -1, 46, 3, 35, red)
      kit.box(-7, 14.57, -1, 44.62, 0.36, 33.58, 'yard')
      each(12, (_, f) => kit.box(-7 + 44.2 * f, 14.82, -1, 0.12, 0.29, 33.22, 'trim'))
      for (const s of sides) {
        kit.box(-7, 14.82, -1 + s * 17.1, 46, 0.72, 0.87, 'metal')
        kit.box(-7 + s * 22.53, 14.82, -1, 0.87, 0.72, 34.42, 'metal')
      }
      each(3, (i) => {
        const x = -22.3 + i * 6.85
        kit.box(x, 15.94, -8.89, 5.39, 2.41, 6.2, 'ivory')
        kit.box(x, 17.17, -8.89, 4.92, 0.32, 5.82, 'rackGrille')
        kit.cyl(x, 17.46, -8.89, 2.01, 2.01, 0.25, 'steel')
        kit.cyl(x, 17.63, -8.89, 1.74, 1.74, 0.17, 'dark')
        kit.cyl(x, 17.74, -8.89, 0.36, 0.36, 0.18, 'trim')
      })
      kit.box(-11, 15.27, -4.94, 23.3, 0.65, 1.8, 'metal')
      kit.box(0.21, 15.29, -0.69, 1.84, 0.66, 8.5, 'metal')
      kit.box(-7, 12, 16.6, 45, 0.48, 0.24, 'lamp')
      each(4, (_, p) => kit.box(-23 + p * 7.1, 13.4, 16.6, 0.83, 1.52, 0.3, 'chalk').rotation.z = -0.49)
      kit.mesh(new THREE.PlaneGeometry(50, 15).rotateX(-Math.PI / 2), 'streetPool', -7, 0.516, 15.6)
      for (const z of [-10, 6]) {
        cabinet(kit, 23, z)
        kit.box(23, 8, z, 5, 0.8, 3, teal)
        line(kit, 'dark', 0.2, [25, 6, z], [27, 2, z], [26, 1, z], [25, 3, z])
      }
    }
  },
  true,
)
export const safetyOps = {
  water_gauge_station: gauge,
  spillway_dam: dam,
  drainage_outfall: outfall,
  levee_promenade: levee,
  grit_screen_channel: station('grit_screen_channel', (kit) => channel(kit, false)),
  effluent_monitor_station: station('effluent_monitor_station', (kit) => channel(kit, true)),
  sludge_dewatering_hall: sludge,
  chemical_dosing_room: dosing,
  commercial_street_block: street,
  urban_intersection_plaza: intersection,
  roadwork_enclosure: roadwork,
  sanitation_transfer_station: station('sanitation_transfer_station', bays),
  distillation_unit: tower,
  hazmat_loading_rack: loading,
  hazmat_warehouse: station('hazmat_warehouse', (kit) => bays(kit, { blast: true })),
  commercial_kitchen_hall: kitchen,
  kitchen_wash_sterilize: washroom,
  kitchen_cold_pantry: pantry,
  fuel_canopy_islands: canopy,
  fuel_unloading_bay: unloading,
  cstore_station_house: store,
  tower_crane: crane,
  scaffold_building: scaffold,
  deep_excavation_pit: pit,
  site_gate_wash: gate,
  rebar_material_yard: yard,
}
