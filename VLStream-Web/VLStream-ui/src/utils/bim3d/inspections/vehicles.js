import { animate, each } from '../primitives/core.js'
import { circle, cone, contact, cord, disc, enamel, flange, handTool, label, louver, orange, panel, rail, round, rubber, sides, teal, toolbox, wheel } from './tools.js'
import { particles } from './nature.js'

const glass = 'windscreen', lacquer = 'autoPearl'

function alloyWheel(car, x, side) {
  const k = car.part('tyre and split spokes', x, 0.34, side * 0.814)
  if (side < 0) k.parent.rotation.y = Math.PI
  // Curved sidewalls and grooves in the tread. The disc, brake caliper and
  // spokes sit at different depths, including on the opposite side of the car.
  disc(k, 0, 0, 0.02, 0.337, 0.144, 'sidewall', 'z', 48)
  k.ring(0, 0, 0.055, 0.284, 0.284, 0.056, 'sidewall').rotation.x = Math.PI / 2
  for (const d of [-0.022, 0.015, 0.052])
    k.ring(0, 0, d, 0.338, 0.338, 0.003, rubber).rotation.x = Math.PI / 2
  k.ring(0, 0, 0.111, 0.289, 0.289, 0.003, '#313438').rotation.x = Math.PI / 2
  disc(k, 0, 0, 0.094, 0.232, 0.01, rubber, 'z', 44)
  disc(k, 0, 0, 0.1, 0.184, 0.008, '#67717a', 'z', 40)
  round(k, 0.134, 0.021, 0.111, 0.054, 0.143, 0.029, 0.012, '#963824')
  k.ring(0, 0, 0.119, 0.226, 0.226, 0.012, 'rim').rotation.x = Math.PI / 2
  circle(5, (c, s, i, a) => {
    for (const offset of [-0.124, 0.124]) {
      const spoke = k.part('spoke', c * 0.124, s * 0.124, 0.132)
      spoke.parent.rotation.z = a + offset * 2.26
      spoke.box(0, 0, 0, 0.196, 0.025, 0.02, 'rim')
    }
    disc(k, c * 0.044, s * 0.044, 0.157, 0.0085, 0.016, rubber, 'z', 6)
  })
  disc(k, 0, 0, 0.141, 0.066, 0.027, 'rim', 'z', 32)
  disc(k, 0, 0, 0.158, 0.03, 0.009, rubber)
  k.ring(0, 0, 0.161, 0.022, 0.022, 0.002, 'rim').rotation.x = Math.PI / 2
  contact(k, 0, 0, 0.88, 0.63, -0.332)
}

