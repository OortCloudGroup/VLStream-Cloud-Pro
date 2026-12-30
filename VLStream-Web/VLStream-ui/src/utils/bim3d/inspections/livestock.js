import * as THREE from 'three'
import { animate, each, TAU } from '../primitives/core.js'
import { DetailMesh } from '../primitives/detailMesh.js'
import { disc, orange, sides, teal, warm } from './tools.js'
import { noise, particles, ripples } from './nature.js'

const hide = '#ece9d9', black = '#252627'
function eye(mesh, x, y, z, r) {
  mesh.oval('#211913', [x, y, z], [r * 0.83, r, r])
  mesh.oval('#e2e1d7', [x - r * 0.46, y + r * 0.34, z + Math.sign(z) * r * 0.68], [r * 0.18, r * 0.18, r * 0.18])
}

function dairyCoat(body, trunk, phase) {
  // A flatter spine and independent shoulder, rib cage and hindquarter.
  // Sample the markings in three dimensions to avoid a seam down the back.
  const p = trunk.attributes.position
  for (let i = 0; i < p.count; i++) {
    const u = p.getX(i), v = p.getY(i), w = p.getZ(i)
    const x = 1.27 + 0.91 * u * (1.31 - 0.31 * u * u)
    const flank = 1 - 0.146 * Math.exp(-((u - 0.23) ** 2) * 38)
    const y = 1.079 + v * (v > 0 ? 0.4 : 0.476) + 0.097 * u * u + 0.024 * Math.sin(u * 8)
    p.setXYZ(i, x, y, w * 0.369 * flank)
  }
  body.add(trunk, hide)
  for (let i = 0; i < body.positions.length; i += 3) {
    const x = body.positions[i], y = body.positions[i + 1], z = body.positions[i + 2]
    const a = Math.cos(6.18 * x + 4 * z + phase) + 0.83 * Math.cos(y * 8.26 - z * 8.4 + 3.19 * x + phase)
    const b = 0.58 * Math.sin(11.34 * x - 7.9 * y + phase * 2.1) + 0.27 * Math.sin(17 * z + 13 * y + x * 19)
    if (a + b + 0.68 * Math.sin(phase) + y * 0.7 > 0.77) {
      body.colors[i] = body.colors[i + 1] = body.colors[i + 2] = 0.019
    }
  }
}

