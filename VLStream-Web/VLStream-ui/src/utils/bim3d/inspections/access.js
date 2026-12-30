import { animate, each } from '../primitives/core.js'
import { cone, cord, disc, enamel, handTool, keys, label, louver, orange, panel, round, rubber, sides, teal, toolbox } from './tools.js'
import { person } from './people.js'
import { sedan, suitcase } from './vehicles.js'
import { pot } from './nature.js'

function gate(k, action) {
  const site = action === 'siteGate', ticket = action === 'ticket', delegate = action === 'badge'
  const airport = ticket || delegate
  const partner = airport || action === 'turnstile'
  const color = site ? '#dda142' : ticket ? '#376395' : teal
  for (const z of [0, -1.131, -2.301, -3.472]) {
    const unit = k.part('gate', 0.631, 0, z)
    round(unit, 0, 0.503, 0, 1.356, 0.986, 0.271, 0.073, 'metal')
    round(unit, 0, 0.991, 0, 1.348, 0.076, 0.279, 0.038, rubber)
    unit.box(0.033, 0.213, 0, 1.259, 0.098, 0.278, color)
    unit.box(0.044, 0.948, 0, 1.216, 0.023, 0.278, 'beaconGreen')
    round(unit, -0.511, 1.037, 0, 0.198, 0.018, 0.197, 0.008, '#486b74')
    for (const r of [0.043, 0.068]) unit.ring(-0.512, 1.049, 0, r, r, 0.003, 'beaconGreen')
    if (site) {
      disc(unit, 0, 0.699, 0.156, 0.137, 0.079, 'steel')
      for (const dx of [-0.437, 0, 0.437]) unit.rod([0, 0.704, 0.179], [dx, dx ? 0.319 : 0.704, dx ? 0.376 : 0.698], 0.031, 'metal')
    } else {
      const flap = unit.moving('wing', 0, 0.531, 0.145)
      round(flap, 0, 0, 0.215, 0.034, 0.654, 0.431, 0.014, 'guardGlass')
      flap.box(0, 0, 0.418, 0.031, 0.651, 0.018, color)
      animate(k.ctx, 'flap', (_, t) => { flap.parent.rotation.y = (1 - Math.cos(t * 1.081)) * 0.756 })
    }
    if (ticket || site) {
      disc(unit, -0.156, 1.223, 0, 0.028, 0.441, 'metal', 'y')
      panel(unit, -0.211, 1.446, 0, 0.229, 0.318).parent.rotation.y = -1.275
    }
  }
  if (site) {
    k.box(2.775, 1.208, -2.561, 2.52, 2.416, 1.82, 'corrugated')
    k.box(2.625, 1.541, -1.646, 1.758, 0.972, 0.053, '#345269')
    if (!k.ctx.onSite) k.box(0, 2.78, -1.059, 4.137, 0.161, 5.739, '#63819c')
  }
  if (partner) {
    person(k, 'visitor', { x: -0.484, z: -0.609, yaw: 1.153, hand: delegate ? [-0.018, 1.208, -0.206] : undefined })
    if (ticket) suitcase(k, -0.966, 0, -0.611, '#935e4a', true)
    if (delegate) {
      k.box(-0.014, 1.184, -0.146, 0.011, 0.147, 0.111, enamel)
      k.box(-0.022, 1.213, -0.15, 0.012, 0.041, 0.105, '#4873ad')
      const mark = k.part('pass', -0.023, 1.166, -0.141)
      mark.parent.rotation.y = -1.57
      label(mark, 0, 0, 0, 0.092, 0.051)
    }
  }
  const angle = delegate ? [-0.466, 1.112, 0.328] : ticket ? [0.29, 1.115, 1] : [-0.256, 1.056, 1]
  return { x: partner ? -0.368 : -0.442, z: 0.411, yaw: 2.366, lean: 0.293, gaze: 0.734,
    hand: delegate ? handTool(k, [-0.176, 1.132, -0.023], 'scanner', 0.029) : handTool(k, [0.028, 1.105, 0.045], 'card', 0.029),
    target: delegate ? [-0.034, 1.173, -0.137] : [0.151, 1.096, 0.023], distance: ticket || site ? 1.622 : 0.864,
    angle, view: delegate ? [1.94, 0.838, 1] : ticket ? [0.816, 0.695, 1] : partner ? [0.973, 0.396, 1] : [-0.174, 0.382, 1],
    center: [0.158, 0.993, -0.198] }
}

