import * as THREE from 'three'
import { animate, each, TAU } from './core.js'
import { DetailMesh } from './detailMesh.js'

const boots = '#242d2c', canvas = '#3a4748', sleeve = '#436977', skin = '#bd835d', belt = '#272c29'
const uniform = '#e97626', straw = '#d3a85f'

function waders() {
  const lower = new DetailMesh()
  for (const s of [-1, 1]) {
    const x = s * 0.39, z = s * 0.18
    lower.profile('#161e1d', [[0, 0, 0, z + 0.1, x], [0.01, 0.163, 0.293, z + 0.1, x],
      [0.068, 0.169, 0.30, z + 0.1, x], [0.075, 0.16, 0.28, z + 0.1, x]])
    lower.profile(boots, [
      [0.069, 0.166, 0.296, z + 0.1, x], [0.155, 0.16, 0.267, z + 0.092, x],
      [0.201, 0.134, 0.166, z + 0.042, x], [0.29, 0.114, 0.131, z + 0.04, x],
      [0.53, 0.158, 0.164, z + 0.078, x * 0.95], [0.605, 0.162, 0.17, z + 0.09, x * 0.94],
    ], 22, 0.012)
    lower.hoop('#5c6052', [x * 0.94, 0.6, z + 0.09], 0.161, 0.018, 0.04)
    lower.profile(canvas, [
      [0.55, 0.131, 0.137, z + 0.095, x * 0.94], [0.64, 0.145, 0.152, z + 0.11, x * 0.94],
      [0.685, 0.183, 0.183, z + 0.128, x * 0.94], [0.74, 0.152, 0.161, z + 0.14, x * 0.93],
      [0.78, 0.169, 0.18, z + 0.145, x * 0.9], [0.859, 0.158, 0.18, z + 0.161, x * 0.89],
      [0.94, 0.157, 0.184, z + 0.14, x * 0.86], [1, 0.17, 0.176, z + 0.12, x * 0.84],
      [1.13, 0.178, 0.203, z * 0.65 + 0.1, x * 0.73], [1.41, 0.203, 0.241, z * 0.23, x * 0.55],
      [1.52, 0.188, 0.217, 0, x * 0.44],
    ], 22, 0.045)
  }
  lower.oval(canvas, [0, 1.51, -0.02], [0.385, 0.27, 0.285], 0, 0, 22)
  return lower
}

function jacket(body) {
  body.profile(sleeve, [
    [-0.04, 0.34, 0.245], [0.18, 0.354, 0.25, 0.094], [0.6, 0.393, 0.29, 0.33],
    [0.84, 0.454, 0.268, 0.49], [0.96, 0.38, 0.22, 0.55], [1.04, 0.17, 0.13, 0.604],
  ], 24, 0.029)
  body.profile(uniform, [
    [0.078, 0.386, 0.308, 0.045], [0.171, 0.397, 0.332, 0.088],
    [0.312, 0.381, 0.32, 0.162], [0.51, 0.411, 0.332, 0.279],
    [0.72, 0.433, 0.34, 0.395], [0.93, 0.415, 0.28, 0.511], [1.01, 0.36, 0.25, 0.556],
    [1.045, 0.155, 0.147, 0.586],
  ], 30, 0.018)
  for (const y of [0.18, 0.405]) {
    body.profile(belt, [[y - 0.043, 0.422, 0.36, y * 0.535], [y + 0.04, 0.422, 0.36, (y + 0.03) * 0.535]])
  }
  body.span(belt, [0, 0.078, 0.353], [0, 0.765, 0.754], 0.026)
  for (const s of [-1, 1]) {
    body.span('#e3dbbd', [s * 0.254, 0.576, 0.57], [s * 0.254, 0.831, 0.688], 0.061, 0.06)
    body.span('#dedfc6', [s * 0.254, 0.576, 0.044], [s * 0.254, 0.831, 0.19], 0.062)
    body.span('#394e53', [s * 0.184, 1.009, 0.68], [s * 0.026, 0.76, 0.753], 0.067, 0.018)
  }
}

