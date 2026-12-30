import { animate, each, TAU } from '../primitives/core.js'
import { DetailMesh } from '../primitives/detailMesh.js'
import { circle, cord, disc, enamel, flange, handTool, halfPi, panel, rail, round, rubber, sides, teal, toolbox, wheel } from './tools.js'
import { flower, jet, leaf, noise, particles, pv, ripples, tufts } from './nature.js'
import { motor } from './utilities.js'

function telemetry(k, x, y, z) {
  disc(k, x, y, z, 0.036, 1.947, 'steel', 'y')
  for (const dy of [-0.581, 0.399]) disc(k, x, y + dy, z, 0.057, 0.062, 'metal', 'y')
  round(k, x, y + 0.057, z + 0.137, 0.396, 0.508, 0.22, 0.026, enamel)
  panel(k, x, y + 0.11, z + 0.264, 0.246, 0.135)
  for (const s of sides) k.box(x - 0.192, y + s * 0.141 + 0.054, z + 0.241, 0.031, 0.068, 0.042, 'steel')
  disc(k, x + 0.12, y + 0.445, z + 0.074, 0.008, 0.386, 'ink', 'y')
  pv(k, x, y + 0.979, z, 0.76, 0.496, 0.414, true)
  cord(k, [[x, y - 0.191, z + 0.164], [x - 0.156, y - 0.472, z + 0.135], [x, y - 0.551, z], [x, y - 0.894, z]], 0.008)
}

function buoy(k) {
  const float = k.moving('sonde', 0.398, -0.14, 0.071)
  float.oval(0, 0, 0, 0.348, 0.149, 0.348, '#ebaf21')
  float.ring(0, 0, 0, 0.338, 0.338, 0.018, rubber)
  disc(float, 0, 0.112, 0, 0.24, 0.053, 'metal', 'y', 32)
  circle(9, (a, b) => disc(float, a * 0.203, 0.143, b * 0.203, 0.009, 0.015, 'steel', 'y', 6))
  disc(float, 0, 0.397, 0, 0.024, 0.548, 'metal', 'y')
  for (let i = 0; i < 6; i++) float.cyl(0, 0.673 + 0.023 * i, 0, 0.057, 0.085, 0.021, 'ivory', 24)
  pv(float, 0.018, 0.41, 0.125, 0.267, 0.219, 1.012, true)
  round(float, -0.114, 0.214, -0.034, 0.096, 0.132, 0.096, 0.013, teal)
  cord(k, [[-0.109, 0.521, 0.243], [-0.186, 0.282, 0.221], [0.026, 0.059, 0.149], [0.266, 0.137, 0.062]], 0.009)
  animate(k.ctx, 'buoy motion', (_, t) => {
    float.parent.position.y = -0.14 + Math.sin(t * 1.04) * 0.023
    float.parent.rotation.x = Math.sin(t * 1.523) * 0.062
  })
  ripples(k, 0.396, -0.19, 0.071, 0.662)
  telemetry(k, -0.419, 0.984, -1.641)
  toolbox(k, -1.286, 0.524)
  return { pose: 'kneel', lean: 0.559, hand: handTool(k, [-0.152, 0.554, 0.241], 'meter', 0.018),
    gaze: 0.873, target: [0.394, 0.181, 0.05], distance: 1.731, center: [-0.082, 0.573, 0], view: [0.617, 0.412, 1], range: 3.52 }
}