function terminal(k, action) {
  const garage = action === 'barrier', clinic = action === 'kiosk'
  const color = clinic ? '#579896' : garage ? orange : '#45678e'
  const unit = k.part('terminal', 0.289, 0, 0)
  unit.parent.rotation.y = -0.918
  round(unit, 0, 0.799, 0, 0.662, 1.598, 0.421, 0.083, garage ? orange : enamel)
  round(unit, 0, 0.119, 0, 0.712, 0.238, 0.472, 0.029, color)
  panel(unit, 0, 1.296, 0.224, 0.531, 0.401).parent.rotation.x = -0.058
  unit.box(0, 0.963, 0.218, 0.37, 0.065, 0.038, rubber)
  unit.box(0, 0.973, 0.238, 0.224, 0.012, 0.003, 'beaconGreen')
  if (clinic) {
    const ticket = unit.moving('paper', 0, 0.97, 0.243)
    ticket.box(0, -0.059, 0.033, 0.139, 0.136, 0.003, enamel).rotation.x = -0.418
    animate(k.ctx, 'print', (_, t) => { ticket.parent.scale.y = 0.619 + 0.378 * Math.sin(t * 1.298) })
  } else {
    unit.box(0, 0.736, 0.275, 0.283, 0.046, 0.185, 'steel')
    keys(unit, 0, 0.767, 0.265, 3, 4, 0.037)
    louver(unit, 0, 0.384, 0.209, 0.451, 0.137, 5)
    sedan(k, 0.072, -3.249)
  }
  if (garage) {
    const post = k.part('boom', 1.428, 0, -0.456)
    post.box(0, 0.541, 0, 0.278, 1.082, 0.342, '#d89c44')
    disc(post, 0, 0.973, 0.186, 0.085, 0.085, rubber)
    post.box(1.864, 0.964, 0.213, 3.931, 0.132, 0.052, enamel)
    each(8, i => post.box(i * 0.489 + 0.184, 0.964, 0.213, 0.234, 0.137, 0.058, '#ba3f32'))
  } else {
    person(k, 'visitor', { x: -0.303, z: -0.699, yaw: 0.544, lean: 0.152, phase: 1.513 })
    if (!clinic) suitcase(k, -1.451, 0, -0.479, '#68636c', true)
  }
  return { x: -0.578, point: !garage, hand: garage ? handTool(k, [-0.068, 1.066, 0.221], 'card', 0.034) :
    t => [-0.006, 1.291 + 0.048 * Math.sin(t * 2.25), 0.102], gaze: 0.296, yaw: 1.824,
    view: [garage ? -0.29 : -1.181, 0.356, 1], target: [0.105, clinic ? 1.128 : 1.017, 0.156], angle: [-0.316, 0.369, 1], distance: 1.433 }
}