export function sedan(k, x, z, body = lacquer) {
  const bodywork = k.part('sedan', x, 0, z)
  contact(bodywork, 0, 0, 6.25, 2.99)
  contact(bodywork, 0, 0, 4.94, 2.32, 0.011)
  round(bodywork, 0, 0.55, 0, 4.42, 0.61, 1.766, 0.23, body)
  round(bodywork, -0.024, 0.763, 0, 4.213, 0.403, 1.778, 0.154, body)
  round(bodywork, 0, 0.239, 0, 4.222, 0.122, 1.709, 0.058, 'sidewall')
  // A continuous roof crown joins the raked rear screen and windscreen.
  const roofLine = (u, v) => {
    const a = u * 2 - 1
    return [-1.055 + v * 1.721, 1.424 + 0.085 * (1 - a * a) + 0.072 * v * (1 - v), a * 0.692]
  }
  bodywork.surface(16, 6, roofLine, body)
  for (const s of sides) {
    const q = s * 0.819
    const frame = (u, v) => {
      const rear = -1.848 + 0.793 * v, front = 1.367 - 0.701 * v
      return [rear + (front - rear) * u, 0.922 + v * 0.502 + 0.071 * u * (1 - u) * v,
        s * (0.819 - v * 0.127 + 0.052 * v * (1 - v))]
    }
    bodywork.surface(16, 5, frame, glass)
    // Keep the pillars on the curved glass. A straight strut across the rear
    // quarter window leaves a visible wedge and can cut into the door frame.
    const trim = (u, v, inset = 0.01) => {
      const [x, y, z] = frame(u, v)
      return [x, y, z + s * inset]
    }
    const at = (x, v) => (x + 1.848 - 0.793 * v) / (3.215 - 1.494 * v)
    for (const edge of [0, 1]) {
      bodywork.surface(5, 12, (u, v) => trim(
        edge ? 1 - (1 - u) * (0.028 + 0.022 * v) : u * (0.118 - 0.076 * v + 0.044 * v ** 6), v
      ), body)
      cord(bodywork, [0, 0.4, 0.75, 1].map(v => trim(edge, v, 0)), 0.032, body)
    }
    for (const [x0, x1, width] of [[-1.093, -0.833, 0.049], [-0.131, -0.161, 0.126]]) {
      const post = (u, v) => at(x0 + (x1 - x0) * v + width * (u - 0.5), v)
      bodywork.surface(2, 10, (u, v) => trim(post(u, v), v), '#121a22')
      cord(bodywork, [0, 0.4, 0.75, 1].map(v => trim(post(1, v), v, 0.012)), 0.0053, '#657481')
    }
    cord(bodywork, [0, 0.25, 0.5, 0.75, 1].map(u => trim(u, 1)), 0.022, body)
    cord(bodywork, [0, 0.25, 0.5, 0.75, 1].map(u => trim(u, 0.965)), 0.009, 'rim')
    bodywork.rod(frame(0, 0), frame(1, 0), 0.018, 'rim')
    for (const xt of [-1.382, 1.357]) {
      const arch = (u, v) => {
        const a = (u - 0.5) * 3.49
        return [xt + Math.sin(a) * (0.35 + 0.046 * v), 0.34 + Math.cos(a) * (0.35 + 0.046 * v),
          s * (0.898 + 0.006 * Math.sin(v * Math.PI) - 0.021 * v * v)]
      }
      disc(bodywork, xt, 0.34, s * 0.882, 0.35, 0.012, 'sidewall', 'z', 52)
      bodywork.surface(40, 4, arch, body)
      alloyWheel(bodywork, xt, s)
    }
    bodywork.box(0, 0.281, s * 0.858, 1.967, 0.082, 0.052, 'sidewall')
    bodywork.box(0, 0.328, s * 0.869, 1.981, 0.017, 0.034, 'rim')
    for (const xx of [-0.92, 0.033]) {
      round(bodywork, xx, 0.796, s * 0.886, 0.207, 0.051, 0.018, 0.012, '#526273')
      round(bodywork, xx, 0.801, s * 0.896, 0.192, 0.034, 0.014, 0.007, 'rim')
    }
    for (const xx of [-1.093, -0.131, 1.01])
      cord(bodywork, [[xx, 0.928, q], [xx, 0.876, s * 0.876], [xx, 0.803, s * 0.89],
        [xx * 0.963, 0.629, s * 0.89], [xx * 0.91, 0.414, s * 0.885],
        [xx * 0.89, 0.316, s * 0.869]], 0.004, '#566168', 16)
    bodywork.rod([0.814, 0.978, q], [0.79, 1.03, 1.172 * q], 0.031, rubber)
    round(bodywork, 0.813, 1.056, q * 1.193, 0.16, 0.12, 0.182, 0.04, body)
    round(bodywork, s * 2.154, 0.707, 0, 0.132, 0.109, 1.539, 0.036, s > 0 ? rubber : '#892620')
    round(bodywork, s * 2.192, 0.726, 0, 0.074, 0.023, 1.586, 0.011, s > 0 ? 'lamp' : 'beaconRed')
    round(bodywork, -1.983, 0.733, s * 0.784, 0.332, 0.103, 0.183, 0.043, '#9f3028')
    for (const y of [0.725, 0.758]) bodywork.box(-1.981, y, s * 0.88, 0.247, 0.009, 0.008, 'beaconRed')
    bodywork.box(s * 2.201, 0.489, 0, 0.022, 0.122, 0.412, '#458d81')
    bodywork.surface(16, 7, (u, v) => {
      const [x, y, z] = roofLine(u, s > 0 ? 1 : 0)
      const base = s > 0 ? 1.367 : -1.848
      return [base + (x - base) * v + s * 0.097 * v * (1 - v), 0.922 + (y - 0.922) * v,
        z * (1 + (1 - v) * 0.1835)]
    }, glass)
  }
}

function bus(k, city) {
  const body = city ? teal : enamel
  round(k, 0, 1.828, -1.626, 11.785, 3.097, 2.43, 0.171, body)
  round(k, 0, 2.416, -1.673, 11.888, 1.524, 2.617, 0.137, glass)
  round(k, 0, 3.259, -1.611, 11.74, 0.252, 2.476, 0.102, enamel)
  each(10, (_, u) => {
    k.box(u * 11.634, 2.376, -0.359, 0.066, 1.484, 0.027, rubber)
    k.box(u * 11.634, 1.76, -0.347, 1.147, 0.064, 0.021, city ? enamel : teal)
    k.box(u * 11.5, 0.808, -0.402, 0.014, 1.06, 0.012, rubber)
  })
  for (const xx of [-3.65, 3.4]) wheel(k, xx, 0.503, -0.468, 0.503)
  louver(k, -2.014, 0.956, -0.395, 1.57, 0.704)
}