function herdAnimal(k, cow, z, phase, size) {
  const animal = k.moving(cow ? 'Holstein' : 'pig', 0.26 + 0.048 * Math.sin(phase), 0, z)
  animal.parent.rotation.y = 0.067 * Math.cos(phase * 1.48)
  animal.parent.scale.setScalar(size)
  const coat = cow ? hide : phase === 0 ? '#e7ae98' : '#d49887'
  const body = new DetailMesh(), face = new DetailMesh()
  const hips = cow ? 1.051 : 0.484
  const length = cow ? 1.88 : 1.093
  const width = cow ? 0.343 : 0.229
  if (cow) {
    dairyCoat(body, new THREE.SphereGeometry(1, 60, 36), phase)
    body.oval('#da9a87', [1.613, 0.682, 0], [0.237, 0.151, 0.196])
    for (const s of sides) for (const v of sides) body.span('#b17a70', [1.625 + s * 0.089, 0.6, v * 0.089], [1.625 + s * 0.096, 0.485, v * 0.089], 0.023, 0.016)
  } else body.oval(coat, [length * 0.667, hips, 0], [length * 0.498, width * 1.15, width], 0, 0, 40)
  for (const s of sides) for (const rear of [false, true]) {
    const x = length * (rear ? 0.968 : 0.362) + (0.06 + 0.061 * Math.sin(phase)) * s, a = width * 0.56 * s
    const knee = [x + (rear ? 0.116 : -0.018), hips * 0.44, a]
    const ankle = [x + (rear ? -0.019 : 0.037), 0.081, a]
    body.span(cow && rear ? black : coat, [x, hips, a], knee, width * 0.398, width * 0.195, 12)
    body.oval(coat, knee, [0.082, 0.093, 0.067])
    body.span(coat, knee, ankle, width * 0.189, width * 0.141, 12)
    for (const t of sides) body.oval(cow ? '#544c40' : '#b48070', [ankle[0] - 0.026, 0.058, a + t * 0.025], [0.073, 0.057, 0.034])
  }
  if (cow) {
    body.span(black, [0.657, 1.16, 0], [0.188, 0.946, 0], 0.304, 0.159, 18)
    body.span('#8a5b34', [0.304, 0.961, 0], [0.375, 0.986, 0], 0.21, 0.217, 20)
    face.oval(hide, [-0.134, -0.102, 0], [0.216, 0.25, 0.179], 0, 0, 22)
    face.span(hide, [-0.162, -0.106, 0], [-0.329, -0.326, 0], 0.171, 0.117, 18)
    face.oval('#c99083', [-0.342, -0.325, 0], [0.104, 0.095, 0.143], 0, 0, 18)
    face.oval('#654837', [-0.326, -0.404, 0], [0.082, 0.008, 0.097])
    for (const s of sides) {
      face.oval(black, [-0.158, -0.064, s * 0.144], [0.121 + 0.039 * Math.sin(phase * s), 0.142 + 0.048 * Math.cos(phase), 0.049])
      eye(face, -0.223, -0.071, s * 0.184, 0.031)
      face.oval('#4b322c', [-0.433, -0.317, s * 0.063], [0.019, 0.024, 0.032])
      face.oval(black, [-0.018, 0.074, s * 0.251], [0.066, 0.039, 0.139], -s * 0.214)
      face.box('#edbd48', [-0.059, 0.014, s * 0.298], [0.014, 0.089, 0.067])
    }
    body.span(black, [2.086, 1.148, 0], [2.265, 0.466, -0.045], 0.037, 0.019)
    body.oval('#624936', [2.26, 0.391, -0.045], [0.049, 0.143, 0.045])
  } else {
    face.oval(coat, [0.038, -0.021, 0], [0.231, 0.196, 0.185], 0, 0, 20)
    face.span(coat, [-0.037, -0.051, 0], [-0.218, -0.125, 0], 0.149, 0.079, 16)
    face.oval('#cb807c', [-0.218, -0.125, 0], [0.042, 0.069, 0.087], 0, 0, 18)
    for (const s of sides) {
      face.oval('#5d3532', [-0.256, -0.123, s * 0.032], [0.008, 0.021, 0.014])
      eye(face, -0.116, 0.002, s * 0.124, 0.018)
      face.span('#ce837d', [0.062, 0.103, s * 0.093], [-0.036, 0.245, s * 0.191], 0.082, 0.008, 10)
      face.oval('#b76d6c', [-0.016, 0.156, s * 0.142], [0.028, 0.069, 0.042], -s * 0.55)
    }
    each(19, i => {
      const at = j => [1.217 + 0.004 * j, 0.515 + 0.045 * Math.sin(j * 0.59), 0.037 * Math.cos(j * 0.59)]
      body.span('#c97f76', at(i), at(i + 1), 0.009)
    })
  }
  body.mount(animal, 'body and hooves')
  const muzzle = face.mount(animal, 'feeding head')
  muzzle.position.set(cow ? 0.187 : 0.231, cow ? 0.925 : 0.468, 0)
  animate(k.ctx, cow ? 'ruminating' : 'feeding', (_, t) => {
    const lift = Math.max(0, Math.sin(0.674 * t + phase * 2.63)) ** 7
    muzzle.rotation.z = 0.112 + 0.125 * Math.sin(t * 1.6 + phase) - (cow ? 0.63 : 0.27) * lift
    muzzle.rotation.y = (0.112 + lift * 0.27) * Math.sin(t + phase)
    muzzle.position.y = (cow ? 0.926 : 0.479) + Math.cos(t * 3.6 + phase) * 0.013 + (cow ? 0.111 : 0.048) * lift
  })
}

