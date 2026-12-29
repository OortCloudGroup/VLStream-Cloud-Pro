import * as THREE from 'three'
import { OrbitControls } from 'three/addons/controls/OrbitControls.js'
import { createWorldAtmosphere } from './environment.js'
import { applyLighting, configureSun, measureOverview, placeCaptions, pondPose } from './siteView.js'
import { syncWaterTheme } from './waterSystem.js'
import { EffectComposer } from 'three/addons/postprocessing/EffectComposer.js'
import { RenderPass } from 'three/addons/postprocessing/RenderPass.js'
import { UnrealBloomPass } from 'three/addons/postprocessing/UnrealBloomPass.js'
import { OutputPass } from 'three/addons/postprocessing/OutputPass.js'
import { CSS2DObject, CSS2DRenderer } from 'three/addons/renderers/CSS2DRenderer.js'
import { BIM_THEMES } from '../bimTemplateCatalog.mjs'
import { planToWorld, worldToPlan } from './bimCoordinates.mjs'
import { applyBuildingLevel, buildSceneFromTemplate } from './sceneBuilder.js'
import { createPinLayer } from './pinLayer.js'
import { normalizeImportedModel, parseGlbBuffer } from './glbImporter.js'

const ease = value => { const fraction = THREE.MathUtils.clamp(value, 0, 1); return fraction * fraction * (3 - 2 * fraction) }

export function siteIndex(site, imported) {
  const down = new THREE.Raycaster(new THREE.Vector3(), new THREE.Vector3(0, -1, 0)), roofHeights = new Map()
  const footprints = site.recipe.entities.map((entity, index) => {
    const model = site.models[index], roofs = []
    if (site.recipe.mode === 'exterior') for (const floor of model.userData.buildingData?.levels || []) {
      floor.roofGroup.traverseVisible(node => { if (node.isMesh) roofs.push(node) })
    }
    return { entity, model, roofs, cosine: Math.cos(entity.rot), sine: Math.sin(entity.rot),
      levels: site.recipe.levels.filter(level => entity.levels.includes(level.index)) }
  })
  let ground
  site.terrain.traverse(node => { if (node.userData.siteGround) ground = node.geometry })
  function terrainHeight(x, z) {
    if (!ground?.parameters) return 0
    const { width, height, widthSegments, heightSegments } = ground.parameters
    const col = THREE.MathUtils.clamp((x / width + 0.5) * widthSegments, 0, widthSegments)
    const row = THREE.MathUtils.clamp((z / height + 0.5) * heightSegments, 0, heightSegments)
    const left = Math.min(Math.floor(col), widthSegments - 1), top = Math.min(Math.floor(row), heightSegments - 1)
    const stride = widthSegments + 1, start = top * stride + left, dx = col - left, dz = row - top
    const vertex = index => ground.attributes.position.getY(index)
    return dx + dz <= 1 ? (1 - dx - dz) * vertex(start) + dx * vertex(start + 1) + dz * vertex(start + stride)
      : (dx + dz - 1) * vertex(start + stride + 1) + (1 - dx) * vertex(start + stride) + (1 - dz) * vertex(start + 1)
  }
  return (x, z, requested, overview) => {
    if (imported) {
      down.ray.origin.set(x, imported.bounds.max.y + 1, z)
      const hit = down.intersectObjects(imported.meshes, false)[0]
      return { height: hit?.point.y ?? terrainHeight(x, z), floorIndex: requested ?? 0 }
    }
    const hits = footprints.filter(({ entity, cosine, sine }) => {
      const dx = x - entity.x, dz = z - entity.z
      return Math.abs(dx * cosine - dz * sine) <= entity.params.w / 2 && Math.abs(dx * sine + dz * cosine) <= entity.params.d / 2
    })
    const building = hits.find(item => item.levels.some(level => level.index === requested)) || hits[0]
    const levels = building?.model.userData.buildingData?.levels
    const floors = levels?.length ? levels : building?.levels || []
    const level = floors.find(level => level.index === requested) ?? floors[0]
    let height = level?.elevation ?? building?.entity.params.baseY ?? terrainHeight(x, z)
    if (overview && hits.some(item => item.roofs.length)) {
      const key = `${x}/${z}`
      if (!roofHeights.has(key)) {
        down.ray.origin.set(x, 3200, z)
        const top = down.intersectObjects(hits.flatMap(item => item.roofs), false)[0]
        if (roofHeights.size >= 1024) roofHeights.clear()
        roofHeights.set(key, top?.point.y ?? -Infinity)
      }
      height = Math.max(height, roofHeights.get(key))
    }
    return { height, floorIndex: level?.index ?? 0 }
  }
}

