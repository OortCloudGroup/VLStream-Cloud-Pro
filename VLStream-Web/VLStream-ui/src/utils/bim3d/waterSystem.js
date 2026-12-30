import * as THREE from 'three'
import { Water } from 'three/addons/objects/Water.js'
import { applyShallows, loadOfflineTexture, waterColors } from './materials.js'

const reflecting = new WeakSet()
const sunColors = { day: '#fff5e4', night: '#9ec5ff', blueprint: '#b7d4ff' }

export function syncWaterTheme(water, themeId, sunDir) {
  const uniforms = water.material.uniforms
  if (!water.isWater || !uniforms) return
  uniforms.waterColor.value.set(waterColors[themeId])
  uniforms.sunColor.value.set(sunColors[themeId])
  if (sunDir) uniforms.sunDirection.value.copy(sunDir).normalize()
}

export function disposeWater(water) {
  water.userData.onDispose?.()
  if (!water.userData.geometryDisposed) {
    water.geometry.dispose()
    water.userData.geometryDisposed = true
  }
}

export function createRealisticWater({ x, y, z, w, d, round = false, themeId = 'night', ctx, shallow }) {
  const geometry = round ? new THREE.CircleGeometry(1, 64).scale(w / 2, d / 2, 1) : new THREE.PlaneGeometry(w, d)
  if (shallow) {
    const vertices = geometry.attributes.position
    const shoal = new THREE.BufferAttribute(new Float32Array(vertices.count * 2), 2)
    for (let i = 0; i < vertices.count; i++) {
      shoal.setXY(i, vertices.getX(i) - shallow.x, -vertices.getY(i) - shallow.z)
    }
    geometry.setAttribute('shoal', shoal)
  }
  const fallback = shallow ? ctx.mats.pondWater : ctx.mats.water
  // Near the water line the overview's long waves would span the whole frame.
  const scale = ctx.waterScale ?? 1
  let water, animate
  if (
    ctx.enableReflectiveWater === true &&
    typeof document !== 'undefined' &&
    typeof Image !== 'undefined' &&
    typeof WebGL2RenderingContext !== 'undefined'
  ) {
    water = new Water(geometry, {
      textureWidth: ctx.quality === 'low' ? 320 : 512,
      textureHeight: ctx.quality === 'low' ? 320 : 512,
      distortionScale: 3.4 / scale,
      alpha: 0.96,
      fog: true,
      waterNormals: fallback.normalMap,
      clipBias: 0.003,
    })
    const shader = water.material,
      target = shader.uniforms.mirrorSampler?.value?.renderTarget
    shader.transparent = true
    shader.uniforms.size.value = scale
    if (shallow) {
      shader.onBeforeCompile = applyShallows
      shader.depthWrite = false
    }
    const mirror = water.onBeforeRender
    let released = false, lastTime = -Infinity
    const lastView = new THREE.Matrix4(), lastProjection = new THREE.Matrix4()
    water.onBeforeRender = function (renderer, scene, camera) {
      if (released || this.material === fallback || !shader.uniforms.normalSampler.value || reflecting.has(renderer)) return
      const now = performance.now()
      // Animated normals keep moving between captures of a stationary view.
      if (now - lastTime < 200 && lastView.equals(camera.matrixWorld) && lastProjection.equals(camera.projectionMatrix)) return
      reflecting.add(renderer)
      try {
        mirror.call(this, renderer, scene, camera)
        lastView.copy(camera.matrixWorld)
        lastProjection.copy(camera.projectionMatrix)
        lastTime = now
      } finally {
        reflecting.delete(renderer)
      }
    }
    water.userData.setReflectionActive = (active, theme, sun) => {
      if (released || active === (water.material === shader)) return
      water.material = active ? shader : fallback
      if (active) {
        lastTime = -Infinity
        syncWaterTheme(water, theme, sun)
      }
    }
    const release = () => {
      if (released) return
      released = true
      target?.dispose?.()
      shader.dispose()
      water.material = fallback
      water.onBeforeRender = THREE.Object3D.prototype.onBeforeRender
    }
    water.userData.onDispose = water.userData.disableReflection = release
    loadOfflineTexture(
      'waternormals.jpg',
      (texture) => {
        if (!released) shader.uniforms.normalSampler.value = texture
      },
      release,
    )
    syncWaterTheme(water, themeId, ctx.sunDir)
    animate = (delta, time) => {
      if (!released && water.material === shader) shader.uniforms.time.value += delta * 0.55
      else fallback.map?.offset.set((time * 0.017) % 1, (time * 0.009) % 1)
    }
  } else {
    water = new THREE.Mesh(geometry, fallback)
    animate = (_, time) => fallback.map?.offset.set((time * 0.017) % 1, (time * 0.009) % 1)
  }
  const uv = geometry.attributes.uv
  for (let index = 0; index < uv.count; index++) uv.setXY(index, (uv.getX(index) * w * scale) / 14, (uv.getY(index) * d * scale) / 14)
  water.position.set(x, y, z)
  water.rotation.x = -Math.PI / 2
  water.receiveShadow = true
  water.name = 'water'
  water.userData.keep = true
  water.userData.moving = true
  animate.kind = 'water-ripple'
  ctx.addAnimator?.(animate)
  return water
}