function pasture(k, action) {
  const cow = action === 'cows'
  const top = cow ? 0.37 : 0.246
  const feed = new DetailMesh()
  k.box(0.183, top / 2, -0.582, 0.547, top, 5.34, cow ? 'concrete' : 'steel')
  for (const s of sides) k.box(0.183 + s * 0.269, top, -0.582, 0.027, 0.114, 5.35, 'metal')
  k.box(2.76, 0.009, -0.51, 4.5, 0.017, 7, 'soil')
  each(cow ? 1180 : 650, i => {
    const x = noise(i) * 0.449 - 0.046, y = top + 0.038 * noise(i * 7), z = noise(i * 0.53) * 5.18 - 3.166
    if (cow) feed.span(i % 2 ? '#b5a151' : '#7b8041', [x, y, z], [x + 0.023, y + noise(i * 0.16) * 0.081, z + 0.057], 0.006, 0.004, 4)
    else feed.oval(i % 2 ? '#b48247' : '#c49e68', [x, y, z], [0.019, 0.014, 0.019], 0, 0, 5)
  })
  feed.mount(k, 'fresh feed')
  const h = cow ? 1.54 : 0.876, step = cow ? 1.097 : 0.797
  for (let i = -3; i <= 1; i++) {
    const z = i * step
    herdAnimal(k, cow, z, i * 1.63, 0.917 + 0.077 * Math.cos(i * 2.2))
    disc(k, 0.713, h / 2, z - 0.491 * step, 0.028, h, 'metal', 'y')
  }
  disc(k, 0.713, h, -1, 0.035, 6.46, 'steel')
  const rake = k.moving(cow ? 'forage fork' : 'feed scoop', -0.126, cow ? 0.92 : 0.75, 0.24)
  const end = cow ? [0.351, -0.492, 0] : [0.26, -0.271, 0]
  if (cow) {
    rake.rod([-0.398, 0.558, 0], end, 0.021, 'timber')
    disc(rake, end[0], end[1], 0, 0.017, 0.352, 'metal')
    each(7, (_, u) => rake.rod([end[0], end[1], u * 0.334], [0.271, -0.54, u * 0.334], 0.008, 'steel'))
  } else {
    rake.rod([-0.162, 0.17, 0], end, 0.018, 'timber')
    rake.cyl(0.264, -0.281, 0, 0.084, 0.061, 0.116, teal).rotation.z = -1.12
    particles(k, 'feed grain', 45, 0.008, '#c7a066', (p, t, a, b) => {
      p.set(0.185 + (a - 0.5) * 0.096, 0.439 - t * t * 0.201, 0.24 + (b - 0.5) * 0.121)
      return 1
    }, 2.4)
  }
  animate(k.ctx, 'feed handling', (_, t) => { rake.parent.rotation.z = 0.049 * Math.cos(t * 2.4) })
  return { x: -0.691, hand: () => rake.parent.position, support: cow ? [-0.37, 1.26, 0.24] : [-0.36, 0.971, 0.242],
    lean: cow ? 0.243 : 0.51, gaze: 0.74, center: [0.416, 0.945, 0], view: [-0.75, 0.31, 1], range: 4.57,
    target: cow ? [0.311, 0.749, 0.065] : [0.403, 0.458, 0.09], distance: cow ? 2.21 : 1.51,
    angle: [-0.734, 0.429, 0.648] }
}

function hen(k, x, y, z, phase) {
  const body = new DetailMesh(), head = new DetailMesh()
  const feather = phase % 2 ? '#a64f20' : '#bf672d'
  body.oval(feather, [0, 0.192, 0], [0.216, 0.163, 0.136], 0, 0, 18)
  for (const s of sides) {
    body.span(warm, [0, 0.161, s * 0.056], [0, 0.021, s * 0.056], 0.014, 0.009)
    for (const i of [-1, 0, 1]) body.span(warm, [0, 0.021, s * 0.056], [-0.057, 0.009, s * 0.056 + i * 0.031], 0.008, 0.004)
    body.oval('#92431c', [0.044, 0.21, s * 0.108], [0.14, 0.099, 0.046])
    each(7, i => body.span(i % 2 ? feather : '#cf804b', [0.005, 0.25 - i * 0.012, s * 0.142], [0.136, 0.19 - i * 0.008, s * 0.138], 0.016, 0.008))
    head.oval('#b02e23', [-0.107, -0.048, s * 0.016], [0.025, 0.044, 0.018])
    eye(head, -0.094, 0.015, s * 0.064, 0.012)
    body.span('#67341f', [0.119, 0.24, 0], [0.261, 0.379, s * 0.068], 0.064, 0.022)
  }
  head.span(feather, [0.039, -0.118, 0], [-0.062, 0, 0], 0.098, 0.065, 14)
  head.oval(feather, [-0.072, 0.009, 0], [0.091, 0.083, 0.069])
  head.span('#eab450', [-0.146, -0.006, 0], [-0.211, -0.017, 0], 0.026, 0.003)
  each(5, i => head.oval('#bf2924', [-0.126 + i * 0.027, 0.084 + Math.sin(i * 0.79) * 0.013, 0], [0.021, 0.031, 0.015]))
  const bird = k.moving('layer hen', x, y, z)
  body.mount(bird, 'hen plumage')
  const neck = head.mount(bird, 'comb and beak')
  neck.position.set(-0.126, 0.361, 0)
  animate(k.ctx, 'pecking', (_, t) => {
    neck.rotation.z = Math.pow(0.5 + Math.sin(phase + t * 2.87) * 0.5, 2) * 0.893
    neck.rotation.y = 0.187 * Math.cos(t * 2.14 + phase)
  })
}

