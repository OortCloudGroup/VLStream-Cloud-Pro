import * as THREE from 'three'
import { animate, each } from '../primitives/core.js'
import { bench, circle, cord, disc, enamel, flange, handTool, louver, panel, rail, round, rubber, sides, steel, teal, toolbox } from './tools.js'
import { particles } from './nature.js'
import { person } from './people.js'

function cell(k, action) {
  const teaching = action === 'robot', welding = action === 'welding'
  const safety = welding ? '#d89c2a' : '#deb039'
  const color = welding ? '#edb83d' : teaching ? enamel : '#d86422'
  const arm = k.part('articulated arm', teaching ? 0.106 : 0.45, teaching ? 0.805 : 0.107, teaching ? 0 : -0.446)
  const size = teaching ? 0.553 : 1
  arm.parent.scale.setScalar(size)
  disc(arm, 1.381, 0.108, 0, 0.329, 0.214, 'steel', 'y')
  flange(arm, 1.381, 0.219, 0, 0.285, 'y')
  const pivot = arm.moving('azimuth', 1.381, 0.233, 0)
  round(pivot, 0, 0.133, 0, 0.407, 0.363, 0.412, 0.072, color)
  function joint(a, x, y, r) {
    disc(a, x, y, 0, r, r * 2.374, color)
    disc(a, x, y, r * 1.187, r * 0.818, r * 0.187, rubber)
    flange(a, x, y, r * 1.273, r * 0.644)
  }
  joint(pivot, 0, 0.291, 0.216)
  pivot.rod([0, 0.294, 0], [0.084, 1.236, 0], 0.128, color, true)
  pivot.rod([0.145, 0.302, 0], [0.216, 1.214, 0], 0.066, 'metal')
  joint(pivot, 0.084, 1.236, 0.189)
  const reach = pivot.moving('elbow', 0.084, 1.236, 0)
  reach.rod([0, 0, 0], [-1.464, -0.313, 0], 0.104, color, true)
  cord(reach, [[0, -0.19, -0.13], [-0.121, 0.164, -0.122], [-0.306, 0.117, -0.11],
    [-1.204, -0.061, -0.043], [-1.477, -0.208, -0.021]], 0.044)
  joint(reach, -1.464, -0.313, 0.142)
  disc(reach, -1.464, -0.476, 0, 0.091, 0.226, 'metal', 'y')
  flange(reach, -1.464, -0.556, 0, 0.116, 'y')
  round(reach, -1.464, -0.634, 0, 0.294, 0.104, 0.142, 0.019, '#455460')
  const jaws = sides.map(s => {
    const jaw = reach.moving('finger', -1.464 + s * 0.12, -0.68, 0)
    jaw.box(0, -0.068, 0, 0.051, 0.171, 0.082, welding ? '#b66b42' : 'metal')
    jaw.box(-s * 0.018, -0.129, 0, 0.057, 0.049, 0.079, rubber)
    return jaw.parent
  })
  const surface = teaching ? 0.805 : 0.107
  const y = surface + 0.51 * size, z = arm.parent.position.z, x = arm.parent.position.x
  if (teaching) {
    bench(k, 0.772, 0, 1.877, 0.842, surface, 'timber')
    person(k, 'visitor', { x: 1.182, z: -1.201, yaw: -0.682, gaze: 0.417, phase: 2.19 })
    toolbox(k, 1.381, 0.031, '#a74133', surface)
  } else {
    k.box(1.168, surface / 2, z, 3.022, surface, 1.02, 'steel')
    for (const x of [-0.263, 2.624]) k.box(x, 1.042, 0.174, 0.069, 2.084, 0.069, safety)
    for (const y of [0.23, 2.048]) k.box(1.173, y, 0.174, 2.863, 0.063, 0.069, safety)
    if (welding) k.box(1.178, 1.149, 0.17, 2.82, 1.83, 0.014, 'shieldGlass')
    else {
      each(32, (_, f) => k.box(1.18 + f * 2.841, 1.136, 0.171, 0.005, 1.808, 0.006, '#535963'))
      each(15, (_, f) => k.box(1.18, 1.136 + f * 1.79, 0.174, 2.864, 0.005, 0.005, '#535963'))
    }
  }
  k.box(x, (surface + y) / 2, z, 0.563 * size, y - surface, 0.55 * size, '#557086')
  k.box(x, y - 0.016, z, 0.617 * size, 0.032, 0.588 * size, rubber)
  flange(k, x, y + 0.013, z, 0.131 * size, 'y')
  disc(k, x, y + 0.062 * size, z, 0.077 * size, 0.13 * size, 'metal', 'y')
  if (welding) {
    for (const zz of [z, z - 1.48]) {
      k.box(0.568, 0.42, zz, 3.141, 0.273, 0.059, 'metal')
      cord(k, [[-0.794, 0.526, zz], [-0.207, 0.691, zz], [0.514, 0.664, zz], [1.71, 0.428, zz]], 0.057, steel)
    }
    particles(k, 'weld sparks', 63, 0.008, 'beaconAmber', (p, t, a, b) => {
      p.set(x + (a - 0.5) * t, y + 0.14 + t * b * 0.536 - t * t * 0.991, z + (b - 0.5) * t * 0.717)
      return (1 - t) * (0.563 + a)
    }, 1.912)
  }
  animate(k.ctx, 'pick and place', (_, t) => {
    const p = 0.5 - Math.cos(t * 1.311) * 0.5
    if (!teaching && !welding) {
      reach.parent.rotation.z = -p * 0.129
      pivot.parent.rotation.y = -p * p * 0.156
    }
    jaws.forEach((jaw, i) => { jaw.position.x = -1.464 + sides[i] * (0.119 + (1 - p) * 0.038) })
  })
  return { x: teaching ? -0.553 : -0.759, z: teaching ? 0.181 : 0.433, yaw: 1.933, gaze: 0.509,
    hand: teaching ? [-0.039, 1.212, 0.061] : handTool(k, [-0.362, 1.09, 0.513], 'tablet'),
    target: [x, y + 0.244 * size, z - (teaching || welding ? 0 : 0.085)],
    distance: teaching ? 0.973 : 1.341, angle: teaching ? [0.345, 0.388, 1] : [-1.09, 0.778, 0.55],
    center: [0.324, 1.054, 0], view: [-0.242, 0.238, 1], range: teaching ? 3.882 : 4.438 }
}

