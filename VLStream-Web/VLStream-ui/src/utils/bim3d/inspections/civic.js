import * as THREE from 'three'
import { animate, each } from '../primitives/core.js'
import { DetailMesh } from '../primitives/detailMesh.js'
import { bench, cart, circle, cord, disc, enamel, halfPi, handTool, keys, label, panel, round, rubber, sides, teal, toolbox } from './tools.js'
import { person } from './people.js'
import { flower, leaf, noise, pot } from './nature.js'
import { handwheel } from './utilities.js'
import { crate, fruit } from './harvest.js'
import { shelving } from './interiors.js'

function paper(k, action) {
  const clerk = action === 'documents'
  bench(k, 0.091, -0.159, 0.87, 1.633, 0.771, 'timber')
  for (const x of [-0.789, 0.911]) {
    round(k, x, 0.448, 0.069, 0.491, 0.087, 0.492, 0.041, '#446b74')
    k.box(x, 0.202, 0.069, 0.334, 0.426, 0.364, '#445361')
    round(k, x + Math.sign(x) * 0.203, 0.733, 0.069, 0.088, 0.606, 0.474, 0.037, '#477880')
  }
  person(k, clerk ? 'visitor' : 'senior', { x: 0.909, z: 0.061, yaw: -1.604, lean: 0.211, gaze: 0.422, pose: 'sit',
    hand: [0.438, 0.831, -0.116], support: [0.406, 0.821, 0.25], phase: 1.485 })
  pot(k, 0.26, 0.774, -0.734, 0.192)
  if (clerk) {
    panel(k, -0.083, 1.089, -0.544, 0.503, 0.353).parent.rotation.y = -1.36
    disc(k, -0.071, 0.914, -0.511, 0.029, 0.311, 'steel', 'y')
    round(k, 0.068, 0.841, 0.014, 0.351, 0.127, 0.249, 0.03, enamel)
    k.box(0.063, 0.912, 0.014, 0.283, 0.018, 0.063, rubber)
    k.box(0.063, 0.937, 0.155, 0.237, 0.281, 0.009, '#f6f3ed').rotation.x = 1.389
    const form = k.moving('document', 0.075, 0.917, 0.012)
    form.box(0, 0.132, 0, 0.226, 0.278, 0.005, '#f4edde').rotation.x = -0.183
    animate(k.ctx, 'feed', (_, t) => { form.parent.scale.y = 0.729 + 0.268 * Math.sin(1.215 * t) })
    return { x: -0.791, z: 0.058, yaw: 1.638, pose: 'sit', lean: 0.442, hand: [-0.112, 0.879, 0.063],
      target: [0.044, 0.952, 0.044], distance: 0.808, angle: [-0.445, 0.797, 1], center: [0.011, 0.814, 0.031], range: 3.117 }
  }
  each(3, i => {
    const xx = i * 0.142 - 0.152
    k.box(xx, 0.781, 0.073, 0.141, 0.008, 0.258, '#eee6d7')
    k.box(xx, 0.787, 0.005, 0.112, 0.009, 0.069, ['#7bafaa', '#d29957', '#c66e55'][i])
    each(6, j => k.box(xx, 0.787, 0.064 + j * 0.019, j % 2 ? 0.099 : 0.075, 0.003, 0.005, '#738288'))
  })
  return { x: -0.791, z: 0.088, yaw: 1.688, pose: 'sit', lean: 0.41, hand: t => [-0.062, 0.832, 0.068 + 0.056 * Math.sin(t * 1.551)],
    target: [0.011, 0.795, 0.07], distance: 0.794, angle: [0.27, 1.708, 1], center: [0.078, 0.807, 0], range: 3.32 }
}

function archive(k) {
  for (const x of [0.532, 1.997]) {
    shelving(k, x, -0.292, 1.413, 'files', 2.241)
    k.box(x + 0.67, 1.113, 0.013, 0.156, 2.224, 0.171, '#63848a')
    handwheel(k, x + 0.658, 1.126, 0.157, 0.161, rubber)
    k.box(x, 0.012, -0.113, 1.512, 0.024, 0.124, 'steel')
  }
  const caseFile = k.moving('file box', -0.023, 1.318, 0)
  caseFile.box(0, 0, 0, 0.181, 0.309, 0.291, '#b58755')
  caseFile.box(0, 0.069, 0.149, 0.113, 0.066, 0.009, '#eae4cb')
  disc(caseFile, 0, -0.063, 0.149, 0.024, 0.012, rubber)
  animate(k.ctx, 'shelve file', (_, t) => { caseFile.parent.position.z = -0.063 + Math.sin(t * 1.35) * 0.131 })
  return { x: -0.599, hand: () => [-0.081, 1.274, caseFile.parent.position.z + 0.144], target: [0.297, 1.249, 0],
    angle: [0.312, 0.35, 1], distance: 1.676, view: [0.322, 0.306, 1] }
}