function hens(k) {
  k.box(0.972, 0.335, -0.419, 1.072, 0.675, 4.48, 'timber')
  for (let i = -3; i <= 3; i++) {
    hen(k, 0.701, 0.677, i * 0.462, i + 4)
    disc(k, 0.424, 1.028, i * 0.462 + 0.23, 0.009, 0.764, 'metal', 'y')
  }
  for (const y of [0.7, 1.41]) disc(k, 0.424, y, -0.268, 0.016, 4.61, 'metal')
  k.box(0.113, 0.797, 0, 0.439, 0.109, 4.76, 'steel')
  k.box(0.113, 0.851, 0, 0.388, 0.014, 4.74, '#78988e')
  for (const s of sides) for (const z of sides) k.box(0.111 + s * 0.185, 0.369, z * 1.89, 0.031, 0.74, 0.041, 'metal')
  const row = k.moving('collection belt')
  each(28, (i, f) => {
    row.oval(0.108, 0.887, f * 4.244, 0.037, 0.031, 0.028, i % 2 ? '#e8c09a' : '#dbc3ae').rotation.z = 0.42
  })
  animate(k.ctx, 'egg conveyor', (_, t) => { row.parent.position.z = (t % 1 - 0.5) * 4.244 / 28 })
  const tray = k.moving('egg tray', -0.284, 1.018, -0.046)
  tray.box(0, 0, 0, 0.272, 0.021, 0.388, '#acaa91')
  each(4, (i, f) => each(5, (j, v) => {
    tray.cyl(f * 0.268, 0.019, v * 0.373, 0.033, 0.025, 0.029, '#8e9482', 10)
    if (j < 4) tray.oval(f * 0.268, 0.044, v * 0.373, 0.027, 0.039, 0.027, '#dbac82')
  }))
  return { hand: [-0.252, 1.016, 0.156], support: [-0.248, 1.016, -0.24], z: -0.024, view: [-0.139, 0.378, 1],
    target: [0.203, 0.934, 0.006], angle: [0.026, 0.585, 1], distance: 1.45 }
}

function swim(k, count, center, radii) {
  const fish = []
  each(count, i => {
    const color = i % 4 === 1 ? '#a09464' : i % 3 === 2 ? '#8c9d90' : '#82969a'
    const scale = 0.81 + noise(i) * 0.317
    const member = k.moving('carp')
    const body = new DetailMesh(), tail = new DetailMesh()
    body.oval(color, [0, 0, 0], [0.166, 0.072, 0.048], 0, 0, 18)
    body.oval('#4a655d', [-0.004, 0.039, 0], [0.13, 0.037, 0.034], 0, 0, 16)
    body.oval('#596b62', [-0.016, 0.067, 0], [0.071, 0.034, 0.005])
    body.oval('#b6b8a4', [-0.021, -0.041, 0], [0.106, 0.034, 0.037])
    for (const s of sides) {
      eye(body, 0.114, 0.014, s * 0.035, 0.009)
      body.span('#a7895c', [0.046, 0.005, s * 0.035], [-0.011, -0.033, s * 0.08], 0.017, 0.006)
      tail.span('#927752', [0, 0, 0], [-0.077, 0.063 * s, 0], 0.019, 0.007)
      each(5, j => tail.span('#867859', [0, 0, 0], [-0.071 + j * 0.004, 0.012 * j * s, 0], 0.011, 0.008))
    }
    body.mount(member, 'silvery scales', k.mats.wetShell)
    const fin = tail.mount(member, 'caudal fin', k.mats.wetShell)
    fin.position.x = -0.14
    member.parent.scale.setScalar(scale)
    fish.push({ group: member.parent, fin, angle: i * 2.39, radius: 0.29 + noise(i + 1) * 0.67, speed: 0.31 + 0.16 * noise(i * 2) })
  })
  animate(k.ctx, 'school of fish', (_, t) => {
    for (const { group, fin, angle, radius, speed } of fish) {
      const theta = angle + t * speed
      const x = Math.cos(theta) * radii[0], z = Math.sin(theta) * radii[1]
      group.position.set(center[0] + radius * x, center[1] + Math.cos(theta * 3 + angle) * 0.078, center[2] + radius * z)
      group.rotation.y = Math.atan2(-Math.cos(theta) * radii[1], -Math.sin(theta) * radii[0])
      fin.rotation.y = 0.46 * Math.sin(t * 8 + angle)
    }
  })
}