function casting(k) {
  rail(k, 0, -0.314, 12.1, '#dc993f', 1.193)
  k.box(0, 0.362, -0.291, 11.88, 0.691, 0.056, '#583e33')
  k.box(0, 0.829, -0.297, 11.91, 0.232, 0.056, 'hazard')
  k.cyl(1.083, 3.138, -2.773, 1.417, 0.861, 2.916, 'steel', 36)
  for (const h of [1.759, 2.56, 3.853]) disc(k, 1.083, h, -2.773, 0.619 + h * 0.185, 0.107, '#68453a', 'y')
  disc(k, 1.083, 1.639, -2.773, 0.291, 0.405, '#915638', 'y')
  disc(k, 1.083, 1.047, -2.773, 0.088, 0.833, 'beaconAmber', 'y')
  const trough = k.part('refractory channel', 0, 0.603, -2.773)
  trough.parent.rotation.z = 0.075
  for (const s of sides) trough.box(0, 0, s * 0.411, 7.246, 0.184, 0.193, '#805d48')
  trough.box(0, -0.058, 0, 7.242, 0.163, 0.727, '#e87015')
  particles(trough, 'molten flow', 367, 0.034, 'beaconAmber', (p, t, a, b) => {
    p.set(1.148 - t * 4.751, 0.021 + b * 0.019, (a - 0.5) * 0.612)
    return 0.642 + a * 0.527
  }, 0.324)
  const glow = new THREE.PointLight('#ff711d', 8, 6)
  glow.position.set(1.051, 1.209, -2.548)
  k.parent.add(glow)
  animate(k.ctx, 'cast light', (_, t) => { glow.intensity = 10 + Math.sin(t * 8.314) * 1.817 })
  return { yaw: 2.457, hand: [-0.217, 1.211, -0.301], support: [-0.708, 1.211, -0.3],
    target: [1.057, 1.033, -2.804], angle: [-0.151, 0.339, 1], distance: 1.847, view: [0.196, 0.364, 1],
    center: [0, 1.035, -0.853], range: 5.061 }
}

