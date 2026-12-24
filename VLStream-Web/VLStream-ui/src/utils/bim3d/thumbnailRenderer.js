import * as THREE from 'three'
import { RoomEnvironment } from 'three/addons/environments/RoomEnvironment.js'
import { getBimTemplateById } from '../bimTemplateCatalog.mjs'
import { createMaterialLibrary } from './materials.js'
import { buildSceneFromTemplate } from './sceneBuilder.js'

const WIDTH = 360, HEIGHT = 216
const sunDir = new THREE.Vector3(65, 90, 45).normalize()
const keyFor = (id, theme = 'night') => `${id}:${theme}`
const nextFrame = callback => typeof requestAnimationFrame === 'function'
  ? requestAnimationFrame(callback) : setTimeout(callback, 0)

function createStage(renderer) {
  const scene = new THREE.Scene()
  const hemi = new THREE.HemisphereLight('#e0f1ff', '#8a94aa', 0.98)
  const sun = new THREE.DirectionalLight(), rim = new THREE.DirectionalLight()
  sun.position.copy(sunDir).multiplyScalar(120); rim.position.set(-60, 45, -30)
  scene.fog = new THREE.FogExp2(0, 0.00065)
  const uniforms = { topColor: { value: new THREE.Color() }, horizon: { value: new THREE.Color() } }
  const sky = new THREE.Mesh(new THREE.PlaneGeometry(2, 2), new THREE.ShaderMaterial({
    uniforms, depthWrite: false, depthTest: false, toneMapped: false,
    vertexShader: 'varying float altitude; void main(){altitude=uv.y;gl_Position=vec4(position.xy,1.,1.);}',
    fragmentShader: `uniform vec3 topColor,horizon; varying float altitude;
      void main(){gl_FragColor=vec4(mix(horizon,topColor,smoothstep(0.15,1.,altitude)),1.);
      #include <colorspace_fragment>
      }`,
  }))
  sky.frustumCulled = false; sky.renderOrder = -100
  scene.add(sky, hemi, sun, rim)
  let environment
  function dispose() {
    sky.geometry.dispose(); sky.material.dispose(); environment?.dispose()
  }
  try {
    if (renderer.isWebGLRenderer) {
      const room = new RoomEnvironment()
      let generator
      try {
        generator = new THREE.PMREMGenerator(renderer)
        environment = generator.fromScene(room)
        scene.environment = environment.texture
      } finally { room.dispose(); generator?.dispose() }
    }
    return { scene, dispose, setTheme(theme) {
      const night = theme === 'night'
      uniforms.topColor.value.set(night ? '#081c46' : '#63a7e3')
      uniforms.horizon.value.set(night ? '#234879' : '#dceefb')
      scene.fog.color.copy(uniforms.horizon.value)
      sun.color.set(night ? '#a8ccff' : '#fff7e6'); sun.intensity = night ? 1.4 : 1.65
      rim.color.set(night ? '#38bdf8' : '#eaf4ff'); rim.intensity = night ? 0.6 : 0.35
      scene.environmentIntensity = night ? 1.2 : 1
      renderer.toneMappingExposure = night ? 1.38 : 1.08
    } }
  } catch (error) { dispose(); throw error }
}