function fish(k, action) {
  const pond = action === 'carp'
  let hand, support
  if (pond) {
    swim(k, 17, [1.034, -0.381, 0.073], [0.931, 1.21])
    ripples(k, 0.862, -0.19, 0, 0.664)
    const cup = k.moving('feed cup', -0.049, 1.059, 0.249)
    cup.cyl(0.094, 0, 0, 0.088, 0.068, 0.191, orange)
    cup.parent.rotation.z = -1.23
    particles(k, 'falling pellets', 81, 0.0094, '#c68b4a', (p, t, a, b) => {
      p.set(0.047 + t * (0.55 + a * 0.537), 0.959 + t * 0.364 - 1.526 * t * t, 0.25 + (b - 0.5) * 0.721 * t)
      return 1
    }, 1.83)
    animate(k.ctx, 'offer feed', (_, t) => { cup.parent.rotation.z = -1.29 + Math.cos(t * 2) * 0.26 })
    hand = () => cup.parent.position
    k.cyl(-1.34, 0.237, 0.079, 0.211, 0.18, 0.471, teal)
    disc(k, -1.34, 0.474, 0.079, 0.201, 0.022, '#a67b45', 'y')
  } else {
    each(k.ctx.onSite ? 1 : 4, i => {
      const x = i === 0 ? 1.34 : (i - 2) * 3.71, z = i === 0 ? 0 : -3.7
      const side = k.mesh(new THREE.CylinderGeometry(1.436, 1.436, 0.819, 64, 1, true), teal, x, 0.41, z)
      side.userData.keep = true
      k.ring(x, 0.818, z, 1.437, 1.437, 0.044, '#5aacb1')
      k.ring(x, 0.292, z, 1.439, 1.439, 0.017, 'metal')
      disc(k, x, 0.194, z, 1.431, 0.032, '#458782', 'y', 56)
      if (!i) k.water(x, 0.755, z, 2.864, 2.864, true, { x: 0, z: 0 })
      else disc(k, x, 0.745, z, 1.432, 0.035, 'water', 'y', 48)
    })
    swim(k, 14, [1.205, 0.534, 0], [1.034, 1.124])
    ripples(k, 0.537, 0.755, 0, 0.396)
    const net = k.moving('fish net', -0.147, 1.122, 0.18)
    net.rod([-0.284, 0.151, 0], [0.462, -0.319, 0], 0.018, 'metal')
    net.ring(0.692, -0.353, 0, 0.247, 0.221, 0.012, 'steel')
    each(24, i => net.rod([0.691 + Math.sin(i * TAU / 24) * 0.247, -0.354, Math.cos(i * TAU / 24) * 0.22], [0.701, -0.492, 0], 0.002, '#233630'))
    animate(k.ctx, 'scoop net', (_, t) => { net.parent.rotation.y = Math.sin(t) * 0.315 })
    hand = () => net.parent.position
    support = [-0.392, 1.254, 0.136]
  }
  return { hand, support, lean: 0.28, gaze: 0.709, center: [0.361, 0.787, 0], view: [0.215, 0.567, 1], range: 4.52,
    target: [1.065, pond ? -0.289 : 0.646, 0.041], angle: [0.24, 1.364, 0.73], distance: 2.56 }
}

export const farmActivities = { pigs: pasture, cows: pasture, hens, fish, carp: fish }
