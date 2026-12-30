import * as THREE from 'three'
import { BIM_THEMES, getBimTemplateById } from '../bimTemplateCatalog.mjs'
import { createMaterialLibrary } from './materials.js'
import { buildSceneFromTemplate } from './sceneBuilder.js'
import { createWorldAtmosphere } from './environment.js'
import { createContactLighting } from './contactLighting.js'
import { applyLighting, configureSun, measureOverview } from './siteView.js'

const WIDTH = 480, HEIGHT = 288
const keyFor = (id, theme = 'night') => `${id}:${theme}`
const nextFrame = callback => typeof requestAnimationFrame === 'function'
  ? requestAnimationFrame(callback) : setTimeout(callback, 0)

function createStage(renderer, quality) {
  const scene = new THREE.Scene(), hemi = new THREE.HemisphereLight(), sun = new THREE.DirectionalLight()
  const sky = createWorldAtmosphere({ scene, renderer, quality })
  const lighting = quality === 'high' && renderer.isWebGLRenderer ? createContactLighting(renderer, scene) : null
  if (lighting) lighting.resize(renderer.domElement.width, renderer.domElement.height)
  configureSun(sun, quality === 'high' ? 2048 : 1024)
  if (renderer.shadowMap) {
    renderer.shadowMap.enabled = true
    renderer.shadowMap.type = THREE.PCFShadowMap
  }
  scene.add(hemi, sun)
  return {
    scene,
    whenReady: sky.whenReady,
    draw(camera) {
      if (lighting) lighting.draw(camera, 3.75)
      else renderer.render(scene, camera)
    },
    dispose() { lighting?.dispose(); sky.dispose(); sun.shadow.dispose() },
    setTheme(theme, indoor) {
      const palette = BIM_THEMES[theme]
      sky.setTheme(theme)
      sky.paint(palette)
      sun.position.copy(sky.sunDir).multiplyScalar(420)
      applyLighting(scene, renderer, hemi, sun, palette, indoor)
      return sky.sunDir
    },
  }
}

function heroCamera(site) {
  const camera = new THREE.PerspectiveCamera(34, WIDTH / HEIGHT, 0.25, 3200)
  const { position, target } = measureOverview(site)(camera.aspect, camera.fov, true)
  camera.position.copy(position)
  camera.lookAt(target)
  camera.updateMatrixWorld()
  return camera
}

export function createThumbnailRenderer({ createRenderer = options => new THREE.WebGLRenderer(options),
  buildScene = buildSceneFromTemplate, createMaterialLib = createMaterialLibrary,
  getTemplate = getBimTemplateById, scheduleNext = nextFrame, now = Date.now, scale = 1 } = {}) {
  // The website exports larger stills offline. Keep the in-app picker at 480 × 288.
  const quality = scale > 1 ? 'high' : 'low'
  const cache = new Map(), libraries = new Map(), pending = new Map(), queue = []
  let renderer = null, stage = null, unavailable = false, scheduled = false

  function release(lost = false) {
    renderer?.domElement.removeEventListener?.('webglcontextlost', onLoss)
    stage?.dispose(); stage = null
    for (const lib of libraries.values()) lib.dispose()
    libraries.clear()
    renderer?.dispose()
    if (!lost) renderer?.forceContextLoss?.()
    renderer = null
  }
  function onLoss(event) { event.preventDefault(); release(true) }
  function ready() {
    if (unavailable || renderer) return !!renderer
    try {
      renderer = createRenderer({ antialias: true, alpha: false, preserveDrawingBuffer: true, powerPreference: 'low-power' })
      renderer.setPixelRatio?.(1); renderer.setSize(WIDTH * scale, HEIGHT * scale, false)
      renderer.toneMapping = THREE.ACESFilmicToneMapping
      stage = createStage(renderer, quality)
      renderer.domElement.addEventListener?.('webglcontextlost', onLoss)
      return true
    } catch { unavailable = true; release(); return false }
  }
  function capture(job) {
    const { id, theme } = job
    const template = getTemplate(id)
    if (!template || !ready()) return null
    if (!libraries.has(theme)) libraries.set(theme, createMaterialLib(theme))
    const sunDir = stage.setTheme(theme, template.recipe?.mode === 'cutaway')
    const { scene } = stage
    const lib = libraries.get(theme)
    const site = buildScene(template, { themeId: theme, quality, lib, sunDir })
    function draw() {
      if (pending.get(job.key) !== job || scene !== stage?.scene) return null
      scene.add(site.root)
      scene.updateMatrixWorld(true)
      const camera = heroCamera(site)
      for (const animate of site.animators ?? []) animate(0.2, 0.2, camera)
      stage.draw(camera)
      if (renderer.getContext?.().isContextLost?.()) return null
      const canvas = renderer.domElement, webp = canvas.toDataURL('image/webp', scale > 1 ? 0.85 : 0.91)
      return webp.startsWith('data:image/webp') ? webp : canvas.toDataURL('image/png')
    }
    function releaseSite() {
      scene.remove(site.root); site.dispose()
      if (stage?.scene === scene) renderer?.renderLists?.dispose()
    }
    // Don't permanently cache a frame with half-loaded textures on the first visit.
    const loading = [lib.whenReady?.(), stage.whenReady(theme)].filter(Boolean)
    if (loading.length) return Promise.all(loading).then(draw).finally(releaseSite)
    try { return draw() } finally { releaseSite() }
  }
  function schedule() {
    if (scheduled || !queue.length) return
    scheduled = true
    scheduleNext(() => {
      queue.sort((left, right) => right.priority - left.priority || left.time - right.time)
      const job = queue.shift()
      function finish(image) {
        if (job && pending.get(job.key) === job) {
          if (image) cache.set(job.key, image)
          pending.delete(job.key); job.resolve(image)
        }
        scheduled = false; schedule()
      }
      try {
        const result = job && capture(job)
        if (result?.then) result.then(finish, () => finish(null))
        else finish(result)
      } catch { finish(null) }
    })
  }
  function renderTemplateThumbnail(id, { theme = 'night', priority = 0 } = {}) {
    const key = keyFor(id, theme)
    if (cache.has(key) || unavailable) return Promise.resolve(cache.get(key) ?? null)
    const existing = pending.get(key)
    if (existing) { existing.priority = Math.max(existing.priority, priority); return existing.promise }
    let resolve
    const promise = new Promise(done => { resolve = done })
    const job = { id, theme, priority, key, time: now(), promise, resolve }
    pending.set(key, job); queue.push(job); schedule()
    return promise
  }
  function cancel(job) { pending.delete(job.key); job.resolve(null) }
  function cancelThumbnail(id, theme) {
    const job = pending.get(keyFor(id, theme))
    if (!job) return
    const index = queue.indexOf(job)
    if (index >= 0) queue.splice(index, 1)
    cancel(job)
  }
  function cancelPendingThumbnails() { queue.length = 0; pending.forEach(cancel) }
  function dispose({ clearCache = true } = {}) {
    cancelPendingThumbnails(); release(); if (clearCache) cache.clear()
  }
  return { renderTemplateThumbnail, getCachedThumbnail: (id, theme) => cache.get(keyFor(id, theme)) ?? null,
    cancelThumbnail, cancelPendingThumbnails, dispose, disposeThumbnailRenderer: dispose }
}

const singleton = createThumbnailRenderer()
export const { renderTemplateThumbnail, getCachedThumbnail, cancelThumbnail, cancelPendingThumbnails, disposeThumbnailRenderer } = singleton
export default singleton