function feed(k, action) {
  const textile = action === 'yarn'
  round(k, 1.923, 0.428, -0.293, 4.199, 0.831, 1.344, 0.042, textile ? '#779897' : enamel)
  louver(k, 0.558, 0.499, 0.384, 0.971, 0.322)
  round(k, 1.923, 1.431, -0.685, 4.191, 1.237, 0.542, 0.059, textile ? '#a5bfbe' : enamel)
  panel(k, 0.038, 1.718, -0.393, 0.362, 0.307)
  if (textile) {
    each(15, i => {
      const x = i * 0.261
      disc(k, x, 0.867, 0.069, 0.109, 0.042, 'metal', 'y')
      disc(k, x, 1.023, 0.069, 0.028, 0.319, '#967645', 'y')
      k.cyl(x, 1.004, 0.069, 0.068, 0.097, 0.232, '#f0e6cf', 28)
      const turns = k.ctx.onSite ? 5 : 23
      each(turns, i => {
        const j = i * 22 / (turns - 1)
        k.ring(x, 0.896 + j * 0.0097, 0.069, 0.095 - j * 0.0012, 0.095 - j * 0.0012, 0.0024, '#e0d3b6')
      })
      disc(k, x, 1.539, -0.222, 0.013, 0.403, 'metal')
      k.ring(x, 1.546, 0, 0.031, 0.031, 0.008, 'metal')
      cord(k, [[x - 0.065, 1.096, 0.068], [x, 1.536, 0.009], [x, 1.788, -0.422]], 0.0025, '#f4e5c6')
    })
  } else {
    k.box(2.112, 1.668, -0.409, 3.782, 0.475, 0.051, '#3c646b')
    each(25, i => {
      const x = 0.051 + i * 0.146
      const reel = k.part('component reel', x, 1.081, 0.013)
      reel.parent.rotation.y = -0.28
      disc(reel, 0, 0, 0, 0.164, 0.062, '#49565a', 'x')
      for (const s of sides) {
        disc(reel, s * 0.033, 0, 0, 0.202, 0.011, i % 3 ? '#dfebee' : '#8494a2', 'x')
        circle(6, (a, b) => disc(reel, s * 0.041, 0.114 * a, 0.114 * b, 0.044, 0.01, '#404e58', 'x', 16))
      }
      disc(reel, 0, 0, 0, 0.043, 0.105, 'metal', 'x')
      k.rod([x, 1.219, 0.036], [x, 1.38, -0.423], 0.014, rubber, true)
      k.box(x, 1.238, 0.257, 0.057, 0.173, 0.051, 'steel')
      k.box(x, 1.327, 0.256, 0.027, 0.007, 0.021, 'beaconGreen')
    })
  }
  return { x: -0.606, hand: textile ? [-0.067, 1.067, 0.097] : handTool(k, [-0.143, 1.031, 0.292], 'scanner', 0.032),
    lean: 0.266, gaze: 0.569, target: [0.147, 1.112, 0.054], distance: textile ? 0.961 : 1.263,
    angle: [-0.771, 0.501, 1], center: [0.231, 0.956, 0], view: [-0.806, 0.195, 1] }
}

function caliper(k) {
  bench(k, 0.739, 0, 1.981, 0.877, 0.955)
  k.box(0.331, 0.961, 0, 1.102, 0.012, 0.709, '#365655')
  const gauge = k.part('caliper', 0.128, 1.043, 0.076)
  flange(k, 0.128, 0.998, 0.076, 0.119, 'y')
  disc(k, 0.128, 1.032, 0.076, 0.066, 0.032, 'metal', 'y')
  disc(k, 0.128, 1.049, 0.076, 0.047, 0.003, '#314045', 'y')
  for (const s of sides) k.ring(0.128, 1.051, 0.076, 0.055 + s * 0.004, 0.055 + s * 0.004, 0.0015, 'steel')
  gauge.box(-0.086, 0.028, 0.102, 0.483, 0.013, 0.031, 'metal')
  for (const s of sides) {
    gauge.box(s * 0.127, 0.022, 0.066, 0.016, 0.016, 0.167, 'metal')
    gauge.box(s * 0.127, 0, 0, 0.015, 0.076, 0.033, 'steel')
  }
  each(45, (i, f) => gauge.box(f * 0.417 - 0.092, 0.034, 0.112, 0.0014, 0.002, i % 5 ? 0.009 : 0.016, rubber))
  round(gauge, -0.127, 0.038, 0.111, 0.103, 0.026, 0.062, 0.01, rubber)
  gauge.box(-0.126, 0.052, 0.104, 0.081, 0.003, 0.03, '#90b2a8')
  toolbox(k, 1.061, -0.113, teal, 0.959)
  round(k, 1.397, 1.166, -2.798, 3.77, 2.326, 1.883, 0.056, enamel)
  k.box(0.979, 1.432, -1.847, 2.183, 1.056, 0.04, '#2c4657')
  panel(k, 2.541, 1.41, -1.822, 0.569, 0.417)
  return { x: -0.533, lean: 0.314, gaze: 0.823, hand: [-0.146, 1.077, 0.178], support: [-0.003, 1.034, -0.013],
    target: [0.084, 1.025, 0.113], distance: 0.649, angle: [0.36, 1.261, 1], range: 3.48, view: [0.488, 0.537, 1] }
}