function stowedHandle(post, x, ev, color) {
  const gun = post.part(ev ? 'charging connector' : 'fuel nozzle', x, 0.943, 0.269)
  disc(gun, 0, 0, 0.041, ev ? 0.043 : 0.021, 0.091, 'stainless')
  for (const z of [0.026, 0.056, 0.067]) disc(gun, 0, 0, z, ev ? 0.047 : 0.027, 0.007, rubber)
  round(gun, 0, 0, 0.109, 0.105, 0.111, 0.136, 0.036, color)
  round(gun, 0, 0.058, 0.11, 0.052, 0.012, 0.068, 0.006, rubber)
  for (const s of sides) {
    disc(gun, s * 0.053, -0.009, 0.119, 0.016, 0.007, 'rim', 'x')
    disc(gun, s * 0.057, -0.009, 0.119, 0.007, 0.004, 'steel', 'x', 6)
  }
  // The finger guard and cast lever sit in front of an open grip.
  const grip = gun.part('handle', 0, -0.115, 0.178)
  grip.parent.rotation.x = -0.262
  round(grip, 0, 0, 0, 0.057, 0.2, 0.059, 0.024, ev ? color : rubber)
  each(5, i => grip.box(0, 0.029 - i * 0.017, 0.029, 0.035, 0.005, 0.004, ev ? '#4399a4' : '#3c4449'))
  if (!ev) {
    cord(gun, [[0, -0.019, 0.082], [0, -0.122, 0.065], [0, -0.204, 0.108], [0, -0.206, 0.205]], 0.011, '#35414e')
    cord(gun, [[0, -0.039, 0.097], [0, -0.079, 0.101], [0, -0.154, 0.134]], 0.009, 'stainless')
    disc(gun, 0, -0.208, 0.195, 0.037, 0.031, color, 'y')
  }
  disc(gun, 0, -0.237, 0.203, 0.029, 0.043, 'rim', 'y', 8)
  each(4, i => disc(gun, 0, -0.262 - i * 0.01, 0.203, 0.028, 0.012, i % 2 ? 'steel' : rubber, 'y'))
}