function strawHat(body) {
  body.span('#995e3b', [0, 0.925, 0.546], [0, 1.114, 0.75], 0.138, 0.14)
  body.profile(skin, [
    [0.94, 0.066, 0.085, 0.92], [0.99, 0.132, 0.139, 0.884], [1.105, 0.181, 0.20, 0.855],
    [1.22, 0.184, 0.217, 0.837], [1.33, 0.174, 0.185, 0.8], [1.393, 0.109, 0.126, 0.787],
  ], 28)
  body.oval('#252725', [0, 1.225, 0.749], [0.193, 0.221, 0.189], 0, 0, 22)
  body.span(skin, [0, 1.174, 1.046], [0, 1.108, 1.08], 0.02, 0.034)
  body.oval('#804532', [0, 1.041, 1.035], [0.062, 0.008, 0.009])
  for (const s of [-1, 1]) {
    body.oval(skin, [s * 0.18, 1.13, 0.807], [0.038, 0.061, 0.043])
    body.span('#32231b', [s * 0.038, 1.188, 1.046], [s * 0.124, 1.184, 1.011], 0.013, 0.008)
    body.oval('#422f23', [s * 0.073, 1.156, 1.046], [0.032, 0.007, 0.008], 0, s * 0.46)
    body.span('#9d723f', [s * 0.212, 1.28, 0.868], [s * 0.067, 0.926, 0.866], 0.007)
  }
  const pitch = 0.24
  const point = (r, angle) => {
    const h = (0.58 - r) * 0.546, z = Math.cos(angle) * r
    return [Math.sin(angle) * r, 1.25 + h * Math.cos(pitch) - z * Math.sin(pitch),
      0.81 + h * Math.sin(pitch) + z * Math.cos(pitch)]
  }
  body.add(new THREE.ConeGeometry(0.579, 0.318, 48, 1, true).translate(0, 0.159, 0)
    .rotateX(pitch).translate(0, 1.25, 0.81), straw)
  each(14, i => {
    const r = 0.58 - 0.039 * i, h = (0.58 - r) * 0.546
    body.hoop(i === 0 ? '#885c30' : '#b98d4e', [0, 1.25 + h * Math.cos(pitch), 0.81 + h * Math.sin(pitch)],
      r, i === 0 ? 0.017 : 0.005, pitch)
  })
  each(42, i => body.span(i % 2 ? '#ebc780' : '#ab7c42', point(0.047, i * TAU / 42), point(0.58, i * TAU / 42), 0.004, 0.006, 4))
}

function landingNet(body, reach) {
  // Both grips and the rim follow one continuous pole, even on resized piers.
  const pole = t => [-0.47 + t * 0.31, 0.54 - t, 0.4 + t * 0.8]
  body.span('#815326', pole(-0.32), pole(reach), 0.043, 0.034, 14)
  body.span('#8c9c9c', pole(reach - 0.18), pole(reach + 0.04), 0.045, 0.044)
  for (const s of [-1, 1]) {
    const shoulder = [s * 0.405, 0.82, 0.479]
    const elbow = s > 0 ? [0.32, 0.316, 0.934] : [-0.566, 0.58, 0.014]
    const hand = pole(s > 0 ? 0.704 : -0.015)
    const cuff = elbow.map((v, i) => v * 0.8 + hand[i] * 0.2)
    body.oval(sleeve, shoulder, [0.162, 0.177, 0.195], 0, 0, 18)
    body.span(sleeve, shoulder, elbow, 0.177, 0.131, 16)
    body.oval(sleeve, elbow, [0.132, 0.138, 0.14])
    body.span('#597f89', elbow, cuff, 0.14, 0.146, 16)
    body.span(skin, cuff, hand, 0.108, 0.062, 16)
    body.oval(skin, hand, [0.093, 0.117, 0.089], -0.57)
    each(4, (_, f) => {
      const finger = pole((s > 0 ? 0.704 : -0.015) + f * 0.158)
      body.oval('#cc9067', [finger[0] - 0.056, finger[1], finger[2]], [0.04, 0.021, 0.058], -0.52)
    })
  }
  const [x, y, z] = pole(reach), center = [x + 0.14, y - 0.111, z + 0.487]
  const cord = (a, t) => {
    const radius = 0.509 * (1 - t * t * 0.96)
    return [center[0] + Math.sin(a) * radius, center[1] - Math.cos(a) * radius * 0.205 - t * 0.225,
      center[2] + Math.cos(a) * radius * 0.979]
  }
  body.hoop('#98a9a6', center, 0.51, 0.023, 0.206)
  for (const sign of [-1, 1]) body.span('#687779', pole(reach - 0.16), cord(Math.PI + sign * 0.58, 0), 0.014)
  each(28, i => {
    const a = TAU * i / 28
    for (const sign of [-1, 1]) {
      for (let j = 0; j < 6; j++) {
        const b = a + sign * j * TAU / 56
        body.span('#293c36', cord(b, j / 6), cord(b + sign * TAU / 56, (j + 1) / 6), 0.0045, 0.0045, 4)
      }
    }
  })
  return new THREE.Vector3(...center)
}