export function createBimSceneEngine({ container, quality = 'auto', callbacks = {} }) {
  let renderer
  try { renderer = new THREE.WebGLRenderer({ antialias: true, alpha: false, powerPreference: 'high-performance' }) }
  catch (cause) { throw new Error('无法创建 BIM WebGL 渲染器，将使用 SVG 视图', { cause }) }
  const cleanup = [], events = new AbortController(), handlers = { ...callbacks }
  let site, disposed = false, tags = [], proxies = [], querySurface = () => ({ height: 0, floorIndex: 0 })
  let custom, modelSeq = 0, templateSurface, hiddenModels = []
  function releaseCustom() {
    custom?.dispose(); custom = null
    for (const [model, visible] of hiddenModels) model.visible = visible
    hiddenModels = []
  }
  function releaseSite() {
    modelSeq++; releaseCustom(); templateSurface = null
    for (const tag of tags) tag.element.remove()
    tags = []; proxies = []
    site?.dispose(); site = null
    querySurface = () => ({ height: 0, floorIndex: 0 })
  }
  function dispose() {
    if (disposed) return
    disposed = true
    renderer.setAnimationLoop(null)
    events.abort()
    releaseSite()
    for (const release of cleanup.reverse()) release()
    renderer.dispose(); renderer.forceContextLoss(); renderer.domElement.remove()
  }
  try {
    const scene = new THREE.Scene(), camera = new THREE.PerspectiveCamera(38, 1, 0.25, 3200)
    renderer.toneMapping = THREE.ACESFilmicToneMapping
    renderer.shadowMap.enabled = quality !== 'low'
    renderer.shadowMap.type = THREE.PCFShadowMap
    renderer.shadowMap.autoUpdate = false
    renderer.setPixelRatio(quality === 'low' ? 1 : Math.min(devicePixelRatio, 2))
    const canvas = renderer.domElement
    container.append(canvas)
    const labels = new CSS2DRenderer()
    labels.domElement.className = 'b3-labels'
    Object.assign(labels.domElement.style, { position: 'absolute', inset: '0', pointerEvents: 'none', overflow: 'hidden' })
    container.append(labels.domElement)
    cleanup.push(() => labels.domElement.remove())
    const controls = new OrbitControls(camera, canvas)
    cleanup.push(() => controls.dispose())
    Object.assign(controls, { enableDamping: true, dampingFactor: 0.07, maxPolarAngle: Math.PI * 0.48, minDistance: 18, maxDistance: 720 })
    const sky = createWorldAtmosphere({ scene, renderer, themes: BIM_THEMES, quality, onEnvReady: id => handlers.onEnvReady?.(id) })
    const hemi = new THREE.HemisphereLight('#e0f1ff', '#838493'), sun = new THREE.DirectionalLight()
    cleanup.push(() => sky.dispose(), () => sun.shadow.dispose())
    scene.add(sun, sun.target, hemi)
    configureSun(sun, 2048)
    const composer = new EffectComposer(renderer)
    cleanup.push(() => composer.dispose())
    const bloom = new UnrealBloomPass(new THREE.Vector2(1, 1), 0, 0.48, 1), output = new OutputPass()
    composer.addPass(new RenderPass(scene, camera)); composer.addPass(bloom); composer.addPass(output)
    cleanup.push(() => bloom.dispose(), () => output.dispose())
    let themeId = 'night', fade, flight, focused, hovered, pointerStart, tier = quality === 'low' ? 3 : 0
    let autoFrame = false, shadowTime = 0, station, pondMode = null, stationTag
    const colorKeys = ['skyTop', 'skyHorizon', 'fogColor', 'sunColor']
    const numberKeys = ['envIntensity', 'exposure', 'hemiIntensity', 'sunIntensity', 'bloomStrength', 'bloomThreshold', 'stars', 'fogDensity', 'daylight', 'sunElevation']
    function palette(id) {
      const values = { ...BIM_THEMES[id], stars: id === 'night' ? 0.65 : 0, daylight: Number(id === 'day') }
      for (const key of colorKeys) values[key] = new THREE.Color(values[key])
      return values
    }
    let current = palette(themeId)
    function paint() {
      sky.paint(current); sun.position.copy(sky.sunDir).multiplyScalar(420).add(sun.target.position)
      for (const water of site?.waters || []) syncWaterTheme(water, themeId, sky.sunDir)
      applyLighting(scene, renderer, hemi, sun, current, site?.recipe.mode === 'cutaway' && themeId !== 'blueprint')
      renderer.shadowMap.needsUpdate = true
      bloom.strength = tier < 2 && BIM_THEMES[themeId].bloomStrength > 0 ? current.bloomStrength : 0
      bloom.enabled = bloom.strength > 0.001; bloom.threshold = current.bloomThreshold
    }
    function setTheme(id) {
      if (!Object.hasOwn(BIM_THEMES, id) || id === themeId) return
      themeId = id
      sky.setTheme(id)
      fade = { from: current, to: palette(id), start: performance.now() }
      current = palette(id)
      if (site) { site.ctx.themeId = id; site.lib.updateTheme(id) }
      pins.setTheme(id)
      advanceTheme(fade.start)
    }
    function advanceTheme(now) {
      if (!fade) return
      const fraction = ease((now - fade.start) / 400)
      for (const key of colorKeys) current[key].lerpColors(fade.from[key], fade.to[key], fraction)
      for (const key of numberKeys) current[key] = THREE.MathUtils.lerp(fade.from[key], fade.to[key], fraction)
      paint(); if (fraction === 1) fade = null
    }
    paint()
    const ray = new THREE.Raycaster(), cursor = new THREE.Vector2()
    function rayFor(event) {
      const rect = canvas.getBoundingClientRect()
      cursor.set((event.clientX - rect.left) / rect.width * 2 - 1, 1 - (event.clientY - rect.top) / rect.height * 2)
      ray.setFromCamera(cursor, camera)
      return ray
    }
    const pins = createPinLayer({ scene, controls, rayFor, surfaceAt: (...point) => querySurface(...point), callbacks: handlers,
      pointerSurface: ray => custom && ray.intersectObjects(custom.meshes, false)[0]?.point })
    cleanup.push(() => pins.dispose())
    function highlight() {
      for (const building of site?.buildings || []) {
        building.outline.visible = building === hovered && building !== focused
        building.tag?.element.classList.toggle('is-focused', building === focused)
      }
    }
    function fly(position, target) {
      flight = { start: performance.now(), from: camera.position.clone(), origin: controls.target.clone(), position, target }
    }
    function inspectPond(mode) {
      if (mode === pondMode) return
      pondMode = mode
      // A farm-wide shadow texel is larger than a crab's leg. Concentrate
      // the existing map on the platform for close shots only.
      if (mode) {
        const span = mode === 'pond-crabs' ? 4 : 14
        sun.target.position.copy(pondPose(station, mode, camera.aspect).target)
        Object.assign(sun.shadow.camera, { left: -span, right: span, bottom: -span, top: span })
        sun.shadow.normalBias = 0.003
        sun.shadow.bias = -0.000003
        sun.shadow.camera.updateProjectionMatrix()
      } else {
        sun.target.position.set(0, 0, 0)
        configureSun(sun, 2048)
      }
      controls.minDistance = mode ? 1.05 : 18
      pins.setVisible(!mode)
      labels.domElement.hidden = !!mode
      paint()
    }
    function focusBuilding(id) {
      if (custom) return
      const building = site?.buildings.find(item => item.buildingId === id && item.proxy.parent.userData.pickable)
      if (!building) return
      inspectPond(null)
      autoFrame = false; controls.autoRotate = false; focused = building; highlight()
      const bounds = new THREE.Box3().setFromObject(building.proxy), center = bounds.getCenter(new THREE.Vector3())
      const distance = bounds.getSize(new THREE.Vector3()).length() * 0.63 / Math.tan(THREE.MathUtils.degToRad(camera.fov / 2)) / Math.min(camera.aspect, 1)
      const indoors = site.recipe.mode === 'cutaway'
      const aerator = site.recipe.entities.some(e => e.id === id && e.type === 'paddle_aerator')
      if (aerator && site.recipe.id === 'smart-agri-02') center.x += 2.7
      const direction = new THREE.Vector3(0.55, indoors ? 1.26 : 0.54, 1).normalize()
      fly(center.clone().addScaledVector(direction, Math.max(22, distance)), center)
    }
    function overviewPose() {
      const { position, target } = site.frame(camera.aspect, camera.fov)
      controls.maxDistance = Math.max(720, position.distanceTo(target) * 1.2)
      return { position, target }
    }
    function setCameraPreset(preset) {
      if (!custom && station && (preset === 'pond-work' || preset === 'pond-crabs')) {
        focused = hovered = null; highlight()
        autoFrame = true; controls.autoRotate = false
        inspectPond(preset)
        const { position, target } = pondPose(station, preset, camera.aspect)
        fly(position, target)
        return
      }
      const pose = site?.recipe.camera[preset]
      if (!pose) return focusBuilding(preset)
      inspectPond(null)
      focused = hovered = null; highlight()
      autoFrame = !custom && preset === 'overview' && !!pose.fit
      controls.autoRotate = preset === 'orbit'; controls.autoRotateSpeed = site.recipe.camera.orbit?.autoRotateSpeed || 0.65
      if (custom) {
        const sphere = custom.bounds.getBoundingSphere(new THREE.Sphere())
        const halfFov = THREE.MathUtils.degToRad(camera.fov / 2)
        const angle = Math.min(halfFov, Math.atan(Math.tan(halfFov) * camera.aspect))
        const direction = new THREE.Vector3(...pose.pos).sub(new THREE.Vector3(...pose.target)).normalize()
        const distance = Math.max(controls.minDistance, 1.08 * sphere.radius / Math.sin(angle))
        controls.maxDistance = Math.max(720, distance * 1.25)
        fly(sphere.center.clone().addScaledVector(direction, distance), sphere.center)
        return
      }
      if (autoFrame) {
        const { position, target } = overviewPose()
        fly(position, target)
      } else fly(new THREE.Vector3(...pose.pos), new THREE.Vector3(...pose.target))
    }
    controls.addEventListener('start', () => { flight = null; autoFrame = false })
    const listen = (element, name, handler) => element.addEventListener(name, handler, { signal: events.signal })
    function pick(event) { return !custom && !pondMode && rayFor(event).intersectObjects(proxies, false).find(hit => hit.object.visible)?.object.parent.userData.buildingData }
    function choose(building) { if (building) { focusBuilding(building.buildingId); handlers.onBuildingClick?.(building.buildingId) } }
    listen(canvas, 'pointermove', event => { if (!event.buttons) { hovered = pick(event); canvas.style.cursor = hovered ? 'pointer' : 'grab'; highlight() } })
    listen(canvas, 'pointerleave', () => { hovered = null; highlight() })
    listen(canvas, 'pointerdown', event => { pointerStart = event.button === 0 ? [event.clientX, event.clientY] : null })
    listen(canvas, 'pointerup', event => {
      if (pointerStart && Math.hypot(event.clientX - pointerStart[0], event.clientY - pointerStart[1]) <= 4) choose(pick(event))
      pointerStart = null
    })
    function setActiveLevel(index) {
      for (const building of site?.buildings || []) {
        const height = applyBuildingLevel(building, index)
        if (building.tag) { building.tag.position.y = height + 2; building.tag.visible = building.proxy.visible }
      }
      pins.setLevel(index)
      renderer.shadowMap.needsUpdate = true
    }
    let windowStart = 0, frames = 0, last = 0, elapsed = 0
    async function loadCustomGlb(arrayBuffer, fileName) {
      if (disposed || !site) throw new Error('请先加载 BIM 模板')
      const seq = ++modelSeq
      const gltf = await parseGlbBuffer(arrayBuffer, { fileName })
      const next = normalizeImportedModel(gltf.scene, { scenes: gltf.scenes })
      if (seq !== modelSeq) { next.dispose(); return false }
      next.meshes = []; next.group.traverseVisible(node => { if (node.isMesh) next.meshes.push(node) })
      releaseCustom(); custom = next; custom.fileName = fileName
      hiddenModels = [...site.models, site.landscaping].map(model => [model, model.visible])
      for (const [model] of hiddenModels) model.visible = false
      renderer.shadowMap.needsUpdate = true
      scene.add(next.group); querySurface = siteIndex(site, next)
      pins.refresh(); setCameraPreset('overview'); return true
    }
    function clearCustomGlb() {
      modelSeq++
      if (!custom) return
      releaseCustom(); querySurface = templateSurface; controls.maxDistance = 720
      renderer.shadowMap.needsUpdate = true
      pins.refresh(); setCameraPreset('overview')
    }
    function loadTemplate(template) {
      inspectPond(null)
      stationTag = station = null
      pins.reset(); releaseSite()
      controls.maxDistance = 720
      focused = hovered = flight = null
      site = buildSceneFromTemplate(template, { themeId, quality: tier >= 2 ? 'low' : 'high',
        enableReflectiveWater: quality !== 'low', sunDir: sky.sunDir })
      site.waters = []; site.root.traverse(node => { if (node.isWater) site.waters.push(node) })
      scene.add(site.root); site.root.updateMatrixWorld(true)
      site.frame = measureOverview(site)
      const loaded = site
      site.lib.whenReady()?.then(() => { if (site === loaded) renderer.shadowMap.needsUpdate = true })
      paint()
      templateSurface = querySurface = siteIndex(site)
      if (site.recipe.id === 'smart-agri-02') {
        station = site.models.find(model => model.userData.pondStation)?.userData.pondStation
        if (station) {
          const element = document.createElement('button')
          element.type = 'button'; element.className = 'b3-station'
          element.textContent = handlers.pondLabel || '巡塘作业'
          element.onclick = () => {
            setCameraPreset('pond-work')
            handlers.onPondVisit?.()
          }
          stationTag = new CSS2DObject(element)
          stationTag.position.set(-1.77, 6, 2)
          stationTag.renderOrder = 3
          stationTag.userData.halfWidth = 54
          station.add(stationTag)
          tags.push(stationTag)
        }
      }
      for (const building of site.buildings.filter(item => item.proxy.parent.userData.pickable)) {
        proxies.push(building.proxy)
        const element = document.createElement('button')
        element.type = 'button'; element.className = 'b3-building'; element.textContent = building.label
        element.onclick = () => choose(building)
        element.onpointerenter = () => { hovered = building; highlight() }
        element.onpointerleave = () => { hovered = null; highlight() }
        const tag = new CSS2DObject(element)
        tag.userData.halfWidth = 15 + 6 * building.label.length
        tag.position.y = building.proxy.geometry.parameters.height + (site.recipe.mode === 'cutaway' ? 3 : 1.5)
        building.proxy.parent.add(tag); building.tag = tag; tags.push(tag)
      }
      const pose = site.recipe.camera.overview
      autoFrame = !!pose.fit
      controls.autoRotate = false; controls.target.fromArray(pose.target); camera.position.fromArray(pose.pos); controls.update()
      windowStart = frames = 0
      resize(true)
    }
    function resize(reframe = false) {
      if (!container.clientWidth || !container.clientHeight) return
      const width = Math.max(1, container.clientWidth), height = Math.max(1, container.clientHeight)
      const aspectChanged = camera.aspect !== width / height
      camera.aspect = width / height; camera.updateProjectionMatrix()
      if (autoFrame && site && (aspectChanged || reframe === true)) {
        const { position, target } = pondMode ? pondPose(station, pondMode, camera.aspect) : overviewPose()
        flight = null
        controls.target.copy(target); camera.position.copy(position); controls.update()
      }
      renderer.setSize(width, height); labels.setSize(width, height); composer.setSize(width, height)
    }
    const observer = new ResizeObserver(resize); observer.observe(container); cleanup.push(() => observer.disconnect()); resize()
    const waterPoint = new THREE.Vector3()
    function updateNearWater() {
      if ((!station && tier < 2) || !site?.waters.length) return
      // On slower devices a pond grid should cost at most one reflected view.
      // Check in local space so this also works for a transformed water tank.
      let nearest = null, best = 25
      if (!custom && camera.position.distanceTo(controls.target) < 130) {
        for (const water of site.waters) {
          if (!water.geometry.boundingBox) water.geometry.computeBoundingBox()
          water.worldToLocal(waterPoint.copy(controls.target))
          const distance = water.geometry.boundingBox.distanceToPoint(waterPoint)
          if (distance < best) { best = distance; nearest = water }
        }
      }
      for (const water of site.waters) water.userData.setReflectionActive(water === nearest, themeId, sky.sunDir)
    }
    const unavailable = error => { renderer.setAnimationLoop(null); handlers.onUnavailable?.(error) }
    listen(canvas, 'webglcontextlost', unavailable)
    const tick = now => {
      if (!container.clientWidth || !container.clientHeight || document.hidden) { last = windowStart = frames = 0; return }
      if (canvas.width <= 2 || canvas.height <= 2 || Math.abs(canvas.clientWidth - container.clientWidth) > 2 || Math.abs(canvas.clientHeight - container.clientHeight) > 2) resize()
      const delta = last ? Math.min(0.1, (now - last) / 1000) : 0
      last = now; elapsed += delta
      advanceTheme(now)
      if (flight) {
        const fraction = ease((now - flight.start) / 650)
        camera.position.lerpVectors(flight.from, flight.position, fraction); controls.target.lerpVectors(flight.origin, flight.target, fraction)
        if (fraction === 1) flight = null
      }
      controls.update(delta); site?.animators.forEach(fn => fn(delta, elapsed, camera)); pins.update(elapsed, camera)
      updateNearWater()
      // Static architecture keeps its shadow map even when a slower GPU drops reflections.
      if (site?.animators.length && now - shadowTime >= (tier ? 400 : 90)) {
        renderer.shadowMap.needsUpdate = true
        shadowTime = now
      }
      if (bloom.enabled) composer.render(delta); else renderer.render(scene, camera)
      labels.render(scene, camera)
      if (!custom) placeCaptions(tags, pins.markers, camera, canvas.clientWidth, canvas.clientHeight)
      if (quality === 'auto' && tier < 3 && site) {
        windowStart ||= now; frames++
        if (now - windowStart >= 1500) {
          const fps = frames * 1000 / (now - windowStart)
          if (fps < 40) {
            tier++
            if (tier === 1) { renderer.setPixelRatio(Math.min(devicePixelRatio, 1.25)); composer.setPixelRatio(renderer.getPixelRatio()) }
            if (tier === 2) paint()
            if (tier === 3) { renderer.setPixelRatio(1); composer.setPixelRatio(1) }
            handlers.onQualityChange?.({ tier, fps })
          }
          frames = 0; windowStart = now
        }
      }
    }
    renderer.setAnimationLoop(now => { try { tick(now) } catch (error) { unavailable(error) } })
    function setEditMode(editing) {
      pins.setEditMode(editing)
      if (stationTag) stationTag.visible = !editing
    }
    return { loadTemplate, setTheme, setCameraPreset, focusBuilding, setActiveLevel, setPins: pins.setPins, setEditMode,
      loadCustomGlb, clearCustomGlb, hasCustomGlb: () => !!custom, getCustomGlbName: () => custom?.fileName || '', resize,
      setCallbacks: next => Object.assign(handlers, next), planToWorld, worldToPlan, dispose,
      getBuildings: () => custom ? [] : proxies.map(proxy => { const { buildingId, label } = proxy.parent.userData.buildingData; return { buildingId, label } }) }
  } catch (error) { dispose(); throw error }
}