function drone(k) {
  disc(k, 0.4, 0.008, 0, 1.603, 0.016, '#485c65', 'y', 64)
  k.ring(0.4, 0.015, 0, 1.244, 1.244, 0.037, 'marking')
  for (const x of [0.129, 0.671]) k.box(x, 0.021, 0, 0.095, 0.009, 0.918, 'marking')
  k.box(0.4, 0.021, 0, 0.488, 0.009, 0.104, 'marking')
  const uav = k.part('quadcopter', 0.153, 0.224, 0.169)
  round(uav, 0, 0, 0, 0.211, 0.106, 0.309, 0.042, '#404a53')
  round(uav, 0, 0.045, 0, 0.19, 0.046, 0.269, 0.019, '#9ea7a8')
  for (const s of sides) {
    uav.box(s * 0.113, -0.183, 0, 0.018, 0.023, 0.33, rubber)
    for (const t of sides) {
      uav.rod([s * 0.061, 0, t * 0.082], [s * 0.248, 0, t * 0.231], 0.026, rubber)
      uav.rod([s * 0.049, -0.043, t * 0.049], [s * 0.113, -0.182, t * 0.124], 0.01, rubber)
      const rotor = uav.part('stationary rotor', s * 0.248, 0, t * 0.231)
      disc(rotor, 0, 0, 0, 0.035, 0.103, 'steel', 'y')
      disc(rotor, 0, 0.058, 0, 0.013, 0.031, rubber, 'y')
      for (const sign of sides) rotor.oval(0.087 * sign, 0.057, 0, 0.091, 0.005, 0.019, rubber).rotation.x = 0.177 * sign
      rotor.parent.rotation.y = s * 0.379 + t * 1.144
    }
  }
  round(uav, 0, -0.087, 0.143, 0.116, 0.084, 0.099, 0.022, rubber)
  disc(uav, 0, -0.089, 0.204, 0.041, 0.037, 'metal')
  disc(uav, 0, -0.089, 0.224, 0.031, 0.008, '#1b3347')
  round(k, -0.452, 0.074, 0.744, 0.292, 0.069, 0.186, 0.018, '#374145')
  for (const s of sides) disc(k, -0.452 + s * 0.084, 0.119, 0.721, 0.018, 0.046, rubber, 'y')
  toolbox(k, -0.875, -0.527)
  return { x: -0.526, z: 0.166, hand: [-0.079, 0.291, 0.389], support: [-0.105, 0.263, -0.058],
    gaze: 0.986, pose: 'kneel', lean: 0.706, target: [0.121, 0.185, 0.19], angle: [0.466, 0.612, 1],
    distance: 0.992, center: [0.056, 0.496, 0.096], range: 2.954, view: [0.811, 0.641, 1] }
}

function press(k) {
  k.box(0.839, 0.281, -0.644, 2.31, 0.548, 1.411, '#426779')
  k.box(0.837, 1.677, -0.648, 2.339, 0.154, 1.415, '#537787')
  k.box(0.834, 1.089, -0.057, 2.312, 1.046, 0.031, 'guardGlass')
  for (const x of [-0.279, 1.936]) k.box(x, 1.086, -0.052, 0.074, 1.046, 0.065, 'steel')
  each(6, i => {
    const x = -0.059 + i * 0.349, y = i % 2 ? 1.368 : 0.816
    const rotor = k.moving('filter press roller', x, y, -0.885)
    disc(rotor, 0, 0, 0, 0.19, 1.312, rubber)
    disc(rotor, 0, 0, 0.657, 0.166, 0.041, 'metal')
    flange(rotor, 0, 0, 0.681, 0.083)
    animate(k.ctx, 'roll', (_, t) => { rotor.parent.rotation.z = (i % 2 ? 1 : -1) * t * 0.341 })
    if (i < 5) k.rod([x + 0.156, y, -0.854], [x + 0.188, 2.184 - y, -0.854], 0.021, rubber, true).scale.z = 27
  })
  return { yaw: 2, hand: handTool(k, [-0.281, 1.014, 0.26], 'tablet'), target: [0.485, 1.053, -0.21],
    distance: 1.714, angle: [0.466, 0.233, 1], view: [-0.577, 0.176, 1] }
}