function basket(kit) {
  const trap = new DetailMesh()
  const point = (i, t) => {
    const r = 0.38 + 0.034 * Math.sin(t * Math.PI) - 0.17 * t * t
    return [Math.sin(i) * r, t * 0.82, Math.cos(i) * r]
  }
  each(24, i => {
    const a = TAU * i / 24
    for (let j = 0; j < 3; j++) trap.span('#916136', point(a, j / 3), point(a, (j + 1) / 3), 0.014)
  })
  each(14, i => trap.hoop(i % 3 ? '#c19860' : '#996733', [0, i * 0.82 / 13, 0],
    point(0, i / 13)[2], i % 3 ? 0.012 : 0.024))
  const mesh = trap.mount(kit, 'woven crab basket')
  mesh.position.set(-2.04, 0.08, 0.48)
}

export function pondKeeper(pier, drop, phase) {
  basket(pier)
  const lamp = pier.moving('inspection light', -2.8, 0, 0)
  lamp.cyl(0, 3.02, 0, 0.045, 0.045, 2.65, 'metal')
  lamp.rod([0, 4.32, 0], [-0.48, 4.32, 0.99], 0.046, 'steel')
  lamp.box(-0.48, 4.32, 1, 0.57, 0.135, 0.44, 'dark').rotation.x = -0.46
  lamp.box(-0.48, 4.25, 1.04, 0.49, 0.052, 0.37, 'lamp').rotation.x = -0.46
  const scale = pier.parent.scale.x
  const light = new THREE.PointLight('#ffe0af', 68 * scale * scale, 14 * scale, 2)
  light.position.set(-0.48, 4.14, 1.2)
  lamp.parent.add(light)
  const person = pier.moving('pond keeper', -1.77, 0.08, 1.8)
  waders().mount(person, 'rubber boots and waders')
  const torso = new DetailMesh()
  jacket(torso)
  strawHat(torso)
  const reach = drop + 1.95
  const rim = landingNet(torso, reach)
  const upper = torso.mount(person, 'net inspection')
  upper.position.y = 1.53
  const waves = new THREE.InstancedMesh(new THREE.RingGeometry(0.992, 1, 72).rotateX(-Math.PI / 2), pier.mats.netRipple, 3)
  waves.name = 'net ripples'
  waves.renderOrder = 2
  person.parent.add(waves)
  const center = new THREE.Vector3(), matrix = new THREE.Matrix4()
  const waveOrigins = [new THREE.Vector3(), new THREE.Vector3(), new THREE.Vector3()]
  const period = TAU / 0.94
  const inspect = (_, time) => {
    light.visible = pier.ctx.themeId === 'night'
    const t = time + phase
    upper.rotation.set(-0.055 + 0.102 * Math.cos(t * 0.94), -0.58 + 0.105 * Math.sin(t * 0.94), 0, 'YXZ')
    center.copy(rim).applyEuler(upper.rotation).add(upper.position)
    const level = -drop - 0.08
    for (let i = 0; i < waves.count; i++) {
      const age = (t + period + 0.75 - i * 0.54) % period
      const origin = waveOrigins[i]
      if (age < 0.15 || origin.z === 0) origin.copy(center)
      const radius = age < 2.85 ? 0.42 + age * 0.43 : 0
      matrix.makeScale(radius, 1, radius * 0.92).setPosition(origin.x, level + 0.009, origin.z)
      waves.setMatrixAt(i, matrix)
    }
    waves.instanceMatrix.needsUpdate = true
  }
  inspect(0, 0)
  animate(pier.ctx, 'pond-inspection', inspect)
}