function staff(k, action) {
  const road = action === 'drain', reservoir = action === 'reservoir'
  const x = reservoir ? 2.1 : 0.27, z = reservoir ? -2.091 : -0.031
  if (road) {
    k.box(0.648, 0.019, -0.371, 1.628, 0.031, 1.344, 'dark')
    each(32, (_, u) => k.box(0.628 + u * 1.58, 0.039, -0.362, 0.022, 0.029, 1.344, 'metal'))
    const width = k.ctx.onSite ? 3.96 : 4.99
    k.water(width / 2 + 0.045, 0.061, 0.19, width, 4.58, false, { x: 0.465 - width / 2, z: -0.17 })
    ripples(k, 0.691, 0.061, 0, 0.391)
  } else {
    disc(k, x, 0.683, z, 0.062, 2.783, 'metal', 'y')
    ripples(k, x, -0.19, z, 0.395)
  }
  k.box(x, 0.554, z + 0.089, 0.181, 2.124, 0.047, '#eee8d6')
  each(40, (i, u) => {
    const y = 0.554 + u * 2.093
    const color = Math.floor(i / 5) % 2 === 0 ? '#b3422c' : '#264254'
    k.box(x - (i % 5 ? 0.044 : 0), y, z + 0.116, i % 5 ? 0.078 : 0.167, 0.021, 0.012, color)
    if (i % 5 === 1) k.box(x - 0.072, y + 0.051, z + 0.119, 0.023, 0.168, 0.011, color)
  })
  if (!road) telemetry(k, -0.16, reservoir ? 1.229 : 0.987, reservoir ? -1.823 : -1.27)
  if (reservoir && !k.ctx.onSite) {
    const lookout = k.part('lake outpost', -3.174, 0, -2.826)
    lookout.box(0, 1.442, 0, 3.427, 2.885, 3.412, 'timber')
    lookout.box(0.751, 1.211, 1.729, 1.474, 2.372, 0.061, 'ink')
    lookout.box(0.761, 1.66, 1.766, 1.391, 1.303, 0.034, 'glassRoof')
    lookout.box(1.741, 1.616, 0, 0.088, 1.499, 2.996, 'glassRoof')
    for (const offset of [-1.51, -0.512, 0.492, 1.503]) lookout.box(1.789, 1.616, offset, 0.049, 1.56, 0.066, 'ink')
    lookout.gable(0, 2.886, 0, 4.693, 4.224, 1.056, 'roof_tile')
    lookout.box(0, 2.622, 1.768, 1.874, 0.042, 0.061, 'lamp')
    const fence = k.part('timber rail', -0.217, 0, -0.158)
    fence.parent.rotation.y = halfPi
    rail(fence, 0, 0, 4.544, 'timber', 0.915)
    fence.box(0, 0.94, 0, 4.544, 0.078, 0.094, 'timber')
    for (const p of [-2.226, -1.462, 0.574, 2.15]) fence.box(p, 0.481, 0, 0.087, 0.966, 0.071, 'timber')
    k.box(6.717, 0.163, -11, 16, 1.24, 0.67, 'concrete')
    rail(k, 6.74, -10.97, 16, 'metal', 1.711)
  }
  if (reservoir) {
    return { hand: handTool(k, [-0.377, 1.231, 0.252], 'tablet'), x: -0.923, yaw: 1.984, lean: 0.164,
      gaze: 0.126, view: [-0.471, 0.165, 1], center: [-0.192, 1.038, -0.711],
      target: [-0.156, 1.427, -1.611], distance: 1.654, angle: [0.592, 0.294, 1] }
  }
  if (!road) {
    disc(k, 0.025, 0.12, 0.329, 0.02, 0.824, 'steel', 'y')
    disc(k, 0.025, 0.416, 0.329, 0.028, 0.215, rubber, 'y')
    disc(k, 0.025, -0.223, 0.329, 0.032, 0.147, teal, 'y')
    ripples(k, 0.025, -0.19, 0.329, 0.152)
    return { pose: 'kneel', x: -0.704, hand: [0.021, 0.427, 0.323], support: handTool(k, [-0.196, 0.729, -0.147]),
      lean: 0.627, gaze: 0.461, view: [0.528, 0.348, 1], center: [-0.113, 0.735, -0.127], range: 3.69,
      target: [0.177, 0.114, 0.146], distance: 1.583, angle: [0.443, 0.242, 1] }
  }
  return { hand: handTool(k, [-0.167, 1.006, 0.27]), lean: 0.261, gaze: 0.617,
    view: [0.44, 0.332, 1], center: [-0.021, 0.815, -0.196],
    target: [x, 0.364, 0.06], distance: 1.611, angle: [0.387, 0.211, 1] }
}