function pump(k, x, z, ev, truck = false, active = false) {
  const post = k.part('dispenser', x, 0, z)
  contact(post, 0, 0, 2.23, 1.6)
  round(post, 0, 0.068, 0, 1.42, 0.126, 0.969, 0.034, 'plinth')
  post.box(0, 0.142, 0, 0.932, 0.05, 0.522, 'sidewall')
  round(post, 0, 0.94, 0, 0.86, 1.674, 0.436, 0.068, enamel)
  round(post, 0, 1.398, 0.224, 0.727, 0.595, 0.045, 0.022, rubber)
  if (ev) {
    // Connector pictogram and charge indicator, deliberately no simulated numbers.
    post.box(0, 1.456, 0.249, 0.554, 0.324, 0.014, 'display')
    disc(post, -0.133, 1.461, 0.265, 0.115, 0.009, '#2d4654', 'z', 38)
    each(28, i => {
      const a = (i / 28) * Math.PI * 2
      post.box(-0.133 + Math.sin(a) * 0.097, 1.461 + Math.cos(a) * 0.097, 0.272,
        0.012, 0.023, 0.007, i < 19 ? '#56bda1' : '#7791a0').rotation.z = -a
    })
    post.box(-0.133, 1.46, 0.271, 0.063, 0.038, 0.009, 'trim')
    post.box(-0.133, 1.46, 0.276, 0.054, 0.028, 0.004, 'display')
    post.box(-0.161, 1.46, 0.276, 0.009, 0.014, 0.004, 'trim')
    for (const sign of sides) {
      post.box(sign * 0.022 - 0.127, 1.46, 0.278, 0.006, 0.023, 0.005, teal)
      for (let i = 0; i < 4; i++) {
        post.box(0.122, 1.516 + sign * (0.025 + i * 0.013) - 0.045, 0.26, 0.191 - i * 0.019, 0.006, 0.005, '#88aebf')
      }
    }
    post.box(0, 1.722, 0.216, 0.377, 0.014, 0.009, 'beaconGreen')
  } else {
    // Standby display with no invented quantities or prices.
    round(post, -0.094, 1.456, 0.249, 0.393, 0.34, 0.022, 0.011, '#253c46')
    each(3, (i, f) => {
      post.box(-0.095, 1.456 + f * 0.294, 0.262, 0.348, 0.078, 0.007, '#82aaa6')
      each(6, (_, s) => post.box(-0.052 + s * 0.237, 1.456 + f * 0.294, 0.268, 0.028, 0.006, 0.003, '#2a4949'))
      post.box(-0.239, 1.456 + f * 0.294, 0.268, 0.035, 0.029, 0.003, i === 0 ? teal : '#3d6468')
    })
    round(post, 0.205, 1.457, 0.25, 0.171, 0.303, 0.017, 0.007, '#343e44')
    each(4, (i, v) => each(3, (j, u) => {
      const xx = 0.205 + u * 0.148, yy = 1.457 + v * 0.266
      round(post, xx, yy, 0.265, 0.041, 0.047, 0.016, 0.006, i || j === 1 ? 'rim' : j ? '#49997d' : '#b34330')
      post.box(xx, yy, 0.275, 0.012, 0.005, 0.004, '#364752')
    }))
  }
  post.box(0.023, 1.175, 0.249, 0.207, 0.036, 0.034, 'steel')
  post.box(0, 0.292, 0.218, 0.793, 0.132, 0.026, ev ? teal : truck ? '#3b607a' : 'fire')
  disc(post, 0.231, 1.195, 0.259, 0.046, 0.034, '#e7a934')
  disc(post, 0.231, 1.195, 0.284, 0.033, 0.036, 'fire')
  label(post, -0.215, 1.184, 0.251, 0.079, 0.062)
  for (const side of sides) {
    const vent = post.part('vent panel', side * 0.431, 0.49, 0)
    vent.parent.rotation.y = side * Math.PI / 2
    louver(vent, 0, 0, 0, 0.243, 0.364)
    for (const depth of [-0.323, 0.323]) disc(post, side * 0.554, 0.14, depth, 0.026, 0.025, 'rim', 'y', 6)
    const guard = post.part('guard', side * 0.596, 0.132, 0)
    for (const dz of [-0.202, 0.202]) guard.cyl(0, 0.198, dz, 0.039, 0.039, 0.396, 'gas')
    cord(guard, [[0, 0.339, -0.202], [0, 0.454, -0.184], [0, 0.485, 0], [0, 0.454, 0.184], [0, 0.339, 0.202]], 0.039, 'gas')
  }
  each(ev ? 2 : 3, (i, u) => {
    const xx = u * 0.742
    round(post, xx, 0.823, 0.218, 0.167, 0.382, 0.095, 0.035, rubber)
    disc(post, xx, 0.943, 0.264, 0.061, 0.017, '#37434e')
    const color = ev ? teal : ['#41a477', orange, '#ce4235'][i]
    round(post, xx, 1.055, 0.222, 0.135, 0.032, 0.009, 0.004, color)
    for (const dir of sides) {
      disc(post, xx + dir * 0.059, 0.984, 0.266, 0.006, 0.004, 'rim', 'z', 6)
      round(post, xx + dir * 0.048, 0.666, 0.307, 0.019, 0.037, 0.132, 0.008, '#313840')
    }
    if (active && i === (ev ? 1 : 0)) {
      disc(post, xx, 0.943, 0.274, 0.046, 0.008, 'ink')
      return
    }
    stowedHandle(post, xx, ev, color)
    const edge = xx > 0 ? 1 : -1
    cord(post, [[xx, 0.653, 0.472], [xx + edge * 0.076, 0.329, 0.512], [edge * 0.444, 0.199, 0.326 - u * 0.19],
      [edge * 0.478, 0.383, 0.018 - u * 0.19], [edge * 0.442, 0.916, 0.021 - u * 0.19]], 0.022)
  })
  return post
}