function bronze(k) {
  bench(k, 0.428, 0, 1.388, 0.873, 0.836, 'timber')
  round(k, 0.253, 0.881, 0, 0.751, 0.088, 0.671, 0.039, '#baa889')
  const item = new DetailMesh()
  const bronze = '#496858', rim = '#997f50'
  item.profile(bronze, [[0.165, 0.088, 0.088], [0.228, 0.185, 0.185], [0.313, 0.211, 0.211],
    [0.382, 0.2, 0.2], [0.428, 0.225, 0.225], [0.429, 0.209, 0.209], [0.311, 0.192, 0.192], [0.217, 0, 0]], 48, 0.008)
  circle(3, (a, b) => item.span(bronze, [a * 0.151, 0, b * 0.151], [a * 0.116, 0.219, b * 0.116], 0.023, 0.042))
  for (const y of [0.267, 0.366, 0.386, 0.429]) item.hoop(rim, [0, y, 0], y === 0.429 ? 0.219 : 0.204, 0.007)
  circle(24, (a, b, i, theta) => {
    item.oval(i % 3 ? '#6c8a70' : rim, [a * 0.209, 0.317, -b * 0.209], [0.012, 0.033, 0.018], 0, theta)
  })
  for (const s of sides) {
    for (const u of sides) item.span(bronze, [s * 0.201, 0.421, u * 0.042], [s * 0.209, 0.527, u * 0.042], 0.015)
    item.span(rim, [s * 0.209, 0.527, -0.055], [s * 0.209, 0.527, 0.055], 0.016)
  }
  item.mount(k.part('vessel', 0.247, 0.925, 0), 'ritual bronze')
  const brush = k.moving('brush', -0.163, 1.192, 0.258)
  brush.rod([-0.098, -0.031, 0.051], [0.148, 0.044, -0.085], 0.011, 'timber')
  brush.rod([0.148, 0.044, -0.085], [0.249, 0.054, -0.126], 0.017, '#ebc798')
  animate(k.ctx, 'dust', (_, t) => { brush.parent.position.y = 1.181 + Math.sin(t * 2.417) * 0.037 })
  return { x: -0.716, hand: () => brush.parent.position, gaze: 0.468,
    target: [0.204, 1.243, 0], distance: 0.942, angle: [-0.486, 0.317, 1], view: [-0.391, 0.337, 1] }
}

function sculpture(k) {
  k.box(0.617, 0.151, -0.215, 1.461, 0.302, 1.086, 'granite')
  k.box(0.617, 0.346, -0.215, 1.217, 0.092, 0.934, 'metal')
  const knot = new THREE.TorusKnotGeometry(0.521, 0.104, 196, 14, 2, 3)
  knot.scale(1, 1.261, 0.739).rotateX(-0.628).rotateY(0.449)
  knot.computeBoundingBox()
  k.mesh(knot, 'metal', 0.617, 0.382 - knot.boundingBox.min.y, -0.294)
  toolbox(k, -1.244, 0.067)
  round(k, 0.121, 0.423, 0.186, 0.437, 0.061, 0.066, 0.012, '#e0b349')
  disc(k, 0.119, 0.425, 0.188, 0.023, 0.076, rubber)
  disc(k, 0.119, 0.425, 0.228, 0.018, 0.012, '#bedd42')
  for (const s of sides) disc(k, 0.119 + s * 0.151, 0.426, 0.189, 0.022, 0.073, 'steel')
  return { x: -0.676, hand: [-0.064, 0.443, 0.198], lean: 0.586, pose: 'kneel', gaze: 0.73,
    target: [0.267, 0.432, 0.154], distance: 1.124, view: [-0.39, 0.281, 1] }
}

function flowers(k) {
  bench(k, 0.964, -0.053, 2.452, 0.812, 0.642, 'timber')
  each(5, i => {
    const x = 0.042 + i * 0.467, z = i % 2 ? -0.15 : 0.082
    k.cyl(x, 0.812, z, 0.172, 0.123, 0.343, 'metal', 28)
    k.ring(x, 0.981, z, 0.172, 0.172, 0.008, 'steel')
    disc(k, x, 0.983, z, 0.161, 0.007, '#44533b', 'y')
    const bouquet = new DetailMesh()
    each(15, j => {
      const r = 0.047 * Math.sqrt(j), a = 2.4 * j
      const point = [x + r * Math.cos(a), 1.386 - 0.893 * r + noise(j + i) * 0.092, z + r * Math.sin(a)]
      bouquet.span('#457344', [x + 0.018, 0.97, z], point, 0.004)
      for (const s of sides) leaf(bouquet, [point[0], point[1] - 0.126, point[2]], a + s * 0.627, 0.103, 0.035, 0.08, '#517b31')
      flower(bouquet, point, 0.049, ['#e89b94', '#e9b240', '#c65a66', '#f3e3b9', '#aa89ba'][i])
    })
    bouquet.mount(k, 'cut flowers')
  })
  return { x: -0.651, lean: 0.225, hand: t => [-0.074, 1.228, 0.181 + Math.sin(1.72 * t) * 0.046], support: [-0.133, 1.027, -0.044],
    target: [0.157, 1.211, 0.041], distance: 1.019, angle: [-0.191, 0.971, 1], view: [-0.646, 0.326, 1] }
}