function net(k, action) {
  const pool = action === 'skimmer'
  const pole = k.moving('skimmer', -0.132, 1.014, 0.192)
  pole.rod([-0.334, 0.291, 0], [1.244, -1.119, 0], 0.021, pool ? 'metal' : 'timber')
  pole.ring(1.526, -1.173, 0, 0.327, 0.267, 0.019, pool ? teal : 'metal')
  const netting = new DetailMesh()
  each(28, i => {
    const a = i / 28 * TAU
    const meshColor = pool ? '#8ed1d9' : '#354a47'
    const point = (angle, r) => [1.568 - 0.042 * r + Math.cos(angle) * 0.325 * r, -1.392 + 0.216 * r, Math.sin(angle) * 0.265 * r]
    netting.span(meshColor, point(a, 1), point(a, 0), 0.003)
    for (let n = 1; n < 6; n++) netting.span(meshColor, point(a, n / 6), point(a + TAU / 28, n / 6), 0.002, 0.002, 4)
  })
  netting.mount(pole, 'skimmer mesh')
  animate(k.ctx, 'skimming', (_, t) => { pole.parent.rotation.y = Math.sin(t * 0.956) * 0.232 })
  ripples(k, 1.39, -0.19, 0.199, 0.793)
  if (pool) {
    const gathered = new DetailMesh(), floating = new DetailMesh()
    const tones = ['#b87a32', '#cdb54c', '#868436', '#af5d29']
    each(13, i => {
      const a = 2.399 * i, r = 0.11 + noise(i + 31) * 0.235
      const caught = i < 5
      const p = caught ? [1.553 + r * 0.42 * Math.cos(a), -1.186, r * 0.361 * Math.sin(a)]
        : [1.857 + Math.cos(a) * r, -0.177, 0.195 + Math.sin(a) * (0.281 + r)]
      leaf(caught ? gathered : floating, p, a + 0.86, 0.093 + 0.062 * noise(i + 10), 0.029, -0.011, tones[i % 4])
    })
    gathered.mount(pole, 'leaves on skimmer')
    floating.mount(k, 'floating leaves')
    pole.rod([1.189, -1.077, 0], [1.246, -1.174, 0], 0.032, teal)
    for (const i of sides) cord(k, [[0.042, -0.671, -1.91 + 0.47 * i], [0.041, 0.563, -1.91 + 0.47 * i],
      [-0.196, 0.612, -1.91 + 0.47 * i], [-0.399, 0.016, -1.91 + 0.47 * i]], 0.029, 'metal')
    k.rod([0, -0.187, -1.321], [14.6, -0.187, -1.18], 0.008, 'metal')
    each(k.ctx.onSite ? 16 : 72, i => k.oval(0.205 + 0.2 * i, -0.182, -1.319 + 0.00194 * i, 0.092, 0.058, 0.068, i % 2 ? '#5084af' : enamel))
  } else {
    const lilies = new DetailMesh()
    each(27, i => {
      const x = 0.471 + noise(i) * 2.77, z = noise(i + 260) * 1.717 - 0.698
      lilies.oval(i % 3 === 1 ? '#4f864a' : '#62823f', [x, -0.181, z], [0.099, 0.009, 0.091], 0.029, i)
      if (i % 5 === 0) flower(lilies, [x, -0.149, z], 0.043, '#f9bfcb')
    })
    lilies.mount(k, 'lily pads')
  }
  return { x: -0.777, lean: 0.359, gaze: 0.658, hand: () => pole.parent.position, support: [-0.397, 1.241, 0.161],
    center: [0.239, 0.651, 0], view: [0.378, 0.482, 1], target: [1.428, -0.15, 0.212],
    angle: [0.201, 1.12, 1], distance: 1.884 }
}