function plug(k, action) {
  const city = action === 'busCharge', diesel = action === 'diesel'
  const ev = !['refuel', 'diesel'].includes(action)
  const color = action === 'recharge' ? 'autoBlue' : lacquer
  if (city) bus(k, true)
  else if (diesel) {
    round(k, 0.367, 1.88, -1.633, 2.557, 2.391, 2.389, 0.189, '#356f9b')
    round(k, 0.866, 2.381, -1.147, 1.388, 0.874, 1.52, 0.061, glass)
    wheel(k, 0.942, 0.492, -0.461, 0.492)
    round(k, -0.41, 0.719, -0.937, 1.438, 0.623, 1.096, 0.108, 'metal')
    for (const x of [-0.88, 0.118]) k.box(x, 0.746, -0.39, 0.093, 0.559, 0.033, rubber)
    k.box(-3.61, 1.976, -1.734, 4.853, 2.49, 2.378, 'corrugated')
  } else sedan(k, 1.554, -1.267, color)
  const y = city ? 1.229 : 0.856
  const socket = k.part('inlet', -0.047, y, -0.366)
  round(socket, 0, 0, 0, 0.254, 0.227, 0.086, 0.041, rubber)
  for (const side of sides) for (const z of sides) {
    disc(socket, side * 0.099, z * 0.079, 0.043, 0.007, 0.004, 'rim', 'z', 6)
    socket.box(side * 0.099, z * 0.079, 0.045, 0.0073, 0.0016, 0.001, 'sidewall')
  }
  disc(socket, 0, 0, 0.046, 0.089, 0.047, 'metal')
  disc(socket, 0, 0, 0.109, 0.066, 0.109, rubber, 'z', 48)
  each(5, i => disc(socket, 0, 0, 0.078 + i * 0.015, 0.068, 0.007, '#343e44', 'z', 48))
  disc(socket, 0, 0, 0.16, 0.067, 0.011, ev ? 'beaconGreen' : orange, 'z', 48)
  disc(socket, 0, 0, 0.17, 0.068, 0.01, 'sidewall', 'z', 48)
  round(socket, 0, -0.012, 0.248, 0.116, 0.13, 0.169, 0.042, ev ? enamel : '#2d894b')
  round(socket, 0, 0.05, 0.232, 0.049, 0.018, 0.088, 0.007, rubber)
  each(6, i => socket.box(0, 0.061, 0.217 + i * 0.009, 0.038, 0.004, 0.0036, '#525860'))
  for (const side of sides) {
    const grip = socket.part('fastenings', side * 0.057, -0.01, 0.244)
    grip.parent.rotation.y = side * Math.PI / 2
    for (const dx of [-0.042, 0.042]) disc(grip, dx, 0, 0, 0.004, 0.006, 'rim', 'z', 8)
    grip.box(0, -0.023, 0, 0.06, 0.004, 0.003, rubber)
  }
  socket.rod([0, 0, 0.31], [0, -0.176, 0.431], 0.04, rubber)
  socket.rod([0, -0.028, 0.207], [0, -0.154, 0.322], 0.013, 'steel')
  socket.rod([0, -0.154, 0.322], [0, -0.163, 0.416], 0.012, 'metal')
  const flap = socket.part('inlet door', 0.167, 0, 0.092)
  flap.parent.rotation.y = 0.41
  round(flap, 0, 0, 0, 0.024, 0.222, 0.212, 0.011, city ? teal : color)
  flap.box(-0.013, 0, 0, 0.006, 0.17, 0.156, '#454f56')
  for (const side of sides) socket.box(0.125, side * 0.063, 0.022, 0.037, 0.014, 0.056, rubber)
  const fuelNozzles = action === 'refuel'
  pump(k, -1.826, 0.15, ev, diesel, true)
  cord(k, [[-0.047, y - 0.163, 0.42 - 0.366], [0, 0.16, 0.495], [-0.752, 0.046, 1.038],
    [-1.374, 0.36, 0.504], [-1.298, 0.872, 0.159], [-1.401, 1.055, 0.143]], 0.025)
  disc(k, -1.373, 1.055, 0.143, 0.049, 0.068, rubber, 'x')
  contact(k, -0.63, 1, 1.85, 0.24)
  if (!city && !diesel && !k.ctx.onSite) pump(k, -4.72, -3.93, ev)
  const close = fuelNozzles ? [-1.74, 0.892, 0.486] : [-0.06, y - 0.044, -0.182]
  return { x: -0.511, z: 0.242, yaw: 2.18, lean: city ? 0.162 : 0.481, gaze: city ? 0.487 : 0.773,
    hand: [-0.048, y - 0.073, 0.003], support: city ? [-0.267, y + 0.162, -0.358] : undefined,
    center: [-0.427, 1.023, 0], view: [city ? 0.671 : action === 'charge' ? 0.482 : -0.318, 0.283, 1], range: 4.72,
    target: close, distance: fuelNozzles ? 1.207 : 1.022,
    angle: fuelNozzles ? [0.724, 0.295, 1] : [0.895, 0.47, 1] }
}