function basketball(k) {
  const rack = cart(k, 0.672, 0, 1.614, 0.691, 0.759, 'steel')
  function ball(unit, x, y, z) {
    const group = unit.part('ball', x, y, z)
    group.oval(0, 0, 0, 0.121, 0.121, 0.121, '#ba5b30')
    for (const a of [0, 1.57]) group.ring(0, 0, 0, 0.121, 0.121, 0.0028, rubber).rotation.x = a
    for (const s of sides) group.ring(s * 0.073, 0, 0, 0.097, 0.097, 0.0026, rubber).rotation.z = halfPi
    group.parent.rotation.set(x * 2.452 + y, z * 2.862 + y * 0.671, y * 2.842 + x)
  }
  for (const h of [0.178, 0.761]) {
    each(6, (i, f) => {
      const x = f * 1.554
      if (i || h < 0.5) ball(rack, x, h + 0.122, 0.138)
      ball(rack, x, h + 0.122, -0.138)
    })
    for (const z of [-0.302, 0.302]) disc(rack, 0, h + 0.115, z, 0.014, 1.547, 'metal', 'x')
  }
  const held = k.moving('basketball')
  ball(held, 0, 0, 0)
  animate(k.ctx, 'stack', (_, t) => {
    const u = 0.5 + 0.5 * Math.sin(t * 1.327)
    held.parent.position.set(0.02 - 0.182 * u, 0.902 + u * 0.331, 0.128)
  })
  const grip = s => () => [held.parent.position.x - 0.043, held.parent.position.y + 0.014, 0.126 + s * 0.109]
  return { x: -0.598, lean: 0.312, hand: grip(1), support: grip(-1), gaze: 0.616,
    target: [0.131, 0.938, 0.05], distance: 1.309, angle: [0.467, 0.703, 1], view: [-0.46, 0.334, 1] }
}

function leather(k) {
  round(k, 0.686, 0.452, 0, 1.761, 0.906, 0.791, 0.054, 'timber')
  k.box(0.686, 0.921, 0, 1.839, 0.032, 0.838, 'guardGlass')
  for (const [i, color] of ['#975938', '#554337', '#bf9254'].entries()) {
    const bag = k.part('handbag', 0.083 + i * 0.562, 0.94, 0)
    round(bag, 0, 0.126, 0, 0.353, 0.256, 0.151, 0.029, color)
    round(bag, 0, 0.212, 0.074, 0.34, 0.093, 0.027, 0.013, color)
    for (const s of sides) {
      cord(bag, [[-0.093, 0.213, s * 0.074], [-0.061, 0.367, s * 0.049],
        [0.062, 0.367, s * 0.049], [0.093, 0.213, s * 0.074]], 0.009, color)
      for (const t of sides) disc(bag, 0.094 * t, 0.212, s * 0.083, 0.012, 0.021, '#e7bb70')
    }
    bag.box(0, 0.16, 0.094, 0.06, 0.031, 0.02, '#c5a163')
    each(28, (_, f) => bag.box(0.309 * f, 0.02, 0.076, 0.007, 0.0016, 0.001, '#ddbb93'))
  }
  return { x: -0.55, hand: [-0.096, 1.083, 0.039], support: [0.018, 1.279, -0.074],
    gaze: 0.473, target: [0.153, 1.139, 0.022], distance: 0.879, angle: [0.357, 0.196, 1] }
}