function walkway(k, action) {
  const ring = action === 'ring'
  const section = k.part('waterside balustrade', -0.18, 0, -0.85)
  section.parent.rotation.y = halfPi
  rail(section, 0, 0, 4.23)
  if (ring) {
    // Bolt the cabinet to the promenade and both rail posts. The coil sits
    // around an actual hook with a free line leading to the float.
    for (const z of [-0.825, 0.118]) {
      disc(k, -0.213, 0.51, z, 0.038, 1.02, 'rim', 'y')
      flange(k, -0.213, 0.015, z, 0.083, 'y')
      k.rod([-0.213, 0.81, z], [0.637, 0.81, z], 0.037, 'metal', true)
      k.rod([-0.213, 0.352, z], [0.491, 0.818, z], 0.021, 'rim')
    }
    k.box(0.351, 1.249, -0.32, 1.097, 0.902, 0.064, 'metal')
    k.box(0.351, 1.258, -0.283, 1.041, 0.837, 0.026, '#677c80')
    k.box(0.351, 1.737, -0.15, 1.181, 0.06, 0.545, 'rim')
    k.box(0.351, 1.697, 0.062, 0.865, 0.012, 0.055, 'lamp')
    k.box(0.351, 0.832, -0.316, 1.105, 0.064, 0.914, 'steel')
    for (const x of [-0.181, 0.884]) {
      k.box(x, 1.272, -0.136, 0.027, 0.856, 0.405, 'rim')
      for (const y of [0.986, 1.545]) disc(k, x, y, 0.068, 0.009, 0.007, 'ink')
    }
    for (const x of [0.18, 0.672]) {
      k.rod([x, 1.515, -0.297], [x, 1.515, -0.039], 0.017, 'rim')
      k.rod([x, 1.515, -0.039], [x, 1.566, -0.039], 0.017, 'rim')
    }
    const r = k.ring(0.18, 1.302, -0.087, 0.292, 0.292, 0.069, '#f16c28')
    r.rotation.x = halfPi
    circle(4, (c, s, i, a) => {
      k.surface(8, 18, (u, v) => {
        const angle = a + (u - 0.5) * 0.364
        const radius = 0.292 + Math.sin(TAU * v) * 0.071
        return [0.18 + radius * Math.cos(angle), 1.302 + radius * Math.sin(angle), -0.087 + Math.cos(TAU * v) * 0.071]
      }, enamel)
    }, Math.PI / 4)
    circle(9, (_, __, i) => {
      k.ring(0.674 + 0.011 * Math.sin(i), 1.286, -0.21 + 0.019 * i, 0.114, 0.231 + 0.009 * Math.cos(i), 0.009, i % 2 ? '#d66624' : '#f68d32').rotation.x = halfPi
    })
    cord(k, [[0.734, 1.455, -0.059], [0.756, 0.987, -0.036], [0.623, 0.922, 0.072],
      [0.395, 0.886, 0.035], [0.265, 0.94, -0.041], [0.182, 1.01, -0.012]], 0.007, '#e4813c')
    return { x: -0.53, z: 0.438, yaw: 2.09, hand: [-0.096, 1.35, -0.02], gaze: 0.319,
      target: [0.256, 1.327, -0.08], angle: [0.097, 0.224, 1], distance: 1.581, center: [0.106, 1.128, 0] }
  }
  k.box(-0.183, 1.052, -0.83, 0.133, 0.082, 4.311, 'timber')
  disc(k, -0.816, 0.123, 0.682, 0.132, 0.246, 'metal', 'y')
  disc(k, -0.816, 0.253, 0.682, 0.119, 0.009, '#925735', 'y')
  const brush = k.moving('wood brush', -0.212, 1.113, 0.07)
  brush.box(0.02, 0.013, 0, 0.088, 0.052, 0.11, '#ab8249')
  brush.rod([-0.104, 0.191, 0], [0.016, 0.036, 0], 0.018, 'timber')
  animate(k.ctx, 'oiling', (_, t) => { brush.parent.position.z = 0.056 + 0.231 * Math.sin(t * 2.192) })
  return { hand: t => [-0.271, 1.219, 0.056 + 0.231 * Math.sin(t * 2.192)], support: [-0.224, 1.111, -0.341],
    yaw: 1.759, z: 0.079, gaze: 0.585, target: [-0.198, 1.088, 0.054], distance: 1.037, angle: [0.929, 0.61, 1] }
}