export function suitcase(k, x, y, z, color, tall = false) {
  const bag = k.part('hard shell luggage', x, y, z)
  round(bag, 0, 0.341, 0, 0.443, 0.596, 0.269, 0.048, color)
  round(bag, 0, 0.341, 0, 0.446, 0.599, 0.032, 0.014, rubber)
  each(6, (_, u) => round(bag, u * 0.411, 0.337, 0.132, 0.029, 0.487, 0.021, 0.01, color))
  const h = tall ? 0.398 : 0.06
  for (const s of sides) {
    disc(bag, s * 0.083, 0.638 + h / 2, -0.038, 0.009, h, 'metal', 'y')
    for (const q of sides) disc(bag, 0.164 * s, 0.034, 0.082 * q, 0.032, 0.037, rubber)
  }
  round(bag, 0, 0.638 + h, -0.038, 0.203, 0.032, 0.032, 0.015, rubber)
  label(bag, 0.119, 0.556, 0.145, 0.119, 0.067)
  return bag
}

function coach(k) {
  bus(k, false)
  k.box(0.529, 0.91, -0.382, 2.453, 1.063, 0.11, rubber)
  k.box(0.529, 0.415, -0.233, 2.474, 0.059, 0.41, 'metal')
  round(k, 0.529, 1.733, 0.016, 2.496, 0.078, 1.036, 0.029, enamel).rotation.x = -0.696
  for (const s of sides) k.rod([0.529 + s * 1.177, 1.108, -0.32], [0.529 + s * 1.177, 1.951, 0.331], 0.02, 'metal')
  for (const [i, color] of [teal, '#963e39', '#be9343'].entries()) suitcase(k, 0.422 + i * 0.484, 0.445, -0.154, color)
  const held = k.moving('stow luggage', -0.087, 0.448, 0.035)
  suitcase(held, 0, 0, 0, '#45658e')
  animate(k.ctx, 'slide suitcase', (_, t) => { held.parent.position.z = 0.01 + Math.sin(t * 1.27) * 0.177 })
  return { x: -0.531, z: 0.246, yaw: 2.156, hand: () => [-0.087, 1.145, held.parent.position.z - 0.037],
    target: [0.253, 0.847, -0.098], distance: 1.967, angle: [0.382, 0.1, 1], view: [-0.29, 0.118, 1] }
}

function tyre(k) {
  sedan(k, -1.042, -1.197, 'autoSlate')
  cone(k, 1.602, 0.715)
  toolbox(k, -1.295, 0.631)
  round(k, 1.743, 0.686, -0.343, 0.491, 1.371, 0.462, 0.054, teal)
  disc(k, 1.741, 1.103, -0.1, 0.138, 0.081, enamel)
  cord(k, [[-0.092, 0.473, 0.216], [-0.114, 0.099, 0.369], [0.621, 0.021, 0.477],
    [1.576, 0.058, 0.384], [1.738, 0.7, -0.094]], 0.014)
  cord(k, [[-0.072, 0.478, 0.228], [0.168, 0.297, 0.145], [0.213, 0.391, -0.237]], 0.012)
  k.rod([0.217, 0.389, -0.241], [0.214, 0.391, -0.313], 0.017, 'metal')
  disc(k, -0.083, 0.557, 0.211, 0.081, 0.051, rubber)
  disc(k, -0.083, 0.557, 0.239, 0.069, 0.008, enamel)
  each(13, i => {
    const a = i * 0.362 - 2.172
    k.rod([-0.083 + 0.05 * Math.sin(a), 0.557 + 0.05 * Math.cos(a), 0.244],
      [-0.083 + 0.062 * Math.sin(a), 0.557 + 0.062 * Math.cos(a), 0.244], 0.002, rubber)
  })
  k.rod([-0.083, 0.557, 0.247], [-0.047, 0.583, 0.247], 0.003, 'fire')
  disc(k, -0.084, 0.449, 0.212, 0.021, 0.14, rubber, 'y')
  return { x: -0.582, z: 0.262, yaw: 2.086, lean: 0.531, gaze: 0.72, pose: 'kneel',
    hand: [-0.085, 0.454, 0.221], target: [0.109, 0.417, 0.017], distance: 1.153, center: [0.04, 0.755, 0], range: 3.49 }
}