function market(k) {
  bench(k, 0.789, -0.043, 2.042, 0.853, 0.813, 'timber')
  for (const [i, kind] of ['greens', 'tomatoes', 'apples'].entries()) {
    crate(k, 0.603 + i * 0.474, 0.815, 0.01, 0.437, 0.613, 0.231, i % 2 ? '#a67741' : '#c1985b', kind)
  }
  round(k, 0.057, 0.877, 0, 0.434, 0.128, 0.41, 0.027, '#356864')
  round(k, 0.057, 0.964, 0, 0.402, 0.051, 0.389, 0.019, 'metal')
  disc(k, 0.207, 1.132, -0.223, 0.02, 0.619, 'metal', 'y')
  panel(k, 0.203, 1.387, -0.225, 0.296, 0.104)
  const tomatoes = new DetailMesh()
  circle(6, (a, b, i) => fruit(tomatoes, 'tomatoes', a * 0.118 + 0.057, 1.042, b * 0.118, i))
  fruit(tomatoes, 'tomatoes', 0.057, 1.059, 0, 6)
  tomatoes.mount(k, 'scale produce')
  const held = k.moving('pick tomato', -0.072, 1.197, 0.112)
  const red = new DetailMesh()
  fruit(red, 'tomatoes', 0.063, -0.013, 0, 3)
  red.mount(held, 'fresh tomato')
  animate(k.ctx, 'weigh', (_, t) => { held.parent.position.y = 1.243 + 0.083 * Math.sin(t * 1.831) })
  return { x: -0.644, hand: () => held.parent.position, gaze: 0.516,
    target: [0.108, 1.122, 0.064], distance: 0.922, angle: [0.663, 0.613, 1], view: [0.194, 0.369, 1] }
}

function register(k, action) {
  const books = action === 'books', water = action === 'cashier'
  bench(k, 0.756, 0, 1.883, 0.828, 0.913, books ? 'timber' : 'metal')
  k.box(0.754, 0.438, 0, 1.669, 0.866, 0.713, books ? 'timber' : teal)
  panel(k, 0.659, 1.328, -0.147, 0.511, 0.297).parent.rotation.y = -1.17
  disc(k, 0.721, 1.143, -0.141, 0.036, 0.451, rubber, 'y')
  keys(k, 0.409, 0.92, -0.036, 5, 7, 0.026)
  if (books) {
    const colors = ['#976837', '#336b6e', '#9e5044', '#ad9a60']
    const book = (kit, x, y, z, i) => {
      round(kit, x, y, z, 0.218, 0.048, 0.289, 0.007, colors[i])
      kit.box(x, y, z + 0.004, 0.208, 0.036, 0.282, '#e9ddc5')
      kit.box(x - 0.052, y + 0.024, z - 0.051, 0.028, 0.001, 0.106, '#d1b477')
    }
    for (const z of [0.2, -0.163]) each(4, i => book(k, 1.094 + i * 0.011, 0.939 + i * 0.051, z, i))
    const upright = k.part('returned book', 0.076, 1.068, 0)
    upright.parent.rotation.set(1.203, -0.56, 0, 'YXZ')
    book(upright, 0, 0, 0, 2)
    const mark = upright.part('book label', 0.045, 0.026, 0.085)
    mark.parent.rotation.x = -halfPi
    label(mark, 0, 0, 0, 0.092, 0.048)
  } else if (water) {
    for (const x of [0.012, 0.151, 1.071, 1.212, 1.353]) {
      disc(k, x, 1.039, 0.196, 0.054, 0.244, '#94c5db', 'y')
      disc(k, x, 1.023, 0.196, 0.056, 0.102, '#548bb2', 'y')
      k.cyl(x, 1.184, 0.196, 0.025, 0.054, 0.05, '#a6d9dc')
      disc(k, x, 1.231, 0.196, 0.029, 0.044, enamel, 'y')
      label(k, x, 1.038, 0.25, 0.058, 0.052)
    }
  } else {
    k.box(0.771, 0.938, 0.197, 1.813, 0.05, 0.38, rubber)
    each(3, i => {
      const x = 0.114 + 0.209 * i
      k.box(x, 1.121, 0.189, 0.169, 0.312, 0.152, [enamel, '#cc9153', '#549883'][i])
      k.box(x, 1.21, 0.193, 0.17, 0.061, 0.155, '#a64939')
      label(k, x, 1.063, 0.268, 0.131, 0.076)
    })
    crate(k, 1.258, 0.967, 0.167, 0.49, 0.398, 0.195, '#ab7d5d', 'apples')
  }
  return { x: -0.649, hand: handTool(k, [-0.174, 1.014, books ? 0.23 : 0.295], 'scanner', 0.027),
    support: books ? [0.006, 1.191, -0.081] : undefined, gaze: 0.628, lean: 0.256,
    target: [0.113, 1.087, 0.127], distance: books ? 0.831 : water ? 0.921 : 1.292, angle: [-0.38, 0.452, 1],
    view: books ? [0.593, 0.217, 1] : water ? [0.217, 0.37, 1] : [-0.538, 0.266, 1] }
}

export const civicActivities = {
  leaflets: paper, documents: paper, archive, books: register, bronze, sculpture, flowers, basketball, leather,
  produce: market, checkout: register, cashier: register,
}
