import * as THREE from 'three'
import { Water } from 'three/addons/objects/Water.js'
import { loadOfflineTexture, waterColors } from './materials.js'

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

export function createRealisticWater({ x, y, z, w, d, round = false, themeId = 'night', ctx }) {
  const geometry = round ? new THREE.CircleGeometry(1, 64).scale(w / 2, d / 2, 1) : new THREE.PlaneGeometry(w, d)
  const fallback = ctx.mats.water
  let water, animate
  if (
    ctx.enableReflectiveWater === true &&
    typeof document !== 'undefined' &&
    typeof Image !== 'undefined' &&
    typeof WebGL2RenderingContext !== 'undefined'
  ) {
    water = new Water(geometry, {
      textureWidth: 512,
      textureHeight: 512,
      distortionScale: 3.4,
      alpha: 0.96,
      fog: true,
      waterNormals: fallback.normalMap,
      clipBias: 0.003,
    })
    const shader = water.material,
      target = shader.uniforms.mirrorSampler?.value?.renderTarget
    shader.transparent = true
    const mirror = water.onBeforeRender
    let released = false
    water.onBeforeRender = function (renderer, scene, camera) {
      if (released || !shader.uniforms.normalSampler.value || reflecting.has(renderer)) return
      reflecting.add(renderer)
      try {
        mirror.call(this, renderer, scene, camera)
      } finally {
        reflecting.delete(renderer)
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
    animate = (delta) => {
      if (!released) shader.uniforms.time.value += delta * 0.55
    }
  } else {
    water = new THREE.Mesh(geometry, fallback)
    animate = (_, time) => fallback.map?.offset.set((time * 0.017) % 1, (time * 0.009) % 1)
  }
  const uv = geometry.attributes.uv
  for (let index = 0; index < uv.count; index++) uv.setXY(index, (uv.getX(index) * w) / 14, (uv.getY(index) * d) / 14)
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