function metro(k) {
  const span = k.ctx.onSite ? 6.8 : 17
  k.box(0, 1.32, -1.572, k.ctx.onSite ? span : 33, 2.776, 1.133, enamel)
  k.box(0, 0.752, -0.989, k.ctx.onSite ? span : 33, 0.19, 0.044, teal)
  each(k.ctx.onSite ? 4 : 10, (i, f) => {
    const x = f * span
    round(k, x, 1.589, -0.999, 1.279, 1.012, 0.061, 0.028, glass)
    k.box(x, 1.42, -0.568, 1.653, 2.84, 0.036, 'guardGlass')
    k.box(x + 0.832, 1.424, -0.56, 0.067, 2.848, 0.109, i % 3 ? 'metal' : rubber)
    k.box(x, 0.973, -0.533, 1.643, 0.039, 0.032, 'marking')
    k.box(x, 2.441, -0.534, 1.636, 0.23, 0.059, '#384b56')
    if (i % 3) k.box(x, 2.422, -0.491, 0.254, 0.032, 0.017, 'beaconGreen')
  })
  k.box(0, 0.009, -0.227, k.ctx.onSite ? span : 20, 0.015, 0.331, '#ebc158')
  each(k.ctx.onSite ? 64 : 160, (_, u) => k.box(u * span, 0.021, -0.224, 0.037, 0.011, 0.263, '#dfae46'))
  const baton = k.moving('signal baton', -0.136, 1.189, 0.212)
  disc(baton, 0, 0, 0, 0.026, 0.145, rubber, 'y')
  disc(baton, 0, 0.242, 0, 0.026, 0.34, 'beaconRed', 'y')
  animate(k.ctx, 'dispatch', (_, t) => { baton.parent.rotation.z = -0.5 + Math.sin(t * 1.413) * 0.22 })
  return { yaw: 1.931, hand: [-0.136, 1.189, 0.212], gaze: 0.051, lean: 0.031, view: [0.836, 0.107, 1],
    target: [0.08, 1.2, -0.378], angle: [0.871, 0.024, 1], distance: 2.128 }
}

function bogie(k) {
  k.box(0, 1.946, -1.461, 19, 1.569, 2.179, enamel)
  k.box(0, 1.318, -0.353, 19, 0.152, 0.091, teal)
  for (const z of [-0.443, -1.884]) {
    k.box(0, 0.065, z, 21, 0.13, 0.129, 'steel')
    k.box(0, 0.127, z, 21, 0.023, 0.157, 'metal')
  }
  for (const x of [0.36, -1.844]) {
    disc(k, x, 0.594, -0.579, 0.49, 0.036, 'steel')
    wheel(k, x, 0.59, -0.458, 0.451, 'z', 'metal')
    k.box(x, 0.65, -0.317, 0.408, 0.355, 0.224, 'steel')
    flange(k, x, 0.592, -0.195, 0.143)
    for (const s of sides) {
      const xx = x + s * 0.557
      disc(k, xx, 0.706, -0.393, 0.083, 0.795, 'steel', 'y')
      each(8, i => k.ring(xx, 0.469 + i * 0.074, -0.394, 0.134, 0.134, 0.023, rubber).rotation.z = -0.104)
      k.box(xx, 1.089, -0.411, 0.348, 0.095, 0.31, 'metal')
    }
  }
  toolbox(k, -1.41, 0.35)
  return { x: -0.65, pose: 'kneel', lean: 0.349, gaze: 0.411, hand: handTool(k, [-0.104, 0.592, 0.221], 'torch'),
    target: [0.302, 0.661, -0.289], distance: 1.56, center: [-0.091, 0.77, 0], range: 3.67 }
}

function container(k) {
  k.box(1.131, 1.301, -3.762, 2.514, 2.602, 6.91, '#8e4536')
  each(9, (_, f) => k.box(1.131 + f * 2.431, 1.298, -0.303, 0.151, 2.402, 0.109, '#a14f3b'))
  for (const x of [-0.114, 0.812, 1.423, 2.38]) {
    disc(k, x, 1.275, -0.176, 0.032, 2.513, 'metal', 'y')
    for (const h of [0.143, 0.816, 1.11, 2.333]) {
      k.box(x, h, -0.196, 0.172, 0.097, 0.131, 'steel')
      disc(k, x + 0.051, h, -0.126, 0.018, 0.032, 'metal', 'z', 6)
    }
    k.box(x + 0.143, 0.94, -0.106, 0.362, 0.046, 0.041, 'metal')
    k.box(x + 0.195, 0.916, -0.09, 0.064, 0.177, 0.097, 'steel')
  }
  k.ring(0.082, 0.898, -0.017, 0.038, 0.083, 0.005, orange).rotation.x = Math.PI / 2
  k.box(0.081, 0.765, -0.009, 0.094, 0.138, 0.017, orange)
  label(k, 0.081, 0.761, 0.003, 0.082, 0.063)
  k.box(-6.24, 1.276, -4.868, 7.66, 2.552, 2.612, 'corrugated')
  return { x: -0.568, lean: 0.388, hand: handTool(k, [-0.144, 0.807, 0.152], 'scanner', 0.032),
    target: [0.066, 0.874, -0.068], distance: 0.827, angle: [0.693, 0.283, 1], view: [-0.83, 0.31, 1] }
}