function heroCamera(site, inspection) {
  const camera = new THREE.PerspectiveCamera(34, WIDTH / HEIGHT, 0.1, 3000)
  const direction = new THREE.Vector3().setFromSphericalCoords(1, inspection ? 0.94 : Math.PI / 3, THREE.MathUtils.degToRad(inspection ? 24 : 38))
  camera.position.copy(direction); camera.lookAt(0, 0, 0); camera.updateMatrixWorld()
  const box = new THREE.Box3(), toView = new THREE.Matrix4(), projected = []
  function collect(node) {
    if (!node.geometry || node.material?.visible === false || (Array.isArray(node.material) && !node.material.some(mat => mat.visible))) return
    const source = node.isInstancedMesh ? node : node.geometry
    if (!source.boundingBox) source.computeBoundingBox()
    if (source.boundingBox.isEmpty()) return
    toView.multiplyMatrices(camera.matrixWorldInverse, node.matrixWorld)
    const bounds = source.boundingBox.clone().applyMatrix4(toView)
    if (inspection && !node.isInstancedMesh) {
      const point = new THREE.Vector3(), vertices = source.attributes.position
      bounds.makeEmpty()
      for (let index = 0; index < vertices.count; index++) {
        bounds.expandByPoint(point.fromBufferAttribute(vertices, index).applyMatrix4(toView))
      }
    }
    box.union(bounds); projected.push(bounds)
  }
  for (const model of site.models ?? []) model.traverseVisible(collect)
  if (box.isEmpty()) site.root.traverseVisible(collect)
  if (box.isEmpty()) box.setFromCenterAndSize(new THREE.Vector3(), new THREE.Vector3(1, 1, 1))
  const center = box.getCenter(new THREE.Vector3()), slope = Math.tan(THREE.MathUtils.degToRad(17)) * (inspection ? 0.97 : 0.78)
  let distance = 1
  for (const { min, max } of projected) {
    distance = Math.max(distance, max.z - center.z + Math.max(
      (center.x - min.x) / camera.aspect, (max.x - center.x) / camera.aspect,
      center.y - min.y, max.y - center.y) / slope)
  }
  center.applyMatrix4(camera.matrixWorld)
  camera.position.copy(center).addScaledVector(direction, distance)
  camera.far = Math.max(3000, distance * 5); camera.updateProjectionMatrix(); camera.updateMatrixWorld()
  return camera
}

export function createThumbnailRenderer({ createRenderer = options => new THREE.WebGLRenderer(options),
  buildScene = buildSceneFromTemplate, createMaterialLib = createMaterialLibrary,
  getTemplate = getBimTemplateById, scheduleNext = nextFrame, now = Date.now } = {}) {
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
      renderer.setPixelRatio?.(1); renderer.setSize(WIDTH, HEIGHT, false)
      renderer.toneMapping = THREE.ACESFilmicToneMapping
      stage = createStage(renderer)
      renderer.domElement.addEventListener?.('webglcontextlost', onLoss)
      return true
    } catch { unavailable = true; release(); return false }
  }
  function capture({ id, theme }) {
    const template = getTemplate(id)
    if (!template || !ready()) return null
    const scale = template.recipe?.presentation === 'inspection' ? 2 : 1
    if (renderer.domElement?.width !== WIDTH * scale) renderer.setSize(WIDTH * scale, HEIGHT * scale, false)
    if (!libraries.has(theme)) libraries.set(theme, createMaterialLib(theme))
    stage.setTheme(theme)
    const { scene } = stage
    const site = buildScene(template, { themeId: theme, quality: 'low', lib: libraries.get(theme), sunDir })
    try {
      scene.add(site.root)
      for (const animate of site.animators ?? []) animate(0.2, 0.2)
      scene.updateMatrixWorld(true)
      renderer.render(scene, heroCamera(site, scale === 2))
      if (renderer.getContext?.().isContextLost?.()) return null
      const canvas = renderer.domElement, webp = canvas.toDataURL('image/webp', 0.82)
      return webp.startsWith('data:image/webp') ? webp : canvas.toDataURL('image/png')
    } finally {
      scene.remove(site.root); site.dispose(); renderer?.renderLists?.dispose()
    }
  }
  function schedule() {
    if (scheduled || !queue.length) return
    scheduled = true
    scheduleNext(() => {
      queue.sort((left, right) => right.priority - left.priority || left.time - right.time)
      const job = queue.shift()
      if (job) {
        let image = null
        try { image = capture(job); if (image) cache.set(job.key, image) } catch { /* use landmark fallback */ }
        pending.delete(job.key); job.resolve(image)
      }
      scheduled = false; schedule()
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
    const index = queue.indexOf(pending.get(keyFor(id, theme)))
    if (index >= 0) cancel(queue.splice(index, 1)[0])
  }
  function cancelPendingThumbnails() { queue.splice(0).forEach(cancel) }
  function dispose({ clearCache = true } = {}) {
    cancelPendingThumbnails(); release(); if (clearCache) cache.clear()
  }
  return { renderTemplateThumbnail, getCachedThumbnail: (id, theme) => cache.get(keyFor(id, theme)) ?? null,
    cancelThumbnail, cancelPendingThumbnails, dispose, disposeThumbnailRenderer: dispose }
}

const singleton = createThumbnailRenderer()
export const { renderTemplateThumbnail, getCachedThumbnail, cancelThumbnail, cancelPendingThumbnails, disposeThumbnailRenderer } = singleton
export default singleton