function sample(k, action) {
  const outlet = action === 'sample', air = action === 'bubbles'
  const guard = k.part('filter handrail', -0.163, 0, 0)
  guard.parent.rotation.y = halfPi
  rail(guard, 0, 0, 2.84, air ? '#dfa638' : 'metal')
  if (outlet) telemetry(k, -0.349, 0.978, -1.171)
  if (air) {
    const foam = k.moving('aeration zone')
    particles(foam, 'bubbles', 640, 0.041, 'whitewater', (p, t, a, b) => {
      p.set(0.23 + a * 2.62, -0.256 + t * 0.126, 0.974 - b * 3.327)
      return (0.286 + b) * (1 - t * t)
    }, 1.203)
    for (const z of [-1.043, -0.127, 0.744]) ripples(k, 0.917, -0.19, z, 0.629)
    cord(k, [[-0.203, 1.181, 0.204], [0.396, 1.009, 0.17], [0.624, 0.353, 0.171], [0.687, -0.176, 0.152]], 0.009)
    disc(k, 0.686, -0.092, 0.153, 0.036, 0.29, 'metal', 'y')
  } else each(6, (_, f) => jet(k, [2.44, 0.49, -5.36 + f * 0.34], [2.56, -0.201, -4.73 + f * 0.34], 0.105, 0.027, 10))
  const vial = k.moving('clear sample', -0.227, 1.318, 0.13)
  if (!air) {
    const r = outlet ? 0.055 : 0.034
    disc(vial, 0, 0.047, 0, r, 0.224, 'greenhouseGlass', 'y')
    disc(vial, 0, 0.029, 0, r - 0.006, 0.162, '#89c4cf', 'y')
    disc(vial, 0, 0.17, 0, r * 0.85, 0.034, outlet ? teal : 'ivory', 'y')
    each(5, i => vial.box(0, 0.041 + i * 0.018, r, 0.02, 0.002, 0.002, 'dark'))
    animate(k.ctx, 'sample inspection', (_, t) => { vial.parent.rotation.z = Math.sin(t * 2.391) * 0.148 })
  }
  return { hand: air ? handTool(k, [-0.203, 1.147, 0.191], 'meter') : () => vial.parent.position,
    support: [-0.21, 1.067, -0.178], gaze: air ? 0.636 : 0.172, center: [0.221, 0.894, -0.257], view: [0.598, 0.394, 1],
    target: air ? [0.678, -0.147, 0.041] : [-0.226, 1.399, 0.092], distance: air ? 2.09 : 0.788, angle: air ? [0.272, 0.847, 1] : [0.417, 0.233, 1] }
}

function mechanism(k, action) {
  const hoist = action === 'hoist', scraper = action === 'scraper', bridge = action === 'bridge'
  const color = hoist ? '#264e7a' : scraper ? '#477572' : '#407594'
  k.box(2.499, 0.028, -0.37, 5.51, 0.106, 1.394, 'rackGrille')
  rail(k, 2.49, -0.957, 5.551, '#ecb43a')
  k.box(0.793, 0.183, -0.174, 1.46, 0.213, 0.883, 'steel')
  k.truss([1.544, 0.14, -0.744], [6.448, 0.14, -0.744], 0.716, 6, 'steel', 0.048)
  motor(k, 0.434, 0.578, -0.134, 1.081, color)
  round(k, 1.305, 0.559, -0.137, 0.487, 0.638, 0.598, 0.057, color)
  if (hoist) {
    for (const x of [0.043, 2.153]) k.box(x, 0.915, -0.843, 0.108, 1.83, 0.16, '#355579')
    k.box(1.1, 1.781, -0.843, 2.296, 0.279, 0.16, '#355579')
    disc(k, 1.367, 0.731, 0.433, 0.313, 0.573, 'steel')
    each(14, (_, u) => { k.ring(1.367, 0.731, 0.421 + u * 0.51, 0.321, 0.321, 0.018, '#575d5b').rotation.x = halfPi })
    for (const z of [0.379, 0.628]) disc(k, 1.683, -0.134, z, 0.022, 1.746, 'dark', 'y')
    flange(k, 1.367, 0.731, 0.693, 0.372)
  } else {
    const turn = k.moving('scraper wheel', 1.321, 0.513, 0.395)
    wheel(turn, 0, 0, 0, 0.389, 'z', scraper ? '#3f575c' : rubber)
    animate(k.ctx, 'bridge drive', (_, t) => { turn.parent.rotation.z = -t * (bridge ? 0.144 : 0.266) })
    if (!k.ctx.onSite) {
      k.ring(4.89, 0.062, -1.345, 4.717, 4.717, 0.104, 'metal')
      k.ring(4.89, -0.307, -1.345, 4.822, 4.822, 0.429, 'concrete')
    }
    for (const x of [1.719, 2.577, 3.435, 4.293]) {
      k.rod([x, 0.255, -0.196], [x, -0.204, 0.834], 0.037, 'steel')
      k.rod([x, 0.031, 0.297], [x - 0.233, -0.196, 0.834], 0.024, 'steel')
      k.box(x, -0.188, 0.837, 0.847, 0.245, 0.033, '#446f79').rotation.y = -0.2
    }
  }
  const target = hoist ? [1.368, 0.589, 0.401] : scraper ? [1.28, 0.544, 0.397]
    : bridge ? [1.99, 0.349, -0.201] : [0.572, 0.554, -0.03]
  const angle = hoist ? [1.792, 0.925, 1] : scraper ? [-0.232, 0.279, 1]
    : bridge ? [-1.516, 0.832, 1] : [-0.76, 0.413, 1]
  return { pose: bridge ? 'stand' : 'kneel', x: -0.597, hand: handTool(k, [-0.136, bridge ? 1.023 : 0.721, 0.214], bridge ? 'tablet' : 'torch'),
    gaze: 0.546, target, angle, distance: bridge ? 3.495 : hoist ? 2.088 : 1.629,
    center: [bridge ? 0.979 : 0.398, bridge || hoist ? 0.863 : 0.665, 0], range: bridge ? 5.42 : 4.09,
    view: bridge ? [-0.694, 0.623, 1] : hoist ? [0.482, 0.398, 1] : [-0.071, 0.324, 1] }
}