function lift(k, action) {
  const retrofit = action === 'liftPanel'
  k.box(0.71, 2.821, -1.31, 2.594, 5.642, 1.811, 'guardGlass')
  const color = retrofit ? 'metal' : '#b79966'
  for (const x of [-0.529, 0.357, 1.921]) k.box(x, 2.871, -0.34, 0.109, 5.742, 0.156, color)
  if (retrofit) k.box(-4.705, 3.231, -0.572, 8.273, 6.462, 0.339, 'brick')
  for (const y of [0.039, 2.317, 2.766, 4.927]) k.box(0.701, y, -0.341, 2.473, 0.098, 0.131, color)
  for (const s of sides) {
    const door = k.moving('lift door', 1.131 + 0.351 * s, 1.182, -0.346)
    door.box(0, 0, 0, 0.703, 2.223, 0.052, 'glassRoof')
    for (const signed of sides) door.box(0.346 * signed, 0, 0, 0.033, 2.223, 0.066, 'steel')
    door.box(0, -0.161, 0, 0.699, 0.105, 0.086, color)
    animate(k.ctx, 'lift doorway', (_, t) => { door.parent.position.x = 1.131 + s * (0.357 + 0.299 * (1 - Math.cos(t * 0.798))) })
  }
  k.box(0, 1.207, -0.342, 0.263, 0.586, 0.112, 'steel')
  k.box(0, 1.352, -0.281, 0.176, 0.151, 0.018, rubber)
  for (const s of sides) {
    k.rod([s * 0.038, 1.331, -0.269], [0, 1.377, -0.269], 0.007, 'beaconGreen')
    disc(k, 0, 1.112 + s * 0.064, -0.276, 0.043, 0.042, 'metal')
    k.ring(0, 1.112 + s * 0.064, -0.251, 0.034, 0.034, 0.004, s > 0 ? 'beaconGreen' : rubber).rotation.x = Math.PI / 2
  }
  if (retrofit) toolbox(k, -1.285, 0.276)
  else {
    pot(k, -1.962, 0, -0.841, 0.673)
    person(k, 'visitor', { x: 1.44, z: 0.357, yaw: -1.857, phase: 2.07 })
  }
  return { x: -0.437, z: 0.161, yaw: 2.284, point: retrofit, hand: retrofit ? [0, 1.157, -0.244] : [0.031, 1.141, 0.191],
    target: retrofit ? [0, 1.217, -0.281] : [0.901, 1.329, -0.3], angle: [0.657, 0.244, 1],
    distance: retrofit ? 0.96 : 3.227, center: [0.326, 1.031, 0], range: 4.546, view: [0.363, 0.203, 1] }
}

function escalator(k) {
  for (const z of [-0.341, -2.769]) {
    k.box(0.759, 0.041, z, 2.657, 0.081, 1.186, 'metal')
    each(33, (_, f) => k.box(-0.052, 0.105, z + f * 1.031, 0.164, 0.014, 0.015, '#ddae43'))
    each(21, i => {
      const x = 0.162 + i * 0.342, h = 0.094 + Math.max(0, i - 3) * 0.181
      k.box(x, h - 0.105, z, 0.345, 0.209, 1.056, rubber)
      k.box(x - 0.155, h + 0.002, z, 0.031, 0.015, 1.048, '#d5a52f')
      each(25, (_, v) => k.box(x + 0.019, h + 0.005, z + v * 1.05, 0.304, 0.011, 0.017, '#536271'))
    })
    for (const s of sides) {
      const front = z + s * 0.604
      round(k, 0.83, 0.521, front, 1.879, 0.972, 0.056, 0.028, 'guardGlass')
      k.box(3.819, 2.034, front, 5.594, 0.942, 0.058, 'guardGlass').rotation.z = 0.496
      k.rod([0.24, 1.054, front], [1.414, 1.054, front], 0.046, rubber)
      k.rod([1.414, 1.054, front], [6.423, 3.728, front], 0.046, rubber)
      cord(k, [[0.241, 1.054, front], [-0.023, 0.935, front], [-0.089, 0.67, front],
        [0.013, 0.376, front], [0.224, 0.266, front], [1.399, 0.266, front], [6.415, 2.94, front]], 0.041, rubber)
      k.rod([0.134, 0.174, front], [1.421, 0.174, front], 0.123, 'metal', true)
      k.rod([1.421, 0.174, front], [6.438, 2.85, front], 0.123, 'metal', true)
    }
  }
  toolbox(k, -1.378, -0.396)
  cone(k, -1.754, 0.239)
  return { x: -0.738, pose: 'kneel', lean: 0.812, yaw: 1.985, gaze: 0.956, hand: handTool(k, [-0.228, 0.243, 0.157], 'torch'),
    target: [-0.023, 0.119, -0.126], angle: [-0.173, 1.775, 0.31], distance: 1.173, center: [0.239, 0.632, 0],
    view: [-0.393, 0.689, 1], range: 4.384 }
}

export const accessActivities = {
  turnstile: gate, gate, siteGate: gate, badge: gate, ticket: gate, parking: terminal, barrier: terminal,
  liftPanel: lift, elevator: lift, escalator, kiosk: terminal,
}