function tanker(k, action) {
  disc(k, 0.19, 1.91, -3, 1.143, 8.906, 'metal', 'x', 40)
  for (const x of [-3.186, -1.9, 1.974, 3.423]) {
    disc(k, x, 1.914, -3, 1.166, 0.082, 'steel', 'x', 40)
    wheel(k, x, 0.488, -2.064, 0.488)
    k.box(x + 0.441, 0.076, -2.067, 0.183, 0.152, 0.364, orange)
  }
  if (action === 'covers') {
    for (const x of [0.241, 1.163, 2.085]) {
      disc(k, x, 0.019, 0.118, 0.376, 0.038, 'steel', 'y')
      disc(k, x, 0.04, 0.118, 0.333, 0.022, '#4b5b61', 'y')
      each(6, (_, f) => k.box(x + 0.527 * f, 0.056, 0.118, 0.018, 0.019, 0.492, 'steel'))
      round(k, x, 0.498, -0.823, 0.858, 0.982, 0.432, 0.041, 'metal')
      k.box(x, 0.483, -0.608, 0.762, 0.809, 0.015, 'steel')
      k.box(x + 0.268, 0.594, -0.571, 0.031, 0.198, 0.064, rubber)
      k.box(x, 0.267, -0.591, 0.603, 0.127, 0.011, 'hazard')
    }
    return { hand: handTool(k, [-0.268, 0.981, 0.117], 'torch'), lean: 0.367, gaze: 0.891,
      target: [0.423, 0.16, -0.114], distance: 1.762, angle: [0.42, 0.88, 1], view: [0.42, 0.486, 1] }
  }
  rail(k, 0, -1.141, 8.432, '#deb749')
  disc(k, 0.332, 0.601, 0, 0.09, 1.202, 'metal', 'y')
  flange(k, 0.332, 0.119, 0, 0.187, 'y')
  flange(k, 0.332, 0.849, 0, 0.144, 'y')
  disc(k, 0.332, 1.242, 0, 0.148, 0.35, teal)
  flange(k, 0.332, 1.242, 0.158, 0.202)
  k.rod([0.332, 1.242, 0], [1.437, 2.123, 0], 0.098, 'metal')
  k.rod([1.437, 2.123, 0], [2.478, 1.624, 0], 0.08, 'metal')
  k.rod([0.496, 1.177, 0], [1.239, 1.771, 0], 0.051, '#557180')
  disc(k, 1.437, 2.123, 0, 0.141, 0.314, teal)
  flange(k, 1.437, 2.123, 0.14, 0.158)
  return { hand: handTool(k, [-0.215, 1.073, 0.26], 'meter'), target: [0.394, 1.266, 0.016], distance: 1.299 }
}

function brushes(k) {
  sedan(k, 0.453, -2.218)
  for (const x of [0.412, 2.192]) {
    const roll = k.moving('foam brush', x, 0.994, -0.933)
    disc(roll, 0, 0.398, 0, 0.083, 2.383, 'metal', 'y')
    each(27, i => {
      const row = roll.part('cloth strips', 0, -0.828 + i * 0.065, 0)
      row.parent.rotation.y = i * 0.227
      each(6, j => row.box(0, 0, 0, 0.817, 0.079, 0.131, (i + j) % 6 ? '#167bb3' : '#5ab3cf').rotation.y = Math.PI * j / 6)
    })
    animate(k.ctx, 'roller', (_, t) => { roll.parent.rotation.y = t * 2.233 })
    particles(k, 'lather', 208, 0.043, 'whitewater', (p, t, a, b) => {
      p.set(x + Math.cos(a * 6.28) * 0.366, (1 - t) * (1.19 + 0.5 * a), -0.934 + Math.sin(a * 6.28) * (0.34 + b * 0.1))
      return b + 0.31
    }, 0.53)
  }
  k.box(1.302, 2.531, -0.943, 6.931, 0.582, 0.68, teal)
  for (const x of [-1.881, 4.472]) k.box(x, 1.33, -0.943, 0.431, 2.66, 0.592, 'metal')
  k.box(0.026, 0.627, 0.148, 0.134, 1.254, 0.13, 'steel')
  panel(k, -0.028, 1.124, 0.182, 0.403, 0.249).parent.rotation.y = -0.798
  return { x: -0.636, hand: [-0.134, 1.143, 0.12], target: [0.44, 0.961, -0.956],
    angle: [0.623, 0.346, 1], distance: 2.156, view: [0.469, 0.211, 1], center: [0.15, 1.042, 0] }
}

export const vehicleActivities = {
  charge: plug, recharge: plug, busCharge: plug, refuel: plug, diesel: plug,
  tyre, coach, metro, bogie, brushes, covers: tanker, loading: tanker, container,
}