function debris(k, action) {
  const outfall = action === 'outfall', inlet = action === 'screen'
  const rack = k.part('screen assembly', 0.742, 0.461, -0.513)
  rack.parent.rotation.x = -0.541
  for (const x of [-0.761, 0.761]) rack.box(x, 0, 0, 0.124, 2.361, 0.128, 'steel')
  each(33, (_, f) => rack.box(f * 1.398, 0, 0, 0.026, 2.262, 0.061, 'metal'))
  disc(rack, 0, 1.152, 0, 0.119, 1.704, 'steel', 'x')
  if (outfall) {
    for (const x of [0.106, 1.884]) k.box(x, 0.151, -2.06, 0.211, 1.616, 2.09, 'concrete')
    each(10, i => {
      const float = k.moving('boom floats', 0.111 + i * 0.321, -0.15, 0.613)
      disc(float, 0, 0, 0, 0.097, 0.307, i % 2 ? '#e89828' : enamel, 'x')
      animate(k.ctx, 'floating boom', (_, t) => { float.parent.position.y = -0.15 + Math.sin(i + t * 1.92) * 0.023 })
    })
  } else {
    const rake = rack.moving('rake')
    rake.box(0, 0, 0.041, 1.526, 0.052, 0.107, '#437588')
    each(18, (_, f) => rake.box(1.384 * f, 0.034, 0.122, 0.016, 0.084, 0.142, 'metal'))
    animate(k.ctx, 'screen rake', (_, t) => { rake.parent.position.y = 0.072 + Math.sin(t * 0.897) * 0.872 })
    motor(k, 0.486, 1.543, -1.15, 0.712, inlet ? '#527d78' : '#365780')
    if (!inlet) tufts(rack, 0, -0.473, 0.089, 5, 0.723, 0.126)
  }
  ripples(k, 0.497, -0.19, 0.226, 0.361)
  return { hand: handTool(k, [-0.215, 1.103, 0.276], 'tablet'), support: [-0.205, 1.116, 0.114],
    target: outfall ? [0.874, -0.018, 0.568] : inlet ? [0.608, 1.269, -0.918] : [0.691, 0.441, -0.362],
    center: [0.323, 0.832, 0.035], distance: outfall ? 1.621 : 2.013, angle: [0.367, 0.378, 1] }
}

export const waterActivities = {
  buoy, staff, drain: staff, reservoir: staff, skimmer: net, leaves: net, boardwalk: walkway, ring: walkway, bubbles: sample,
  clarity: sample, sample, scraper: mechanism, bridge: mechanism, hoist: mechanism, clarifier: mechanism,
  debris, screen: debris, outfall: debris,
}