function instruments(k, action) {
  const detector = action === 'detector'
  if (detector) {
    disc(k, 0.192, 0.68, -0.172, 0.041, 1.36, 'metal', 'y')
    flange(k, 0.192, 0.047, -0.172, 0.143, 'y')
    const head = k.part('gas detector', 0.187, 1.258, 0)
    disc(head, 0, 0, 0, 0.164, 0.235, '#dfaa34', 'z', 48)
    disc(head, 0, 0, 0.114, 0.169, 0.031, '#efb842', 'z', 48)
    disc(head, 0, 0, 0.132, 0.137, 0.031, 'stainless', 'z', 48)
    disc(head, 0, 0, 0.149, 0.124, 0.009, rubber, 'z', 48)
    // The same unnumbered waveform as the handheld, never a live gas reading.
    panel(head, 0, 0.017, 0.148, 0.173, 0.098, '#45515b', 'signal')
    circle(8, (x, y) => {
      disc(head, x * 0.152, y * 0.152, 0.131, 0.009, 0.005, rubber)
      disc(head, x * 0.152, y * 0.152, 0.136, 0.007, 0.009, 'metal', 'z', 6)
    }, Math.PI / 8)
    for (const s of sides) {
      disc(head, s * 0.04, -0.063, 0.156, 0.018, 0.009, 'stainless')
      disc(head, s * 0.04, -0.063, 0.162, 0.013, 0.006, '#536273')
      head.box(s * 0.04, -0.063, 0.166, 0.013, 0.002, 0.001, 'ivory')
      if (s > 0) head.box(s * 0.04, -0.063, 0.166, 0.002, 0.013, 0.001, 'ivory')
    }
    disc(head, 0, -0.063, 0.156, 0.006, 0.01, 'beaconGreen')
    disc(head, 0.174, 0.014, 0, 0.038, 0.039, 'stainless', 'x', 6)
    disc(head, 0.201, 0.014, 0, 0.031, 0.028, 'metal', 'x')
    disc(k, 0.187, 1.047, 0.049, 0.056, 0.156, 'metal', 'y')
    each(5, i => disc(k, 0.187, 1.021 + i * 0.019, 0.049, 0.057, 0.009, rubber, 'y'))
    cord(k, [[0.327, 1.277, 0], [0.468, 1.24, -0.061], [0.362, 0.12, -0.214], [0.376, 0.039, -1.686]], 0.021)
    k.box(0.376, 0.079, -1.791, 0.255, 0.158, 0.237, 'steel')
    k.box(0.376, 0.161, -1.791, 0.264, 0.017, 0.246, 'metal')
  } else {
    k.box(0.622, 0.928, -0.179, 1.578, 1.856, 0.143, enamel)
    panel(k, 0.167, 1.556, -0.084, 0.518, 0.334)
    for (const x of [0.092, 0.446, 0.8, 1.154]) {
      disc(k, x, 1.08, -0.014, 0.048, 0.478, 'guardGlass', 'y')
      disc(k, x, 0.976, -0.014, 0.031, 0.271, '#79b4ba', 'y')
      for (const h of [0.843, 1.303]) disc(k, x, h, -0.014, 0.066, 0.057, rubber, 'y')
      each(15, i => k.box(x + 0.049, 0.894 + i * 0.026, 0.039, i % 3 ? 0.028 : 0.049, 0.004, 0.006, 'steel'))
      cord(k, [[x, 0.815, -0.014], [x, 0.764, 0.136], [x, 0.613, 0.229]], 0.012, '#30789e')
      round(k, x, 0.495, 0.062, 0.277, 0.249, 0.341, 0.031, teal)
      flange(k, x, 0.495, 0.238, 0.091)
    }
  }
  return { x: -0.678, hand: handTool(k, [-0.193, 1.026, 0.259], detector ? 'meter' : 'tablet', 0.026),
    target: detector ? [0.17, 1.18, 0] : [0.338, 1.079, 0], distance: detector ? 1.045 : 1.443, view: [-0.417, 0.149, 1] }
}

export const factoryActivities = {
  assembly: cell, robot: cell, welding: cell, casting, reels: feed, yarn: feed, caliper, drone, press,
  analyzer: instruments, detector: instruments,
}
